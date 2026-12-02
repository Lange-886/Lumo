package io.github.cinevault.player.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "media_sources")
data class MediaSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val configJson: String,
    val enabled: Boolean = true,
    val directMode: Boolean = false,
    val lastScanTime: Long = 0L,
    val itemCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["mediaType"]),
        Index(value = ["tmdbId"]),
        Index(value = ["sourceId"]),
        Index(value = ["addedAt"])
    ]
)
data class MediaItemEntity(
    @PrimaryKey val id: String,
    val mediaType: String,
    val tmdbId: Int? = null,
    val title: String,
    val originalTitle: String? = null,
    val sortTitle: String = title.lowercase(),
    val year: Int? = null,
    val releaseDate: String? = null,
    val region: String? = null,
    val totalEpisodes: Int? = null,
    val rating: Float? = null,
    val overview: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val genres: String = "",
    val castJson: String = "[]",
    val runtimeMinutes: Int? = null,
    val resolutionBadge: String? = null,
    val hdrBadge: String? = null,
    val audioBadge: String? = null,
    val codecBadge: String? = null,
    val sourceId: String,
    val externalServerItemId: String? = null,
    val isMatched: Boolean = false,
    val isFavorite: Boolean = false,
    val skipIntroSec: Int = 0,
    val skipOutroSec: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "media_files",
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["mediaItemId"]),
        Index(value = ["sourceId", "remotePath"], unique = true)
    ]
)
data class MediaFileEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val mediaItemId: String? = null,
    val remotePath: String,
    val fileName: String,
    val parentFolder: String = "",
    val fileSize: Long = 0L,
    val modifiedAt: Long = 0L,
    val fileKind: String = "VIDEO", // VIDEO, STRM
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeOverview: String? = null,
    val stillUrl: String? = null,
    val durationMs: Long = 0L,
    val externalItemId: String? = null,
    val directStreamUrl: String? = null,
    val headersJson: String? = null,
    val subtitlePathsJson: String = "[]",
    val techSpecsJson: String = "{}"
)

@Entity(
    tableName = "playback_progress",
    indices = [
        Index(value = ["mediaItemId"]),
        Index(value = ["updatedAt"])
    ]
)
data class PlaybackProgressEntity(
    @PrimaryKey val fileId: String,
    val mediaItemId: String,
    val positionMs: Long,
    val durationMs: Long,
    val isWatched: Boolean = false,
    val selectedAudioTrack: String? = null,
    val selectedSubtitleTrack: String? = null,
    val preferredEngine: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
