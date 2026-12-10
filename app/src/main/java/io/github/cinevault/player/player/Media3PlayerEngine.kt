package io.github.cinevault.player.player

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.NoSampleRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.mediacodec.DefaultMediaCodecAdapterFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.DefaultExtractorsFactory
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.HdrOutputMode
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.vfs.ExternalSubtitleRef
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.PlayableTarget
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.AssHandlerConfig
import io.github.peerless2012.ass.media.kt.withAssMkvSupport
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
class Media3PlayerEngine(
    private val context: Context,
    private val httpClient: OkHttpClient,
    initialExternalDisplaySurface: Boolean = false
) : PlayerEngine {

    override val engineType: ActiveEngineType = ActiveEngineType.MEDIA3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState(engine = ActiveEngineType.MEDIA3))
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _assHandler = MutableStateFlow<AssHandler?>(null)
    val assHandler: StateFlow<AssHandler?> = _assHandler.asStateFlow()

    private var player: ExoPlayer? = null
    private var activeAssHandler: AssHandler? = null
    private var attachedSurfaceView: SurfaceView? = null
    private var attachedSurfaceCallback: SurfaceHolder.Callback? = null
    private var pollJob: Job? = null
    private var currentTarget: PlayableTarget? = null
    private var currentSettings: AppSettings = AppSettings()

    @Volatile
    var isExternalDisplaySurface: Boolean = initialExternalDisplaySurface
        set(value) {
            field = value
            applyHdrHeadroomToSurfaceView(attachedSurfaceView)
        }

    @Volatile
    private var subtitleDelayMs: Long = 0L

    private data class TrackRef(val groupIndex: Int, val trackIndex: Int, val type: Int)
    private val trackRefMap = LinkedHashMap<String, TrackRef>()

    private fun shouldSuppressHdrPeakBrightness(): Boolean {
        return (currentSettings.preventHdrMaxBrightness ||
            currentSettings.hdrOutputMode == HdrOutputMode.TO_SDR.name) &&
            !isExternalDisplaySurface
    }

    override fun attachSurface(surfaceView: SurfaceView) {
        if (attachedSurfaceView !== surfaceView) {
            attachedSurfaceCallback?.let { cb ->
                attachedSurfaceView?.holder?.removeCallback(cb)
            }
            val cb = object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    applyHdrHeadroomToSurfaceView(surfaceView)
                }

                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                    applyHdrHeadroomToSurfaceView(surfaceView)
                }

                override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
            }
            attachedSurfaceCallback = cb
            surfaceView.holder.addCallback(cb)
        }
        attachedSurfaceView = surfaceView
        applyHdrHeadroomToSurfaceView(surfaceView)
        player?.setVideoSurfaceView(surfaceView)
    }

    override fun detachSurface() {
        attachedSurfaceCallback?.let { cb ->
            attachedSurfaceView?.holder?.removeCallback(cb)
        }
        attachedSurfaceCallback = null
        attachedSurfaceView?.let { player?.clearVideoSurfaceView(it) }
        attachedSurfaceView = null
    }

    private fun applyHdrHeadroomToSurfaceView(sv: SurfaceView?) {
        if (sv == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            applyHdrHeadroomApi34(sv, if (shouldSuppressHdrPeakBrightness()) 1.0f else 0.0f)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun applyHdrHeadroomApi34(sv: SurfaceView, desiredHeadroom: Float) {
        runCatching {
            val sc = sv.surfaceControl
            if (sc.isValid) {
                SurfaceControl.Transaction()
                    .setDesiredHdrHeadroom(sc, desiredHeadroom)
                    .apply()
            }
        }
    }

    override fun load(target: PlayableTarget, startPositionMs: Long, settings: AppSettings) {
        currentTarget = target
        currentSettings = settings
        releaseInternalPlayer()

        val customUserAgent = target.headers.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }

        val httpFactory = OkHttpDataSource.Factory(httpClient).apply {
            if (customUserAgent != null) {
                setUserAgent(customUserAgent)
            }
            if (target.headers.isNotEmpty()) {
                setDefaultRequestProperties(target.headers)
            }
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val minBufferMs = (settings.effectiveNetworkBufferSec * 1000).coerceIn(15_000, 45_000)
        val maxBufferMs = maxOf(minBufferMs * 2, (settings.effectiveCacheLimitMb * 900).coerceIn(60_000, 150_000))
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBufferMs, maxBufferMs, 1_500, 2_500)
            .build()

        // Native libass ASS/SSA subtitle handler (supports embedded MKV ASS + embedded TTF/OTF fonts + external .ass/.ssa)
        val handler = AssHandler(
            renderType = AssRenderType.OVERLAY_CANVAS,
            config = AssHandlerConfig(
                glyphSize = 10_000,
                cacheSize = 128,
                maxRenderPixels = 1920 * 1080
            )
        )
        val assSubtitleParserFactory = AssSubtitleParserFactory(handler)
        val extractorsFactory = DefaultExtractorsFactory()
            .withAssMkvSupport(assSubtitleParserFactory, handler)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setSubtitleParserFactory(assSubtitleParserFactory)

        val baseRenderersFactory = object : DefaultRenderersFactory(context) {
            private val customCodecAdapterFactory: MediaCodecAdapter.Factory =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ToneMapMediaCodecAdapterFactory(
                        delegate = DefaultMediaCodecAdapterFactory(context),
                        shouldSuppressHdrProvider = { shouldSuppressHdrPeakBrightness() }
                    )
                } else {
                    super.getCodecAdapterFactory()
                }

            override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory = customCodecAdapterFactory
        }.apply {
            setExtensionRendererMode(
                if (settings.effectiveHardwareDecoding) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                }
            )
            setEnableDecoderFallback(true)
        }
        val assRenderersFactory = DelayAwareAssRenderersFactory(
            assHandler = handler,
            renderersFactory = baseRenderersFactory,
            delayMsProvider = { subtitleDelayMs }
        )

        val exo = ExoPlayer.Builder(context, assRenderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
        handler.init(exo)
        activeAssHandler = handler
        _assHandler.value = handler

        val preferredAudioCode = when (settings.preferredAudioLanguage) {
            "自动" -> null
            "English" -> "en"
            "日本語" -> "ja"
            else -> "zh"
        }
        val preferredSubCode = when (settings.preferredSubLanguage) {
            "简体中文" -> "zh"
            "English" -> "en"
            else -> null
        }
        val disableTextInitially = (settings.preferredSubLanguage == "关闭" || !settings.autoLoadEmbeddedSub) && target.subtitles.isEmpty()
        val trackParamsBuilder = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, disableTextInitially)
        if (preferredAudioCode != null) {
            trackParamsBuilder.setPreferredAudioLanguages(preferredAudioCode)
        }
        if (preferredSubCode != null) {
            trackParamsBuilder.setPreferredTextLanguages(preferredSubCode)
        }
        exo.trackSelectionParameters = trackParamsBuilder.build()

        val initialSpeed = (if (settings.rememberPlaybackSpeed) settings.lastPlaybackSpeed else settings.defaultPlaybackSpeed)
            .coerceIn(0.25f, 4.0f)
        exo.playbackParameters = PlaybackParameters(initialSpeed)

        exo.addListener(playerListener)
        attachedSurfaceView?.let { sv ->
            applyHdrHeadroomToSurfaceView(sv)
            exo.setVideoSurfaceView(sv)
        }

        val mediaItem = buildMediaItem(target)
        exo.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
        exo.prepare()
        exo.playWhenReady = true
        player = exo

        val initialAspect = settings.effectiveAspectMode(isExternalDisplaySurface)
        val initialScale = settings.effectiveVideoScale(isExternalDisplaySurface)
        _state.update {
            it.copy(
                engine = ActiveEngineType.MEDIA3,
                isBuffering = true,
                isEnded = false,
                isAssSubtitleActive = false,
                activeSubtitleText = "",
                errorMessage = null,
                speed = initialSpeed,
                aspectMode = initialAspect,
                videoScale = initialScale,
                positionMs = startPositionMs.coerceAtLeast(0L)
            )
        }
        startPolling()
    }

    private fun buildMediaItem(target: PlayableTarget): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(target.url))
        val subConfigs = target.subtitles.mapIndexedNotNull { index, sub ->
            runCatching {
                val resolvedMime = sub.mimeType
                    .takeIf { it.isNotBlank() && it != "application/octet-stream" }
                    ?: MediaExtensions.mimeTypeFor(sub.label)
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.pathOrUri))
                    .setId("ext_sub_$index")
                    .setMimeType(resolvedMime)
                    .setLabel(sub.label)
                    .setLanguage(sub.language ?: "zh")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            }.getOrNull()
        }
        if (subConfigs.isNotEmpty()) {
            builder.setSubtitleConfigurations(subConfigs)
        }
        return builder.build()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update { s ->
                s.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    isEnded = playbackState == Player.STATE_ENDED,
                    durationMs = player?.duration?.takeIf { it != C.TIME_UNSET } ?: s.durationMs
                )
            }
            updateStats()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _state.update {
                it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
            }
            updateStats()
        }

        override fun onTracksChanged(tracks: Tracks) {
            rebuildTracks(tracks)
            updateStats()
        }

        override fun onCues(cueGroup: CueGroup) {
            if (_state.value.isAssSubtitleActive) {
                if (_state.value.activeSubtitleText.isNotEmpty()) {
                    _state.update { it.copy(activeSubtitleText = "") }
                }
                return
            }
            val text = cueGroup.cues
                .mapNotNull { it.text?.toString()?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            _state.update { it.copy(activeSubtitleText = text) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "Media3 播放异常 (${error.errorCodeName}): ${error.localizedMessage ?: "解码失败"}"
                )
            }
        }
    }

    private fun rebuildTracks(tracks: Tracks) {
        trackRefMap.clear()
        val audioList = mutableListOf<TrackItem>()
        val subList = mutableListOf<TrackItem>()
        var hasSelectedAss = false

        tracks.groups.forEachIndexed { groupIdx, group ->
            val type = group.type
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_TEXT) return@forEachIndexed
            for (i in 0 until group.length) {
                val fmt = group.getTrackFormat(i)
                val id = "${type}_${groupIdx}_$i"
                trackRefMap[id] = TrackRef(groupIdx, i, type)
                val isSelected = group.isTrackSelected(i)
                val isAssTrack = fmt.sampleMimeType == MimeTypes.TEXT_SSA || fmt.codecs == MimeTypes.TEXT_SSA
                if (type == C.TRACK_TYPE_TEXT && isSelected && isAssTrack) {
                    hasSelectedAss = true
                }
                val lang = fmt.language?.uppercase()
                val codecDisplay = if (isAssTrack) "ASS/SSA (libass)" else fmt.codecs ?: fmt.sampleMimeType?.substringAfter('/')
                val label = fmt.label?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(lang, codecDisplay)
                        .joinToString(" · ")
                        .ifBlank { if (type == C.TRACK_TYPE_AUDIO) "音轨 ${audioList.size + 1}" else "字幕 ${subList.size + 1}" }
                val item = TrackItem(
                    id = id,
                    title = label,
                    language = lang,
                    codec = codecDisplay,
                    isSelected = isSelected,
                    isExternal = fmt.id?.contains("ext_sub_") == true
                )
                if (type == C.TRACK_TYPE_AUDIO) audioList += item else subList += item
            }
        }
        _state.update {
            it.copy(
                audioTracks = audioList,
                subtitleTracks = subList,
                isAssSubtitleActive = hasSelectedAss,
                activeSubtitleText = if (hasSelectedAss || subList.none { sub -> sub.isSelected }) "" else it.activeSubtitleText
            )
        }
    }

    private fun updateStats() {
        val exo = player ?: return
        val vFmt = exo.videoFormat
        val aFmt = exo.audioFormat
        val res = if (vFmt != null && vFmt.width > 0) "${vFmt.width}×${vFmt.height}" else "-"
        val fps = if (vFmt != null && vFmt.frameRate > 0f) "%.2f fps".format(vFmt.frameRate) else "-"
        val vCodec = vFmt?.sampleMimeType?.substringAfter('/')?.uppercase() ?: "-"
        val aCodec = aFmt?.sampleMimeType?.substringAfter('/')?.uppercase() ?: "-"
        val bufSec = ((exo.bufferedPosition - exo.currentPosition).coerceAtLeast(0L) / 1000L)
        val subEngine = when {
            _state.value.isAssSubtitleActive -> "libass (ASS 特效)"
            _state.value.subtitleTracks.any { it.isSelected } -> "Media3 文本字幕"
            else -> "libass 就绪"
        }
        _state.update {
            it.copy(
                stats = PlayerStats(
                    engine = ActiveEngineType.MEDIA3,
                    videoCodec = vCodec,
                    resolution = res,
                    fps = fps,
                    audioCodec = aCodec,
                    hwDecoder = if (currentSettings.effectiveHardwareDecoding) "MediaCodec + FFmpeg" else "FFmpeg 优先",
                    subtitleRenderer = subEngine,
                    cacheInfo = "已缓冲 ${bufSec}s"
                )
            )
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val exo = player
                if (exo != null) {
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    val dur = exo.duration.takeIf { it != C.TIME_UNSET } ?: _state.value.durationMs
                    val buf = exo.bufferedPosition.coerceAtLeast(pos)
                    _state.update {
                        it.copy(positionMs = pos, durationMs = dur, bufferedPositionMs = buf)
                    }
                    updateStats()
                }
                delay(250L)
            }
        }
    }

    override fun play() {
        player?.play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    override fun seekTo(positionMs: Long) {
        val exo = player ?: return
        val max = exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, max)
        exo.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    override fun seekBy(deltaMs: Long) {
        val current = player?.currentPosition ?: _state.value.positionMs
        seekTo(current + deltaMs)
    }

    override fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        player?.playbackParameters = PlaybackParameters(clamped)
        _state.update { it.copy(speed = clamped) }
    }

    override fun setAspectMode(mode: AspectMode) {
        _state.update { it.copy(aspectMode = mode) }
    }

    override fun setVideoScale(scale: Float) {
        _state.update { it.copy(videoScale = scale.coerceIn(0.50f, 1.50f)) }
    }

    override fun selectAudioTrack(trackId: String) {
        val exo = player ?: return
        val ref = trackRefMap[trackId] ?: return
        val group = exo.currentTracks.groups.getOrNull(ref.groupIndex)?.mediaTrackGroup ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group, listOf(ref.trackIndex)))
            .build()
    }

    override fun selectSubtitleTrack(trackId: String?) {
        val exo = player ?: return
        if (trackId == null) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            _state.update { it.copy(activeSubtitleText = "", isAssSubtitleActive = false) }
            return
        }
        val ref = trackRefMap[trackId] ?: return
        val group = exo.currentTracks.groups.getOrNull(ref.groupIndex)?.mediaTrackGroup ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group, listOf(ref.trackIndex)))
            .build()
    }

    override fun addExternalSubtitle(uri: String, displayName: String?) {
        val target = currentTarget ?: return
        val pos = player?.currentPosition ?: _state.value.positionMs
        val name = displayName?.takeIf { it.isNotBlank() }
            ?: uri.substringAfterLast('/').substringBefore('?').ifBlank { "外挂字幕" }
        val newSub = ExternalSubtitleRef(
            label = name,
            pathOrUri = uri,
            mimeType = MediaExtensions.mimeTypeFor(name)
        )
        load(target.copy(subtitles = target.subtitles + newSub), pos, currentSettings)
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        subtitleDelayMs = delayMs
        _state.update { it.copy(subtitleDelayMs = delayMs) }
        val exo = player
        val ass = activeAssHandler
        if (exo != null && ass != null && _state.value.isAssSubtitleActive) {
            val shiftedUs = (exo.currentPosition - delayMs).coerceAtLeast(0L) * 1_000L
            ass.videoTimeCallback?.invoke(shiftedUs)
        }
    }

    override fun setSubtitleStyle(style: SubtitleStyleConfig) {
        // Applied directly in Compose SubtitleOverlay for SRT/VTT; ASS uses native embedded script styles
    }

    override fun setAudioDelayMs(delayMs: Long) {
        _state.update { it.copy(audioDelayMs = delayMs) }
    }

    override fun setColorConfig(config: VideoColorConfig) {
        _state.update { it.copy(colorConfig = config) }
    }

    private fun releaseInternalPlayer() {
        pollJob?.cancel()
        pollJob = null
        _assHandler.value = null
        val oldPlayer = player
        val oldAss = activeAssHandler
        player = null
        activeAssHandler = null
        if (oldPlayer != null) {
            oldPlayer.removeListener(playerListener)
            if (oldAss != null) {
                oldPlayer.removeListener(oldAss)
            }
            oldPlayer.release()
        }
        runCatching { oldAss?.release() }
    }

    override fun release() {
        attachedSurfaceCallback?.let { cb ->
            attachedSurfaceView?.holder?.removeCallback(cb)
        }
        attachedSurfaceCallback = null
        attachedSurfaceView = null
        releaseInternalPlayer()
        scope.cancel()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class ToneMapMediaCodecAdapterFactory(
        private val delegate: MediaCodecAdapter.Factory,
        private val shouldSuppressHdrProvider: () -> Boolean
    ) : MediaCodecAdapter.Factory {
        override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
            if (shouldSuppressHdrProvider() &&
                configuration.surface != null &&
                configuration.format.sampleMimeType?.startsWith("video/") == true
            ) {
                val colorTransfer = configuration.format.colorInfo?.colorTransfer
                val mediaFmtTransfer = if (configuration.mediaFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                    runCatching { configuration.mediaFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER) }.getOrDefault(0)
                } else {
                    0
                }
                val isHdrTransfer = colorTransfer == C.COLOR_TRANSFER_ST2084 ||
                    colorTransfer == C.COLOR_TRANSFER_HLG ||
                    ColorInfo.isTransferHdr(configuration.format.colorInfo) ||
                    mediaFmtTransfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                    mediaFmtTransfer == MediaFormat.COLOR_TRANSFER_HLG

                if (isHdrTransfer) {
                    return try {
                        val clonedMediaFormat = MediaFormat(configuration.mediaFormat).apply {
                            setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                        }
                        val modifiedConfig = MediaCodecAdapter.Configuration.createForVideoDecoding(
                            configuration.codecInfo,
                            clonedMediaFormat,
                            configuration.format,
                            configuration.surface,
                            configuration.crypto
                        )
                        delegate.createAdapter(modifiedConfig)
                    } catch (_: Throwable) {
                        delegate.createAdapter(configuration)
                    }
                }
            }
            return delegate.createAdapter(configuration)
        }
    }

    private class DelayAwareAssRenderer(
        private val assHandler: AssHandler,
        private val delayMsProvider: () -> Long
    ) : NoSampleRenderer() {
        override fun getName(): String = "DelayAwareAssRenderer"

        override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
            val mediaTimeUs = positionUs - 1_000_000_000_000L
            assHandler.videoTime = (mediaTimeUs - delayMsProvider() * 1_000L).coerceAtLeast(0L)
        }
    }

    private class DelayAwareAssRenderersFactory(
        private val assHandler: AssHandler,
        private val renderersFactory: RenderersFactory,
        private val delayMsProvider: () -> Long
    ) : RenderersFactory {
        override fun createRenderers(
            eventHandler: Handler,
            videoRendererEventListener: VideoRendererEventListener,
            audioRendererEventListener: AudioRendererEventListener,
            textRendererOutput: TextOutput,
            metadataRendererOutput: MetadataOutput
        ): Array<Renderer> {
            val renderers = renderersFactory.createRenderers(
                eventHandler,
                videoRendererEventListener,
                audioRendererEventListener,
                textRendererOutput,
                metadataRendererOutput
            )
            return (renderers.toMutableList() + DelayAwareAssRenderer(assHandler, delayMsProvider)).toTypedArray()
        }

        override fun createSecondaryRenderer(
            renderer: Renderer,
            eventHandler: Handler,
            videoRendererEventListener: VideoRendererEventListener,
            audioRendererEventListener: AudioRendererEventListener,
            textRendererOutput: TextOutput,
            metadataRendererOutput: MetadataOutput
        ): Renderer? {
            return renderersFactory.createSecondaryRenderer(
                renderer,
                eventHandler,
                videoRendererEventListener,
                audioRendererEventListener,
                textRendererOutput,
                metadataRendererOutput
            )
        }
    }
}
