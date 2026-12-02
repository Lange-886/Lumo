package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.CastMember
import io.github.cinevault.player.data.model.MediaType
import java.net.URLEncoder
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

    private fun buildRequest(path: String, queryParams: Map<String, String>, settings: AppSettings): Request? {
        val key = settings.tmdbApiKey.trim()
        if (key.isEmpty()) return null
        val base = settings.tmdbApiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.themoviedb.org/3" }
        val isBearer = key.startsWith("eyJ") && key.length > 60

        val allParams = LinkedHashMap<String, String>()
        allParams["language"] = settings.metadataLanguage.ifBlank { "zh-CN" }
        allParams.putAll(queryParams)
        if (!isBearer) {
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
        if (settings.tmdbApiKey.isBlank() || query.isBlank()) return@withContext null
        val endpoint = if (isSeries) "/search/tv" else "/search/movie"
        val params = buildMap {
            put("query", query)
            if (year != null) {
                put(if (isSeries) "first_air_date_year" else "year", year.toString())
            }
        }
        val req = buildRequest(endpoint, params, settings) ?: return@withContext null
        val firstId = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                json.decodeFromString<TmdbSearchPageDto>(resp.body?.string().orEmpty())
                    .results.firstOrNull()?.id
            }
        }.getOrNull() ?: return@withContext null

        fetchDetails(firstId, if (isSeries) MediaType.SERIES else MediaType.MOVIE, settings)
    }

    suspend fun fetchDetails(
        tmdbId: Int,
        mediaType: MediaType,
        settings: AppSettings
    ): TmdbMetadata? = withContext(Dispatchers.IO) {
        if (settings.tmdbApiKey.isBlank()) return@withContext null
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

    suspend fun fetchSeasonEpisodes(
        tvTmdbId: Int,
        seasonNumber: Int,
        settings: AppSettings
    ): Map<Int, TmdbEpisodeInfo> = withContext(Dispatchers.IO) {
        if (settings.tmdbApiKey.isBlank()) return@withContext emptyMap()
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
}
