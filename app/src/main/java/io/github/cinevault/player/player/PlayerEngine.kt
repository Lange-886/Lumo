package io.github.cinevault.player.player

import android.view.SurfaceView
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.vfs.PlayableTarget
import kotlinx.coroutines.flow.StateFlow

enum class ActiveEngineType(val badge: String, val displayName: String) {
    MEDIA3("Media3", "Media3 (ExoPlayer + libass + FFmpeg)"),
    MPV("MPV", "libmpv (FFmpeg + libass)")
}

data class TrackItem(
    val id: String,
    val title: String,
    val language: String? = null,
    val codec: String? = null,
    val isSelected: Boolean = false,
    val isExternal: Boolean = false
)

data class VideoColorConfig(
    val brightness: Int = 0, // -50..50
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0
) {
    val isDefault: Boolean
        get() = brightness == 0 && contrast == 0 && saturation == 0 && gamma == 0
}

data class PlayerStats(
    val engine: ActiveEngineType = ActiveEngineType.MEDIA3,
    val videoCodec: String = "-",
    val resolution: String = "-",
    val fps: String = "-",
    val audioCodec: String = "-",
    val hwDecoder: String = "-",
    val subtitleRenderer: String = "-",
    val cacheInfo: String = "-"
)

data class PlaybackState(
    val engine: ActiveEngineType = ActiveEngineType.MEDIA3,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val speed: Float = 1.0f,
    val aspectMode: AspectMode = AspectMode.FIT,
    val videoScale: Float = 1.0f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioTracks: List<TrackItem> = emptyList(),
    val subtitleTracks: List<TrackItem> = emptyList(),
    val activeSubtitleText: String = "",
    val isAssSubtitleActive: Boolean = false,
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Long = 0L,
    val colorConfig: VideoColorConfig = VideoColorConfig(),
    val stats: PlayerStats = PlayerStats(),
    val errorMessage: String? = null
)

interface PlayerEngine {
    val engineType: ActiveEngineType
    val state: StateFlow<PlaybackState>

    fun attachSurface(surfaceView: SurfaceView)
    fun detachSurface()
    fun load(target: PlayableTarget, startPositionMs: Long, settings: AppSettings)
    fun play()
    fun pause()
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun setSpeed(speed: Float)
    fun setAspectMode(mode: AspectMode)
    fun setVideoScale(scale: Float)
    fun selectAudioTrack(trackId: String)
    fun selectSubtitleTrack(trackId: String?)
    fun addExternalSubtitle(uri: String, displayName: String? = null)
    fun setSubtitleDelayMs(delayMs: Long)
    fun setSubtitleStyle(style: SubtitleStyleConfig)
    fun setAudioDelayMs(delayMs: Long)
    fun setColorConfig(config: VideoColorConfig)
    fun release()
}
