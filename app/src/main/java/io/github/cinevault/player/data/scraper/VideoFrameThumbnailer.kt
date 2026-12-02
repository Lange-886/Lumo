package io.github.cinevault.player.data.scraper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.MediaFileEntity
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Extracts real non-black video keyframes (16:9) and embedded container cover art
 * with bounded concurrency (Semaphore(2)) so USB OTG flash drives stay smooth.
 * Extracted thumbnails are cached permanently under cacheDir/video_thumbs/.
 */
class VideoFrameThumbnailer(
    private val context: Context,
    private val db: CineVaultDatabase
) {
    private val thumbDir: File by lazy {
        File(context.cacheDir, "video_thumbs").apply { mkdirs() }
    }
    private val extractionSemaphore = Semaphore(2)
    private val memoryUriCache = ConcurrentHashMap<String, String>()
    private val sessionFailedKeys: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val json = Json { ignoreUnknownKeys = true }

    fun clearMemoryCache() {
        memoryUriCache.clear()
        sessionFailedKeys.clear()
    }

    fun getCachedFrameUri(fileId: String): String? {
        memoryUriCache[fileId]?.let { return it }
        val target = File(thumbDir, "frame_${sha1Short(fileId)}.jpg")
        if (target.exists() && target.length() > 512L) {
            val uriStr = Uri.fromFile(target).toString()
            memoryUriCache[fileId] = uriStr
            return uriStr
        }
        return null
    }

    suspend fun getOrExtractFrameUri(
        file: MediaFileEntity,
        preferEmbeddedCover: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        val cacheKey = if (preferEmbeddedCover) "cover_${file.id}" else file.id
        memoryUriCache[cacheKey]?.let { return@withContext it }
        if (cacheKey in sessionFailedKeys) return@withContext null

        val prefix = if (preferEmbeddedCover) "cover_" else "frame_"
        val outFile = File(thumbDir, "${prefix}${sha1Short(file.id)}.jpg")
        if (outFile.exists() && outFile.length() > 512L) {
            val uriStr = Uri.fromFile(outFile).toString()
            memoryUriCache[cacheKey] = uriStr
            return@withContext uriStr
        }

        // Also check if standard frame file already exists when embedded cover wasn't requested
        val fallbackFrameFile = File(thumbDir, "frame_${sha1Short(file.id)}.jpg")
        if (!preferEmbeddedCover && fallbackFrameFile.exists() && fallbackFrameFile.length() > 512L) {
            val uriStr = Uri.fromFile(fallbackFrameFile).toString()
            memoryUriCache[cacheKey] = uriStr
            return@withContext uriStr
        }

        extractionSemaphore.withPermit {
            // Double-check after acquiring permit
            if (outFile.exists() && outFile.length() > 512L) {
                val uriStr = Uri.fromFile(outFile).toString()
                memoryUriCache[cacheKey] = uriStr
                return@withPermit uriStr
            }

            val extracted = extractInternal(file, outFile, preferEmbeddedCover)
            if (extracted != null) {
                memoryUriCache[cacheKey] = extracted
                if (!preferEmbeddedCover && file.stillUrl.isNullOrBlank()) {
                    runCatching { db.mediaFileDao().updateStillUrl(file.id, extracted) }
                }
            } else {
                sessionFailedKeys += cacheKey
            }
            extracted
        }
    }

    private suspend fun extractInternal(
        file: MediaFileEntity,
        outFile: File,
        preferEmbeddedCover: Boolean
    ): String? {
        val targetPathOrUri = file.directStreamUrl?.takeIf { it.isNotBlank() } ?: file.remotePath
        if (targetPathOrUri.isBlank()) return null

        val retriever = MediaMetadataRetriever()
        var pfdToClose: android.os.ParcelFileDescriptor? = null
        try {
            val configured = configureDataSource(retriever, targetPathOrUri, file.headersJson) { pfd ->
                pfdToClose = pfd
            }
            if (!configured) {
                return trySystemContentThumbnail(targetPathOrUri, outFile)
            }

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L

            if (durationMs > 0L && file.durationMs <= 0L) {
                runCatching { db.mediaFileDao().updateDuration(file.id, durationMs) }
            }

            // 1. Optional embedded cover picture (MKV/MP4 muxed poster)
            if (preferEmbeddedCover) {
                val embeddedBytes = runCatching { retriever.embeddedPicture }.getOrNull()
                if (embeddedBytes != null && embeddedBytes.size > 2048) {
                    val bmp = BitmapFactory.decodeByteArray(embeddedBytes, 0, embeddedBytes.size)
                    if (bmp != null) {
                        val saved = saveBitmapAtomically(bmp, outFile)
                        bmp.recycle()
                        if (saved) return Uri.fromFile(outFile).toString()
                    }
                }
            }

            // 2. Smart non-black keyframe capture (12% -> 28% -> 48% of video duration)
            val candidateTimestampsUs = buildCandidateTimestampsUs(durationMs)
            var chosenBitmap: Bitmap? = null
            for (tsUs in candidateTimestampsUs) {
                val frame = extractScaledFrame(retriever, tsUs, TARGET_WIDTH, TARGET_HEIGHT) ?: continue
                if (!isNearlyBlackOrBlank(frame)) {
                    chosenBitmap = frame
                    break
                }
                if (chosenBitmap == null) {
                    chosenBitmap = frame
                } else {
                    frame.recycle()
                }
            }

            if (chosenBitmap != null) {
                val saved = saveBitmapAtomically(chosenBitmap, outFile)
                chosenBitmap.recycle()
                if (saved) return Uri.fromFile(outFile).toString()
            }
        } catch (_: Throwable) {
            // Fall through to system content thumbnail fallback
        } finally {
            runCatching { retriever.release() }
            runCatching { pfdToClose?.close() }
        }

        return trySystemContentThumbnail(targetPathOrUri, outFile)
    }

    private fun configureDataSource(
        retriever: MediaMetadataRetriever,
        pathOrUri: String,
        headersJson: String?,
        onPfdOpened: (android.os.ParcelFileDescriptor) -> Unit
    ): Boolean = runCatching {
        when {
            pathOrUri.startsWith("content://") -> {
                val pfd = context.contentResolver.openFileDescriptor(Uri.parse(pathOrUri), "r")
                    ?: return false
                onPfdOpened(pfd)
                retriever.setDataSource(pfd.fileDescriptor)
                true
            }
            pathOrUri.startsWith("http://") || pathOrUri.startsWith("https://") -> {
                val headers = headersJson?.takeIf { it.isNotBlank() }?.let {
                    runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrDefault(emptyMap())
                } ?: emptyMap()
                retriever.setDataSource(pathOrUri, headers)
                true
            }
            pathOrUri.startsWith("file://") -> {
                val fPath = Uri.parse(pathOrUri).path ?: return false
                retriever.setDataSource(fPath)
                true
            }
            pathOrUri.startsWith("/") && File(pathOrUri).exists() -> {
                retriever.setDataSource(pathOrUri)
                true
            }
            else -> false
        }
    }.getOrDefault(false)

    private fun extractScaledFrame(
        retriever: MediaMetadataRetriever,
        timeUs: Long,
        width: Int,
        height: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            runCatching {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    width,
                    height
                )
            }.getOrNull()?.let { return it }
        }
        val full = runCatching {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull() ?: return null
        if (full.width <= width) return full
        val ratio = full.height.toFloat() / full.width.coerceAtLeast(1).toFloat()
        val targetH = (width * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(full, width, targetH, true)
        if (scaled !== full) full.recycle()
        return scaled
    }

    private fun trySystemContentThumbnail(pathOrUri: String, outFile: File): String? {
        if (!pathOrUri.startsWith("content://") || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val bmp = context.contentResolver.loadThumbnail(Uri.parse(pathOrUri), Size(TARGET_WIDTH, TARGET_HEIGHT), null)
            val saved = saveBitmapAtomically(bmp, outFile)
            bmp.recycle()
            if (saved) Uri.fromFile(outFile).toString() else null
        }.getOrNull()
    }

    private fun buildCandidateTimestampsUs(durationMs: Long): List<Long> {
        if (durationMs <= 0L) {
            return listOf(15_000_000L, 45_000_000L, 3_000_000L)
        }
        if (durationMs < 30_000L) {
            return listOf((durationMs * 250L), (durationMs * 550L))
        }
        val t1Ms = (durationMs * 0.12).toLong().coerceIn(12_000L, 180_000L)
        val t2Ms = (durationMs * 0.28).toLong().coerceIn(25_000L, durationMs - 2_000L)
        val t3Ms = (durationMs * 0.48).toLong().coerceIn(30_000L, durationMs - 2_000L)
        return listOf(t1Ms * 1000L, t2Ms * 1000L, t3Ms * 1000L).distinct()
    }

    private fun isNearlyBlackOrBlank(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return true
        var totalLuma = 0.0
        var samples = 0
        for (gx in 1..6) {
            for (gy in 1..4) {
                val px = (w * gx) / 7
                val py = (h * gy) / 5
                val c = bitmap.getPixel(px, py)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                totalLuma += 0.299 * r + 0.587 * g + 0.114 * b
                samples++
            }
        }
        val avgLuma = totalLuma / samples.coerceAtLeast(1)
        return avgLuma < 18.0
    }

    private fun saveBitmapAtomically(bitmap: Bitmap, outFile: File): Boolean = runCatching {
        val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
        FileOutputStream(tmpFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 84, fos)
            fos.flush()
        }
        if (tmpFile.length() > 512L) {
            if (outFile.exists()) outFile.delete()
            tmpFile.renameTo(outFile)
        } else {
            tmpFile.delete()
            false
        }
    }.getOrDefault(false)

    private fun sha1Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TARGET_WIDTH = 640
        private const val TARGET_HEIGHT = 360
    }
}
