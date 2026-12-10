package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.model.CastMember
import io.github.cinevault.player.data.model.MediaType
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class BgmSearchRequest(
    val keyword: String,
    val filter: BgmSearchFilter = BgmSearchFilter()
)

@Serializable
private data class BgmSearchFilter(
    val type: List<Int> = listOf(2, 6)
)

@Serializable
private data class BgmSearchResponse(
    val data: List<BgmSubjectDto> = emptyList()
)

@Serializable
private data class BgmSubjectDto(
    val id: Int = 0,
    val type: Int = 0,
    val name: String = "",
    @SerialName("name_cn") val nameCn: String = "",
    val summary: String = "",
    val date: String? = null,
    val platform: String? = null,
    val eps: Int = 0,
    @SerialName("total_episodes") val totalEpisodes: Int = 0,
    val images: BgmImagesDto? = null,
    val rating: BgmRatingDto? = null,
    @SerialName("meta_tags") val metaTags: List<String> = emptyList(),
    val infobox: List<BgmInfoboxItemDto> = emptyList()
)

@Serializable
private data class BgmInfoboxItemDto(
    val key: String = "",
    val value: JsonElement? = null
)

@Serializable
private data class BgmImagesDto(
    val large: String? = null,
    val medium: String? = null,
    val common: String? = null
)

@Serializable
private data class BgmRatingDto(
    val score: Float? = null
)

@Serializable
private data class DoubanSuggestDto(
    val id: String = "",
    val title: String = "",
    @SerialName("sub_title") val subTitle: String = "",
    val img: String? = null,
    val year: String? = null,
    val episode: String? = null,
    val type: String? = null
)

@Serializable
private data class ItunesSearchResponse(
    val results: List<ItunesItemDto> = emptyList()
)

@Serializable
private data class ItunesItemDto(
    val trackId: Long? = null,
    val collectionId: Long? = null,
    val trackName: String? = null,
    val collectionName: String? = null,
    val artworkUrl100: String? = null,
    val releaseDate: String? = null,
    val primaryGenreName: String? = null,
    val longDescription: String? = null,
    val shortDescription: String? = null,
    val trackTimeMillis: Long? = null
)

private data class BgmMatchedCandidate(
    val meta: TmdbMetadata,
    val aliases: List<String>
)

/**
 * Zero-configuration public metadata & domestic high-speed poster client.
 * Combines:
 * - Douban Tengine domestic CDN (`doubanio.com`) for ultra-fast (<100ms) 2:3 vertical posters in Mainland China
 * - Bangumi Open API v0 (including Romaji/alias matching via infobox) for ratings, Chinese plot summaries, genres, and anime posters
 * - Apple iTunes Search API (`mzstatic.com`) fallback
 */
class PublicMetadataClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }
    private val doubanCache = ConcurrentHashMap<String, List<TmdbMetadata>>()
    private val bgmCache = ConcurrentHashMap<String, List<BgmMatchedCandidate>>()

    suspend fun searchAndMatch(
        rawTitle: String,
        year: Int?,
        isSeries: Boolean
    ): TmdbMetadata? = withContext(Dispatchers.IO) {
        val cleaned = rawTitle.trim()
        if (cleaned.length < 2 || CAMERA_OR_RAW_CLIP_REGEX.matches(cleaned)) {
            return@withContext null
        }

        val strippedQuery = stripEditionAndSeasonSuffix(cleaned)
        val queries = listOf(strippedQuery, cleaned).map { it.trim() }.filter { it.length >= 2 }.distinct()
        val primaryQuery = queries.first()

        // Fire Bangumi + Douban IN PARALLEL on the primary query (cuts per-title latency by ~2x!)
        val (primaryBgmHits, primaryDoubanHits) = coroutineScope {
            val bgmDeferred = async { searchBangumiWithAliasesCached(primaryQuery, limit = 6) }
            val doubanDeferred = async { searchDoubanSuggestCached(primaryQuery) }
            bgmDeferred.await() to doubanDeferred.await()
        }

        var bgmBest: TmdbMetadata? = primaryBgmHits.firstOrNull { cand ->
            isConfidentMatch(
                query = strippedQuery,
                queryYear = year,
                isSeries = isSeries,
                candTitle = cand.meta.title,
                candOriginalTitle = cand.meta.originalTitle,
                candYear = cand.meta.year,
                extraAliases = cand.aliases
            )
        }?.meta

        var doubanBest: TmdbMetadata? = primaryDoubanHits.firstOrNull { cand ->
            isConfidentMatch(
                query = primaryQuery,
                queryYear = bgmBest?.year ?: year,
                isSeries = isSeries,
                candTitle = cand.title,
                candOriginalTitle = cand.originalTitle,
                candYear = cand.year
            )
        }

        // Only query secondary variants if primary parallel round missed
        if (bgmBest == null && queries.size > 1) {
            for (q in queries.drop(1)) {
                val hits = searchBangumiWithAliasesCached(q, limit = 6)
                val found = hits.firstOrNull { cand ->
                    isConfidentMatch(
                        query = strippedQuery,
                        queryYear = year,
                        isSeries = isSeries,
                        candTitle = cand.meta.title,
                        candOriginalTitle = cand.meta.originalTitle,
                        candYear = cand.meta.year,
                        extraAliases = cand.aliases
                    )
                }?.meta
                if (found != null) {
                    bgmBest = found
                    break
                }
            }
        }

        // If Douban missed on primary query, try Bangumi-resolved Chinese title or secondary query
        if (doubanBest == null) {
            val fallbackDoubanQueries = buildList {
                bgmBest?.title?.let { add(stripSeasonFromDisplayTitle(it)) }
                addAll(queries.drop(1))
            }.map { it.trim() }.filter { it.length >= 2 && it != primaryQuery }.distinct()

            for (dq in fallbackDoubanQueries) {
                val hits = searchDoubanSuggestCached(dq)
                val found = hits.firstOrNull { cand ->
                    isConfidentMatch(
                        query = dq,
                        queryYear = bgmBest?.year ?: year,
                        isSeries = isSeries,
                        candTitle = cand.title,
                        candOriginalTitle = cand.originalTitle,
                        candYear = cand.year
                    )
                }
                if (found != null) {
                    doubanBest = found
                    break
                }
            }
        }

        // Merge: Prefer Douban's blazing-fast domestic Tengine CDN posterUrl + Bangumi's rich rating/overview/genres/cast!
        if (bgmBest != null || doubanBest != null) {
            val baseTitle = bgmBest?.title ?: doubanBest?.title ?: cleaned
            val cleanDisplayTitle = if (isSeries) stripSeasonFromDisplayTitle(baseTitle) else baseTitle
            val fastDomesticPoster = doubanBest?.posterUrl ?: bgmBest?.posterUrl
            val mergedGenres = bgmBest?.genres?.takeIf { it.isNotEmpty() } ?: doubanBest?.genres.orEmpty()
            val resolvedType = when {
                bgmBest?.mediaType == MediaType.ANIME -> MediaType.ANIME
                mergedGenres.any { it.contains("动画") || it.equals("Animation", ignoreCase = true) } -> MediaType.ANIME
                isSeries -> MediaType.SERIES
                else -> bgmBest?.mediaType ?: doubanBest!!.mediaType
            }
            return@withContext TmdbMetadata(
                tmdbId = bgmBest?.tmdbId ?: doubanBest!!.tmdbId,
                mediaType = resolvedType,
                title = cleanDisplayTitle.ifBlank { baseTitle },
                originalTitle = bgmBest?.originalTitle ?: doubanBest?.originalTitle,
                year = bgmBest?.year ?: doubanBest?.year ?: year,
                rating = bgmBest?.rating ?: doubanBest?.rating,
                overview = bgmBest?.overview ?: doubanBest?.overview,
                posterUrl = fastDomesticPoster,
                backdropUrl = null,
                genres = bgmBest?.genres?.takeIf { it.isNotEmpty() } ?: doubanBest?.genres.orEmpty(),
                cast = bgmBest?.cast?.takeIf { it.isNotEmpty() } ?: doubanBest?.cast.orEmpty(),
                runtimeMinutes = bgmBest?.runtimeMinutes ?: doubanBest?.runtimeMinutes,
                releaseDate = bgmBest?.releaseDate ?: doubanBest?.releaseDate,
                region = bgmBest?.region ?: doubanBest?.region,
                totalEpisodes = bgmBest?.totalEpisodes ?: doubanBest?.totalEpisodes
            )
        }

        // Fallback 3: Apple iTunes Search API (mzstatic domestic Akamai CDN)
        for (q in queries) {
            searchItunes(q, isSeries = isSeries).firstOrNull { cand ->
                isConfidentMatch(strippedQuery, year, isSeries, cand.title, cand.originalTitle, cand.year)
            }?.let { return@withContext it }
        }

        null
    }

    private fun searchDoubanSuggestCached(keyword: String): List<TmdbMetadata> {
        val key = keyword.trim().lowercase()
        doubanCache[key]?.let { return it }
        val res = searchDoubanSuggest(keyword)
        if (doubanCache.size > 512) doubanCache.clear()
        doubanCache[key] = res
        return res
    }

    private fun searchBangumiWithAliasesCached(keyword: String, limit: Int): List<BgmMatchedCandidate> {
        val key = "${keyword.trim().lowercase()}|$limit"
        bgmCache[key]?.let { return it }
        val res = searchBangumiWithAliases(keyword, limit)
        if (bgmCache.size > 512) bgmCache.clear()
        bgmCache[key] = res
        return res
    }

    suspend fun searchCandidates(query: String): List<TmdbCandidate> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val (douban, rawBgm) = coroutineScope {
            val d = async { searchDoubanSuggestCached(q) }
            val b = async { searchBangumiWithAliasesCached(q, limit = 8) }
            d.await() to b.await()
        }
        val bgm = rawBgm.map { cand ->
            val m = cand.meta
            // Upgrade Bangumi candidate poster to domestic Douban CDN if same title matches in Douban results
            val matchingDoubanPoster = douban.firstOrNull { d ->
                normalizeForCompare(d.title) == normalizeForCompare(m.title)
            }?.posterUrl
            m.copy(posterUrl = matchingDoubanPoster ?: m.posterUrl)
        }
        val merged = (bgm + douban).distinctBy { "${normalizeForCompare(it.title)}|${it.year}" }
        merged.map { m ->
            TmdbCandidate(
                tmdbId = m.tmdbId,
                mediaType = m.mediaType,
                title = m.title,
                originalTitle = m.originalTitle,
                year = m.year,
                rating = m.rating,
                overview = m.overview,
                posterUrl = m.posterUrl,
                backdropUrl = m.backdropUrl
            )
        }
    }

    suspend fun fetchCandidateBySyntheticId(syntheticId: Int, queryHint: String, mediaType: MediaType): TmdbMetadata? =
        withContext(Dispatchers.IO) {
            val (douban, rawBgm) = coroutineScope {
                val d = async { searchDoubanSuggestCached(queryHint) }
                val b = async { searchBangumiWithAliasesCached(queryHint, limit = 8) }
                d.await() to b.await()
            }
            val bgm = rawBgm.map { cand ->
                val m = cand.meta
                val matchingDoubanPoster = douban.firstOrNull { d ->
                    normalizeForCompare(d.title) == normalizeForCompare(m.title)
                }?.posterUrl
                m.copy(posterUrl = matchingDoubanPoster ?: m.posterUrl)
            }
            val hit = (bgm + douban).firstOrNull { it.tmdbId == syntheticId } ?: return@withContext null
            // If chosen from Bangumi and didn't have Douban poster yet, do a quick Douban lookup by hit.title for domestic CDN speed
            val upgradedPoster = if (hit.posterUrl?.contains("lain.bgm.tv") == true) {
                searchDoubanSuggestCached(stripSeasonFromDisplayTitle(hit.title)).firstOrNull { d ->
                    isConfidentMatch(hit.title, hit.year, mediaType == MediaType.SERIES, d.title, d.originalTitle, d.year)
                }?.posterUrl ?: hit.posterUrl
            } else {
                hit.posterUrl
            }
            val finalTitle = if (mediaType == MediaType.SERIES) stripSeasonFromDisplayTitle(hit.title).ifBlank { hit.title } else hit.title
            hit.copy(title = finalTitle, mediaType = mediaType, posterUrl = upgradedPoster)
        }

    private fun searchBangumiWithAliases(keyword: String, limit: Int): List<BgmMatchedCandidate> = runCatching {
        val bodyStr = json.encodeToString(BgmSearchRequest(keyword = keyword))
        val req = Request.Builder()
            .url("https://api.bgm.tv/v0/search/subjects?limit=$limit")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .post(bodyStr.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val parsed = json.decodeFromString<BgmSearchResponse>(resp.body?.string().orEmpty())
            parsed.data.mapNotNull { dto ->
                // Prefer r/400 ("common") over r/800 ("medium") so fallback Bangumi images are 4x smaller & faster!
                val poster = (dto.images?.common ?: dto.images?.medium ?: dto.images?.large)
                    ?.replace("http://", "https://")
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val cnTitle = dto.nameCn.trim().ifBlank { dto.name.trim() }
                if (cnTitle.isBlank()) return@mapNotNull null
                val plat = dto.platform.orEmpty()
                val isBgmAnime = dto.type == 2
                val inferredType = when {
                    isBgmAnime -> MediaType.ANIME
                    plat.contains("电影") || plat.contains("剧场版") -> MediaType.MOVIE
                    dto.eps > 1 || dto.totalEpisodes > 1 || plat.contains("剧") || plat == "TV" || plat == "WEB" -> MediaType.SERIES
                    else -> MediaType.MOVIE
                }
                val aliases = extractInfoboxAliases(dto.infobox)
                val extractedCast = extractInfoboxCredits(dto.infobox)
                val region = extractInfoboxRegion(dto.infobox, dto.metaTags, plat)
                val formattedDate = dto.date?.trim()?.takeIf { it.isNotBlank() }?.let { formatDateSlash(it) }
                val totalEps = maxOf(dto.eps, dto.totalEpisodes).takeIf { it > 0 }
                val baseGenres = dto.metaTags
                    .filter { it.isNotBlank() && it !in REGION_WORDS && it !in FORMAT_WORDS }
                    .take(4)
                val cleanGenres = if (isBgmAnime && baseGenres.none { it.contains("动画") || it.contains("动漫") }) {
                    (listOf("动画") + baseGenres).take(4)
                } else {
                    baseGenres
                }

                val meta = TmdbMetadata(
                    tmdbId = -abs(dto.id.coerceAtLeast(1)),
                    mediaType = inferredType,
                    title = cnTitle,
                    originalTitle = dto.name.trim().takeIf { it.isNotBlank() && it != cnTitle },
                    year = dto.date?.take(4)?.toIntOrNull(),
                    rating = dto.rating?.score?.takeIf { it > 0f },
                    overview = dto.summary.trim().replace("\r\n", "\n").replace("　", "").trim().takeIf { it.isNotBlank() },
                    posterUrl = poster,
                    backdropUrl = null,
                    genres = cleanGenres,
                    cast = extractedCast,
                    runtimeMinutes = null,
                    releaseDate = formattedDate,
                    region = region,
                    totalEpisodes = totalEps
                )
                BgmMatchedCandidate(meta = meta, aliases = aliases)
            }
        }
    }.getOrDefault(emptyList())

    private fun formatDateSlash(isoDate: String): String {
        val parts = isoDate.split('-', '/')
        if (parts.size == 3) {
            val y = parts[0]
            val m = parts[1].trimStart('0').ifEmpty { "1" }
            val d = parts[2].take(2).trimStart('0').ifEmpty { "1" }
            return "$y/$m/$d"
        }
        return isoDate
    }

    private fun extractInfoboxRegion(
        infobox: List<BgmInfoboxItemDto>,
        metaTags: List<String>,
        platform: String
    ): String? {
        for (item in infobox) {
            if (item.key.contains("国家") || item.key.contains("地区")) {
                val raw = (item.value as? JsonPrimitive)?.content?.trim().orEmpty()
                if (raw.isNotBlank()) {
                    return raw.split('/', '、', ',').first().trim()
                }
            }
        }
        metaTags.firstOrNull { it in REGION_WORDS }?.let { return it }
        if (platform.contains("日本") || platform == "TV" || platform == "剧场版" || platform == "OVA") return "日本"
        if (platform.contains("欧美")) return "美国"
        return null
    }

    private fun extractInfoboxCredits(infobox: List<BgmInfoboxItemDto>): List<CastMember> {
        val rolePriority = listOf(
            "导演" to "导演",
            "监督" to "导演",
            "總監督" to "总导演",
            "总监督" to "总导演",
            "主演" to "主演",
            "演员" to "演员",
            "配音" to "配音",
            "声优" to "配音",
            "原作" to "原作",
            "脚本" to "编剧",
            "编剧" to "编剧",
            "系列构成" to "编剧",
            "人物设定" to "角色设计",
            "音乐" to "音乐"
        )
        val out = LinkedHashMap<String, CastMember>()
        for ((matchKey, roleLabel) in rolePriority) {
            for (item in infobox) {
                if (!item.key.contains(matchKey)) continue
                val rawVal = (item.value as? JsonPrimitive)?.content?.trim().orEmpty()
                if (rawVal.isEmpty()) continue
                rawVal.split('/', '、', '，', ',', '·'.takeIf { false } ?: ';')
                    .map { it.replace(Regex("""[\(（][^\)）]*[\)）]"""), "").trim() }
                    .filter { it.length in 2..28 }
                    .take(4)
                    .forEach { person ->
                        if (!out.containsKey(person) && out.size < 10) {
                            out[person] = CastMember(name = person, character = roleLabel, profileUrl = null)
                        }
                    }
            }
        }
        return out.values.toList()
    }

    private fun extractInfoboxAliases(infobox: List<BgmInfoboxItemDto>): List<String> {
        val out = mutableListOf<String>()
        for (item in infobox) {
            if (!item.key.contains("名") && !item.key.equals("alias", true)) continue
            when (val v = item.value) {
                is JsonPrimitive -> v.content.takeIf { it.isNotBlank() }?.let { out += it }
                is JsonArray -> v.forEach { elem ->
                    when (elem) {
                        is JsonPrimitive -> elem.content.takeIf { it.isNotBlank() }?.let { out += it }
                        is JsonObject -> elem["v"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let { out += it }
                        else -> Unit
                    }
                }
                else -> Unit
            }
        }
        return out
    }

    private fun searchDoubanSuggest(keyword: String): List<TmdbMetadata> = runCatching {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        val req = Request.Builder()
            .url("https://movie.douban.com/j/subject_suggest?q=$encoded")
            .header("User-Agent", BROWSER_UA)
            .header("Referer", "https://movie.douban.com/")
            .header("Accept", "application/json")
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val list = json.decodeFromString<List<DoubanSuggestDto>>(resp.body?.string().orEmpty())
            list.mapNotNull { dto ->
                val rawImg = dto.img?.replace("http://", "https://")?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val hdPoster = rawImg.replace("/s_ratio_poster/", "/m_ratio_poster/")
                val epCount = dto.episode?.trim()?.toIntOrNull() ?: 0
                val inferredType = if (epCount > 1) MediaType.SERIES else MediaType.MOVIE
                val numId = dto.id.toIntOrNull() ?: dto.title.hashCode()
                TmdbMetadata(
                    tmdbId = -(10_000_000 + abs(numId)),
                    mediaType = inferredType,
                    title = dto.title.trim(),
                    originalTitle = dto.subTitle.trim().takeIf { it.isNotBlank() && it != dto.title.trim() },
                    year = dto.year?.trim()?.toIntOrNull(),
                    rating = null,
                    overview = null,
                    posterUrl = hdPoster,
                    backdropUrl = null,
                    genres = emptyList(),
                    cast = emptyList(),
                    runtimeMinutes = null,
                    totalEpisodes = epCount.takeIf { it > 1 }
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun searchItunes(keyword: String, isSeries: Boolean): List<TmdbMetadata> = runCatching {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        val media = if (isSeries) "tvShow" else "movie"
        val entity = if (isSeries) "tvSeason" else "movie"
        val country = if (CJK_REGEX.containsMatchIn(keyword)) "HK" else "US"
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?term=$encoded&country=$country&media=$media&entity=$entity&limit=5")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val parsed = json.decodeFromString<ItunesSearchResponse>(resp.body?.string().orEmpty())
            parsed.results.mapNotNull { item ->
                val rawArt = item.artworkUrl100?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val hdPoster = rawArt.replace("100x100bb", "600x900bb")
                val rawName = (if (isSeries) item.collectionName ?: item.trackName else item.trackName ?: item.collectionName)
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val idVal = (item.collectionId ?: item.trackId ?: rawName.hashCode().toLong()).toInt()
                TmdbMetadata(
                    tmdbId = -(20_000_000 + abs(idVal)),
                    mediaType = if (isSeries) MediaType.SERIES else MediaType.MOVIE,
                    title = stripSeasonFromDisplayTitle(rawName).ifBlank { rawName },
                    originalTitle = null,
                    year = item.releaseDate?.take(4)?.toIntOrNull(),
                    rating = null,
                    overview = (item.longDescription ?: item.shortDescription)?.trim()?.takeIf { it.isNotBlank() },
                    posterUrl = hdPoster,
                    backdropUrl = null,
                    genres = listOfNotNull(item.primaryGenreName?.takeIf { it.isNotBlank() }),
                    cast = emptyList(),
                    runtimeMinutes = item.trackTimeMillis?.let { (it / 60_000L).toInt() }?.takeIf { it > 0 }
                )
            }
        }
    }.getOrDefault(emptyList())

    companion object {
        private const val USER_AGENT = "LumoPlayer/2.3 (https://github.com/cinevault/player)"
        private const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"

        private val REGION_WORDS = setOf("日本", "美国", "英国", "中国", "中国大陆", "中国香港", "中国台湾", "韩国", "法国", "德国", "欧美")
        private val FORMAT_WORDS = setOf("TV", "WEB", "OVA", "OAD", "电影", "电视剧", "剧场版", "美剧", "日剧", "韩剧", "国产剧")

        private val CAMERA_OR_RAW_CLIP_REGEX = Regex(
            """(?i)^(vid|img|mov|dji|gopr|mvi|pxl|svid|screenrecorder|wx_camera|mmexport|录屏|录像|未命名剧集)[_\-\s]?\d*.*$"""
        )
        private val CJK_REGEX = Regex("""[\u4e00-\u9fff]""")
        private val EDITION_SUFFIX_REGEX = Regex(
            """(?i)\s*(剧场剪辑版|导演剪辑版|未删减版|加长版|重制版|修复版|特别篇|总集篇|合集|全集|国语版|粤语版|日语版|4k修复|directors?\s*cut|extended|remastered)\s*"""
        )
        private val SEASON_DISPLAY_SUFFIX_REGEX = Regex(
            """(?i)\s*([\(（]?\s*(?:第\s*[0-9零一二两三四五六七八九十]+\s*[季部]|season\s*\d+|series\s*\d+|s\d{1,2})\s*[\)）]?)\s*$"""
        )
        private val NORMALIZE_STRIP_REGEX = Regex("""[\s\p{Punct}·・：:，,。！!？?《》〈〉「」『』【】（）\(\)\[\]\-—_~]+""")

        internal fun stripEditionAndSeasonSuffix(title: String): String =
            title.replace(EDITION_SUFFIX_REGEX, " ")
                .replace(SEASON_DISPLAY_SUFFIX_REGEX, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()

        internal fun stripSeasonFromDisplayTitle(title: String): String =
            title.replace(SEASON_DISPLAY_SUFFIX_REGEX, "").trim()

        internal fun normalizeForCompare(text: String): String =
            stripEditionAndSeasonSuffix(text)
                .lowercase()
                .replace(NORMALIZE_STRIP_REGEX, "")

        internal fun isConfidentMatch(
            query: String,
            queryYear: Int?,
            isSeries: Boolean,
            candTitle: String,
            candOriginalTitle: String?,
            candYear: Int?,
            extraAliases: List<String> = emptyList()
        ): Boolean {
            val qNorm = normalizeForCompare(query)
            if (qNorm.isEmpty()) return false

            if (queryYear != null && candYear != null) {
                val maxYearDiff = if (isSeries) 8 else 2
                if (abs(queryYear - candYear) > maxYearDiff) return false
            }

            val cjkPart = CJK_REGEX.findAll(query).joinToString("") { it.value }
            val latinPart = query.replace(CJK_REGEX, " ").let { normalizeForCompare(it) }
            val queryVariants = buildList {
                add(qNorm)
                if (cjkPart.length >= 2) add(cjkPart)
                if (latinPart.length >= 4) add(latinPart)
            }.distinct()

            val candVariants = (listOfNotNull(candTitle, candOriginalTitle) + extraAliases)
                .map { normalizeForCompare(it) }
                .filter { it.isNotEmpty() }
                .distinct()

            for (qv in queryVariants) {
                for (cv in candVariants) {
                    if (qv == cv) return true
                    val minLen = minOf(qv.length, cv.length)
                    val maxLen = maxOf(qv.length, cv.length)
                    if (minLen >= 2 && (cv.startsWith(qv) || qv.startsWith(cv))) {
                        if (minLen.toFloat() / maxLen.toFloat() >= 0.48f) return true
                    }
                    if (minLen >= 3 && (cv.contains(qv) || qv.contains(cv))) {
                        if (minLen.toFloat() / maxLen.toFloat() >= 0.52f) return true
                    }
                }
            }
            return false
        }
    }
}
