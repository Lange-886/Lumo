package io.github.cinevault.player.data.vfs

import android.content.Context
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.proxy.LocalStreamProxyServer
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

class VfsRegistry(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val proxyServer: LocalStreamProxyServer
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseConfig(source: MediaSourceEntity): SourceConfig =
        runCatching { json.decodeFromString<SourceConfig>(source.configJson) }
            .getOrDefault(SourceConfig())

    fun createProvider(source: MediaSourceEntity): VfsProvider? {
        val type = SourceType.fromString(source.type)
        val cfg = parseConfig(source)
        return when (type) {
            SourceType.LOCAL_SAF, SourceType.LOCAL_FILES, SourceType.LOCAL_MEDIASTORE -> LocalVfsProvider(context, type, cfg)
            SourceType.QUARK -> QuarkCloudVfsProvider(cfg, httpClient)
            SourceType.BAIDU -> BaiduNetdiskVfsProvider(cfg, httpClient)
            SourceType.PAN115 -> Pan115VfsProvider(cfg, httpClient)
            SourceType.ALIYUN -> AliyunDriveVfsProvider(cfg, httpClient)
            SourceType.SMB -> SmbVfsProvider(cfg)
            SourceType.WEBDAV -> WebDavVfsProvider(cfg, httpClient)
            SourceType.EMBY, SourceType.JELLYFIN, SourceType.DEMO -> null
        }
    }

    suspend fun resolvePlayableTarget(
        source: MediaSourceEntity?,
        file: MediaFileEntity
    ): PlayableTarget {
        val externalSubs = parseSubtitles(file.subtitlePathsJson, source)
        val isStrm = file.fileKind == "STRM" || MediaExtensions.isStrm(file.fileName)
        val sourceType = source?.let { SourceType.fromString(it.type) }
        val isCloudDrive = sourceType?.isCloudDrive == true

        // 1. Live STRM file inside Local / SMB / WebDAV / Cloud — always re-read fresh URL first so expiring cloud links stay valid
        if (isStrm && source != null) {
            val strmProvider = createProvider(source)
            if (strmProvider != null) {
                val text = strmProvider.readText(file.remotePath).orEmpty()
                val parsed = StrmParser.parse(text)
                if (parsed != null) {
                    return PlayableTarget(
                        url = parsed.url,
                        headers = parsed.headers,
                        title = file.fileName.substringBeforeLast('.'),
                        subtitles = externalSubs
                    )
                }
            }
        }

        // 2. Direct URL already present (Emby, Jellyfin, Demo, Local SAF direct URI, or cached STRM fallback).
        // Never use cached directStreamUrl for direct commercial cloud drives so every play resolves a fresh signed CDN URL + fresh Cookie/Referer headers.
        if (!isCloudDrive && !file.directStreamUrl.isNullOrBlank()) {
            val headers = file.headersJson?.let {
                runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrDefault(emptyMap())
            } ?: emptyMap()
            return PlayableTarget(
                url = file.directStreamUrl,
                headers = headers,
                title = file.episodeTitle?.takeIf { it.isNotBlank() } ?: file.fileName,
                subtitles = externalSubs,
                mimeType = MediaExtensions.mimeTypeFor(file.fileName)
            )
        }

        if (source == null) {
            return PlayableTarget(url = file.remotePath, title = file.fileName, subtitles = externalSubs)
        }

        val provider = createProvider(source)
            ?: return PlayableTarget(url = file.remotePath, title = file.fileName, subtitles = externalSubs)

        val type = sourceType ?: SourceType.fromString(source.type)
        return when (type) {
            SourceType.QUARK -> {
                val direct = provider.resolveDirectTarget(file.remotePath, file.fileName)
                    ?: throw IOException("无法获取${type.label}播放直链，请检查网络连接或在「来源」中重新登录账号")
                val isHls = direct.url.contains(".m3u8", ignoreCase = true) ||
                    direct.mimeType.equals("application/x-mpegURL", ignoreCase = true)
                // Quark CDN hard-throttles open-ended `Range: bytes=X-` requests (from ExoPlayer/libmpv)
                // to ~95 KB/s, while bounded `Range: bytes=X-Y` chunks run at 3-14 MB/s.
                // Bridge non-HLS Quark streams through our bounded-Range prefetch loopback proxy.
                val proxiedTarget = if (!isHls) {
                    val safeKnownSize = if (direct.url.contains("video-play-", ignoreCase = true)) 0L else file.fileSize
                    val seekable = QuarkCloudVfsProvider.openHttpRangeSeekable(
                        httpClient = httpClient,
                        target = direct,
                        knownSize = safeKnownSize
                    )
                    if (seekable != null) {
                        val proxyUrl = proxyServer.registerStream(
                            chunkSizeBytes = 2 * 1024 * 1024,
                            prefetchAhead = 3
                        ) { seekable }
                        direct.copy(url = proxyUrl, headers = emptyMap())
                    } else {
                        direct
                    }
                } else {
                    direct
                }
                proxiedTarget.copy(
                    title = file.episodeTitle?.takeIf { it.isNotBlank() } ?: proxiedTarget.title.ifBlank { file.fileName },
                    subtitles = externalSubs
                )
            }

            SourceType.BAIDU, SourceType.PAN115, SourceType.ALIYUN -> {
                val direct = provider.resolveDirectTarget(file.remotePath, file.fileName)
                    ?: throw IOException("无法获取${type.label}播放直链，请检查网络连接或在「来源」中重新登录账号")
                direct.copy(
                    title = file.episodeTitle?.takeIf { it.isNotBlank() } ?: direct.title.ifBlank { file.fileName },
                    subtitles = externalSubs
                )
            }

            SourceType.SMB -> {
                // Bridge SMB stream through local loopback HTTP Range proxy so both Media3 & libmpv work natively
                val proxyUrl = proxyServer.registerStream {
                    runBlocking {
                        provider.openSeekable(file.remotePath)
                            ?: error("无法打开 SMB 文件流: ${file.remotePath}")
                    }
                }
                PlayableTarget(
                    url = proxyUrl,
                    title = file.fileName,
                    subtitles = externalSubs,
                    mimeType = MediaExtensions.mimeTypeFor(file.fileName)
                )
            }

            SourceType.WEBDAV -> {
                val direct = provider.resolveDirectTarget(file.remotePath, file.fileName)
                if (direct != null) {
                    direct.copy(subtitles = externalSubs)
                } else {
                    PlayableTarget(url = file.remotePath, title = file.fileName, subtitles = externalSubs)
                }
            }

            SourceType.LOCAL_SAF, SourceType.LOCAL_FILES, SourceType.LOCAL_MEDIASTORE -> {
                val direct = provider.resolveDirectTarget(file.remotePath, file.fileName)
                direct?.copy(subtitles = externalSubs)
                    ?: PlayableTarget(url = file.remotePath, title = file.fileName, subtitles = externalSubs)
            }

            else -> PlayableTarget(url = file.remotePath, title = file.fileName, subtitles = externalSubs)
        }
    }

    private suspend fun parseSubtitles(
        subtitlePathsJson: String,
        source: MediaSourceEntity?
    ): List<ExternalSubtitleRef> {
        val paths = runCatching { json.decodeFromString<List<String>>(subtitlePathsJson) }
            .getOrDefault(emptyList())
        if (paths.isEmpty()) return emptyList()
        val provider = source?.let { createProvider(it) }
        val sourceType = source?.let { SourceType.fromString(it.type) }

        return paths.mapNotNull { subPath ->
            val name = subPath.substringAfterLast('/')
            val resolvedUri = when (sourceType) {
                SourceType.SMB -> provider?.let { p ->
                    proxyServer.registerStream {
                        runBlocking { p.openSeekable(subPath) ?: error("Cannot open sub $subPath") }
                    }
                } ?: return@mapNotNull null

                SourceType.QUARK, SourceType.BAIDU, SourceType.PAN115, SourceType.ALIYUN ->
                    provider?.resolveDirectTarget(subPath, name)?.url ?: subPath
                SourceType.WEBDAV -> provider?.resolveDirectTarget(subPath, name)?.url ?: subPath
                SourceType.LOCAL_SAF, SourceType.LOCAL_FILES, SourceType.LOCAL_MEDIASTORE ->
                    provider?.resolveDirectTarget(subPath, name)?.url ?: subPath
                else -> subPath
            }
            ExternalSubtitleRef(
                label = name,
                pathOrUri = resolvedUri,
                mimeType = MediaExtensions.mimeTypeFor(name)
            )
        }
    }
}
