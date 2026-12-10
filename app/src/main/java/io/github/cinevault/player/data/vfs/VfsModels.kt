package io.github.cinevault.player.data.vfs

import java.io.Closeable
import java.io.InputStream

object MediaExtensions {
    val VIDEO = setOf(
        "mp4", "mkv", "avi", "mov", "wmv", "rmvb", "rm", "webm", "m4v",
        "ts", "m2ts", "mts", "flv", "3gp", "mpg", "mpeg", "vob", "ogm", "iso"
    )
    val SUBTITLE = setOf("srt", "ass", "ssa", "vtt", "sub", "sup", "idx", "lrc")
    val NFO = setOf("nfo")
    val STRM = setOf("strm")
    val IMAGE = setOf("jpg", "jpeg", "png", "webp")

    fun extOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase()

    fun isVideo(fileName: String): Boolean = extOf(fileName) in VIDEO
    fun isStrm(fileName: String): Boolean = extOf(fileName) in STRM
    fun isPlayableMedia(fileName: String): Boolean = isVideo(fileName) || isStrm(fileName)
    fun isSubtitle(fileName: String): Boolean = extOf(fileName) in SUBTITLE
    fun isNfo(fileName: String): Boolean = extOf(fileName) in NFO
    fun isImage(fileName: String): Boolean = extOf(fileName) in IMAGE

    fun mimeTypeFor(fileName: String): String = when (extOf(fileName)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "wmv" -> "video/x-ms-wmv"
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        else -> "application/octet-stream"
    }
}

data class VfsFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val modifiedAt: Long = 0L,
    val mimeType: String = MediaExtensions.mimeTypeFor(name),
    val extraUri: String? = null,
    val thumbnailUrl: String? = null
)

data class ExternalSubtitleRef(
    val label: String,
    val pathOrUri: String,
    val mimeType: String,
    val language: String? = null
)

data class PlayableTarget(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val title: String = "",
    val subtitles: List<ExternalSubtitleRef> = emptyList(),
    val mimeType: String? = null
)

interface SeekableStream : Closeable {
    val size: Long
    val contentType: String
    fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int
}

interface VfsProvider {
    suspend fun testConnection(): Result<String>
    suspend fun listDirectory(path: String): List<VfsFile>
    suspend fun readText(path: String, maxBytes: Int = 512 * 1024): String?
    suspend fun openSeekable(path: String): SeekableStream?
    suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget? = null
    suspend fun rename(path: String, newName: String): Result<String> =
        Result.failure(UnsupportedOperationException("当前媒体源不支持在线重命名"))
}
