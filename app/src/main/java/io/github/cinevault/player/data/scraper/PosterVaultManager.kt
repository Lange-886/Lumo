package io.github.cinevault.player.data.scraper

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.MediaType
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class VaultPosterMetadata(
    val vaultKey: String,
    val title: String,
    val originalTitle: String? = null,
    val normalizedTitle: String = "",
    val year: Int? = null,
    val mediaType: String = MediaType.MOVIE.name,
    val tmdbId: Int? = null,
    val releaseDate: String? = null,
    val region: String? = null,
    val totalEpisodes: Int? = null,
    val rating: Float? = null,
    val overview: String? = null,
    val genres: String = "",
    val castJson: String = "[]",
    val runtimeMinutes: Int? = null,
    val posterRemoteUrl: String? = null,
    val backdropRemoteUrl: String? = null,
    val savedAt: Long = System.currentTimeMillis()
)

data class VaultPosterRecord(
    val metadata: VaultPosterMetadata,
    val posterFile: File?,
    val backdropFile: File?,
    val totalBytes: Long,
    val isInActiveLibrary: Boolean = false
) {
    val vaultKey: String get() = metadata.vaultKey
    val title: String get() = metadata.title
    val posterUri: String?
        get() = posterFile?.takeIf { it.exists() && it.length() > MIN_IMAGE_BYTES }
            ?.let { PosterVaultManager.fileToLocalUri(it) }
    val backdropUri: String?
        get() = backdropFile?.takeIf { it.exists() && it.length() > MIN_IMAGE_BYTES }
            ?.let { PosterVaultManager.fileToLocalUri(it) }

    companion object {
        internal const val MIN_IMAGE_BYTES = 512L
    }
}

data class ArchivedPosterResult(
    val vaultKey: String,
    val localPosterUri: String?,
    val localBackdropUri: String?
)

data class PosterVaultSummary(
    val entryCount: Int = 0,
    val orphanedCount: Int = 0,
    val totalBytes: Long = 0L
)

/**
 * Permanent, title-keyed local poster storage under `filesDir/poster_vault/<title>_<hash>/`.
 *
 * Design guarantees:
 * 1. Stored under `filesDir` (never `cacheDir`), so Android OS cache eviction and "清理缓存"
 *    never wipe saved posters.
 * 2. Keyed by movie/series title so if a video is removed from a source (USB unplugged, cloud
 *    file deleted/moved) and later returns, scanning immediately reuses the saved local poster
 *    & metadata with zero network calls.
 * 3. Posters are never auto-deleted when videos disappear; users explicitly choose which title
 *    posters to delete in Settings.
 */
class PosterVaultManager internal constructor(
    private val vaultRootDir: File,
    private val contentResolver: ContentResolver?,
    private val httpClient: OkHttpClient
) {
    constructor(context: Context, httpClient: OkHttpClient) : this(
        vaultRootDir = File(context.applicationContext.filesDir, VAULT_DIR_NAME),
        contentResolver = context.applicationContext.contentResolver,
        httpClient = httpClient
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val downloadSemaphore = Semaphore(8)
    private val indexByNormTitle = ConcurrentHashMap<String, String>() // normalizedTitle -> vaultKey
    @Volatile
    private var indexLoaded = false

    private fun ensureIndexLoaded() {
        if (indexLoaded) return
        synchronized(this) {
            if (indexLoaded) return
            vaultRootDir.mkdirs()
            val dirs = vaultRootDir.listFiles()?.filter { it.isDirectory }.orEmpty()
            for (dir in dirs) {
                val meta = readMetaFromDir(dir) ?: continue
                indexMeta(meta)
            }
            indexLoaded = true
        }
    }

    private fun indexMeta(meta: VaultPosterMetadata) {
        val norm = meta.normalizedTitle.ifBlank { normalizeTitle(meta.title) }
        if (norm.isNotBlank()) {
            indexByNormTitle[norm] = meta.vaultKey
        }
        meta.originalTitle?.takeIf { it.isNotBlank() }?.let { orig ->
            val origNorm = normalizeTitle(orig)
            if (origNorm.isNotBlank()) {
                indexByNormTitle.putIfAbsent(origNorm, meta.vaultKey)
            }
        }
    }

    fun isVaultUri(uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        return uri.startsWith("file://") && uri.contains("/$VAULT_DIR_NAME/")
    }

    fun resolveVaultFileIfExists(uri: String?): File? {
        if (!isVaultUri(uri)) return null
        val path = runCatching { java.net.URI(uri!!).path }.getOrNull() ?: return null
        val f = File(path)
        return f.takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }
    }

    /**
     * Looks up a previously archived permanent poster bundle by movie/series title.
     * Returns null if not in the vault or if its poster file was deleted.
     */
    fun findByTitle(title: String, originalTitle: String? = null): VaultPosterRecord? {
        ensureIndexLoaded()
        val candidates = buildList {
            val norm = normalizeTitle(title)
            if (norm.isNotBlank()) add(norm)
            originalTitle?.takeIf { it.isNotBlank() }?.let { orig ->
                val origNorm = normalizeTitle(orig)
                if (origNorm.isNotBlank() && origNorm != norm) add(origNorm)
            }
        }
        for (norm in candidates) {
            val key = indexByNormTitle[norm]
            if (key != null) {
                val rec = loadRecordByKey(key)
                if (rec != null && (rec.posterUri != null || rec.backdropUri != null)) {
                    return rec
                }
            }
        }
        // Fallback direct deterministic key check
        val directKey = buildTitleVaultKey(title)
        val directRec = loadRecordByKey(directKey)
        if (directRec != null && (directRec.posterUri != null || directRec.backdropUri != null)) {
            indexMeta(directRec.metadata)
            return directRec
        }
        return null
    }

    /**
     * Saves/updates a movie or series poster & backdrop permanently under its title folder.
     * Existing saved image files are reused unless `forceReplace = true` (e.g., manual rematch).
     */
    suspend fun archiveItem(
        item: MediaItemEntity,
        posterSourceOverride: String? = null,
        backdropSourceOverride: String? = null,
        forceReplace: Boolean = false
    ): ArchivedPosterResult = withContext(Dispatchers.IO) {
        ensureIndexLoaded()
        val displayTitle = item.title.trim().ifBlank { "未命名影片" }
        val norm = normalizeTitle(displayTitle)
        val vaultKey = indexByNormTitle[norm] ?: buildTitleVaultKey(displayTitle)
        val dir = File(vaultRootDir, vaultKey).apply { mkdirs() }
        val existingMeta = readMetaFromDir(dir)

        val posterFile = File(dir, POSTER_FILE_NAME)
        val backdropFile = File(dir, BACKDROP_FILE_NAME)

        val rawPosterSrc = posterSourceOverride?.takeIf { it.isNotBlank() }
            ?: item.posterUrl?.takeIf { it.isNotBlank() }
            ?: existingMeta?.posterRemoteUrl
        val rawBackdropSrc = backdropSourceOverride?.takeIf { it.isNotBlank() }
            ?: item.backdropUrl?.takeIf { it.isNotBlank() }
            ?: existingMeta?.backdropRemoteUrl

        val hasLocalPoster = posterFile.exists() && posterFile.length() > VaultPosterRecord.MIN_IMAGE_BYTES
        val hasLocalBackdrop = backdropFile.exists() && backdropFile.length() > VaultPosterRecord.MIN_IMAGE_BYTES
        val needPoster = (forceReplace || !hasLocalPoster) && !rawPosterSrc.isNullOrBlank() && !isSameFileTarget(rawPosterSrc, posterFile)
        val needBackdrop = (forceReplace || !hasLocalBackdrop) && !rawBackdropSrc.isNullOrBlank() && !isSameFileTarget(rawBackdropSrc, backdropFile)

        // Download poster & backdrop IN PARALLEL instead of sequentially!
        if (needPoster && needBackdrop) {
            coroutineScope {
                val pJob = async { persistImageToFile(upgradeRemotePosterUrl(rawPosterSrc!!), posterFile) }
                val bJob = async { persistImageToFile(upgradeRemotePosterUrl(rawBackdropSrc!!), backdropFile) }
                pJob.await()
                bJob.await()
            }
        } else if (needPoster) {
            persistImageToFile(upgradeRemotePosterUrl(rawPosterSrc!!), posterFile)
        } else if (needBackdrop) {
            persistImageToFile(upgradeRemotePosterUrl(rawBackdropSrc!!), backdropFile)
        }

        val posterRemote = when {
            rawPosterSrc?.startsWith("http", ignoreCase = true) == true -> rawPosterSrc
            else -> existingMeta?.posterRemoteUrl
        }
        val backdropRemote = when {
            rawBackdropSrc?.startsWith("http", ignoreCase = true) == true -> rawBackdropSrc
            else -> existingMeta?.backdropRemoteUrl
        }

        val updatedMeta = VaultPosterMetadata(
            vaultKey = vaultKey,
            title = displayTitle,
            originalTitle = item.originalTitle ?: existingMeta?.originalTitle,
            normalizedTitle = norm,
            year = item.year ?: existingMeta?.year,
            mediaType = item.mediaType,
            tmdbId = item.tmdbId ?: existingMeta?.tmdbId,
            releaseDate = item.releaseDate ?: existingMeta?.releaseDate,
            region = item.region ?: existingMeta?.region,
            totalEpisodes = item.totalEpisodes ?: existingMeta?.totalEpisodes,
            rating = item.rating ?: existingMeta?.rating,
            overview = item.overview ?: existingMeta?.overview,
            genres = item.genres.ifBlank { existingMeta?.genres.orEmpty() },
            castJson = if (item.castJson.isNotBlank() && item.castJson != "[]") item.castJson else (existingMeta?.castJson ?: "[]"),
            runtimeMinutes = item.runtimeMinutes ?: existingMeta?.runtimeMinutes,
            posterRemoteUrl = posterRemote,
            backdropRemoteUrl = backdropRemote,
            savedAt = System.currentTimeMillis()
        )
        writeMetaToDir(dir, updatedMeta)
        indexMeta(updatedMeta)

        val localPosterUri = posterFile.takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }
            ?.let { fileToLocalUri(it) }
        val localBackdropUri = backdropFile.takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }
            ?.let { fileToLocalUri(it) }

        ArchivedPosterResult(
            vaultKey = vaultKey,
            localPosterUri = localPosterUri,
            localBackdropUri = localBackdropUri
        )
    }

    /**
     * Silently migrates existing library items whose posters are still remote HTTP(S) URLs
     * into the permanent local poster vault IN PARALLEL (8 concurrent workers + single batch DB upsert).
     */
    suspend fun archiveExistingLibraryItems(db: CineVaultDatabase): Int = withContext(Dispatchers.IO) {
        ensureIndexLoaded()
        val items = runCatching { db.mediaItemDao().getAll() }.getOrDefault(emptyList())
        val pending = items.filter { item ->
            if (item.posterUrl.isNullOrBlank() && item.backdropUrl.isNullOrBlank()) return@filter false
            val posterOk = item.posterUrl.isNullOrBlank() ||
                (isVaultUri(item.posterUrl) && resolveVaultFileIfExists(item.posterUrl) != null)
            val backdropOk = item.backdropUrl.isNullOrBlank() ||
                (isVaultUri(item.backdropUrl) && resolveVaultFileIfExists(item.backdropUrl) != null)
            !(posterOk && backdropOk)
        }
        if (pending.isEmpty()) return@withContext 0

        val workerLimit = Semaphore(8)
        val updatedItems = coroutineScope {
            pending.map { item ->
                async {
                    workerLimit.withPermit {
                        val res = runCatching { archiveItem(item, forceReplace = false) }.getOrNull()
                            ?: return@withPermit null
                        val nextPoster = res.localPosterUri ?: item.posterUrl
                        val nextBackdrop = res.localBackdropUri ?: item.backdropUrl
                        if (nextPoster != item.posterUrl || nextBackdrop != item.backdropUrl) {
                            item.copy(posterUrl = nextPoster, backdropUrl = nextBackdrop)
                        } else {
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (updatedItems.isNotEmpty()) {
            runCatching { db.mediaItemDao().upsertAll(updatedItems) }
        }
        updatedItems.size
    }

    suspend fun listVaultRecords(activeItems: List<MediaItemEntity>): List<VaultPosterRecord> =
        withContext(Dispatchers.IO) {
            ensureIndexLoaded()
            val activeNormTitles = activeItems.flatMap { item ->
                listOfNotNull(
                    normalizeTitle(item.title).takeIf { it.isNotBlank() },
                    item.originalTitle?.let { normalizeTitle(it) }?.takeIf { it.isNotBlank() }
                )
            }.toHashSet()
            val activeVaultKeys = activeItems.mapNotNull { extractVaultKeyFromUri(it.posterUrl) }.toHashSet()

            val dirs = vaultRootDir.listFiles()?.filter { it.isDirectory }.orEmpty()
            dirs.mapNotNull { dir ->
                val rec = loadRecordFromDir(dir) ?: return@mapNotNull null
                if (rec.posterFile == null && rec.backdropFile == null) return@mapNotNull null
                val norm = rec.metadata.normalizedTitle.ifBlank { normalizeTitle(rec.metadata.title) }
                val inLibrary = rec.vaultKey in activeVaultKeys ||
                    (norm.isNotBlank() && norm in activeNormTitles)
                rec.copy(isInActiveLibrary = inLibrary)
            }.sortedWith(
                compareByDescending<VaultPosterRecord> { it.metadata.savedAt }
                    .thenBy { it.title.lowercase() }
            )
        }

    suspend fun computeSummary(activeItems: List<MediaItemEntity>): PosterVaultSummary {
        val records = listVaultRecords(activeItems)
        return PosterVaultSummary(
            entryCount = records.size,
            orphanedCount = records.count { !it.isInActiveLibrary },
            totalBytes = records.sumOf { it.totalBytes }
        )
    }

    /**
     * Permanently deletes user-selected title poster folders from disk.
     * Also clears dangling local `file://` poster paths on any active library items that referenced them.
     */
    suspend fun deleteVaultEntries(
        vaultKeys: Collection<String>,
        db: CineVaultDatabase? = null
    ): Long = withContext(Dispatchers.IO) {
        ensureIndexLoaded()
        var freedBytes = 0L
        val deletedKeys = HashSet<String>()
        for (key in vaultKeys) {
            val cleanKey = key.trim()
            if (cleanKey.isEmpty() || cleanKey.contains('/') || cleanKey.contains("..")) continue
            val dir = File(vaultRootDir, cleanKey)
            if (dir.exists() && dir.isDirectory) {
                freedBytes += dirSizeBytes(dir)
                dir.deleteRecursively()
                deletedKeys += cleanKey
            }
        }
        if (deletedKeys.isNotEmpty()) {
            indexByNormTitle.entries.removeIf { it.value in deletedKeys }
            if (db != null) {
                val allItems = runCatching { db.mediaItemDao().getAll() }.getOrDefault(emptyList())
                for (item in allItems) {
                    val posterKey = extractVaultKeyFromUri(item.posterUrl)
                    val backdropKey = extractVaultKeyFromUri(item.backdropUrl)
                    val clearPoster = posterKey != null && posterKey in deletedKeys
                    val clearBackdrop = backdropKey != null && backdropKey in deletedKeys
                    if (clearPoster || clearBackdrop) {
                        runCatching {
                            db.mediaItemDao().upsert(
                                item.copy(
                                    posterUrl = if (clearPoster) null else item.posterUrl,
                                    backdropUrl = if (clearBackdrop) null else item.backdropUrl
                                )
                            )
                        }
                    }
                }
            }
        }
        freedBytes
    }

    private fun loadRecordByKey(vaultKey: String): VaultPosterRecord? {
        val dir = File(vaultRootDir, vaultKey)
        if (!dir.exists() || !dir.isDirectory) return null
        return loadRecordFromDir(dir)
    }

    private fun loadRecordFromDir(dir: File): VaultPosterRecord? {
        val poster = File(dir, POSTER_FILE_NAME).takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }
        val backdrop = File(dir, BACKDROP_FILE_NAME).takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }
        val meta = readMetaFromDir(dir) ?: VaultPosterMetadata(
            vaultKey = dir.name,
            title = dir.name.substringBeforeLast('_').ifBlank { dir.name },
            normalizedTitle = normalizeTitle(dir.name.substringBeforeLast('_')),
            savedAt = dir.lastModified()
        )
        return VaultPosterRecord(
            metadata = meta,
            posterFile = poster,
            backdropFile = backdrop,
            totalBytes = dirSizeBytes(dir)
        )
    }

    private fun readMetaFromDir(dir: File): VaultPosterMetadata? {
        val f = File(dir, META_FILE_NAME)
        if (!f.exists() || f.length() == 0L) return null
        return runCatching {
            json.decodeFromString<VaultPosterMetadata>(f.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeMetaToDir(dir: File, meta: VaultPosterMetadata) {
        runCatching {
            val tmp = File(dir, "$META_FILE_NAME.tmp")
            val target = File(dir, META_FILE_NAME)
            tmp.writeText(json.encodeToString(meta), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    private suspend fun persistImageToFile(sourceUrl: String, targetFile: File): Boolean {
        return downloadSemaphore.withPermit {
            runCatching {
                val bytes: ByteArray? = when {
                    sourceUrl.startsWith("http://", ignoreCase = true) ||
                        sourceUrl.startsWith("https://", ignoreCase = true) -> downloadHttpImage(sourceUrl)
                    sourceUrl.startsWith("content://", ignoreCase = true) -> readContentUriBytes(sourceUrl)
                    sourceUrl.startsWith("file://", ignoreCase = true) -> {
                        val path = java.net.URI(sourceUrl).path
                        File(path).takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }?.readBytes()
                    }
                    else -> {
                        File(sourceUrl).takeIf { it.exists() && it.length() > VaultPosterRecord.MIN_IMAGE_BYTES }?.readBytes()
                    }
                }
                if (bytes == null || bytes.size <= VaultPosterRecord.MIN_IMAGE_BYTES || !looksLikeImageBytes(bytes)) {
                    return@runCatching false
                }
                val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
                FileOutputStream(tmp).use { it.write(bytes) }
                if (targetFile.exists()) targetFile.delete()
                if (!tmp.renameTo(targetFile)) {
                    FileInputStream(tmp).use { input ->
                        FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                    }
                    tmp.delete()
                }
                targetFile.exists() && targetFile.length() > VaultPosterRecord.MIN_IMAGE_BYTES
            }.getOrDefault(false)
        }
    }

    private fun downloadHttpImage(url: String): ByteArray? {
        val builder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
            )
        val lower = url.lowercase()
        if (lower.contains("doubanio.com") || lower.contains("douban.com")) {
            builder.header("Referer", "https://movie.douban.com/")
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body ?: return null
            val len = body.contentLength()
            if (len > MAX_SINGLE_IMAGE_BYTES) return null
            return body.bytes().takeIf { it.size <= MAX_SINGLE_IMAGE_BYTES }
        }
    }

    private fun readContentUriBytes(uriStr: String): ByteArray? {
        val resolver = contentResolver ?: return null
        return runCatching {
            resolver.openInputStream(Uri.parse(uriStr))?.use { it.readBytes() }
        }.getOrNull()?.takeIf { it.size <= MAX_SINGLE_IMAGE_BYTES }
    }

    private fun isSameFileTarget(sourceUri: String, targetFile: File): Boolean {
        if (!sourceUri.startsWith("file://")) return false
        val path = runCatching { java.net.URI(sourceUri).path }.getOrNull() ?: return false
        return runCatching { File(path).canonicalPath == targetFile.canonicalPath }.getOrDefault(false)
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    companion object {
        const val VAULT_DIR_NAME = "poster_vault"
        private const val POSTER_FILE_NAME = "poster.jpg"
        private const val BACKDROP_FILE_NAME = "backdrop.jpg"
        private const val META_FILE_NAME = "meta.json"
        private const val MAX_SINGLE_IMAGE_BYTES = 12 * 1024 * 1024 // 12 MB safety cap

        fun normalizeTitle(title: String): String =
            PublicMetadataClient.normalizeForCompare(title).ifBlank { title.trim().lowercase() }

        /**
         * Builds a readable, filesystem-safe, collision-resistant folder name keyed by title,
         * e.g. `星际穿越_a1b2c3d4`.
         */
        fun buildTitleVaultKey(title: String): String {
            val clean = title.trim().ifBlank { "untitled" }
            val norm = normalizeTitle(clean)
            val hash = sha1Hex8(norm.ifBlank { clean.lowercase() })
            val readable = clean
                .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
                .replace(Regex("\\s+"), " ")
                .trim(' ', '.', '_')
                .take(36)
                .ifBlank { "media" }
            return "${readable}_$hash"
        }

        fun fileToLocalUri(file: File): String {
            val raw = file.toURI().toASCIIString()
            return if (raw.startsWith("file:/") && !raw.startsWith("file:///")) {
                "file:///" + raw.removePrefix("file:/")
            } else {
                raw
            }
        }

        fun extractVaultKeyFromUri(uri: String?): String? {
            if (uri.isNullOrBlank() || !uri.startsWith("file://")) return null
            val path = runCatching { java.net.URI(uri).path }.getOrNull() ?: return null
            val marker = "/$VAULT_DIR_NAME/"
            val idx = path.indexOf(marker)
            if (idx < 0) return null
            val rest = path.substring(idx + marker.length)
            return rest.substringBefore('/').takeIf { it.isNotBlank() }
        }

        internal fun upgradeRemotePosterUrl(url: String): String =
            url
                .replace("/s_ratio_poster/", "/l_ratio_poster/")
                .replace("/m_ratio_poster/", "/l_ratio_poster/")
                .replace("/w342/", "/w780/")
                .replace("/w500/", "/w780/")

        internal fun looksLikeImageBytes(bytes: ByteArray): Boolean {
            if (bytes.size < 12) return false
            // JPEG: FF D8 FF
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) return true
            // PNG: 89 50 4E 47
            if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) return true
            // WEBP: RIFF....WEBP
            if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
            ) return true
            // GIF: GIF8
            if (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte()) return true
            // AVIF/HEIF: ....ftyp
            if (bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() && bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()) return true
            return false
        }

        private fun sha1Hex8(text: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
            return digest.take(4).joinToString("") { "%02x".format(it) }
        }
    }
}
