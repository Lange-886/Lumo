package io.github.cinevault.player.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import io.github.cinevault.player.CineVaultApp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.local.PlaybackProgressEntity
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.EnginePreference
import io.github.cinevault.player.data.model.HdrOutputMode
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.PlayableTarget
import io.github.cinevault.player.ui.theme.CineVaultTheme
import io.github.peerless2012.ass.media.AssHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerSessionMeta(
    val title: String = "正在加载…",
    val subtitle: String = "",
    val fileId: String? = null,
    val mediaItemId: String? = null,
    val skipIntroSec: Int = 0,
    val skipOutroSec: Int = 0,
    val episodes: List<MediaFileEntity> = emptyList(),
    val currentEpisodeIndex: Int = -1,
    val resolvedUrl: String = "",
    val isNetworkSource: Boolean = false,
    val fallbackBanner: String? = null
)

class PlayerActivity : ComponentActivity() {

    private val container by lazy { (application as CineVaultApp).container }
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private var activeEngine: PlayerEngine? = null
    private var phoneSurfaceView: SurfaceView? = null
    private var externalSurfaceView: SurfaceView? = null
    private var activeSurfaceView: SurfaceView? = null
    private var currentTarget: PlayableTarget? = null
    private var currentFile: MediaFileEntity? = null
    private var currentSource: MediaSourceEntity? = null
    private var currentItem: MediaItemEntity? = null
    private var stateCollectJob: Job? = null
    private var assHandlerCollectJob: Job? = null
    private var progressSaveJob: Job? = null
    private var autoFallbackAttempted = false
    private var cloudLinkRefreshAttempted = false
    private var autoIntroSkippedForFile = false
    private var isPhoneFormFactor = true
    private var isScreenLocked = false
    private var isBrightnessDimmedForScreenOff = false
    private var savedWindowBrightnessBeforeScreenOff: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

    private val _playbackState = MutableStateFlow(PlaybackState())
    private val _sessionMeta = MutableStateFlow(PlayerSessionMeta())
    private val _media3AssHandler = MutableStateFlow<AssHandler?>(null)
    private val _isInPip = MutableStateFlow(false)
    private val _surfaceGeneration = MutableStateFlow(0)

    private val externalDisplayController by lazy {
        ExternalDisplayController(
            activityContext = this,
            autoOutputEnabledProvider = { container.settingsStore.settings.value.autoExternalDisplayOutput },
            onExternalSurfaceReady = { extSv ->
                externalSurfaceView = extSv
                rebindBestAvailableSurface()
            },
            onExternalSurfaceDestroyed = { extSv ->
                if (externalSurfaceView === extSv) {
                    externalSurfaceView = null
                }
                rebindBestAvailableSurface()
            },
            onExternalDisplayDisconnected = {
                syncPhoneScreenOffBrightness(false)
                syncOrientationLock()
                rebindBestAvailableSurface()
                syncActiveDisplayProfileToEngine(isExternal = false)
            },
            onStateChanged = { extState ->
                syncPhoneScreenOffBrightness(extState.isPhoneScreenOff)
                syncOrientationLock()
                rebindBestAvailableSurface()
                syncActiveDisplayProfileToEngine(isExternal = extState.isPresentationActive)
            },
            onBannerMessage = { msg ->
                _sessionMeta.update { it.copy(fallbackBanner = msg) }
            }
        )
    }

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val displayName = runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            activeEngine?.addExternalSubtitle(uri.toString(), displayName)
            Toast.makeText(this, "已加载外挂字幕${displayName?.let { "：$it" } ?: ""}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Keep system brightness (-1f) on entry so OLED panels never jump or lock to peak brightness!
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        applyWindowColorMode(container.settingsStore.settings.value)
        hideSystemBars()

        val initialWidthDp = resources.configuration.screenWidthDp
        isPhoneFormFactor = initialWidthDp < 600
        syncOrientationLock()
        externalDisplayController.start()

        setContent {
            val settings by container.settingsStore.settings.collectAsState()
            val playback by _playbackState.asStateFlow().collectAsState()
            val meta by _sessionMeta.asStateFlow().collectAsState()
            val assHandler by _media3AssHandler.asStateFlow().collectAsState()
            val inPip by _isInPip.asStateFlow().collectAsState()
            val surfaceGen by _surfaceGeneration.asStateFlow().collectAsState()
            val extDisplayState by externalDisplayController.state.collectAsState()

            CineVaultTheme(themeMode = settings.darkThemeMode) {
                PlayerScreen(
                    playbackState = playback,
                    sessionMeta = meta,
                    settings = settings,
                    media3AssHandler = assHandler,
                    isInPip = inPip,
                    surfaceGeneration = surfaceGen,
                    externalDisplayState = extDisplayState,
                    onSurfaceReady = { sv ->
                        phoneSurfaceView = sv
                        rebindBestAvailableSurface()
                    },
                    onSurfaceDestroyed = { sv ->
                        if (phoneSurfaceView === sv) {
                            phoneSurfaceView = null
                        }
                        rebindBestAvailableSurface()
                    },
                    onBack = { finish() },
                    onTogglePlayPause = { activeEngine?.togglePlayPause() },
                    onSeekTo = { pos -> activeEngine?.seekTo(pos) },
                    onSeekBy = { delta -> activeEngine?.seekBy(delta) },
                    onSetSpeed = { spd ->
                        activeEngine?.setSpeed(spd)
                        if (container.settingsStore.settings.value.rememberPlaybackSpeed) {
                            container.settingsStore.update { it.copy(lastPlaybackSpeed = spd) }
                        }
                    },
                    onSetAspectMode = { forExternal, mode ->
                        updateDisplayProfile(forExternal = forExternal, aspectMode = mode)
                    },
                    onSetVideoScale = { forExternal, scale ->
                        updateDisplayProfile(forExternal = forExternal, videoScale = scale)
                    },
                    onSwitchEngine = { targetEngine -> switchEngineAtCurrentPosition(targetEngine) },
                    onSelectAudio = { id -> activeEngine?.selectAudioTrack(id) },
                    onSelectSubtitle = { id -> activeEngine?.selectSubtitleTrack(id) },
                    onPickExternalSubtitle = { subtitlePicker.launch(arrayOf("*/*")) },
                    onSetSubtitleDelay = { ms -> activeEngine?.setSubtitleDelayMs(ms) },
                    onSetAudioDelay = { ms -> activeEngine?.setAudioDelayMs(ms) },
                    onUpdateSubtitleStyle = { forExternal, style ->
                        updateDisplayProfile(forExternal = forExternal, subtitleStyle = style)
                    },
                    onResetDisplayProfile = { forExternal ->
                        resetDisplayProfile(forExternal)
                    },
                    onSyncDisplayProfileToOther = { fromExternal ->
                        syncDisplayProfileToOther(fromExternal)
                    },
                    onUpdateColorConfig = { cfg -> activeEngine?.setColorConfig(cfg) },
                    onSelectEpisode = { file -> loadLibraryFile(file.id, file.mediaItemId, null) },
                    onSkipIntro = {
                        val introMs = meta.skipIntroSec * 1000L
                        if (introMs > 0L && _playbackState.value.positionMs < introMs) {
                            activeEngine?.seekTo(introMs)
                            _sessionMeta.update { it.copy(fallbackBanner = "已跳过片头 (${meta.skipIntroSec}s)") }
                        } else {
                            activeEngine?.seekBy(90_000L)
                            _sessionMeta.update { it.copy(fallbackBanner = "已快进跳过片头 (+90s)") }
                        }
                    },
                    onEnterPip = { enterPipIfSupported() },
                    onOpenExternalPlayer = { launchExternalPlayer() },
                    onAdjustBrightness = { delta -> adjustWindowBrightness(delta) },
                    onAdjustVolume = { delta -> adjustMediaVolume(delta) },
                    currentBrightnessProvider = { getWindowBrightness() },
                    currentVolumeProvider = { getMediaVolumeFraction() },
                    onDismissFallbackBanner = { _sessionMeta.update { it.copy(fallbackBanner = null) } },
                    onSelectExternalDisplay = { displayId ->
                        externalDisplayController.selectExternalDisplay(displayId)
                    },
                    onSwitchToMirrorMode = {
                        externalDisplayController.switchToMirrorMode()
                    },
                    onSetPhoneScreenOff = { screenOff ->
                        externalDisplayController.setPhoneScreenOff(screenOff)
                    },
                    onTogglePhoneLandscapeReversed = {
                        externalDisplayController.togglePhoneLandscapeReversed()
                    },
                    onTogglePreventHdrBrightness = {
                        togglePreventHdrMaxBrightnessLive()
                    },
                    onToggleAutoExternalOutput = {
                        val next = !container.settingsStore.settings.value.autoExternalDisplayOutput
                        container.settingsStore.update { it.copy(autoExternalDisplayOutput = next) }
                        _sessionMeta.update {
                            it.copy(fallbackBanner = if (next) "已开启接入外屏自动独立直出" else "已关闭接入外屏自动直出")
                        }
                    },
                    onScreenLockChanged = { locked ->
                        isScreenLocked = locked
                        syncOrientationLock()
                    }
                )
            }
        }

        handleIntent(intent)
        startPeriodicProgressSaver()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val fileId = intent.getStringExtra(EXTRA_FILE_ID)
        val mediaItemId = intent.getStringExtra(EXTRA_MEDIA_ITEM_ID)
        val forcedEngine = intent.getStringExtra(EXTRA_FORCE_ENGINE)?.let {
            runCatching { ActiveEngineType.valueOf(it) }.getOrNull()
        }

        if (!fileId.isNullOrBlank()) {
            loadLibraryFile(fileId, mediaItemId, forcedEngine)
        } else if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            loadExternalUri(intent.data!!, intent.getStringExtra(Intent.EXTRA_TITLE), forcedEngine)
        } else {
            Toast.makeText(this, "未收到有效的播放地址", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun loadLibraryFile(fileId: String, mediaItemId: String?, forcedEngine: ActiveEngineType?) {
        lifecycleScope.launch {
            saveCurrentProgressNow(finished = false)
            val file = container.database.mediaFileDao().getById(fileId)
            if (file == null) {
                Toast.makeText(this@PlayerActivity, "找不到媒体文件记录", Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            val item = (mediaItemId ?: file.mediaItemId)?.let {
                container.database.mediaItemDao().getById(it)
            }
            val source = container.database.sourceDao().getById(file.sourceId)
            val siblings = item?.let { container.database.mediaFileDao().getByMediaItemId(it.id) } ?: listOf(file)
            val epIdx = siblings.indexOfFirst { it.id == file.id }
            val savedProgress = container.database.progressDao().getByFileId(file.id)

            currentFile = file
            currentItem = item
            currentSource = source
            autoFallbackAttempted = false
            cloudLinkRefreshAttempted = false
            autoIntroSkippedForFile = false

            val epBadge = if (file.seasonNumber != null && file.episodeNumber != null) {
                "S${file.seasonNumber.toString().padStart(2, '0')}E${file.episodeNumber.toString().padStart(2, '0')}"
            } else ""
            val specMeta = listOfNotNull(
                item?.originalTitle?.takeIf { it.isNotBlank() && it != item.title },
                epBadge.takeIf { it.isNotBlank() },
                listOfNotNull(item?.resolutionBadge, item?.hdrBadge).joinToString(" ").takeIf { it.isNotBlank() },
                item?.audioBadge?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            val epSubtitle = specMeta.ifBlank {
                listOfNotNull(
                    epBadge.takeIf { it.isNotBlank() },
                    file.episodeTitle?.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { file.fileName }
            }

            val target = runCatching {
                container.vfsRegistry.resolvePlayableTarget(source, file)
            }.getOrElse { ex ->
                _playbackState.update { it.copy(isBuffering = false, errorMessage = "解析播放流失败: ${ex.message}") }
                return@launch
            }

            currentTarget = target
            val sourceType = source?.let { SourceType.fromString(it.type) }
            val isLocalSourceType = sourceType in setOf(
                SourceType.LOCAL_SAF,
                SourceType.LOCAL_FILES,
                SourceType.LOCAL_MEDIASTORE
            )
            val isNetworkStream = (!isLocalSourceType && sourceType != null) ||
                file.fileKind == "STRM" ||
                MediaExtensions.isStrm(file.fileName) ||
                target.url.startsWith("http://", ignoreCase = true) ||
                target.url.startsWith("https://", ignoreCase = true)
            _sessionMeta.value = PlayerSessionMeta(
                title = item?.title ?: file.fileName,
                subtitle = epSubtitle,
                fileId = file.id,
                mediaItemId = item?.id,
                skipIntroSec = item?.skipIntroSec ?: container.settingsStore.settings.value.defaultSkipIntroSec,
                skipOutroSec = item?.skipOutroSec ?: 0,
                episodes = siblings,
                currentEpisodeIndex = epIdx,
                resolvedUrl = target.url,
                isNetworkSource = isNetworkStream
            )

            val settings = container.settingsStore.settings.value
            val startPos = when {
                savedProgress == null -> 0L
                savedProgress.isWatched -> 0L
                savedProgress.durationMs > 0L && savedProgress.positionMs >= savedProgress.durationMs - 10_000L -> 0L
                else -> savedProgress.positionMs
            }

            val chosenEngine = forcedEngine
                ?: savedProgress?.preferredEngine?.let { runCatching { ActiveEngineType.valueOf(it) }.getOrNull() }
                ?: SmartEngineRouter.chooseEngine(
                    preference = EnginePreference.fromString(settings.enginePreference),
                    target = target,
                    fileName = file.fileName
                )

            startEngineWithTarget(chosenEngine, target, startPos)
        }
    }

    private fun loadExternalUri(uri: Uri, titleExtra: String?, forcedEngine: ActiveEngineType? = null) {
        val displayName = runCatching {
            if (uri.scheme == "content") {
                contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            } else null
        }.getOrNull()
        val name = titleExtra?.takeIf { it.isNotBlank() }
            ?: displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "外部视频"
        val target = PlayableTarget(url = uri.toString(), title = name)
        currentTarget = target
        currentFile = null
        currentItem = null
        currentSource = null
        autoFallbackAttempted = false
        cloudLinkRefreshAttempted = false

        val isNetworkExternal = uri.scheme.equals("http", ignoreCase = true) ||
            uri.scheme.equals("https", ignoreCase = true) ||
            uri.scheme.equals("rtsp", ignoreCase = true) ||
            uri.scheme.equals("rtmp", ignoreCase = true)
        _sessionMeta.value = PlayerSessionMeta(
            title = name,
            subtitle = uri.scheme?.uppercase() ?: "EXTERNAL",
            resolvedUrl = target.url,
            isNetworkSource = isNetworkExternal
        )

        val settings = container.settingsStore.settings.value
        val engine = forcedEngine ?: SmartEngineRouter.chooseEngine(
            preference = EnginePreference.fromString(settings.enginePreference),
            target = target,
            fileName = name
        )
        startEngineWithTarget(engine, target, 0L)
    }

    private fun startEngineWithTarget(
        engineType: ActiveEngineType,
        target: PlayableTarget,
        startPositionMs: Long
    ) {
        stateCollectJob?.cancel()
        assHandlerCollectJob?.cancel()
        _media3AssHandler.value = null
        activeEngine?.detachSurface()
        activeEngine?.release()
        activeEngine = null
        activeSurfaceView = null

        val isExtPresentationActive = externalDisplayController.state.value.isPresentationActive
        if (!isExtPresentationActive) {
            phoneSurfaceView = null
            _surfaceGeneration.update { it + 1 }
        }

        val engine: PlayerEngine = when (engineType) {
            ActiveEngineType.MEDIA3 -> Media3PlayerEngine(
                context = this,
                httpClient = container.httpClient,
                initialExternalDisplaySurface = isExtPresentationActive
            )
            ActiveEngineType.MPV -> MpvPlayerEngine(this, container.proxyServer).apply {
                isExternalDisplaySurface = isExtPresentationActive
            }
        }
        activeEngine = engine
        applyWindowColorMode(container.settingsStore.settings.value)

        if (engine is Media3PlayerEngine) {
            assHandlerCollectJob = lifecycleScope.launch {
                engine.assHandler.collect { handler ->
                    _media3AssHandler.value = handler
                    externalDisplayController.syncPlaybackAndSubtitles(
                        playbackState = _playbackState.value,
                        assHandler = handler,
                        subtitleStyle = container.settingsStore.settings.value.effectiveSubtitleStyle(isExternalOutput = true)
                    )
                }
            }
        } else {
            externalDisplayController.syncPlaybackAndSubtitles(
                playbackState = _playbackState.value,
                assHandler = null,
                subtitleStyle = container.settingsStore.settings.value.effectiveSubtitleStyle(isExternalOutput = true)
            )
        }

        stateCollectJob = lifecycleScope.launch {
            engine.state.collect { st ->
                _playbackState.value = st
                externalDisplayController.syncPlaybackAndSubtitles(
                    playbackState = st,
                    assHandler = _media3AssHandler.value,
                    subtitleStyle = container.settingsStore.settings.value.effectiveSubtitleStyle(isExternalOutput = true)
                )

                val curSettings = container.settingsStore.settings.value
                val curMeta = _sessionMeta.value
                val introMs = curMeta.skipIntroSec * 1000L
                if (curSettings.autoSkipIntroOutro &&
                    !autoIntroSkippedForFile &&
                    introMs > 0L &&
                    st.isPlaying &&
                    st.positionMs in 1500L until introMs
                ) {
                    autoIntroSkippedForFile = true
                    engine.seekTo(introMs)
                    _sessionMeta.update { it.copy(fallbackBanner = "已自动跳过片头 (${curMeta.skipIntroSec}s)") }
                }

                // 1. Cloud Drive & WebDAV Expired Signed CDN Link Auto-Refresh
                val fileSnapshot = currentFile
                val sourceSnapshot = currentSource
                if (st.errorMessage != null &&
                    fileSnapshot != null &&
                    sourceSnapshot != null &&
                    !cloudLinkRefreshAttempted
                ) {
                    val sType = SourceType.fromString(sourceSnapshot.type)
                    val isRefreshableCloudLink = sType.isCloudDrive ||
                        sType == SourceType.WEBDAV ||
                        fileSnapshot.fileKind == "STRM" ||
                        MediaExtensions.isStrm(fileSnapshot.fileName)
                    if (isRefreshableCloudLink) {
                        cloudLinkRefreshAttempted = true
                        val resumePos = if (st.positionMs > 0L) st.positionMs else startPositionMs
                        val activeEngType = engine.engineType
                        lifecycleScope.launch {
                            val refreshed = runCatching {
                                container.vfsRegistry.resolvePlayableTarget(sourceSnapshot, fileSnapshot)
                            }.getOrNull()
                            if (refreshed != null) {
                                currentTarget = refreshed
                                _sessionMeta.update {
                                    it.copy(
                                        resolvedUrl = refreshed.url,
                                        fallbackBanner = "云盘直链已自动续签，正在恢复播放…"
                                    )
                                }
                                startEngineWithTarget(activeEngType, refreshed, resumePos)
                            }
                        }
                        return@collect
                    }
                }

                // 2. Smart Dual-Engine Auto Fallback (Media3 -> libmpv)
                val pref = EnginePreference.fromString(curSettings.enginePreference)
                if (st.errorMessage != null &&
                    engine.engineType == ActiveEngineType.MEDIA3 &&
                    pref == EnginePreference.AUTO &&
                    !autoFallbackAttempted
                ) {
                    autoFallbackAttempted = true
                    _sessionMeta.update {
                        it.copy(fallbackBanner = "Media3 解码受限，已自动切换至 libmpv 内核续播")
                    }
                    startEngineWithTarget(ActiveEngineType.MPV, currentTarget ?: target, st.positionMs)
                    return@collect
                }

                if (st.isEnded && container.settingsStore.settings.value.autoPlayNextEpisode) {
                    val meta = _sessionMeta.value
                    val nextIdx = meta.currentEpisodeIndex + 1
                    if (meta.currentEpisodeIndex >= 0 && nextIdx < meta.episodes.size) {
                        saveCurrentProgressNow(finished = true)
                        loadLibraryFile(meta.episodes[nextIdx].id, meta.mediaItemId, engine.engineType)
                    } else {
                        saveCurrentProgressNow(finished = true)
                    }
                }
            }
        }

        rebindBestAvailableSurface()
        engine.load(target, startPositionMs, container.settingsStore.settings.value)
        syncActiveDisplayProfileToEngine(isExternal = isExtPresentationActive)
    }

    private fun switchEngineAtCurrentPosition(targetEngine: ActiveEngineType) {
        val target = currentTarget ?: return
        if (activeEngine?.engineType == targetEngine) return
        val currentPos = _playbackState.value.positionMs
        _sessionMeta.update {
            it.copy(fallbackBanner = "已无缝切换至 ${targetEngine.displayName}")
        }
        startEngineWithTarget(targetEngine, target, currentPos)
    }

    private fun togglePreventHdrMaxBrightnessLive() {
        val next = !container.settingsStore.settings.value.preventHdrMaxBrightness
        container.settingsStore.update { it.copy(preventHdrMaxBrightness = next) }
        val updatedSettings = container.settingsStore.settings.value
        applyWindowColorMode(updatedSettings)
        _sessionMeta.update {
            it.copy(
                fallbackBanner = if (next) {
                    "已开启防 HDR 锁死最高亮度，屏幕亮度可自由调节"
                } else {
                    "已允许 HDR 视频激发屏幕峰值亮度"
                }
            )
        }
        val target = currentTarget
        val engType = activeEngine?.engineType
        if (target != null && engType != null) {
            val currentPos = _playbackState.value.positionMs
            startEngineWithTarget(engType, target, currentPos)
        }
    }

    private fun updateDisplayProfile(
        forExternal: Boolean,
        aspectMode: io.github.cinevault.player.data.model.AspectMode? = null,
        videoScale: Float? = null,
        subtitleStyle: SubtitleStyleConfig? = null
    ) {
        container.settingsStore.update { cur ->
            cur.withDisplayProfile(
                isExternalOutput = forExternal,
                aspectMode = aspectMode,
                videoScale = videoScale,
                subtitleStyle = subtitleStyle
            )
        }
        val isCurrentlyExternal = externalDisplayController.state.value.isPresentationActive
        if (forExternal == isCurrentlyExternal) {
            syncActiveDisplayProfileToEngine(isExternal = isCurrentlyExternal)
        } else if (forExternal) {
            externalDisplayController.syncPlaybackAndSubtitles(
                playbackState = _playbackState.value,
                assHandler = _media3AssHandler.value,
                subtitleStyle = container.settingsStore.settings.value.effectiveSubtitleStyle(isExternalOutput = true)
            )
        }
    }

    private fun resetDisplayProfile(forExternal: Boolean) {
        val defaults = AppSettings()
        updateDisplayProfile(
            forExternal = forExternal,
            aspectMode = defaults.effectiveAspectMode(forExternal),
            videoScale = defaults.effectiveVideoScale(forExternal),
            subtitleStyle = defaults.effectiveSubtitleStyle(forExternal)
        )
        _sessionMeta.update {
            it.copy(fallbackBanner = if (forExternal) "已恢复外接输出画面与字幕默认配置" else "已恢复普通 / 镜像画面与字幕默认配置")
        }
    }

    private fun syncDisplayProfileToOther(fromExternal: Boolean) {
        val cur = container.settingsStore.settings.value
        val srcAspect = cur.effectiveAspectMode(fromExternal)
        val srcScale = cur.effectiveVideoScale(fromExternal)
        val srcSub = cur.effectiveSubtitleStyle(fromExternal)
        updateDisplayProfile(
            forExternal = !fromExternal,
            aspectMode = srcAspect,
            videoScale = srcScale,
            subtitleStyle = srcSub
        )
        _sessionMeta.update {
            it.copy(
                fallbackBanner = if (fromExternal) {
                    "已将外接输出配置同步至普通 / 镜像模式"
                } else {
                    "已将普通 / 镜像配置同步至外接输出模式"
                }
            )
        }
    }

    private fun syncActiveDisplayProfileToEngine(isExternal: Boolean) {
        val settings = container.settingsStore.settings.value
        val aspect = settings.effectiveAspectMode(isExternal)
        val scale = settings.effectiveVideoScale(isExternal)
        val subStyle = settings.effectiveSubtitleStyle(isExternal)
        activeEngine?.setAspectMode(aspect)
        activeEngine?.setVideoScale(scale)
        activeEngine?.setSubtitleStyle(subStyle)
        externalDisplayController.syncPlaybackAndSubtitles(
            playbackState = _playbackState.value.copy(aspectMode = aspect, videoScale = scale),
            assHandler = _media3AssHandler.value,
            subtitleStyle = settings.effectiveSubtitleStyle(isExternalOutput = true)
        )
    }

    private fun rebindBestAvailableSurface() {
        val useExternal = externalDisplayController.state.value.isPresentationActive && externalSurfaceView != null
        val targetSv = if (useExternal) externalSurfaceView else phoneSurfaceView
        (activeEngine as? Media3PlayerEngine)?.isExternalDisplaySurface = useExternal
        (activeEngine as? MpvPlayerEngine)?.isExternalDisplaySurface = useExternal
        if (targetSv != null) {
            if (activeSurfaceView !== targetSv) {
                activeSurfaceView = targetSv
                activeEngine?.attachSurface(targetSv)
            }
        } else if (activeSurfaceView != null) {
            activeEngine?.detachSurface()
            activeSurfaceView = null
        }
    }

    private fun syncOrientationLock() {
        val extState = externalDisplayController.state.value
        val targetOrientation = if (extState.connectedDisplays.isNotEmpty() || isScreenLocked || extState.phoneLandscapeReversed) {
            if (extState.phoneLandscapeReversed) {
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        } else if (isPhoneFormFactor) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (requestedOrientation != targetOrientation) {
            requestedOrientation = targetOrientation
        }
    }

    private fun syncPhoneScreenOffBrightness(enableScreenOff: Boolean) {
        if (enableScreenOff) {
            if (!isBrightnessDimmedForScreenOff) {
                isBrightnessDimmedForScreenOff = true
                savedWindowBrightnessBeforeScreenOff = window.attributes.screenBrightness
            }
            val lp = window.attributes
            if (lp.screenBrightness != 0.005f) {
                lp.screenBrightness = 0.005f
                window.attributes = lp
            }
            hideSystemBars()
        } else if (isBrightnessDimmedForScreenOff) {
            isBrightnessDimmedForScreenOff = false
            val lp = window.attributes
            lp.screenBrightness = savedWindowBrightnessBeforeScreenOff
            window.attributes = lp
            savedWindowBrightnessBeforeScreenOff = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            applyWindowColorMode(container.settingsStore.settings.value)
            hideSystemBars()
        }
    }

    private fun applyWindowColorMode(settings: AppSettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isBrightnessDimmedForScreenOff) {
            val targetColorMode = if (settings.preventHdrMaxBrightness || settings.hdrOutputMode == HdrOutputMode.TO_SDR.name) {
                ActivityInfo.COLOR_MODE_DEFAULT
            } else {
                ActivityInfo.COLOR_MODE_HDR
            }
            if (window.colorMode != targetColorMode) {
                runCatching { window.colorMode = targetColorMode }
            }
        }
    }

    private fun startPeriodicProgressSaver() {
        progressSaveJob?.cancel()
        progressSaveJob = lifecycleScope.launch {
            while (isActive) {
                delay(5000L)
                if (_playbackState.value.isPlaying) {
                    saveCurrentProgressNow(finished = false)
                }
            }
        }
    }

    private suspend fun saveCurrentProgressNow(finished: Boolean) {
        val file = currentFile ?: return
        val itemId = currentItem?.id ?: file.mediaItemId ?: return
        val st = _playbackState.value
        val dur = if (st.durationMs > 0L) st.durationMs else file.durationMs
        val pos = if (finished && dur > 0L) dur else st.positionMs
        if (pos <= 1000L && !finished) return

        val watchedThreshold = if (container.settingsStore.settings.value.autoMarkWatched95) 0.95f else 0.99f
        val watched = finished || (dur > 0L && pos >= (dur * watchedThreshold).toLong())
        container.database.progressDao().upsert(
            PlaybackProgressEntity(
                fileId = file.id,
                mediaItemId = itemId,
                positionMs = pos,
                durationMs = dur,
                isWatched = watched,
                preferredEngine = activeEngine?.engineType?.name,
                updatedAt = System.currentTimeMillis()
            )
        )

        val source = currentSource
        val extId = file.externalItemId
        if (source != null && !extId.isNullOrBlank()) {
            val sType = SourceType.fromString(source.type)
            if (sType == SourceType.EMBY || sType == SourceType.JELLYFIN) {
                val cfg = container.vfsRegistry.parseConfig(source)
                container.embyClient.reportProgress(
                    config = cfg,
                    externalItemId = extId,
                    positionMs = pos,
                    isPaused = !st.isPlaying,
                    isFinished = watched
                )
            }
        }
    }

    private fun enterPipIfSupported() {
        val st = _playbackState.value
        val ratio = if (st.videoWidth > 0 && st.videoHeight > 0) {
            val r = st.videoWidth.toFloat() / st.videoHeight.toFloat()
            val clamped = r.coerceIn(0.45f, 2.35f)
            Rational((clamped * 100).toInt(), 100)
        } else {
            Rational(16, 9)
        }
        val params = PictureInPictureParams.Builder().setAspectRatio(ratio).build()
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun launchExternalPlayer() {
        val url = _sessionMeta.value.resolvedUrl
        if (url.isBlank()) return
        activeEngine?.pause()
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, "选择外部播放器"))
        }.onFailure {
            Toast.makeText(this, "未找到可用的外部视频播放器", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getWindowBrightness(): Float {
        val current = window.attributes.screenBrightness
        if (current >= 0f && !isBrightnessDimmedForScreenOff) {
            return current.coerceIn(0.02f, 1.0f)
        }
        val raw = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 110)
        }.getOrDefault(110)
        return normalizeSystemBrightness(raw)
    }

    private fun adjustWindowBrightness(newFraction: Float): Float {
        if (isBrightnessDimmedForScreenOff) return 0.005f
        val clamped = newFraction.coerceIn(0.02f, 1.0f)
        val lp = window.attributes
        lp.screenBrightness = clamped
        window.attributes = lp
        return clamped
    }

    private fun getMediaVolumeFraction(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return cur.toFloat() / max.toFloat()
    }

    private fun adjustMediaVolume(newFraction: Float): Float {
        val clamped = newFraction.coerceIn(0f, 1f)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (clamped * max).toInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        return target.toFloat() / max.toFloat()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (container.settingsStore.settings.value.autoEnterPip &&
            _playbackState.value.isPlaying &&
            !externalDisplayController.state.value.isPresentationActive
        ) {
            enterPipIfSupported()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPip.value = isInPictureInPictureMode
    }

    override fun onPause() {
        super.onPause()
        val keepExternalPlaying = externalDisplayController.state.value.isPresentationActive && !isFinishing
        if (!isInPictureInPictureMode && !keepExternalPlaying) {
            lifecycleScope.launch { saveCurrentProgressNow(finished = false) }
            activeEngine?.pause()
        } else if (keepExternalPlaying) {
            lifecycleScope.launch { saveCurrentProgressNow(finished = false) }
        }
    }

    override fun onDestroy() {
        progressSaveJob?.cancel()
        stateCollectJob?.cancel()
        assHandlerCollectJob?.cancel()
        _media3AssHandler.value = null
        syncPhoneScreenOffBrightness(false)
        externalDisplayController.release()
        phoneSurfaceView = null
        externalSurfaceView = null
        activeSurfaceView = null
        activeEngine?.release()
        activeEngine = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_FILE_ID = "extra_file_id"
        const val EXTRA_MEDIA_ITEM_ID = "extra_media_item_id"
        const val EXTRA_FORCE_ENGINE = "extra_force_engine"

        internal fun normalizeSystemBrightness(raw: Int): Float {
            val safeRaw = raw.coerceAtLeast(0)
            val normalized = when {
                safeRaw > 4095 -> safeRaw / 16383f
                safeRaw > 2047 -> safeRaw / 4095f
                safeRaw > 255 -> safeRaw / 2047f
                else -> safeRaw / 255f
            }
            return normalized.coerceIn(0.04f, 0.85f)
        }

        fun createIntent(
            context: Context,
            fileId: String,
            mediaItemId: String? = null,
            forceEngine: ActiveEngineType? = null
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_FILE_ID, fileId)
            if (mediaItemId != null) putExtra(EXTRA_MEDIA_ITEM_ID, mediaItemId)
            if (forceEngine != null) putExtra(EXTRA_FORCE_ENGINE, forceEngine.name)
        }
    }
}
