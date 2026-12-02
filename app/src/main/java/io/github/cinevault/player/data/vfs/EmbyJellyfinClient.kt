package io.github.cinevault.player.data.vfs

import io.github.cinevault.player.BuildConfig
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.CastMember
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceConfig
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class EmbyAuthResponse(
    @SerialName("AccessToken") val accessToken: String = "",
    @SerialName("User") val user: EmbyUserDto? = null
)

@Serializable
data class EmbyUserDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = ""
)

@Serializable
data class EmbyItemsResponse(
    @SerialName("Items") val items: List<EmbyItemDto> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0
)

@Serializable
data class EmbyItemDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("OriginalTitle") val originalTitle: String? = null,
    @SerialName("Type") val type: String = "",
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("PremiereDate") val premiereDate: String? = null,
    @SerialName("ProductionLocations") val productionLocations: List<String> = emptyList(),
    @SerialName("CommunityRating") val communityRating: Float? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("Path") val path: String? = null,
    @SerialName("People") val people: List<EmbyPersonDto> = emptyList(),
    @SerialName("ProviderIds") val providerIds: Map<String, String> = emptyMap(),
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("MediaSources") val mediaSources: List<EmbyMediaSourceDto> = emptyList()
)

@Serializable
data class EmbyPersonDto(
    @SerialName("Name") val name: String = "",
    @SerialName("Role") val role: String = "",
    @SerialName("Id") val id: String = "",
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null
)

@Serializable
data class EmbyMediaSourceDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Path") val path: String? = null,
    @SerialName("Size") val size: Long = 0L,
    @SerialName("Container") val container: String = "",
    @SerialName("MediaStreams") val mediaStreams: List<EmbyMediaStreamDto> = emptyList()
)

@Serializable
data class EmbyMediaStreamDto(
    @SerialName("Type") val type: String = "",
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
    @SerialName("VideoRange") val videoRange: String? = null,
    @SerialName("VideoRangeType") val videoRangeType: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null
)

data class EmbySyncResult(
    val items: List<MediaItemEntity>,
    val files: List<MediaFileEntity>,
    val updatedConfig: SourceConfig
)

class EmbyJellyfinClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun normalizeBaseUrl(config: SourceConfig): String {
        val raw = config.baseUrl.ifBlank {
            val scheme = if (config.useHttps) "https" else "http"
            val portPart = if (config.port > 0) ":${config.port}" else ""
            "$scheme://${config.host}$portPart"
        }.trim()
        return raw.trimEnd('/')
    }

    private fun authHeader(token: String? = null): String {
        val base = """MediaBrowser Client="Lumo", Device="Android", DeviceId="lumo-android", Version="${BuildConfig.VERSION_NAME}""""
        return if (!token.isNullOrBlank()) """$base, Token="$token"""" else base
    }

    private fun clientFor(config: SourceConfig): OkHttpClient =
        WebDavVfsProvider.buildHttpClientForSource(httpClient, config.ignoreSslErrors)

    suspend fun authenticate(config: SourceConfig): Result<SourceConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(config)
            if (config.apiKey.isNotBlank() && config.userId.isNotBlank()) {
                return@runCatching config.copy(baseUrl = baseUrl)
            }
            val bodyJson = """{"Username":${json.encodeToString(config.username)},"Pw":${json.encodeToString(config.password)}}"""
            val req = Request.Builder()
                .url("$baseUrl/Users/AuthenticateByName")
                .header("X-Emby-Authorization", authHeader())
                .header("Authorization", authHeader())
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            clientFor(config).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("媒体服务器登录失败: HTTP ${resp.code} ${resp.message}")
                }
                val parsed = json.decodeFromString<EmbyAuthResponse>(resp.body?.string().orEmpty())
                val userId = parsed.user?.id.orEmpty()
                if (parsed.accessToken.isBlank() || userId.isBlank()) {
                    throw IOException("登录响应缺少 AccessToken 或 UserId")
                }
                config.copy(
                    baseUrl = baseUrl,
                    apiKey = parsed.accessToken,
                    userId = userId
                )
            }
        }
    }

    suspend fun syncLibrary(sourceId: String, config: SourceConfig): Result<EmbySyncResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val authed = authenticate(config).getOrThrow()
                val baseUrl = normalizeBaseUrl(authed)
                val token = authed.apiKey
                val userId = authed.userId
                val client = clientFor(authed)

                val moviesAndSeries = fetchAllItemsPaged(
                    client = client,
                    baseEndpoint = "$baseUrl/Users/$userId/Items?IncludeItemTypes=Movie,Series&Recursive=true&Fields=Overview,Genres,People,ProviderIds,Path,MediaSources,OriginalTitle,PremiereDate,ProductionLocations",
                    token = token
                )

                val mediaItems = mutableListOf<MediaItemEntity>()
                val mediaFiles = mutableListOf<MediaFileEntity>()

                for (dto in moviesAndSeries) {
                    val isMovie = dto.type.equals("Movie", ignoreCase = true)
                    val itemId = "server:$sourceId:${dto.id}"
                    val tmdbId = dto.providerIds["Tmdb"]?.toIntOrNull()
                        ?: dto.providerIds["tmdb"]?.toIntOrNull()
                    val posterUrl = dto.imageTags["Primary"]?.let {
                        "$baseUrl/Items/${dto.id}/Images/Primary?tag=$it&maxWidth=500&api_key=$token"
                    }
                    val backdropUrl = dto.backdropImageTags.firstOrNull()?.let {
                        "$baseUrl/Items/${dto.id}/Images/Backdrop/0?tag=$it&maxWidth=1280&api_key=$token"
                    }
                    val cast = dto.people.take(12).map { p ->
                        CastMember(
                            name = p.name,
                            character = p.role,
                            profileUrl = p.primaryImageTag?.let {
                                "$baseUrl/Items/${p.id}/Images/Primary?tag=$it&maxWidth=200&api_key=$token"
                            }
                        )
                    }
                    val firstSource = dto.mediaSources.firstOrNull()
                    val videoStream = firstSource?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }
                    val audioStream = firstSource?.mediaStreams?.firstOrNull { it.type.equals("Audio", ignoreCase = true) }

                    val resolutionBadge = videoStream?.width?.let { w ->
                        when {
                            w >= 3800 -> "4K"
                            w >= 1900 -> "1080P"
                            w >= 1200 -> "720P"
                            else -> "SD"
                        }
                    }
                    val hdrBadge = videoStream?.videoRangeType?.let { range ->
                        when {
                            range.contains("DOVI", ignoreCase = true) -> "DV"
                            range.contains("HDR10Plus", ignoreCase = true) -> "HDR10+"
                            range.contains("HDR", ignoreCase = true) -> "HDR10"
                            else -> null
                        }
                    }
                    val codecBadge = videoStream?.codec?.uppercase()?.let {
                        when (it) {
                            "HEVC", "H265" -> "HEVC"
                            "H264", "AVC" -> "H264"
                            "AV1" -> "AV1"
                            else -> it
                        }
                    }
                    val audioBadge = audioStream?.codec?.uppercase()

                    val releaseDate = dto.premiereDate?.take(10)?.let { rawDate ->
                        val parts = rawDate.split('-')
                        if (parts.size == 3) "${parts[0]}/${parts[1].toIntOrNull() ?: parts[1]}/${parts[2].toIntOrNull() ?: parts[2]}" else null
                    }
                    val region = dto.productionLocations.firstOrNull()?.takeIf { it.isNotBlank() }

                    mediaItems += MediaItemEntity(
                        id = itemId,
                        mediaType = if (isMovie) MediaType.MOVIE.name else MediaType.SERIES.name,
                        tmdbId = tmdbId,
                        title = dto.name.ifBlank { "未命名影片" },
                        originalTitle = dto.originalTitle,
                        sortTitle = dto.name.lowercase(),
                        year = dto.productionYear,
                        releaseDate = releaseDate,
                        region = region,
                        rating = dto.communityRating,
                        overview = dto.overview,
                        posterUrl = posterUrl,
                        backdropUrl = backdropUrl,
                        genres = dto.genres.joinToString(" / "),
                        castJson = json.encodeToString(cast),
                        runtimeMinutes = dto.runTimeTicks?.let { (it / 600_000_000L).toInt().coerceAtLeast(1) },
                        resolutionBadge = resolutionBadge,
                        hdrBadge = hdrBadge,
                        audioBadge = audioBadge,
                        codecBadge = codecBadge,
                        sourceId = sourceId,
                        externalServerItemId = dto.id,
                        isMatched = true
                    )

                    if (isMovie) {
                        val sourcesList = dto.mediaSources.ifEmpty { listOf(EmbyMediaSourceDto(id = dto.id, container = "mkv")) }
                        sourcesList.forEachIndexed { idx, ms ->
                            val msId = ms.id.ifBlank { dto.id }
                            val streamUrl = "$baseUrl/Videos/${dto.id}/stream?static=true&MediaSourceId=$msId&api_key=$token"
                            val rawFilePath = ms.path ?: dto.path
                            val fileName = rawFilePath?.substringAfterLast('/')?.substringAfterLast('\\')
                                ?: ms.name.takeIf { it.isNotBlank() }?.let { "$it.${ms.container.ifBlank { "mkv" }}" }
                                ?: "${dto.name}.${ms.container.ifBlank { "mkv" }}"
                            val fileIdSuffix = if (sourcesList.size > 1) "${dto.id}:$msId" else dto.id
                            mediaFiles += MediaFileEntity(
                                id = "srvfile:$sourceId:$fileIdSuffix",
                                sourceId = sourceId,
                                mediaItemId = itemId,
                                remotePath = rawFilePath ?: "/${dto.id}/$idx/$fileName",
                                fileName = fileName,
                                parentFolder = dto.name,
                                fileSize = ms.size,
                                durationMs = (dto.runTimeTicks ?: 0L) / 10_000L,
                                externalItemId = dto.id,
                                directStreamUrl = streamUrl
                            )
                        }
                    } else {
                        val episodes = fetchAllItemsPaged(
                            client = client,
                            baseEndpoint = "$baseUrl/Shows/${dto.id}/Episodes?UserId=$userId&Fields=Overview,Path,MediaSources",
                            token = token
                        )
                        episodes.forEach { ep ->
                            val epSource = ep.mediaSources.firstOrNull()
                            val epStreamUrl = "$baseUrl/Videos/${ep.id}/stream?static=true&api_key=$token"
                            val epStill = ep.imageTags["Primary"]?.let {
                                "$baseUrl/Items/${ep.id}/Images/Primary?tag=$it&maxWidth=640&api_key=$token"
                            }
                            val epFileName = ep.path?.substringAfterLast('/')?.substringAfterLast('\\')
                                ?: "${dto.name} S${(ep.parentIndexNumber ?: 1).toString().padStart(2, '0')}E${(ep.indexNumber ?: 1).toString().padStart(2, '0')}.mkv"
                            mediaFiles += MediaFileEntity(
                                id = "srvfile:$sourceId:${ep.id}",
                                sourceId = sourceId,
                                mediaItemId = itemId,
                                remotePath = ep.path ?: "/${dto.id}/${ep.id}/$epFileName",
                                fileName = epFileName,
                                parentFolder = dto.name,
                                fileSize = epSource?.size ?: 0L,
                                seasonNumber = ep.parentIndexNumber ?: 1,
                                episodeNumber = ep.indexNumber ?: 1,
                                episodeTitle = ep.name,
                                episodeOverview = ep.overview,
                                stillUrl = epStill,
                                durationMs = (ep.runTimeTicks ?: 0L) / 10_000L,
                                externalItemId = ep.id,
                                directStreamUrl = epStreamUrl
                            )
                        }
                    }
                }

                EmbySyncResult(
                    items = mediaItems,
                    files = mediaFiles,
                    updatedConfig = authed
                )
            }
        }

    suspend fun reportProgress(
        config: SourceConfig,
        externalItemId: String,
        positionMs: Long,
        isPaused: Boolean,
        isFinished: Boolean
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(config)
            val token = config.apiKey
            val userId = config.userId
            if (baseUrl.isBlank() || token.isBlank() || externalItemId.isBlank()) return@runCatching

            val ticks = positionMs * 10_000L
            val endpoint = if (isFinished) {
                "$baseUrl/Sessions/Playing/Stopped"
            } else {
                "$baseUrl/Sessions/Playing/Progress"
            }
            val payload = """{"ItemId":"$externalItemId","PositionTicks":$ticks,"IsPaused":$isPaused}"""
            val client = clientFor(config)
            val req = Request.Builder()
                .url(endpoint)
                .header("X-Emby-Authorization", authHeader(token))
                .header("X-Emby-Token", token)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().close()

            if (isFinished && userId.isNotBlank()) {
                val playedReq = Request.Builder()
                    .url("$baseUrl/Users/$userId/PlayedItems/$externalItemId")
                    .header("X-Emby-Token", token)
                    .post("".toRequestBody(null))
                    .build()
                client.newCall(playedReq).execute().close()
            }
        }
    }

    private fun fetchAllItemsPaged(
        client: OkHttpClient,
        baseEndpoint: String,
        token: String,
        pageSize: Int = 300,
        maxTotal: Int = 6000
    ): List<EmbyItemDto> {
        val collected = mutableListOf<EmbyItemDto>()
        var startIndex = 0
        while (startIndex < maxTotal) {
            val sep = if ('?' in baseEndpoint) "&" else "?"
            val url = "$baseEndpoint${sep}StartIndex=$startIndex&Limit=$pageSize"
            val req = Request.Builder()
                .url(url)
                .header("X-Emby-Authorization", authHeader(token))
                .header("X-Emby-Token", token)
                .get()
                .build()
            val page = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("获取媒体库失败: HTTP ${resp.code}")
                }
                json.decodeFromString<EmbyItemsResponse>(resp.body?.string().orEmpty())
            }
            if (page.items.isEmpty()) break
            collected += page.items
            startIndex += page.items.size
            if (page.items.size < pageSize || (page.totalRecordCount > 0 && collected.size >= page.totalRecordCount)) {
                break
            }
        }
        return collected
    }
}
