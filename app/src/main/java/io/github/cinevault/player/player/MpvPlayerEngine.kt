package io.github.cinevault.player.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.SurfaceHolder
import android.view.SurfaceView
import dev.jdtech.mpv.MPVLib
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.model.SubtitleVisualStyle
import io.github.cinevault.player.data.proxy.LocalStreamProxyServer
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.PlayableTarget
import io.github.cinevault.player.data.vfs.SeekableStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.math.ln
import kotlin.math.roundToInt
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

/**
 * Secondary playback engine powered by native libmpv (dev.jdtech.mpv:libmpv).
 * Delivers native libass complex ASS/SSA subtitle rendering, real-time color grading,
 * HDR tone mapping, arbitrary container compatibility, and audio/subtitle offset tuning.
 */
class MpvPlayerEngine(
    private val context: Context,
    private val proxyServer: LocalStreamProxyServer
) : PlayerEngine, MPVLib.EventObserver {

    override val engineType: ActiveEngineType = ActiveEngineType.MPV

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState(engine = ActiveEngineType.MPV))
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    @Volatile
    private var mpv: MPVLib? = null
    private var initialized = false
    private var surfaceAttached = false
    private var surfaceView: SurfaceView? = null
    private var surfaceCallback: SurfaceHolder.Callback? = null
    private var pendingTarget: Triple<PlayableTarget, Long, AppSettings>? = null
    private var hasLoadedPending = false
    private var sawStartFileSinceLoad = false
    private var sawFileLoadedSinceLoad = false
    private var statsJob: Job? = null
    private var currentAspectMode: AspectMode = AspectMode.FIT
    private var currentVideoScale: Float = 1.0f
    private var currentSubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig()

    @Volatile
    var isExternalDisplaySurface: Boolean = false

    override fun attachSurface(surfaceView: SurfaceView) {
        detachSurface()
        this.surfaceView = surfaceView
        val cb = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                val surface = holder.surface ?: return
                if (!surface.isValid) return
                val pending = pendingTarget
                if (!initialized && pending != null) {
                    ensureInitialized(pending.third)
                }
                val instance = mpv ?: return
                runCatching {
                    instance.attachSurface(surface)
                    surfaceAttached = true
                    if (surfaceView.width > 0 && surfaceView.height > 0) {
                        instance.setPropertyString("android-surface-size", "${surfaceView.width}x${surfaceView.height}")
                    }
                    instance.setOptionString("force-window", "yes")
                    instance.setPropertyString("vo", "gpu")
                    instance.setPropertyString("vid", "auto")
                }
                if (pending != null && !hasLoadedPending) {
                    loadInternal(pending.first, pending.second, pending.third)
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                val instance = mpv ?: return
                if (!initialized || width <= 0 || height <= 0) return
                runCatching {
                    instance.setPropertyString("android-surface-size", "${width}x${height}")
                }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                surfaceAttached = false
                val instance = mpv ?: return
                if (!initialized) return
                runCatching {
                    instance.setPropertyString("vo", "null")
                    instance.setOptionString("force-window", "no")
                    instance.detachSurface()
                }
            }
        }
        surfaceCallback = cb
        surfaceView.holder.addCallback(cb)
        if (surfaceView.holder.surface?.isValid == true && surfaceView.width > 0 && surfaceView.height > 0) {
            cb.surfaceCreated(surfaceView.holder)
        }
    }

    override fun detachSurface() {
        surfaceCallback?.let { cb ->
            surfaceView?.holder?.removeCallback(cb)
        }
        surfaceCallback = null
        surfaceAttached = false
        val instance = mpv
        if (instance != null && initialized) {
            runCatching {
                instance.setPropertyString("vo", "null")
                instance.detachSurface()
            }
        }
        surfaceView = null
    }

    private fun ensureInitialized(settings: AppSettings) {
        if (initialized && mpv != null) return
        val instance = MPVLib.create(context.applicationContext)
            ?: error("libmpv 初始化失败")
        mpv = instance

        instance.setOptionString("profile", "fast")
        instance.setOptionString("vo", "null")
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("gpu-api", "opengl")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", if (settings.effectiveHardwareDecoding) "mediacodec-copy" else "no")
        instance.setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
        instance.setOptionString("ao", "audiotrack,opensles")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("sub-auto", "fuzzy")
        instance.setOptionString("sub-codepage", settings.subtitleStyle.encoding.ifBlank { "auto" })
        val alang = when (settings.preferredAudioLanguage) {
            "自动" -> ""
            "English" -> "en,eng"
            "日本語" -> "ja,jpn"
            else -> "zh,chi,zho,cmn,chs"
        }
        if (alang.isNotEmpty()) {
            instance.setOptionString("alang", alang)
        }
        val slang = when (settings.preferredSubLanguage) {
            "简体中文" -> "zh,chi,zho,chs,sc"
            "English" -> "en,eng"
            else -> ""
        }
        if (slang.isNotEmpty()) {
            instance.setOptionString("slang", slang)
        }
        if (!settings.autoLoadEmbeddedSub || settings.preferredSubLanguage == "关闭") {
            instance.setOptionString("sid", "no")
        }
        instance.setOptionString("tls-verify", "no")
        instance.setOptionString("cache", "yes")
        instance.setOptionString("cache-secs", "${settings.effectiveNetworkBufferSec}")
        val maxMb = settings.effectiveCacheLimitMb.coerceIn(16, 256)
        instance.setOptionString("demuxer-max-bytes", "${maxMb}MiB")
        instance.setOptionString("demuxer-max-back-bytes", "${(maxMb / 2).coerceIn(8, 128)}MiB")
        if (settings.hdrOutputMode == io.github.cinevault.player.data.model.HdrOutputMode.TO_SDR.name ||
            settings.mpvToneMapping ||
            settings.preventHdrMaxBrightness
        ) {
            instance.setOptionString("tone-mapping", "bt.2390")
            if (settings.hdrOutputMode == io.github.cinevault.player.data.model.HdrOutputMode.TO_SDR.name ||
                settings.preventHdrMaxBrightness
            ) {
                instance.setOptionString("target-peak", "203")
            }
        }

        instance.init()
        initialized = true

        instance.addObserver(this)
        instance.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("demuxer-cache-time", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("track-list/count", MPVLib.MpvFormat.MPV_FORMAT_INT64)

        val sv = surfaceView
        val holder = sv?.holder
        if (holder != null && holder.surface?.isValid == true) {
            instance.attachSurface(holder.surface)
            surfaceAttached = true
            if (sv.width > 0 && sv.height > 0) {
                instance.setPropertyString("android-surface-size", "${sv.width}x${sv.height}")
            }
            instance.setOptionString("force-window", "yes")
            instance.setPropertyString("vo", "gpu")
        }
    }

    override fun load(target: PlayableTarget, startPositionMs: Long, settings: AppSettings) {
        pendingTarget = Triple(target, startPositionMs, settings)
        hasLoadedPending = false
        runCatching {
            ensureInitialized(settings)
            if (surfaceAttached) {
                loadInternal(target, startPositionMs, settings)
            } else {
                // Wait for SurfaceHolder.Callback.surfaceCreated to attach Android Surface before opening vo=gpu
                _state.update {
                    it.copy(
                        engine = ActiveEngineType.MPV,
                        isBuffering = true,
                        isEnded = false,
                        errorMessage = null,
                        positionMs = startPositionMs.coerceAtLeast(0L)
                    )
                }
            }
        }.onFailure { ex ->
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "libmpv 启动失败: ${ex.localizedMessage ?: ex.javaClass.simpleName}"
                )
            }
        }
    }

    private fun loadInternal(target: PlayableTarget, startPositionMs: Long, settings: AppSettings) {
        val instance = mpv ?: return
        hasLoadedPending = true
        runCatching {
            val userAgent = target.headers.entries
                .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                ?.value
                ?.takeIf { it.isNotBlank() }
            if (userAgent != null) {
                instance.setOptionString("user-agent", userAgent)
                runCatching { instance.setPropertyString("user-agent", userAgent) }
            }

            val referer = target.headers.entries
                .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
                ?.value
                .orEmpty()
            instance.setOptionString("referrer", referer)
            runCatching { instance.setPropertyString("referrer", referer) }

            val formattedHeaders = formatMpvHeaderFields(target.headers)
            instance.setOptionString("http-header-fields", formattedHeaders)
            runCatching { instance.setPropertyString("http-header-fields", formattedHeaders) }

            if (startPositionMs > 1000L) {
                instance.setOptionString("start", "%.3f".format(startPositionMs / 1000.0))
            } else {
                instance.setOptionString("start", "0")
            }

            val activeSubStyle = settings.effectiveSubtitleStyle(isExternalDisplaySurface)
            currentSubtitleStyle = activeSubStyle
            applySubtitleStyleInternal(instance, activeSubStyle)
            val initialSpeed = (if (settings.rememberPlaybackSpeed) settings.lastPlaybackSpeed else settings.defaultPlaybackSpeed)
                .coerceIn(0.25f, 4.0f)
            instance.setPropertyDouble("speed", initialSpeed.toDouble())
            val initialAspect = settings.effectiveAspectMode(isExternalDisplaySurface)
            val initialScale = settings.effectiveVideoScale(isExternalDisplaySurface)
            currentAspectMode = initialAspect
            currentVideoScale = initialScale
            applyVideoGeometryInternal(instance, initialAspect, initialScale)
            instance.setPropertyString("vo", "gpu")
            instance.setPropertyString("vid", "auto")

            val resolvedUrl = resolveContentUriIfNeeded(target.url)
            _state.update {
                it.copy(
                    engine = ActiveEngineType.MPV,
                    isBuffering = true,
                    isEnded = false,
                    errorMessage = null,
                    speed = initialSpeed,
                    aspectMode = initialAspect,
                    videoScale = initialScale,
                    positionMs = startPositionMs.coerceAtLeast(0L)
                )
            }

            sawStartFileSinceLoad = false
            sawFileLoadedSinceLoad = false
            instance.command(arrayOf("loadfile", resolvedUrl, "replace"))
            instance.setPropertyBoolean("pause", false)

            target.subtitles.forEach { sub ->
                val subUrl = resolveContentUriIfNeeded(sub.pathOrUri)
                instance.command(arrayOf("sub-add", subUrl, "auto", sub.label))
            }
            startStatsPolling()
        }.onFailure { ex ->
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "libmpv 加载失败: ${ex.localizedMessage ?: ex.javaClass.simpleName}"
                )
            }
        }
    }

    /**
     * Bridges Android content:// URIs into our local HTTP Range proxy so libmpv
     * can seek smoothly across SAF / MediaStore files without JNI fd limitations.
     */
    private fun resolveContentUriIfNeeded(url: String): String {
        if (!url.startsWith("content://")) return url
        val uri = Uri.parse(url)
        return proxyServer.registerStream {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: error("无法打开本地内容描述符: $url")
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val size = pfd.statSize.takeIf { it > 0L }
                ?: runCatching { channel.size() }.getOrNull()?.takeIf { it > 0L }
                ?: runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                    }
                }.getOrNull()?.takeIf { it > 0L }
                ?: run {
                    runCatching { channel.close() }
                    runCatching { pfd.close() }
                    error("无法获取外接存储视频流大小: $url")
                }
            val mime = context.contentResolver.getType(uri) ?: MediaExtensions.mimeTypeFor(url)
            object : SeekableStream {
                override val size: Long = size
                override val contentType: String = mime
                private val lock = Any()

                override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
                    synchronized(lock) {
                        if (offset >= size) return -1
                        val read = channel.read(ByteBuffer.wrap(buffer, bufferOffset, length), offset)
                        return if (read <= 0) -1 else read
                    }
                }

                override fun close() {
                    synchronized(lock) {
                        runCatching { channel.close() }
                        runCatching { pfd.close() }
                    }
                }
            }
        }
    }

    override fun eventProperty(property: String) = Unit

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> _state.update { it.copy(videoWidth = value.toInt()) }
            "video-params/h" -> _state.update { it.copy(videoHeight = value.toInt()) }
            "track-list/count" -> scope.launch { refreshTracks() }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> _state.update { it.copy(positionMs = (value * 1000.0).toLong().coerceAtLeast(0L)) }
            "duration" -> _state.update { it.copy(durationMs = (value * 1000.0).toLong().coerceAtLeast(0L)) }
            "demuxer-cache-time" -> _state.update { it.copy(bufferedPositionMs = (value * 1000.0).toLong().coerceAtLeast(0L)) }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> _state.update { it.copy(isPlaying = !value) }
            "paused-for-cache" -> _state.update { it.copy(isBuffering = value) }
            "eof-reached" -> _state.update { it.copy(isEnded = value, isPlaying = if (value) false else it.isPlaying) }
        }
    }

    override fun eventProperty(property: String, value: String) = Unit

    override fun event(eventId: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                sawStartFileSinceLoad = true
            }
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                sawFileLoadedSinceLoad = true
                _state.update { it.copy(isBuffering = false, errorMessage = null) }
                scope.launch {
                    refreshTracks()
                    refreshStats()
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                if (hasLoadedPending && sawStartFileSinceLoad && !sawFileLoadedSinceLoad) {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            errorMessage = "libmpv 无法打开视频流或远端直链已过期"
                        )
                    }
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                _state.update { it.copy(isBuffering = false) }
            }
        }
    }

    private fun refreshTracks() {
        val instance = mpv ?: return
        if (!initialized) return
        runCatching {
            val count = instance.getPropertyInt("track-list/count") ?: 0
            val audio = mutableListOf<TrackItem>()
            val subs = mutableListOf<TrackItem>()
            for (i in 0 until count) {
                val type = instance.getPropertyString("track-list/$i/type") ?: continue
                val id = instance.getPropertyInt("track-list/$i/id")?.toString() ?: continue
                val title = instance.getPropertyString("track-list/$i/title")
                val lang = instance.getPropertyString("track-list/$i/lang")?.uppercase()
                val codec = instance.getPropertyString("track-list/$i/codec")?.uppercase()
                val selected = instance.getPropertyBoolean("track-list/$i/selected") ?: false
                val external = instance.getPropertyBoolean("track-list/$i/external") ?: false

                val display = title?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(lang, codec).joinToString(" · ")
                        .ifBlank { if (type == "audio") "音轨 #$id" else "字幕 #$id" }

                val item = TrackItem(
                    id = id,
                    title = display,
                    language = lang,
                    codec = codec,
                    isSelected = selected,
                    isExternal = external
                )
                when (type) {
                    "audio" -> audio += item
                    "sub" -> subs += item
                }
            }
            val hasSelectedAss = subs.any { it.isSelected && (it.codec == "ASS" || it.codec == "SSA") }
            _state.update { it.copy(audioTracks = audio, subtitleTracks = subs, isAssSubtitleActive = hasSelectedAss) }
        }
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                refreshStats()
                delay(1000L)
            }
        }
    }

    private fun refreshStats() {
        val instance = mpv ?: return
        if (!initialized) return
        runCatching {
            val w = instance.getPropertyInt("video-params/w") ?: 0
            val h = instance.getPropertyInt("video-params/h") ?: 0
            val vCodec = instance.getPropertyString("video-codec")?.substringBefore(' ')?.uppercase() ?: "-"
            val aCodec = instance.getPropertyString("audio-codec-name")?.uppercase() ?: "-"
            val fps = instance.getPropertyDouble("estimated-vf-fps")?.let { "%.2f fps".format(it) } ?: "-"
            val hw = instance.getPropertyString("hwdec-current")?.takeIf { it.isNotBlank() } ?: "软件解码"
            val speed = instance.getPropertyDouble("cache-speed")?.let { bytes ->
                if (bytes > 1024 * 1024) "%.1f MB/s".format(bytes / (1024.0 * 1024.0))
                else "%.0f KB/s".format(bytes / 1024.0)
            } ?: "-"

            _state.update {
                it.copy(
                    stats = PlayerStats(
                        engine = ActiveEngineType.MPV,
                        videoCodec = vCodec,
                        resolution = if (w > 0) "${w}×${h}" else "-",
                        fps = fps,
                        audioCodec = aCodec,
                        hwDecoder = hw,
                        subtitleRenderer = "libass (原生)",
                        cacheInfo = speed
                    )
                )
            }
        }
    }

    override fun play() {
        runCatching { mpv?.setPropertyBoolean("pause", false) }
    }

    override fun pause() {
        runCatching { mpv?.setPropertyBoolean("pause", true) }
    }

    override fun togglePlayPause() {
        val instance = mpv ?: return
        runCatching {
            val currentlyPaused = instance.getPropertyBoolean("pause") ?: false
            instance.setPropertyBoolean("pause", !currentlyPaused)
        }
    }

    override fun seekTo(positionMs: Long) {
        val sec = (positionMs.coerceAtLeast(0L) / 1000.0)
        runCatching { mpv?.command(arrayOf("seek", "%.3f".format(sec), "absolute")) }
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    override fun seekBy(deltaMs: Long) {
        val sec = deltaMs / 1000.0
        runCatching { mpv?.command(arrayOf("seek", "%.3f".format(sec), "relative")) }
    }

    override fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        runCatching { mpv?.setPropertyDouble("speed", clamped.toDouble()) }
        _state.update { it.copy(speed = clamped) }
    }

    override fun setAspectMode(mode: AspectMode) {
        currentAspectMode = mode
        val instance = mpv
        if (instance != null && initialized) {
            applyVideoGeometryInternal(instance, currentAspectMode, currentVideoScale)
        }
        _state.update { it.copy(aspectMode = mode) }
    }

    override fun setVideoScale(scale: Float) {
        val clamped = scale.coerceIn(0.50f, 1.50f)
        currentVideoScale = clamped
        val instance = mpv
        if (instance != null && initialized) {
            applyVideoGeometryInternal(instance, currentAspectMode, currentVideoScale)
        }
        _state.update { it.copy(videoScale = clamped) }
    }

    private fun applyVideoGeometryInternal(instance: MPVLib, mode: AspectMode, scale: Float) {
        runCatching {
            val zoom = computeMpvVideoZoom(mode, scale)
            instance.setPropertyDouble("video-zoom", zoom)
            when (mode) {
                AspectMode.FIT, AspectMode.ORIGINAL -> {
                    instance.setPropertyString("keepaspect", "yes")
                    instance.setPropertyString("video-aspect-override", "-1")
                    instance.setPropertyDouble("panscan", 0.0)
                }
                AspectMode.FILL -> {
                    instance.setPropertyString("keepaspect", "no")
                    instance.setPropertyString("video-aspect-override", "-1")
                    instance.setPropertyDouble("panscan", 0.0)
                }
                AspectMode.ZOOM -> {
                    instance.setPropertyString("keepaspect", "yes")
                    instance.setPropertyString("video-aspect-override", "-1")
                    instance.setPropertyDouble("panscan", 1.0)
                }
                AspectMode.RATIO_16_9 -> {
                    instance.setPropertyString("keepaspect", "yes")
                    instance.setPropertyDouble("panscan", 0.0)
                    instance.setPropertyString("video-aspect-override", "16:9")
                }
                AspectMode.RATIO_4_3 -> {
                    instance.setPropertyString("keepaspect", "yes")
                    instance.setPropertyDouble("panscan", 0.0)
                    instance.setPropertyString("video-aspect-override", "4:3")
                }
                AspectMode.RATIO_21_9 -> {
                    instance.setPropertyString("keepaspect", "yes")
                    instance.setPropertyDouble("panscan", 0.0)
                    instance.setPropertyString("video-aspect-override", "21:9")
                }
            }
        }
    }

    override fun selectAudioTrack(trackId: String) {
        runCatching {
            mpv?.setPropertyString("aid", trackId)
            refreshTracks()
        }
    }

    override fun selectSubtitleTrack(trackId: String?) {
        runCatching {
            mpv?.setPropertyString("sid", trackId ?: "no")
            refreshTracks()
        }
    }

    override fun addExternalSubtitle(uri: String, displayName: String?) {
        runCatching {
            val resolved = resolveContentUriIfNeeded(uri)
            val title = displayName?.takeIf { it.isNotBlank() }
            if (title != null) {
                mpv?.command(arrayOf("sub-add", resolved, "select", title))
            } else {
                mpv?.command(arrayOf("sub-add", resolved, "select"))
            }
            refreshTracks()
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        runCatching { mpv?.setPropertyDouble("sub-delay", delayMs / 1000.0) }
        _state.update { it.copy(subtitleDelayMs = delayMs) }
    }

    override fun setSubtitleStyle(style: SubtitleStyleConfig) {
        currentSubtitleStyle = style
        val instance = mpv ?: return
        if (!initialized) return
        applySubtitleStyleInternal(instance, style)
    }

    private fun applySubtitleStyleInternal(instance: MPVLib, style: SubtitleStyleConfig) {
        runCatching {
            val scale = computeMpvSubScale(style.fontSizeSp)
            val pos = computeMpvSubPos(style.bottomPaddingDp)
            // Enable rendering subtitles into top/bottom letterbox black margins outside the video frame!
            instance.setPropertyBoolean("sub-use-margins", true)
            instance.setPropertyBoolean("sub-ass-force-margins", true)
            instance.setPropertyDouble("sub-scale", scale)
            instance.setPropertyInt("sub-pos", pos)
            instance.setPropertyString("sub-codepage", style.encoding.ifBlank { "auto" })

            val textRgb = (style.textColorArgb and 0xFFFFFFL).toString(16).padStart(6, '0')
            val alphaHex = (style.backgroundBoxAlpha.coerceIn(0f, 1f) * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
            when (SubtitleVisualStyle.fromString(style.visualStyle)) {
                SubtitleVisualStyle.CLASSIC -> {
                    instance.setPropertyString("sub-color", "#FF$textRgb")
                    instance.setPropertyDouble("sub-border-size", 1.2)
                    instance.setPropertyString("sub-border-color", "#88000000")
                    instance.setPropertyString("sub-back-color", "#${alphaHex}000000")
                }
                SubtitleVisualStyle.BLACK_STROKE -> {
                    instance.setPropertyString("sub-color", "#FF$textRgb")
                    instance.setPropertyDouble("sub-border-size", 3.4)
                    instance.setPropertyString("sub-border-color", "#FF000000")
                    instance.setPropertyString("sub-back-color", "#00000000")
                }
                SubtitleVisualStyle.WHITE_STROKE -> {
                    instance.setPropertyString("sub-color", "#FF101014")
                    instance.setPropertyDouble("sub-border-size", 3.4)
                    instance.setPropertyString("sub-border-color", "#FFFFFFFF")
                    instance.setPropertyString("sub-back-color", "#00000000")
                }
                SubtitleVisualStyle.PURE_BLACK -> {
                    instance.setPropertyString("sub-color", "#FF0B0B0E")
                    instance.setPropertyDouble("sub-border-size", 0.0)
                    val whiteAlpha = (style.backgroundBoxAlpha.coerceIn(0f, 1f) * 0.75f * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
                    instance.setPropertyString("sub-back-color", "#${whiteAlpha}FFFFFF")
                }
                SubtitleVisualStyle.WHITE_BOX -> {
                    instance.setPropertyString("sub-color", "#FF111116")
                    instance.setPropertyDouble("sub-border-size", 0.0)
                    val boxAlpha = (style.backgroundBoxAlpha.coerceAtLeast(0.78f) * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
                    instance.setPropertyString("sub-back-color", "#${boxAlpha}FFFFFF")
                }
                SubtitleVisualStyle.BORDER_BOX -> {
                    instance.setPropertyString("sub-color", "#FF$textRgb")
                    instance.setPropertyDouble("sub-border-size", 2.4)
                    instance.setPropertyString("sub-border-color", "#FFC8B4FA")
                    val boxAlpha = (style.backgroundBoxAlpha.coerceAtLeast(0.52f) * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
                    instance.setPropertyString("sub-back-color", "#${boxAlpha}14131A")
                }
            }
            instance.setPropertyBoolean("sub-bold", style.boldText)
        }
    }

    override fun setAudioDelayMs(delayMs: Long) {
        runCatching { mpv?.setPropertyDouble("audio-delay", delayMs / 1000.0) }
        _state.update { it.copy(audioDelayMs = delayMs) }
    }

    override fun setColorConfig(config: VideoColorConfig) {
        val instance = mpv
        if (instance != null && initialized) {
            runCatching {
                instance.setPropertyInt("brightness", config.brightness.coerceIn(-50, 50))
                instance.setPropertyInt("contrast", config.contrast.coerceIn(-50, 50))
                instance.setPropertyInt("saturation", config.saturation.coerceIn(-50, 50))
                instance.setPropertyInt("gamma", config.gamma.coerceIn(-50, 50))
            }
        }
        _state.update { it.copy(colorConfig = config) }
    }

    override fun release() {
        statsJob?.cancel()
        detachSurface()
        val instance = mpv
        if (instance != null && initialized) {
            runCatching {
                instance.removeObserver(this)
                instance.destroy()
            }
        }
        mpv = null
        initialized = false
        scope.cancel()
    }
}

internal fun computeMpvVideoZoom(mode: AspectMode, videoScale: Float): Double {
    val baseZoom = if (mode == AspectMode.ORIGINAL) -0.12 else 0.0
    val userZoom = ln(videoScale.coerceIn(0.50f, 1.50f).toDouble()) / ln(2.0)
    return baseZoom + userZoom
}

internal fun computeMpvSubScale(fontSizeSp: Float): Double =
    (fontSizeSp.coerceIn(8f, 72f) / 20f).coerceIn(0.35f, 4.5f).toDouble()

internal fun computeMpvSubPos(bottomPaddingDp: Float): Int {
    val posFrac = (bottomPaddingDp / 200f).coerceIn(0f, 1f)
    return ((1f - posFrac) * 100f).roundToInt().coerceIn(0, 100)
}

internal fun formatMpvHeaderFields(headers: Map<String, String>): String {
    val remaining = headers.entries.filter { (k, _) ->
        !k.equals("User-Agent", ignoreCase = true) && !k.equals("Referer", ignoreCase = true)
    }
    if (remaining.isEmpty()) return ""
    return remaining.joinToString("") { (k, v) ->
        val item = "$k: $v"
        val byteLen = item.toByteArray(Charsets.UTF_8).size
        "%$byteLen%$item"
    }
}
