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
        val target = File(thumbDir, "frame_v2_${sha1Short(fileId)}.jpg")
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
        val cacheKey = if (preferEmbeddedCover) "cover_v2_${file.id}" else file.id
        memoryUriCache[cacheKey]?.let { return@withContext it }
        if (cacheKey in sessionFailedKeys) return@withContext null

        val prefix = if (preferEmbeddedCover) "cover_v2_" else "frame_v2_"
        val outFile = File(thumbDir, "${prefix}${sha1Short(file.id)}.jpg")
        if (outFile.exists() && outFile.length() > 512L) {
            val uriStr = Uri.fromFile(outFile).toString()
            memoryUriCache[cacheKey] = uriStr
            return@withContext uriStr
        }

        // Also check if standard frame file already exists when embedded cover wasn't requested
        val fallbackFrameFile = File(thumbDir, "frame_v2_${sha1Short(file.id)}.jpg")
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
                if (!preferEmbeddedCover && sanitizeStillUrl(file.stillUrl).isNullOrBlank()) {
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

            // 2. Smart non-black keyframe capture across 5 positions; NEVER persist a pure-black or flat blank frame
            val candidateTimestampsUs = buildCandidateTimestampsUs(durationMs)
            var chosenBitmap: Bitmap? = null
            for (tsUs in candidateTimestampsUs) {
                val frame = extractScaledFrame(retriever, tsUs, TARGET_WIDTH, TARGET_HEIGHT) ?: continue
                if (!isNearlyBlackOrBlank(frame)) {
                    chosenBitmap = frame
                    break
                }
                frame.recycle()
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
            val hwScaled = runCatching {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    width,
                    height
                )
            }.getOrNull()
            if (hwScaled != null) {
                if (!isNearlyBlackOrBlank(hwScaled)) {
                    return hwScaled
                }
                // Some Qualcomm/10-bit HEVC decoders return black frames for getScaledFrameAtTime;
                // recycle and fall back to full-frame decode + software scaling below.
                hwScaled.recycle()
            }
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
            if (isNearlyBlackOrBlank(bmp)) {
                bmp.recycle()
                return@runCatching null
            }
            val saved = saveBitmapAtomically(bmp, outFile)
            bmp.recycle()
            if (saved) Uri.fromFile(outFile).toString() else null
        }.getOrNull()
    }

    private fun buildCandidateTimestampsUs(durationMs: Long): List<Long> {
        if (durationMs <= 0L) {
            return listOf(45_000_000L, 120_000_000L, 15_000_000L, 240_000_000L, 5_000_000L)
        }
        if (durationMs < 30_000L) {
            return listOf((durationMs * 250L), (durationMs * 550L), (durationMs * 800L))
        }
        val maxMs = (durationMs - 2_000L).coerceAtLeast(1_000L)
        val t1Ms = (durationMs * 0.14).toLong().coerceIn(12_000L, maxMs)
        val t2Ms = (durationMs * 0.30).toLong().coerceIn(25_000L, maxMs)
        val t3Ms = (durationMs * 0.50).toLong().coerceIn(30_000L, maxMs)
        val t4Ms = (durationMs * 0.68).toLong().coerceIn(35_000L, maxMs)
        val t5Ms = (durationMs * 0.06).toLong().coerceIn(4_000L, maxMs)
        return listOf(t1Ms * 1000L, t2Ms * 1000L, t3Ms * 1000L, t4Ms * 1000L, t5Ms * 1000L).distinct()
    }

    private fun isNearlyBlackOrBlank(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return true
        val samples = ArrayList<Double>(24)
        for (gx in 1..6) {
            for (gy in 1..4) {
                val px = (w * gx) / 7
                val py = (h * gy) / 5
                val c = bitmap.getPixel(px, py)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                samples += (0.299 * r + 0.587 * g + 0.114 * b)
            }
        }
        return isLumaSampleGridBlackOrFlat(samples)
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

/**
 * Rejects legacy unverified `video_thumbs/frame_*` cache entries that may have saved
 * pure-black frames from 10-bit HEVC MKV decoders, while keeping `frame_v2_*` and remote stills.
 */
fun sanitizeStillUrl(url: String?): String? {
    val trimmed = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (trimmed.contains("/video_thumbs/frame_") && !trimmed.contains("/video_thumbs/frame_v2_")) {
        return null
    }
    if (trimmed.contains("/video_thumbs/cover_") && !trimmed.contains("/video_thumbs/cover_v2_")) {
        return null
    }
    return trimmed
}

/**
 * Returns true when sampled luminance values indicate a pure-black, near-black,
 * or flat single-color blank fade frame that should NOT be saved as a thumbnail.
 */
fun isLumaSampleGridBlackOrFlat(lumaSamples: List<Double>): Boolean {
    if (lumaSamples.isEmpty()) return true
    var minLuma = Double.MAX_VALUE
    var maxLuma = Double.MIN_VALUE
    var sum = 0.0
    for (v in lumaSamples) {
        sum += v
        if (v < minLuma) minLuma = v
        if (v > maxLuma) maxLuma = v
    }
    val avg = sum / lumaSamples.size
    val spread = maxLuma - minLuma
    return avg < 18.0 || (spread < 6.0 && (avg < 36.0 || avg > 240.0))
}
