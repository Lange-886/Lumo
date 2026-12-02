package io.github.cinevault.player.data.sync

import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.PlaybackProgressEntity
import io.github.cinevault.player.data.local.SettingsStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class SyncProgressRecord(
    val fileId: String,
    val mediaItemId: String,
    val positionMs: Long,
    val durationMs: Long,
    val isWatched: Boolean,
    val updatedAt: Long
)

@Serializable
data class SyncPayload(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val progress: List<SyncProgressRecord> = emptyList(),
    val favoriteMediaIds: List<String> = emptyList()
)

object SyncMergeLogic {
    /**
     * Merges local and remote progress using deterministic Last-Write-Wins (updatedAt).
     */
    fun mergeProgress(
        local: List<SyncProgressRecord>,
        remote: List<SyncProgressRecord>
    ): List<SyncProgressRecord> {
        val map = LinkedHashMap<String, SyncProgressRecord>()
        for (rec in local) {
            map[rec.fileId] = rec
        }
        for (rec in remote) {
            val existing = map[rec.fileId]
            if (existing == null || rec.updatedAt > existing.updatedAt) {
                map[rec.fileId] = rec
            }
        }
        return map.values.sortedByDescending { it.updatedAt }
    }
}

/**
 * Zero-server cross-device sync using the user's own WebDAV directory.
 * Stores only playback progress & favorites in cinevault-sync-v1.json (no API keys or passwords).
 */
class WebDavSyncManager(
    private val db: CineVaultDatabase,
    private val settingsStore: SettingsStore,
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private fun resolveFileUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith(".json", ignoreCase = true)) {
            trimmed
        } else {
            "$trimmed/cinevault-sync-v1.json"
        }
    }

    suspend fun syncBidirectional(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val settings = settingsStore.settings.value
            if (settings.webDavSyncUrl.isBlank()) {
                throw IOException("请先在设置中填写 WebDAV 同步地址")
            }
            val syncUrl = resolveFileUrl(settings.webDavSyncUrl)
            val auth = if (settings.webDavSyncUser.isNotBlank() || settings.webDavSyncPassword.isNotBlank()) {
                Credentials.basic(settings.webDavSyncUser, settings.webDavSyncPassword)
            } else null

            // 1. Download remote snapshot if exists
            val remotePayload = run {
                val req = Request.Builder().url(syncUrl).get().apply {
                    if (auth != null) header("Authorization", auth)
                }.build()
                httpClient.newCall(req).execute().use { resp ->
                    when {
                        resp.code == 404 -> null
                        resp.isSuccessful -> runCatching {
                            json.decodeFromString<SyncPayload>(resp.body?.string().orEmpty())
                        }.getOrNull()
                        else -> throw IOException("读取远端同步文件失败: HTTP ${resp.code}")
                    }
                }
            }

            // 2. Load local progress & favorites
            val localProgress = db.progressDao().getAll().map {
                SyncProgressRecord(
                    fileId = it.fileId,
                    mediaItemId = it.mediaItemId,
                    positionMs = it.positionMs,
                    durationMs = it.durationMs,
                    isWatched = it.isWatched,
                    updatedAt = it.updatedAt
                )
            }
            val localFavs = db.mediaItemDao().getAll().filter { it.isFavorite }.map { it.id }.toSet()

            // 3. Merge
            val mergedProgress = SyncMergeLogic.mergeProgress(
                local = localProgress,
                remote = remotePayload?.progress.orEmpty()
            )
            val mergedFavs = (localFavs + remotePayload?.favoriteMediaIds.orEmpty()).sorted()

            // 4. Persist merged results locally
            db.progressDao().upsertAll(
                mergedProgress.map {
                    PlaybackProgressEntity(
                        fileId = it.fileId,
                        mediaItemId = it.mediaItemId,
                        positionMs = it.positionMs,
                        durationMs = it.durationMs,
                        isWatched = it.isWatched,
                        updatedAt = it.updatedAt
                    )
                }
            )
            for (favId in mergedFavs) {
                db.mediaItemDao().setFavorite(favId, true)
            }

            // 5. Upload merged snapshot back via WebDAV PUT
            val newPayload = SyncPayload(
                version = 1,
                exportedAt = System.currentTimeMillis(),
                progress = mergedProgress,
                favoriteMediaIds = mergedFavs
            )
            val putReq = Request.Builder()
                .url(syncUrl)
                .put(json.encodeToString(newPayload).toRequestBody("application/json; charset=utf-8".toMediaType()))
                .apply { if (auth != null) header("Authorization", auth) }
                .build()

            httpClient.newCall(putReq).execute().use { resp ->
                if (!resp.isSuccessful && resp.code !in listOf(200, 201, 204)) {
                    throw IOException("上传同步文件失败: HTTP ${resp.code}")
                }
            }

            settingsStore.update { it.copy(lastSyncTimeMs = System.currentTimeMillis()) }
            "同步成功：已合并 ${mergedProgress.size} 条播放记录与 ${mergedFavs.size} 个收藏"
        }
    }
}
