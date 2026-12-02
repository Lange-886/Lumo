package io.github.cinevault.player.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaSourceDao {
    @Query("SELECT * FROM media_sources ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaSourceEntity>>

    @Query("SELECT * FROM media_sources ORDER BY createdAt DESC")
    suspend fun getAll(): List<MediaSourceEntity>

    @Query("SELECT * FROM media_sources WHERE id = :id")
    suspend fun getById(id: String): MediaSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: MediaSourceEntity)

    @Query("UPDATE media_sources SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE media_sources SET lastScanTime = :scanTime, itemCount = :count WHERE id = :id")
    suspend fun updateScanMeta(id: String, scanTime: Long, count: Int)

    @Query("DELETE FROM media_sources WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_items ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE mediaType = :mediaType ORDER BY updatedAt DESC")
    fun observeByType(mediaType: String): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isFavorite = 1 ORDER BY updatedAt DESC")
    fun observeFavorites(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items ORDER BY addedAt DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int = 20): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE id = :id")
    fun observeById(id: String): Flow<MediaItemEntity?>

    @Query("SELECT * FROM media_items WHERE id = :id")
    suspend fun getById(id: String): MediaItemEntity?

    @Query("SELECT * FROM media_items")
    suspend fun getAll(): List<MediaItemEntity>

    @Query(
        """
        SELECT * FROM media_items
        WHERE title LIKE '%' || :query || '%'
           OR originalTitle LIKE '%' || :query || '%'
           OR genres LIKE '%' || :query || '%'
           OR overview LIKE '%' || :query || '%'
        ORDER BY rating DESC, addedAt DESC
        """
    )
    fun search(query: String): Flow<List<MediaItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Update
    suspend fun update(item: MediaItemEntity)

    @Query("UPDATE media_items SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE media_items SET skipIntroSec = :introSec, skipOutroSec = :outroSec WHERE id = :id")
    suspend fun updateSkipMarkers(id: String, introSec: Int, outroSec: Int)

    @Query("DELETE FROM media_items WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM media_items")
    suspend fun deleteAll()
}

@Dao
interface MediaFileDao {
    @Query("SELECT * FROM media_files ORDER BY COALESCE(seasonNumber, 0) ASC, COALESCE(episodeNumber, 0) ASC, fileName ASC")
    fun observeAll(): Flow<List<MediaFileEntity>>

    @Query("SELECT * FROM media_files WHERE mediaItemId = :mediaItemId ORDER BY COALESCE(seasonNumber, 0) ASC, COALESCE(episodeNumber, 0) ASC, fileName ASC")
    fun observeByMediaItemId(mediaItemId: String): Flow<List<MediaFileEntity>>

    @Query("SELECT * FROM media_files WHERE mediaItemId = :mediaItemId ORDER BY COALESCE(seasonNumber, 0) ASC, COALESCE(episodeNumber, 0) ASC, fileName ASC")
    suspend fun getByMediaItemId(mediaItemId: String): List<MediaFileEntity>

    @Query("SELECT * FROM media_files WHERE id = :id")
    suspend fun getById(id: String): MediaFileEntity?

    @Query("SELECT * FROM media_files WHERE sourceId = :sourceId")
    suspend fun getBySourceId(sourceId: String): List<MediaFileEntity>

    @Query("SELECT * FROM media_files")
    suspend fun getAllFilesSnapshot(): List<MediaFileEntity>

    @Query("SELECT * FROM media_files WHERE fileName LIKE '%' || :query || '%' OR remotePath LIKE '%' || :query || '%'")
    fun searchByFilename(query: String): Flow<List<MediaFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: MediaFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(files: List<MediaFileEntity>)

    @Query("UPDATE media_files SET mediaItemId = :newMediaItemId WHERE mediaItemId = :oldMediaItemId")
    suspend fun reassignMediaItem(oldMediaItemId: String, newMediaItemId: String)

    @Query("UPDATE media_files SET fileName = :newFileName, remotePath = :newRemotePath WHERE id = :id")
    suspend fun updatePathAndName(id: String, newFileName: String, newRemotePath: String)

    @Query("UPDATE media_files SET durationMs = :durationMs WHERE id = :id")
    suspend fun updateDuration(id: String, durationMs: Long)

    @Query("UPDATE media_files SET stillUrl = :stillUrl WHERE id = :id")
    suspend fun updateStillUrl(id: String, stillUrl: String)

    @Query("DELETE FROM media_files WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)

    @Query("DELETE FROM media_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM media_files WHERE sourceId = :sourceId")
    suspend fun countBySourceId(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM media_files")
    fun observeTotalCount(): Flow<Int>
}

@Dao
interface PlaybackProgressDao {
    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE isWatched = 0 AND positionMs > 3000 ORDER BY updatedAt DESC LIMIT :limit")
    fun observeInProgress(limit: Int = 20): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE fileId = :fileId")
    suspend fun getByFileId(fileId: String): PlaybackProgressEntity?

    @Query("SELECT * FROM playback_progress WHERE mediaItemId = :mediaItemId ORDER BY updatedAt DESC")
    fun observeByMediaItemId(mediaItemId: String): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress")
    suspend fun getAll(): List<PlaybackProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: PlaybackProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PlaybackProgressEntity>)

    @Query("DELETE FROM playback_progress WHERE fileId = :fileId")
    suspend fun deleteByFileId(fileId: String)

    @Query("UPDATE playback_progress SET mediaItemId = :mediaItemId WHERE fileId = :fileId")
    suspend fun updateMediaItemId(fileId: String, mediaItemId: String)

    @Query("UPDATE playback_progress SET mediaItemId = :newMediaItemId WHERE mediaItemId = :oldMediaItemId")
    suspend fun reassignMediaItem(oldMediaItemId: String, newMediaItemId: String)

    @Query("DELETE FROM playback_progress")
    suspend fun clearAll()
}
