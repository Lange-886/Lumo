package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.CastMember
import io.github.cinevault.player.data.model.MediaType
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class TmdbSearchPageDto(
    val results: List<TmdbSearchResultDto> = emptyList()
)

@Serializable
private data class TmdbSearchResultDto(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Float? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null
)

@Serializable
private data class TmdbSeasonSummaryDto(
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String? = null,
    @SerialName("episode_count") val episodeCount: Int = 0
)

@Serializable
private data class TmdbDetailDto(
    val id: Int = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Float? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    val seasons: List<TmdbSeasonSummaryDto> = emptyList(),
    val genres: List<TmdbGenreDto> = emptyList(),
    val credits: TmdbCreditsDto? = null
)

@Serializable
private data class TmdbGenreDto(val name: String = "")

@Serializable
private data class TmdbCreditsDto(val cast: List<TmdbCastDto> = emptyList())

@Serializable
private data class TmdbCastDto(
    val name: String = "",
    val character: String = "",
    @SerialName("profile_path") val profilePath: String? = null
)

@Serializable
private data class TmdbSeasonDto(
    val episodes: List<TmdbEpisodeDto> = emptyList()
)

@Serializable
private data class TmdbEpisodeDto(
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null
)

data class TmdbCandidate(
    val tmdbId: Int,
    val mediaType: MediaType,
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val rating: Float?,
    val overview: String?,
    val posterUrl: String?,
    val backdropUrl: String?
)

data class TmdbMetadata(
    val tmdbId: Int,
    val mediaType: MediaType,
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val rating: Float?,
    val overview: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val genres: List<String>,
    val cast: List<CastMember>,
    val runtimeMinutes: Int?,
    val releaseDate: String? = null,
    val region: String? = null,
    val totalEpisodes: Int? = null
)

data class TmdbSeasonSummary(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int
)

data class TmdbEpisodeInfo(
    val episodeNumber: Int,
    val title: String?,
    val overview: String?,
    val stillUrl: String?
)

/**
 * BYOK (Bring Your Own Key) TMDB API v3 client.
 * Supports both TMDB v3 API Keys (?api_key=...) and v4 Read Access Tokens (Bearer ...),
 * plus custom API/image mirror base URLs for smooth access in all network regions.
 */
class TmdbApiClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    // Circuit breaker per baseUrl so an unreachable official TMDB host fails over to fast
    // domestic metadata in seconds instead of timing out 80x in a row during batch scans.
    private val consecutiveNetErrorsByHost = ConcurrentHashMap<String, AtomicInteger>()
    private val circuitOpenUntilByHost = ConcurrentHashMap<String, AtomicLong>()
    private val searchCache = ConcurrentHashMap<String, TmdbMetadata>()

    private fun baseKey(settings: AppSettings): String =
        settings.tmdbApiBaseUrl.trim().trimEnd('/').ifBlank { DEFAULT_API_BASE_URL }

    private fun isCircuitOpen(settings: AppSettings): Boolean {
        val until = circuitOpenUntilByHost[baseKey(settings)]?.get() ?: 0L
        return until > System.currentTimeMillis()
    }

    private fun recordNetworkSuccess(settings: AppSettings) {
        val key = baseKey(settings)
        consecutiveNetErrorsByHost[key]?.set(0)
        circuitOpenUntilByHost[key]?.set(0L)
    }

    private fun recordNetworkFailure(settings: AppSettings) {
        val key = baseKey(settings)
        val count = consecutiveNetErrorsByHost.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
        if (count >= 2) {
            circuitOpenUntilByHost.computeIfAbsent(key) { AtomicLong(0L) }
                .set(System.currentTimeMillis() + 60_000L)
        }
    }

    private fun buildRequest(path: String, queryParams: Map<String, String>, settings: AppSettings): Request? {
        if (!settings.hasTmdbAccess) return null
        val key = settings.tmdbApiKey.trim()
        val base = settings.tmdbApiBaseUrl.trim().trimEnd('/').ifBlank { DEFAULT_API_BASE_URL }
        val isBearer = key.startsWith("eyJ") && key.length > 60

        val allParams = LinkedHashMap<String, String>()
        allParams["language"] = settings.metadataLanguage.ifBlank { "zh-CN" }
        allParams.putAll(queryParams)
        if (key.isNotEmpty() && !isBearer) {
            allParams["api_key"] = key
        }

        val qs = allParams.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, "UTF-8")}"
        }
        return Request.Builder()
            .url("$base$path?$qs")
            .apply {
                if (isBearer) header("Authorization", "Bearer $key")
                header("Accept", "application/json")
            }
            .get()
            .build()
    }

    suspend fun testConnection(settings: AppSettings): Result<String> = withContext(Dispatchers.IO) {
        if (!settings.hasTmdbAccess) {
            return@withContext Result.failure(
                IllegalStateException("请先填写个人 TMDB API Key，或填写已内置密钥的自定义中转地址")
            )
        }
        val req = buildRequest("/configuration", emptyMap(), settings)
            ?: return@withContext Result.failure(IllegalStateException("TMDB 地址格式无效"))
        val startMs = System.currentTimeMillis()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                when {
                    resp.isSuccessful -> {
                        recordNetworkSuccess(settings)
                        val modeLabel = if (settings.hasCustomTmdbMirror) "自定义中转" else "TMDB 官方"
                        "$modeLabel 连接成功 (${elapsed} ms) · 单集剧照与集名已就绪"
                    }
                    resp.code == 401 -> error("鉴权失败 (HTTP 401)：请检查 API Key / Token，或确认中转服务端已注入密钥")
                    resp.code == 404 -> error("路径异常 (HTTP 404)：API 中转地址需以 /3 结尾（如 https://你的域名/3）")
                    else -> error("请求失败 (HTTP ${resp.code})")
                }
            }
        }.recoverCatching { err ->
            val msg = err.message.orEmpty()
            if (msg.contains("鉴权失败") || msg.contains("路径异常") || msg.contains("请求失败")) {
                throw err
            }
            val hint = if (settings.hasCustomTmdbMirror) {
                "无法连接自定义中转地址：${msg.ifBlank { err.javaClass.simpleName }}"
            } else {
                "直连官方 TMDB 超时或被重置（中国大陆网络常受限），建议填写自定义反代中转地址"
            }
            throw IllegalStateException(hint, err)
        }
    }

    private fun imageUrl(path: String?, size: String, settings: AppSettings): String? {
        if (path.isNullOrBlank()) return null
        val base = settings.tmdbImageBaseUrl.trim().trimEnd('/').ifBlank { "https://image.tmdb.org/t/p" }
        return "$base/$size$path"
    }

    suspend fun searchMulti(query: String, settings: AppSettings): List<TmdbCandidate> =
        withContext(Dispatchers.IO) {
            val req = buildRequest("/search/multi", mapOf("query" to query), settings) ?: return@withContext emptyList()
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val page = json.decodeFromString<TmdbSearchPageDto>(resp.body?.string().orEmpty())
                    page.results.mapNotNull { dto ->
                        val type = when (dto.mediaType) {
                            "movie" -> MediaType.MOVIE
                            "tv" -> MediaType.SERIES
                            else -> return@mapNotNull null
                        }
                        TmdbCandidate(
                            tmdbId = dto.id,
                            mediaType = type,
                            title = dto.title ?: dto.name ?: return@mapNotNull null,
                            originalTitle = dto.originalTitle ?: dto.originalName,
                            year = (dto.releaseDate ?: dto.firstAirDate)?.take(4)?.toIntOrNull(),
                            rating = dto.voteAverage,
                            overview = dto.overview,
                            posterUrl = imageUrl(dto.posterPath, "w500", settings),
                            backdropUrl = imageUrl(dto.backdropPath, "w1280", settings)
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun searchAndFetch(
        query: String,
        year: Int?,
        isSeries: Boolean,
        settings: AppSettings
    ): TmdbMetadata? = withContext(Dispatchers.IO) {
        if (!settings.hasTmdbAccess || query.isBlank() || isCircuitOpen(settings)) return@withContext null
        val cacheKey = "${baseKey(settings)}|$isSeries|${query.trim().lowercase()}|$year"
        searchCache[cacheKey]?.let { return@withContext it }

        val endpoint = if (isSeries) "/search/tv" else "/search/movie"
        val params = buildMap {
            put("query", query)
            if (year != null) {
                put(if (isSeries) "first_air_date_year" else "year", year.toString())
            }
        }
        val req = buildRequest(endpoint, params, settings) ?: return@withContext null
        val firstId = try {
            httpClient.newCall(req).execute().use { resp ->
                recordNetworkSuccess(settings)
                if (!resp.isSuccessful) return@use null
                json.decodeFromString<TmdbSearchPageDto>(resp.body?.string().orEmpty())
                    .results.firstOrNull()?.id
            }
        } catch (_: IOException) {
            recordNetworkFailure(settings)
            return@withContext null
        } catch (_: Throwable) {
            return@withContext null
        } ?: return@withContext null

        val details = fetchDetails(firstId, if (isSeries) MediaType.SERIES else MediaType.MOVIE, settings)
        if (details != null) {
            if (searchCache.size > 512) searchCache.clear()
            searchCache[cacheKey] = details
        }
        details
    }

    suspend fun fetchDetails(
        tmdbId: Int,
        mediaType: MediaType,
        settings: AppSettings
    ): TmdbMetadata? = withContext(Dispatchers.IO) {
        if (!settings.hasTmdbAccess) return@withContext null
        val pathsToTry = when (mediaType) {
            MediaType.SERIES -> listOf("/tv/$tmdbId")
            MediaType.ANIME -> listOf("/tv/$tmdbId", "/movie/$tmdbId")
            else -> listOf("/movie/$tmdbId")
        }
        for (path in pathsToTry) {
            val req = buildRequest(path, mapOf("append_to_response" to "credits"), settings) ?: continue
            val result = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val dto = json.decodeFromString<TmdbDetailDto>(resp.body?.string().orEmpty())
                    val genres = dto.genres.map { it.name }.filter { it.isNotBlank() }
                    val isAnime = mediaType == MediaType.ANIME ||
                        genres.any { it.contains("动画") || it.equals("Animation", ignoreCase = true) }
                    val resolvedType = if (isAnime) MediaType.ANIME else mediaType
                    TmdbMetadata(
                        tmdbId = dto.id,
                        mediaType = resolvedType,
                        title = dto.title ?: dto.name ?: return@use null,
                        originalTitle = dto.originalTitle ?: dto.originalName,
                        year = (dto.releaseDate ?: dto.firstAirDate)?.take(4)?.toIntOrNull(),
                        rating = dto.voteAverage,
                        overview = dto.overview,
                        posterUrl = imageUrl(dto.posterPath, "w500", settings),
                        backdropUrl = imageUrl(dto.backdropPath, "w1280", settings),
                        genres = genres,
                        cast = dto.credits?.cast?.take(12)?.map {
                            CastMember(
                                name = it.name,
                                character = it.character,
                                profileUrl = imageUrl(it.profilePath, "w185", settings)
                            )
                        }.orEmpty(),
                        runtimeMinutes = dto.runtime ?: dto.episodeRunTime.firstOrNull(),
                        releaseDate = (dto.releaseDate ?: dto.firstAirDate)?.replace('-', '/')?.takeIf { it.isNotBlank() }
                    )
                }
            }.getOrNull()
            if (result != null) return@withContext result
        }
        null
    }

    suspend fun fetchTvSeasons(
        tvTmdbId: Int,
        settings: AppSettings
    ): List<TmdbSeasonSummary> = withContext(Dispatchers.IO) {
        if (!settings.hasTmdbAccess || tvTmdbId <= 0 || isCircuitOpen(settings)) return@withContext emptyList()
        val req = buildRequest("/tv/$tvTmdbId", emptyMap(), settings) ?: return@withContext emptyList()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                recordNetworkSuccess(settings)
                if (!resp.isSuccessful) return@use emptyList()
                val dto = json.decodeFromString<TmdbDetailDto>(resp.body?.string().orEmpty())
                val parsed = dto.seasons.map { s ->
                    TmdbSeasonSummary(
                        seasonNumber = s.seasonNumber,
                        name = s.name?.takeIf { it.isNotBlank() }
                            ?: if (s.seasonNumber == 0) "特典 / SP" else "第 ${s.seasonNumber} 季",
                        episodeCount = s.episodeCount
                    )
                }.sortedWith(compareBy<TmdbSeasonSummary> { it.seasonNumber == 0 }.thenBy { it.seasonNumber })
                if (parsed.isNotEmpty()) {
                    parsed
                } else {
                    val total = (dto.numberOfSeasons ?: 1).coerceIn(1, 30)
                    (1..total).map { n -> TmdbSeasonSummary(n, "第 $n 季", 0) }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchSeasonEpisodes(
        tvTmdbId: Int,
        seasonNumber: Int,
        settings: AppSettings
    ): Map<Int, TmdbEpisodeInfo> = withContext(Dispatchers.IO) {
        if (!settings.hasTmdbAccess) return@withContext emptyMap()
        val req = buildRequest("/tv/$tvTmdbId/season/$seasonNumber", emptyMap(), settings)
            ?: return@withContext emptyMap()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyMap()
                val dto = json.decodeFromString<TmdbSeasonDto>(resp.body?.string().orEmpty())
                dto.episodes.associate { ep ->
                    ep.episodeNumber to TmdbEpisodeInfo(
                        episodeNumber = ep.episodeNumber,
                        title = ep.name,
                        overview = ep.overview,
                        stillUrl = imageUrl(ep.stillPath, "w500", settings)
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    companion object {
        const val DEFAULT_API_BASE_URL = "https://api.themoviedb.org/3"
        const val DEFAULT_IMAGE_BASE_URL = "https://image.tmdb.org/t/p"
    }
}
