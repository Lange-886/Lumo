package io.github.cinevault.player.data.scraper

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.model.TechSpecs
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

data class VideoStreamDetail(
    val codec: String,
    val resolution: String?,
    val frameRate: String?,
    val bitrate: String?,
    val colorRange: String?
)

data class AudioStreamDetail(
    val codec: String,
    val channels: String?,
    val sampleRate: String?,
    val bitrate: String?,
    val language: String?
)

data class SubtitleStreamDetail(
    val format: String,
    val language: String?,
    val isExternal: Boolean = false
)

data class DetailedVideoParams(
    val fileName: String,
    val containerFormat: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val overallBitrate: String?,
    val parentFolder: String,
    val sourceSummary: String,
    val videoStreams: List<VideoStreamDetail>,
    val audioStreams: List<AudioStreamDetail>,
    val subtitleStreams: List<SubtitleStreamDetail>,
    val editionTags: List<String>,
    val probeNote: String
)

/**
 * Inspects real technical video/audio/subtitle stream parameters using MediaExtractor &
 * MediaMetadataRetriever for local/SAF files, with graceful metadata fallback for remote streams.
 */
object VideoTechInspector {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun inspect(
        context: Context,
        file: MediaFileEntity,
        sourceName: String? = null
    ): DetailedVideoParams = withContext(Dispatchers.IO) {
        val ext = file.fileName.substringAfterLast('.', "").uppercase().ifBlank {
            if (file.fileKind == "STRM") "STRM" else "VIDEO"
        }
        val parsedSpecs = runCatching { json.decodeFromString<TechSpecs>(file.techSpecsJson) }
            .getOrElse { MediaFilenameParser.extractTechSpecs(file.fileName) }
        val editionTags = MediaFilenameParser.extractEditionLabels(file.fileName)
        val externalSubs = runCatching { json.decodeFromString<List<String>>(file.subtitlePathsJson) }
            .getOrDefault(emptyList())
            .map { path ->
                val name = path.substringAfterLast('/')
                SubtitleStreamDetail(
                    format = name.substringAfterLast('.', "SUB").uppercase(),
                    language = name,
                    isExternal = true
                )
            }

        val probeUri = (file.directStreamUrl ?: file.remotePath).trim()
        val isLocalProbeable = probeUri.startsWith("content://") ||
            probeUri.startsWith("file://") ||
            probeUri.startsWith("/")

        var durationMs = file.durationMs
        var overallBitrateBps = 0L
        val videos = mutableListOf<VideoStreamDetail>()
        val audios = mutableListOf<AudioStreamDetail>()
        val embeddedSubs = mutableListOf<SubtitleStreamDetail>()
        var probedLocally = false

        if (isLocalProbeable) {
            withTimeoutOrNull(4500L) {
                val extractor = MediaExtractor()
                try {
                    when {
                        probeUri.startsWith("content://") -> extractor.setDataSource(context, Uri.parse(probeUri), null)
                        probeUri.startsWith("file://") -> extractor.setDataSource(Uri.parse(probeUri).path ?: probeUri)
                        else -> if (File(probeUri).exists()) extractor.setDataSource(probeUri)
                    }
                    val trackCount = extractor.trackCount
                    if (trackCount > 0) probedLocally = true
                    for (i in 0 until trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        val trackDurUs = fmt.getLongOrNull(MediaFormat.KEY_DURATION) ?: 0L
                        if (trackDurUs > 0L && durationMs <= 0L) {
                            durationMs = trackDurUs / 1000L
                        }
                        when {
                            mime.startsWith("video/") -> {
                                val w = fmt.getIntOrNull(MediaFormat.KEY_WIDTH)
                                val h = fmt.getIntOrNull(MediaFormat.KEY_HEIGHT)
                                val resText = if (w != null && h != null && w > 0 && h > 0) {
                                    val label = when {
                                        w >= 3800 || h >= 2100 -> "4K UHD"
                                        w >= 2500 || h >= 1400 -> "2K QHD"
                                        w >= 1900 || h >= 1040 -> "1080P FHD"
                                        w >= 1200 || h >= 700 -> "720P HD"
                                        else -> "SD"
                                    }
                                    "$w × $h ($label)"
                                } else null
                                val fps = fmt.getFloatOrIntAsFloat(MediaFormat.KEY_FRAME_RATE)?.takeIf { it > 1f }
                                    ?.let { String.format(Locale.US, "%.2f fps", it).replace(".00", "") }
                                val br = fmt.getIntOrNull(MediaFormat.KEY_BIT_RATE)?.takeIf { it > 0 }
                                    ?.let { formatBitrate(it.toLong()) }
                                val colorText = describeColorProfile(fmt, parsedSpecs.hdr)
                                videos += VideoStreamDetail(
                                    codec = friendlyCodecName(mime),
                                    resolution = resText,
                                    frameRate = fps,
                                    bitrate = br,
                                    colorRange = colorText
                                )
                            }

                            mime.startsWith("audio/") -> {
                                val ch = fmt.getIntOrNull(MediaFormat.KEY_CHANNEL_COUNT)
                                val chLabel = ch?.let { formatChannels(it) }
                                val sr = fmt.getIntOrNull(MediaFormat.KEY_SAMPLE_RATE)?.takeIf { it > 0 }
                                    ?.let { String.format(Locale.US, "%.1f kHz", it / 1000f).replace(".0", "") }
                                val br = fmt.getIntOrNull(MediaFormat.KEY_BIT_RATE)?.takeIf { it > 0 }
                                    ?.let { formatBitrate(it.toLong()) }
                                val lang = fmt.getStringOrNull(MediaFormat.KEY_LANGUAGE)
                                    ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
                                audios += AudioStreamDetail(
                                    codec = friendlyCodecName(mime),
                                    channels = chLabel,
                                    sampleRate = sr,
                                    bitrate = br,
                                    language = lang
                                )
                            }

                            mime.startsWith("text/") || mime.startsWith("application/") -> {
                                val lang = fmt.getStringOrNull(MediaFormat.KEY_LANGUAGE)
                                    ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
                                embeddedSubs += SubtitleStreamDetail(
                                    format = friendlySubtitleName(mime),
                                    language = lang,
                                    isExternal = false
                                )
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { extractor.release() }
                }

                // Supplement overall bitrate & duration via MediaMetadataRetriever
                val mmr = MediaMetadataRetriever()
                try {
                    when {
                        probeUri.startsWith("content://") -> mmr.setDataSource(context, Uri.parse(probeUri))
                        probeUri.startsWith("file://") -> mmr.setDataSource(Uri.parse(probeUri).path ?: probeUri)
                        else -> if (File(probeUri).exists()) mmr.setDataSource(probeUri)
                    }
                    val mmrDur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (mmrDur > 0L) durationMs = mmrDur
                    val mmrBitrate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                    if (mmrBitrate > 0L) overallBitrateBps = mmrBitrate

                    if (videos.isEmpty()) {
                        val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                        val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                        if (w != null && h != null && w > 0 && h > 0) {
                            probedLocally = true
                            val fps = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                                ?.toFloatOrNull()?.takeIf { it > 1f }
                                ?.let { String.format(Locale.US, "%.2f fps", it).replace(".00", "") }
                            videos += VideoStreamDetail(
                                codec = parsedSpecs.codec ?: "未知编码",
                                resolution = "$w × $h",
                                frameRate = fps,
                                bitrate = null,
                                colorRange = parsedSpecs.hdr
                            )
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { mmr.release() }
                }
            }
        }

        // Fallback overall bitrate estimate from file size & duration
        if (overallBitrateBps <= 0L && file.fileSize > 0L && durationMs > 1000L) {
            overallBitrateBps = (file.fileSize * 8_000L) / durationMs
        }

        // Graceful fallback video/audio entries from filename specs if remote stream couldn't be probed locally
        if (videos.isEmpty() && (parsedSpecs.resolution != null || parsedSpecs.codec != null || parsedSpecs.hdr != null)) {
            videos += VideoStreamDetail(
                codec = parsedSpecs.codec ?: "需起播后探测",
                resolution = parsedSpecs.resolution,
                frameRate = null,
                bitrate = null,
                colorRange = parsedSpecs.hdr
            )
        }
        if (audios.isEmpty() && parsedSpecs.audio != null) {
            audios += AudioStreamDetail(
                codec = parsedSpecs.audio,
                channels = null,
                sampleRate = null,
                bitrate = null,
                language = null
            )
        }

        val probeNote = when {
            probedLocally -> "已通过本地媒体轨实时解析完整流参数"
            file.fileKind == "STRM" -> "STRM 远程直链文件，完整音视频轨将在起播后由解码器探测"
            else -> "远程网络流未下载全片头，以下展示文件名与服务器已识别参数"
        }

        DetailedVideoParams(
            fileName = file.fileName,
            containerFormat = ext,
            fileSizeBytes = file.fileSize,
            durationMs = durationMs,
            overallBitrate = overallBitrateBps.takeIf { it > 0L }?.let { formatBitrate(it) },
            parentFolder = file.parentFolder.ifBlank { "/" },
            sourceSummary = sourceName?.takeIf { it.isNotBlank() } ?: "本地 / 已挂载来源",
            videoStreams = videos,
            audioStreams = audios,
            subtitleStreams = embeddedSubs + externalSubs,
            editionTags = editionTags,
            probeNote = probeNote
        )
    }

    private fun describeColorProfile(fmt: MediaFormat, fallbackHdr: String?): String? {
        val parts = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val transfer = fmt.getIntOrNull(MediaFormat.KEY_COLOR_TRANSFER)
            val standard = fmt.getIntOrNull(MediaFormat.KEY_COLOR_STANDARD)
            when (transfer) {
                MediaFormat.COLOR_TRANSFER_ST2084 -> parts += "HDR10 (PQ)"
                MediaFormat.COLOR_TRANSFER_HLG -> parts += "HLG HDR"
                MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> parts += "SDR"
            }
            when (standard) {
                MediaFormat.COLOR_STANDARD_BT2020 -> parts += "BT.2020"
                MediaFormat.COLOR_STANDARD_BT709 -> parts += "BT.709"
                MediaFormat.COLOR_STANDARD_BT601_PAL, MediaFormat.COLOR_STANDARD_BT601_NTSC -> parts += "BT.601"
            }
        }
        if (parts.isEmpty() && !fallbackHdr.isNullOrBlank()) {
            parts += fallbackHdr
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun friendlyCodecName(mime: String): String = when (mime.lowercase()) {
        "video/hevc" -> "HEVC (H.265)"
        "video/avc" -> "AVC (H.264)"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/dolby-vision" -> "Dolby Vision"
        "video/mpeg2" -> "MPEG-2"
        "audio/mp4a-latm" -> "AAC"
        "audio/eac3-joc" -> "E-AC-3 JOC (Dolby Atmos)"
        "audio/eac3" -> "E-AC-3 (DD+)"
        "audio/ac3" -> "AC-3 (Dolby Digital)"
        "audio/true-hd" -> "Dolby TrueHD"
        "audio/vnd.dts.hd" -> "DTS-HD"
        "audio/vnd.dts" -> "DTS"
        "audio/flac" -> "FLAC 无损"
        "audio/opus" -> "Opus"
        "audio/mpeg" -> "MP3"
        "audio/raw" -> "PCM"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun friendlySubtitleName(mime: String): String = when (mime.lowercase()) {
        "text/x-ssa", "text/x-ass" -> "ASS / SSA 特效字幕"
        "application/x-subrip" -> "SRT 字幕"
        "text/vtt" -> "WebVTT 字幕"
        "application/pgs" -> "PGS 蓝光图形字幕"
        "application/vobsub" -> "VobSub 图形字幕"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun formatChannels(count: Int): String = when (count) {
        1 -> "1.0 单声道"
        2 -> "2.0 立体声"
        6 -> "5.1 环绕声 (6ch)"
        8 -> "7.1 环绕声 (8ch)"
        else -> "$count 声道"
    }

    private fun formatBitrate(bps: Long): String {
        val kbps = bps / 1000.0
        return if (kbps >= 1000.0) {
            String.format(Locale.US, "%.2f Mbps", kbps / 1000.0)
        } else {
            String.format(Locale.US, "%.0f kbps", kbps)
        }
    }

    private fun MediaFormat.getIntOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun MediaFormat.getLongOrNull(key: String): Long? =
        if (containsKey(key)) runCatching { getLong(key) }.getOrNull() else null

    private fun MediaFormat.getStringOrNull(key: String): String? =
        if (containsKey(key)) runCatching { getString(key) }.getOrNull() else null

    private fun MediaFormat.getFloatOrIntAsFloat(key: String): Float? {
        if (!containsKey(key)) return null
        return runCatching { getFloat(key) }.getOrNull()
            ?: runCatching { getInteger(key).toFloat() }.getOrNull()
    }
}
