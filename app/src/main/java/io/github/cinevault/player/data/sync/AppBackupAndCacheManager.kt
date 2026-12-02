package io.github.cinevault.player.data.sync

import android.content.Context
import android.net.Uri
import coil.imageLoader
import io.github.cinevault.player.BuildConfig
import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.local.PlaybackProgressEntity
import io.github.cinevault.player.data.local.SettingsStore
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.scraper.VideoFrameThumbnailer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class AppCacheStats(
    val imageCacheBytes: Long = 0L,
    val frameCacheBytes: Long = 0L,
    val otherCacheBytes: Long = 0L,
    val historyCount: Int = 0,
    val favoriteCount: Int = 0,
    val sourceCount: Int = 0
) {
    val totalCacheBytes: Long
        get() = imageCacheBytes + frameCacheBytes + otherCacheBytes
}

@Serializable
data class BackupProgressEntry(
    val fileId: String,
    val mediaItemId: String,
    val fileName: String = "",
    val mediaTitle: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isWatched: Boolean = false,
    val selectedAudioTrack: String? = null,
    val selectedSubtitleTrack: String? = null,
    val preferredEngine: String? = null,
    val updatedAt: Long = 0L
)

@Serializable
data class BackupItemPrefEntry(
    val itemId: String,
    val title: String = "",
    val mediaType: String = "",
    val isFavorite: Boolean = false,
    val skipIntroSec: Int = 0,
    val skipOutroSec: Int = 0
)

@Serializable
data class BackupSourceEntry(
    val id: String,
    val name: String,
    val type: String,
    val configJson: String,
    val enabled: Boolean = true,
    val directMode: Boolean = false
)

@Serializable
data class LumoBackupPayload(
    val schemaVersion: Int = 1,
    val appVersionName: String = "",
    val appVersionCode: Int = 0,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: AppSettings = AppSettings(),
    val progress: List<BackupProgressEntry> = emptyList(),
    val itemPreferences: List<BackupItemPrefEntry> = emptyList(),
    val sources: List<BackupSourceEntry> = emptyList()
)

data class BackupSummary(
    val appVersionName: String,
    val exportedAt: Long,
    val progressCount: Int,
    val preferenceCount: Int,
    val sourceCount: Int,
    val bytesWritten: Int = 0
)

data class BackupPreview(
    val rawJson: String,
    val summary: BackupSummary
)

/**
 * Manages local media/poster cache inspection, safe cache cleanup, and full JSON backup/restore
 * of Lumo app settings, playback history, favorites/skip markers, and configured media sources.
 */
class AppBackupAndCacheManager(
    private val appContext: Context,
    private val db: CineVaultDatabase,
    private val settingsStore: SettingsStore,
    private val videoThumbnailer: VideoFrameThumbnailer
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        coerceInputValues = true
    }

    suspend fun computeStats(): AppCacheStats = withContext(Dispatchers.IO) {
        val cacheRoot = appContext.cacheDir
        val imageDir = File(cacheRoot, "image_cache")
        val frameDir = File(cacheRoot, "video_thumbs")

        val imageBytes = dirSizeBytes(imageDir)
        val frameBytes = dirSizeBytes(frameDir)
        val totalDirBytes = dirSizeBytes(cacheRoot)
        val otherBytes = (totalDirBytes - imageBytes - frameBytes).coerceAtLeast(0L)

        val historyCount = runCatching { db.progressDao().getAll().size }.getOrDefault(0)
        val allItems = runCatching { db.mediaItemDao().getAll() }.getOrDefault(emptyList())
        val favoriteCount = allItems.count { it.isFavorite }
        val sourceCount = runCatching { db.sourceDao().getAll().size }.getOrDefault(0)

        AppCacheStats(
            imageCacheBytes = imageBytes,
            frameCacheBytes = frameBytes,
            otherCacheBytes = otherBytes,
            historyCount = historyCount,
            favoriteCount = favoriteCount,
            sourceCount = sourceCount
        )
    }

    /**
     * Clears only poster/image disk+memory caches and extracted video frame thumbnails.
     * Never modifies AppSettings, Room library items, USB permissions, or playback progress.
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearMediaCaches(): Long = withContext(Dispatchers.IO) {
        val before = computeStats().totalCacheBytes
        runCatching { appContext.imageLoader.memoryCache?.clear() }
        runCatching { appContext.imageLoader.diskCache?.clear() }
        videoThumbnailer.clearMemoryCache()

        deleteChildren(File(appContext.cacheDir, "image_cache"))
        deleteChildren(File(appContext.cacheDir, "video_thumbs"))
        deleteChildren(File(appContext.cacheDir, "updates"))
        deleteChildren(File(appContext.cacheDir, "http_cache"))

        val after = computeStats().totalCacheBytes
        (before - after).coerceAtLeast(0L)
    }

    suspend fun buildBackupJson(): Pair<String, BackupSummary> = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        val allFiles = db.mediaFileDao().getAllFilesSnapshot().associateBy { it.id }
        val allItems = db.mediaItemDao().getAll()
        val itemById = allItems.associateBy { it.id }

        val progressEntries = db.progressDao().getAll().map { p ->
            val file = allFiles[p.fileId]
            val item = itemById[p.mediaItemId]
            BackupProgressEntry(
                fileId = p.fileId,
                mediaItemId = p.mediaItemId,
                fileName = file?.fileName.orEmpty(),
                mediaTitle = item?.title.orEmpty(),
                positionMs = p.positionMs,
                durationMs = p.durationMs,
                isWatched = p.isWatched,
                selectedAudioTrack = p.selectedAudioTrack,
                selectedSubtitleTrack = p.selectedSubtitleTrack,
                preferredEngine = p.preferredEngine,
                updatedAt = p.updatedAt
            )
        }

        val prefEntries = allItems
            .filter { it.isFavorite || it.skipIntroSec > 0 || it.skipOutroSec > 0 }
            .map { item ->
                BackupItemPrefEntry(
                    itemId = item.id,
                    title = item.title,
                    mediaType = item.mediaType,
                    isFavorite = item.isFavorite,
                    skipIntroSec = item.skipIntroSec,
                    skipOutroSec = item.skipOutroSec
                )
            }

        val sourceEntries = db.sourceDao().getAll().map { src ->
            BackupSourceEntry(
                id = src.id,
                name = src.name,
                type = src.type,
                configJson = src.configJson,
                enabled = src.enabled,
                directMode = src.directMode
            )
        }

        val payload = LumoBackupPayload(
            schemaVersion = 1,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            exportedAt = System.currentTimeMillis(),
            settings = settings,
            progress = progressEntries,
            itemPreferences = prefEntries,
            sources = sourceEntries
        )
        val encoded = json.encodeToString(payload)
        val summary = BackupSummary(
            appVersionName = payload.appVersionName,
            exportedAt = payload.exportedAt,
            progressCount = progressEntries.size,
            preferenceCount = prefEntries.size,
            sourceCount = sourceEntries.size,
            bytesWritten = encoded.toByteArray(Charsets.UTF_8).size
        )
        encoded to summary
    }

    suspend fun exportBackupToUri(uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val (encoded, summary) = buildBackupJson()
            val out = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: error("无法写入所选备份文件")
            out.use { stream ->
                stream.write(encoded.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            summary
        }
    }

    suspend fun inspectBackupUri(uri: Uri): Result<BackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("无法读取所选备份文件")
            val payload = parsePayload(raw)
            BackupPreview(
                rawJson = raw,
                summary = BackupSummary(
                    appVersionName = payload.appVersionName.ifBlank { "未知版本" },
                    exportedAt = payload.exportedAt,
                    progressCount = payload.progress.size,
                    preferenceCount = payload.itemPreferences.size,
                    sourceCount = payload.sources.size,
                    bytesWritten = raw.toByteArray(Charsets.UTF_8).size
                )
            )
        }
    }

    suspend fun restoreFromBackupJson(rawJson: String): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = parsePayload(rawJson)

            // 1. Restore AppSettings
            settingsStore.replace(payload.settings)

            // 2. Restore missing media sources (avoiding duplicate IDs or duplicate SAF treeUris)
            val existingSources = db.sourceDao().getAll()
            val existingSourceIds = existingSources.map { it.id }.toMutableSet()
            val existingSafUris = existingSources
                .filter { it.type == SourceType.LOCAL_SAF.name }
                .mapNotNull { runCatching { json.decodeFromString<SourceConfig>(it.configJson).treeUri }.getOrNull() }
                .filter { it.isNotBlank() }
                .toMutableSet()

            var restoredSources = 0
            for (src in payload.sources) {
                if (src.id in existingSourceIds) continue
                if (src.type == SourceType.LOCAL_SAF.name) {
                    val treeUri = runCatching { json.decodeFromString<SourceConfig>(src.configJson).treeUri }
                        .getOrNull().orEmpty()
                    if (treeUri.isNotBlank() && treeUri in existingSafUris) continue
                    if (treeUri.isNotBlank()) existingSafUris += treeUri
                }
                db.sourceDao().upsert(
                    MediaSourceEntity(
                        id = src.id,
                        name = src.name,
                        type = src.type,
                        configJson = src.configJson,
                        enabled = src.enabled,
                        directMode = src.directMode
                    )
                )
                existingSourceIds += src.id
                restoredSources++
            }

            // 3. Restore playback progress (direct fileId match + fileName fallback for cross-device restore)
            val localFiles = db.mediaFileDao().getAllFilesSnapshot()
            val localFileIds = localFiles.map { it.id }.toSet()
            val localFileByName = localFiles.associateBy { it.fileName.lowercase() }
            val existingProgressById = db.progressDao().getAll().associateBy { it.fileId }

            val toUpsert = mutableListOf<PlaybackProgressEntity>()
            for (entry in payload.progress) {
                val matchedFile = if (entry.fileId in localFileIds) {
                    null
                } else {
                    entry.fileName.takeIf { it.isNotBlank() }?.lowercase()?.let { localFileByName[it] }
                }
                val targetFileId = matchedFile?.id ?: entry.fileId
                val targetItemId = matchedFile?.mediaItemId ?: entry.mediaItemId
                val cur = existingProgressById[targetFileId]
                if (cur == null || entry.updatedAt >= cur.updatedAt) {
                    toUpsert += PlaybackProgressEntity(
                        fileId = targetFileId,
                        mediaItemId = targetItemId,
                        positionMs = entry.positionMs,
                        durationMs = entry.durationMs,
                        isWatched = entry.isWatched,
                        selectedAudioTrack = entry.selectedAudioTrack ?: cur?.selectedAudioTrack,
                        selectedSubtitleTrack = entry.selectedSubtitleTrack ?: cur?.selectedSubtitleTrack,
                        preferredEngine = entry.preferredEngine ?: cur?.preferredEngine,
                        updatedAt = entry.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
            }
            if (toUpsert.isNotEmpty()) {
                db.progressDao().upsertAll(toUpsert)
            }

            // 4. Restore favorites & skip intro/outro markers (by ID or title+type fallback)
            val localItems = db.mediaItemDao().getAll()
            val localItemById = localItems.associateBy { it.id }
            val localItemByTitle = localItems.associateBy { "${it.mediaType}|${it.title.lowercase()}" }
            var restoredPrefs = 0
            for (pref in payload.itemPreferences) {
                val target = localItemById[pref.itemId]
                    ?: localItemByTitle["${pref.mediaType}|${pref.title.lowercase()}"]
                    ?: continue
                db.mediaItemDao().setFavorite(target.id, pref.isFavorite)
                if (pref.skipIntroSec > 0 || pref.skipOutroSec > 0) {
                    db.mediaItemDao().updateSkipMarkers(target.id, pref.skipIntroSec, pref.skipOutroSec)
                }
                restoredPrefs++
            }

            BackupSummary(
                appVersionName = payload.appVersionName.ifBlank { "未知版本" },
                exportedAt = payload.exportedAt,
                progressCount = toUpsert.size,
                preferenceCount = restoredPrefs,
                sourceCount = restoredSources
            )
        }
    }

    internal fun parsePayload(rawJson: String): LumoBackupPayload {
        val trimmed = rawJson.trim()
        require(trimmed.startsWith("{")) { "备份文件格式无效，不是合法的 JSON 备份" }
        val payload = json.decodeFromString<LumoBackupPayload>(trimmed)
        require(payload.schemaVersion in 1..2) { "不支持的备份文件版本 (v${payload.schemaVersion})" }
        return payload
    }

    private fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSizeBytes(it) } ?: 0L
    }

    private fun deleteChildren(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }
}
