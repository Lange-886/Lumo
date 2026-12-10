package io.github.cinevault.player.player

import android.view.SurfaceView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.model.SubtitleVisualStyle
import io.github.cinevault.player.ui.components.LumoColorPalette2D
import io.github.cinevault.player.ui.components.LumoContinuousSlider
import io.github.cinevault.player.ui.components.LumoStyledSubtitlePill
import io.github.cinevault.player.ui.components.formatArgbHex
import io.github.cinevault.player.ui.components.formatSubtitlePosLabel
import io.github.cinevault.player.ui.components.subtitleArgbToHsv3
import io.github.cinevault.player.ui.components.subtitleHsvToArgb
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import io.github.cinevault.player.ui.theme.LumoLavenderAccent
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.widget.AssSubtitleView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class PlayerMenuPage(val title: String) {
    NONE(""),
    MAIN("播放选项"),
    DISPLAY_AND_SUBTITLE("画面与字幕设置"),
    SPEED("播放速度"),
    SUBTITLE("字幕轨"),
    SUBTITLE_STYLE("字幕样式与位置"),
    AUDIO("音轨"),
    ASPECT("画面比例与大小"),
    EPISODES("选集"),
    VIDEO_OUTPUT("视频输出"),
    ENGINE_TOOLS("内核与更多"),
    COLOR("视频调色")
}

private enum class GestureAxis {
    NONE, HORIZONTAL, BRIGHTNESS, VOLUME
}

private val OverlayCardBg = Color(0xEE1E1C28)
private val OverlayCardBorder = Color(0x22FFFFFF)
private val OverlayHairline = Color(0x18FFFFFF)
private val OverlayTileBg = Color(0xFF282536)
private val OverlayCircleBg = Color(0xB8181722)
private val OverlaySelectedBg = Color(0xFFD8C9FB)
private val OverlaySelectedText = Color(0xFF1A1526)
private val OverlayMutedText = Color(0xFFB7B2C6)

@Composable
fun PlayerScreen(
    playbackState: PlaybackState,
    sessionMeta: PlayerSessionMeta,
    settings: AppSettings,
    media3AssHandler: AssHandler? = null,
    isInPip: Boolean,
    surfaceGeneration: Int,
    externalDisplayState: ExternalDisplayState = ExternalDisplayState(),
    onSurfaceReady: (SurfaceView) -> Unit,
    onSurfaceDestroyed: (SurfaceView) -> Unit,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetAspectMode: (forExternal: Boolean, AspectMode) -> Unit,
    onSetVideoScale: (forExternal: Boolean, Float) -> Unit = { _, _ -> },
    onSwitchEngine: (ActiveEngineType) -> Unit,
    onSelectAudio: (String) -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onSetSubtitleDelay: (Long) -> Unit,
    onSetAudioDelay: (Long) -> Unit,
    onUpdateSubtitleStyle: (forExternal: Boolean, SubtitleStyleConfig) -> Unit,
    onResetDisplayProfile: (forExternal: Boolean) -> Unit = {},
    onSyncDisplayProfileToOther: (fromExternal: Boolean) -> Unit = {},
    onUpdateColorConfig: (VideoColorConfig) -> Unit,
    onSelectEpisode: (MediaFileEntity) -> Unit,
    onSkipIntro: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onAdjustBrightness: (Float) -> Float,
    onAdjustVolume: (Float) -> Float,
    currentBrightnessProvider: () -> Float,
    currentVolumeProvider: () -> Float,
    onDismissFallbackBanner: () -> Unit,
    onSelectExternalDisplay: (Int) -> Unit = {},
    onSwitchToMirrorMode: () -> Unit = {},
    onSetPhoneScreenOff: (Boolean) -> Unit = {},
    onTogglePhoneLandscapeReversed: () -> Unit = {},
    onTogglePreventHdrBrightness: () -> Unit = {},
    onToggleAutoExternalOutput: () -> Unit = {},
    onScreenLockChanged: (Boolean) -> Unit = {}
) {
    val ext = LocalCineVaultColors.current
    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showStatsHud by remember { mutableStateOf(false) }
    var menuPage by remember { mutableStateOf(PlayerMenuPage.NONE) }
    var editingExternalProfile by remember { mutableStateOf(externalDisplayState.isPresentationActive) }
    var subStyleReturnToSubTrack by remember { mutableStateOf(false) }

    LaunchedEffect(externalDisplayState.isPresentationActive) {
        editingExternalProfile = externalDisplayState.isPresentationActive
    }

    LaunchedEffect(isLocked) {
        onScreenLockChanged(isLocked)
    }

    BackHandler(enabled = menuPage != PlayerMenuPage.NONE && !externalDisplayState.isPhoneScreenOff) {
        menuPage = when (menuPage) {
            PlayerMenuPage.MAIN -> PlayerMenuPage.NONE
            PlayerMenuPage.SUBTITLE_STYLE -> if (subStyleReturnToSubTrack) PlayerMenuPage.SUBTITLE else PlayerMenuPage.DISPLAY_AND_SUBTITLE
            PlayerMenuPage.ASPECT -> PlayerMenuPage.DISPLAY_AND_SUBTITLE
            else -> PlayerMenuPage.MAIN
        }
    }

    // Gesture visual overlays
    var gestureBannerText by remember { mutableStateOf<String?>(null) }
    var gestureBannerIcon by remember { mutableStateOf<ImageVector?>(null) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var preBoostSpeed by remember { mutableFloatStateOf(1.0f) }

    // Seekbar scrubbing state
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Exact Lumo UI v2 Page 1 rule: "播放中 3 秒后自动收起，暂停时保留。"
    LaunchedEffect(controlsVisible, playbackState.isPlaying, menuPage, isLocked, isScrubbing) {
        if (controlsVisible && playbackState.isPlaying && menuPage == PlayerMenuPage.NONE && !isScrubbing) {
            delay(3000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(sessionMeta.fallbackBanner) {
        if (sessionMeta.fallbackBanner != null) {
            delay(3000L)
            onDismissFallbackBanner()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val screenW = maxWidth
        val screenH = maxHeight

        // 1. Video Surface + Native libass ASS/SSA Overlay (Mounted on phone ONLY when external Presentation is NOT active)
        if (!externalDisplayState.isPresentationActive) {
            val surfaceSizeModifier = computeVideoSurfaceModifier(
                containerW = screenW,
                containerH = screenH,
                videoW = playbackState.videoWidth,
                videoH = playbackState.videoHeight,
                aspectMode = playbackState.aspectMode,
                videoScale = playbackState.videoScale,
                isMpvEngine = playbackState.engine == ActiveEngineType.MPV
            )

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = surfaceSizeModifier) {
                    key(surfaceGeneration) {
                        var heldSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                SurfaceView(ctx).also { sv ->
                                    heldSurfaceView = sv
                                    onSurfaceReady(sv)
                                }
                            }
                        )
                        DisposableEffect(Unit) {
                            onDispose {
                                heldSurfaceView?.let { onSurfaceDestroyed(it) }
                            }
                        }
                    }

                    // Native libass ASS/SSA subtitle overlay for Media3
                    if (playbackState.engine == ActiveEngineType.MEDIA3 && media3AssHandler != null) {
                        key(media3AssHandler) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    AssSubtitleView(ctx, media3AssHandler).apply {
                                        isClickable = false
                                        isFocusable = false
                                    }
                                },
                                update = { view ->
                                    view.visibility = if (playbackState.isAssSubtitleActive && !isInPip) {
                                        View.VISIBLE
                                    } else {
                                        View.INVISIBLE
                                    }
                                }
                            )
                        }
                    }
                }
            }
        } else {
            // Subtle dark ambient backdrop while external monitor Presentation owns the video Surface
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF1A1726), Color(0xFF09080D))
                        )
                    )
            )
        }

        // 2. Compose Text Subtitle Overlay (On phone only when external Presentation is NOT active)
        if (!externalDisplayState.isPresentationActive &&
            playbackState.engine == ActiveEngineType.MEDIA3 &&
            !playbackState.isAssSubtitleActive &&
            playbackState.activeSubtitleText.isNotBlank() &&
            !isInPip
        ) {
            val style = settings.effectiveSubtitleStyle(isExternalOutput = false)
            val posFrac = (style.bottomPaddingDp / 200f).coerceIn(0f, 1f)
            val verticalBias = 1.0f - posFrac * 2.0f
            LumoStyledSubtitlePill(
                text = playbackState.activeSubtitleText,
                style = style,
                fontSize = style.fontSizeSp.coerceIn(8f, 72f).sp,
                horizontalPadding = 14.dp,
                verticalPadding = 5.dp,
                modifier = Modifier
                    .align(BiasAlignment(0f, verticalBias))
                    .padding(horizontal = 24.dp, vertical = 2.dp)
            )
        }

        // 3. Touch Gesture Layer (disabled in PiP)
        if (!isInPip) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked, settings.fastForwardSec, settings.rewindSec, settings.longPressSpeed) {
                        detectTapGestures(
                            onTap = {
                                if (menuPage != PlayerMenuPage.NONE) {
                                    menuPage = PlayerMenuPage.NONE
                                } else {
                                    controlsVisible = !controlsVisible
                                }
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) return@detectTapGestures
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val zone = offset.x / w
                                when {
                                    zone < 0.30f -> {
                                        onSeekBy(-settings.rewindSec * 1000L)
                                        gestureBannerIcon = Icons.Rounded.Replay10
                                        gestureBannerText = "−${settings.rewindSec}s"
                                    }
                                    zone > 0.70f -> {
                                        onSeekBy(settings.fastForwardSec * 1000L)
                                        gestureBannerIcon = Icons.Rounded.Forward10
                                        gestureBannerText = "+${settings.fastForwardSec}s"
                                    }
                                    else -> onTogglePlayPause()
                                }
                            },
                            onLongPress = {
                                if (isLocked) return@detectTapGestures
                                preBoostSpeed = playbackState.speed
                                isLongPressBoosting = true
                                onSetSpeed(settings.longPressSpeed)
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (isLongPressBoosting) {
                                    isLongPressBoosting = false
                                    onSetSpeed(preBoostSpeed)
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked, playbackState.durationMs, externalDisplayState.isPresentationActive) {
                        var axis = GestureAxis.NONE
                        var startValue = 0f
                        var dragAccumX = 0f
                        var dragStartPosMs = 0L

                        detectDragGestures(
                            onDragStart = { startOffset ->
                                if (isLocked || menuPage != PlayerMenuPage.NONE) {
                                    axis = GestureAxis.NONE
                                    return@detectDragGestures
                                }
                                axis = GestureAxis.NONE
                                dragAccumX = 0f
                                dragStartPosMs = playbackState.positionMs
                                val leftHalf = startOffset.x < size.width / 2f
                                startValue = if (leftHalf) currentBrightnessProvider() else currentVolumeProvider()
                            },
                            onDragEnd = {
                                if (axis == GestureAxis.HORIZONTAL && playbackState.durationMs > 0L) {
                                    val deltaMs = ((dragAccumX / size.width.coerceAtLeast(1)) * 120_000f).toLong()
                                    val target = (dragStartPosMs + deltaMs).coerceIn(0L, playbackState.durationMs)
                                    onSeekTo(target)
                                }
                                axis = GestureAxis.NONE
                                gestureBannerText = null
                                gestureBannerIcon = null
                            },
                            onDragCancel = {
                                axis = GestureAxis.NONE
                                gestureBannerText = null
                                gestureBannerIcon = null
                            },
                            onDrag = { change, dragAmount ->
                                if (isLocked || menuPage != PlayerMenuPage.NONE) return@detectDragGestures
                                if (axis == GestureAxis.NONE) {
                                    axis = if (abs(dragAmount.x) > abs(dragAmount.y)) {
                                        GestureAxis.HORIZONTAL
                                    } else if (change.position.x < size.width / 2f) {
                                        if (externalDisplayState.isPresentationActive) GestureAxis.NONE else GestureAxis.BRIGHTNESS
                                    } else {
                                        GestureAxis.VOLUME
                                    }
                                }
                                when (axis) {
                                    GestureAxis.BRIGHTNESS -> {
                                        val delta = -dragAmount.y / (size.height.coerceAtLeast(1) * 0.75f)
                                        startValue = onAdjustBrightness(startValue + delta)
                                        gestureBannerIcon = Icons.Rounded.Brightness6
                                        gestureBannerText = "亮度 ${(startValue * 100).roundToInt()}%"
                                    }
                                    GestureAxis.VOLUME -> {
                                        val delta = -dragAmount.y / (size.height.coerceAtLeast(1) * 0.75f)
                                        startValue = onAdjustVolume(startValue + delta)
                                        gestureBannerIcon = Icons.AutoMirrored.Rounded.VolumeUp
                                        gestureBannerText = "音量 ${(startValue * 100).roundToInt()}%"
                                    }
                                    GestureAxis.HORIZONTAL -> {
                                        dragAccumX += dragAmount.x
                                        val deltaMs = ((dragAccumX / size.width.coerceAtLeast(1)) * 120_000f).toLong()
                                        val preview = (dragStartPosMs + deltaMs).coerceIn(0L, playbackState.durationMs.coerceAtLeast(1L))
                                        val sign = if (deltaMs >= 0) "+" else "−"
                                        gestureBannerIcon = Icons.Rounded.FastForward
                                        gestureBannerText = "${formatDuration(preview)} ($sign${abs(deltaMs / 1000)}s)"
                                    }
                                    GestureAxis.NONE -> Unit
                                }
                            }
                        )
                    }
            )
        }

        LaunchedEffect(gestureBannerText) {
            if (gestureBannerText != null && (gestureBannerText!!.startsWith("+") || gestureBannerText!!.startsWith("−"))) {
                delay(700L)
                gestureBannerText = null
                gestureBannerIcon = null
            }
        }

        // 3b. Sleek DP External Monitor Touch Remote Interface (auto-hides when any menu is open to prevent overlap)
        if (externalDisplayState.isPresentationActive &&
            menuPage == PlayerMenuPage.NONE &&
            !isInPip &&
            !isLocked &&
            playbackState.errorMessage == null
        ) {
            val activeDisp = externalDisplayState.activeDisplay
            val monitorTitle = if (activeDisp != null) {
                "正在输出至 ${activeDisp.name} · ${activeDisp.specBadge}"
            } else {
                "正在独立高清输出至外接显示器"
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp, vertical = 54.dp)
                    .widthIn(max = 436.dp),
                shape = RoundedCornerShape(18.dp),
                color = OverlayCardBg,
                border = BorderStroke(1.dp, LumoLavenderAccent.copy(alpha = 0.34f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tv,
                            contentDescription = null,
                            tint = LumoLavenderAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = monitorTitle,
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "全屏触控遥控已就绪 · 左右滑动调进度 / 右侧滑动调音量 / 长按倍速",
                        color = OverlayMutedText,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { onSetPhoneScreenOff(true) },
                            shape = CircleShape,
                            color = OverlaySelectedBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    tint = OverlaySelectedText,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "息屏投屏",
                                    color = OverlaySelectedText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            onClick = onSwitchToMirrorMode,
                            shape = CircleShape,
                            color = OverlayTileBg,
                            border = BorderStroke(1.dp, OverlayCardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tv,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "切回手机 / 镜像",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Buffering / Boost / Gesture / HUD Overlays
        if (playbackState.isBuffering && playbackState.errorMessage == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = LumoLavenderAccent,
                strokeWidth = 3.dp
            )
        }

        if (isLongPressBoosting) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp),
                shape = CircleShape,
                color = OverlayCardBg,
                border = BorderStroke(1.dp, OverlayCardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.FastForward, contentDescription = null, tint = LumoLavenderAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${formatSpeedChip(settings.longPressSpeed)} 快进中", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        gestureBannerText?.let { text ->
            Surface(
                modifier = Modifier.align(Alignment.Center),
                shape = RoundedCornerShape(14.dp),
                color = OverlayCardBg
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    gestureBannerIcon?.let {
                        Icon(it, contentDescription = null, tint = LumoLavenderAccent, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(text, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        sessionMeta.fallbackBanner?.let { banner ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp),
                shape = CircleShape,
                color = OverlayCardBg,
                border = BorderStroke(1.dp, LumoLavenderAccent.copy(alpha = 0.45f))
            ) {
                Text(
                    text = banner,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 7.dp)
                )
            }
        }

        if (showStatsHud && !isInPip) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 74.dp),
                shape = RoundedCornerShape(12.dp),
                color = OverlayCardBg,
                border = BorderStroke(1.dp, OverlayCardBorder)
            ) {
                val st = playbackState.stats
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("实时媒体信息 HUD", color = LumoLavenderAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Text("内核: ${st.engine.displayName}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text("视频: ${st.videoCodec}  ${st.resolution}  ${st.fps}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text("解码: ${st.hwDecoder}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text("字幕: ${st.subtitleRenderer}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text("音频: ${st.audioCodec}   缓冲: ${st.cacheInfo}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }

        // Error Recovery Overlay
        playbackState.errorMessage?.let { err ->
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 440.dp),
                shape = RoundedCornerShape(16.dp),
                color = ext.card,
                border = BorderStroke(1.dp, ext.cardBorder)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("播放遇到问题", color = MaterialTheme.colorScheme.error, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(err, color = ext.textSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val other = if (playbackState.engine == ActiveEngineType.MEDIA3) ActiveEngineType.MPV else ActiveEngineType.MEDIA3
                        Button(onClick = { onSwitchEngine(other) }) {
                            Text("切换至 ${other.badge} 重试")
                        }
                        OutlinedButton(onClick = onOpenExternalPlayer) {
                            Text("外部播放器")
                        }
                    }
                }
            }
        }

        // 5. Lumo UI v2 Ultra-Clean Cinematic Landscape OSD (Exact Pages 1 & 6!)
        if (!isInPip) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isLocked) {
                        Surface(
                            onClick = { isLocked = false },
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 24.dp)
                                .size(42.dp),
                            shape = CircleShape,
                            color = OverlayCircleBg
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Lock, contentDescription = "解锁屏幕", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                    } else {
                        // A. Top Subtle Gradient + `<` + Title/Subtitle + `•••` (Exact Page 1)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent)
                                    )
                                )
                                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = onBack,
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = OverlayCircleBg
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                            contentDescription = "返回",
                                            tint = Color.White,
                                            modifier = Modifier.size(23.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sessionMeta.title,
                                        color = Color.White,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (sessionMeta.subtitle.isNotBlank()) {
                                        Spacer(Modifier.height(1.dp))
                                        Text(
                                            text = sessionMeta.subtitle,
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Surface(
                                    onClick = {
                                        menuPage = if (menuPage == PlayerMenuPage.NONE) PlayerMenuPage.MAIN else PlayerMenuPage.NONE
                                    },
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = OverlayCircleBg
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreHoriz,
                                            contentDescription = "播放选项",
                                            tint = Color.White,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // B. Bottom Subtle Gradient + Single Sleek Control Row (Exact Page 1: [||] [↺10] [↻10] 18:42 ──●── 46:00 [CC])
                        val totalMs = playbackState.durationMs.coerceAtLeast(1L)
                        val shownPos = if (isScrubbing) scrubPositionMs else playbackState.positionMs
                        val progress = (shownPos.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                        val buffered = (playbackState.bufferedPositionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.76f))
                                    )
                                )
                                .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Play / Pause Circle
                                Surface(
                                    onClick = onTogglePlayPause,
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = OverlayCircleBg
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (playbackState.isPlaying) {
                                            Canvas(modifier = Modifier.size(16.dp)) {
                                                val sw = 2.6.dp.toPx()
                                                drawLine(
                                                    Color.White,
                                                    Offset(size.width * 0.30f, size.height * 0.14f),
                                                    Offset(size.width * 0.30f, size.height * 0.86f),
                                                    sw,
                                                    StrokeCap.Round
                                                )
                                                drawLine(
                                                    Color.White,
                                                    Offset(size.width * 0.70f, size.height * 0.14f),
                                                    Offset(size.width * 0.70f, size.height * 0.86f),
                                                    sw,
                                                    StrokeCap.Round
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "播放",
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }

                                // Rewind N sec circular icon
                                SeekStepCircularButton(
                                    seconds = settings.rewindSec,
                                    isForward = false,
                                    onClick = { onSeekBy(-settings.rewindSec * 1000L) }
                                )

                                // Forward N sec circular icon
                                SeekStepCircularButton(
                                    seconds = settings.fastForwardSec,
                                    isForward = true,
                                    onClick = { onSeekBy(settings.fastForwardSec * 1000L) }
                                )

                                // Current Position
                                Text(
                                    text = formatDuration(shownPos),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )

                                // Slim Scrubber Bar with White Circular Thumb + Dedicated White Buffer Bar for Network Sources
                                LumoMinimalScrubber(
                                    progress = progress,
                                    buffered = buffered,
                                    showBufferSubBar = sessionMeta.isNetworkSource,
                                    onScrubChange = { frac ->
                                        isScrubbing = true
                                        scrubPositionMs = (frac * totalMs).toLong()
                                    },
                                    onScrubFinished = { frac ->
                                        val target = (frac * totalMs).toLong()
                                        scrubPositionMs = target
                                        onSeekTo(target)
                                        isScrubbing = false
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                // Total Duration
                                Text(
                                    text = formatDuration(playbackState.durationMs),
                                    color = Color.White.copy(alpha = 0.84f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal
                                )

                                // Compact `CC` Subtitle Shortcut Button (Exact Page 1)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .border(
                                            width = 1.4.dp,
                                            color = if (playbackState.subtitleTracks.any { it.isSelected }) LumoLavenderAccent else Color.White.copy(alpha = 0.88f),
                                            shape = RoundedCornerShape(5.dp)
                                        )
                                        .clickable {
                                            menuPage = if (menuPage == PlayerMenuPage.SUBTITLE) PlayerMenuPage.NONE else PlayerMenuPage.SUBTITLE
                                        }
                                        .padding(horizontal = 5.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "CC",
                                        color = if (playbackState.subtitleTracks.any { it.isSelected }) LumoLavenderAccent else Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // External Display Output & Screen-Off Quick Buttons (shown when external monitor connected)
                                if (externalDisplayState.connectedDisplays.isNotEmpty()) {
                                    val videoOutActive = externalDisplayState.isPresentationActive || menuPage == PlayerMenuPage.VIDEO_OUTPUT
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(OverlayCircleBg)
                                            .clickable {
                                                menuPage = if (menuPage == PlayerMenuPage.VIDEO_OUTPUT) PlayerMenuPage.NONE else PlayerMenuPage.VIDEO_OUTPUT
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tv,
                                            contentDescription = "视频输出",
                                            tint = if (videoOutActive) LumoLavenderAccent else Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(16.5.dp)
                                        )
                                    }

                                    if (externalDisplayState.isPresentationActive) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(OverlayCircleBg)
                                                .clickable {
                                                    menuPage = PlayerMenuPage.NONE
                                                    onSetPhoneScreenOff(true)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Bedtime,
                                                contentDescription = "息屏投屏",
                                                tint = Color.White.copy(alpha = 0.92f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                // Compact Screen Lock Button right next to `CC`
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(OverlayCircleBg)
                                        .clickable {
                                            menuPage = PlayerMenuPage.NONE
                                            isLocked = true
                                            controlsVisible = true
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LockOpen,
                                        contentDescription = "锁定屏幕",
                                        tint = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.size(16.5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Floating Top-Right 「播放选项」 Popup Card (responsive height & width for slider menus)
            val isWideSliderPage = menuPage in setOf(
                PlayerMenuPage.DISPLAY_AND_SUBTITLE,
                PlayerMenuPage.SUBTITLE_STYLE,
                PlayerMenuPage.ASPECT,
                PlayerMenuPage.VIDEO_OUTPUT
            )
            val popupWidth = if (isWideSliderPage) 312.dp else 276.dp
            val popupMaxHeight = (screenH - 36.dp).coerceIn(240.dp, 420.dp)
            AnimatedVisibility(
                visible = menuPage != PlayerMenuPage.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 16.dp, bottom = 24.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .width(popupWidth)
                        .heightIn(max = popupMaxHeight),
                    shape = RoundedCornerShape(16.dp),
                    color = OverlayCardBg,
                    border = BorderStroke(1.dp, OverlayCardBorder)
                ) {
                    PlayerFloatingOptionsCard(
                        page = menuPage,
                        playbackState = playbackState,
                        sessionMeta = sessionMeta,
                        settings = settings,
                        editingExternalProfile = editingExternalProfile,
                        subStyleReturnToSubTrack = subStyleReturnToSubTrack,
                        externalDisplayState = externalDisplayState,
                        showStatsHud = showStatsHud,
                        onSetEditingExternalProfile = { editingExternalProfile = it },
                        onNavigate = { nextPage ->
                            if (nextPage == PlayerMenuPage.SUBTITLE_STYLE) {
                                subStyleReturnToSubTrack = (menuPage == PlayerMenuPage.SUBTITLE)
                            }
                            menuPage = nextPage
                        },
                        onClose = { menuPage = PlayerMenuPage.NONE },
                        onSetSpeed = onSetSpeed,
                        onSelectAudio = onSelectAudio,
                        onSetAudioDelay = onSetAudioDelay,
                        onSelectSubtitle = onSelectSubtitle,
                        onPickExternalSubtitle = onPickExternalSubtitle,
                        onSetSubtitleDelay = onSetSubtitleDelay,
                        onUpdateSubtitleStyle = { style -> onUpdateSubtitleStyle(editingExternalProfile, style) },
                        onSetAspectMode = { mode -> onSetAspectMode(editingExternalProfile, mode) },
                        onSetVideoScale = { scale -> onSetVideoScale(editingExternalProfile, scale) },
                        onResetDisplayProfile = { onResetDisplayProfile(editingExternalProfile) },
                        onSyncDisplayProfileToOther = { onSyncDisplayProfileToOther(editingExternalProfile) },
                        onUpdateColorConfig = onUpdateColorConfig,
                        onSelectEpisode = { ep ->
                            menuPage = PlayerMenuPage.NONE
                            onSelectEpisode(ep)
                        },
                        onSkipIntro = {
                            menuPage = PlayerMenuPage.NONE
                            onSkipIntro()
                        },
                        onSwitchEngine = onSwitchEngine,
                        onToggleStatsHud = { showStatsHud = !showStatsHud },
                        onEnterPip = {
                            menuPage = PlayerMenuPage.NONE
                            onEnterPip()
                        },
                        onLockScreen = {
                            menuPage = PlayerMenuPage.NONE
                            isLocked = true
                            controlsVisible = true
                        },
                        onOpenExternalPlayer = {
                            menuPage = PlayerMenuPage.NONE
                            onOpenExternalPlayer()
                        },
                        onSelectExternalDisplay = onSelectExternalDisplay,
                        onSwitchToMirrorMode = onSwitchToMirrorMode,
                        onEnterPhoneScreenOff = {
                            menuPage = PlayerMenuPage.NONE
                            onSetPhoneScreenOff(true)
                        },
                        onTogglePhoneLandscapeReversed = onTogglePhoneLandscapeReversed,
                        onTogglePreventHdrBrightness = onTogglePreventHdrBrightness,
                        onToggleAutoExternalOutput = onToggleAutoExternalOutput
                    )
                }
            }
        }

        // 7. Top-Most 0-nit Pure Black OLED Screen-Off Overlay for DP Projection
        if (!isInPip && externalDisplayState.isPhoneScreenOff) {
            BackHandler(enabled = true) {
                onSetPhoneScreenOff(false)
            }
            var showWakeHint by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                showWakeHint = true
                delay(1800L)
                showWakeHint = false
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { /* Block single taps */ },
                            onLongPress = { /* Block long presses */ },
                            onDoubleTap = { onSetPhoneScreenOff(false) }
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {},
                            onDragEnd = {},
                            onDragCancel = {},
                            onDrag = { change, _ -> change.consume() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = showWakeHint,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Text(
                        text = "DP 投屏息屏中 · 双击屏幕或按返回键唤醒手机控制",
                        color = Color.White.copy(alpha = 0.38f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekStepCircularButton(
    seconds: Int,
    isForward: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(25.dp)) {
            val sw = 1.55.dp.toPx()
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = size.width
            val h = size.height
            if (isForward) {
                drawArc(
                    color = Color.White.copy(alpha = 0.92f),
                    startAngle = -50f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = Offset(w * 0.10f, h * 0.12f),
                    size = Size(w * 0.80f, h * 0.80f),
                    style = stroke
                )
                val arrow = Path().apply {
                    moveTo(w * 0.58f, h * 0.06f)
                    lineTo(w * 0.76f, h * 0.20f)
                    lineTo(w * 0.56f, h * 0.30f)
                }
                drawPath(arrow, color = Color.White.copy(alpha = 0.92f), style = stroke)
            } else {
                drawArc(
                    color = Color.White.copy(alpha = 0.92f),
                    startAngle = -130f,
                    sweepAngle = -285f,
                    useCenter = false,
                    topLeft = Offset(w * 0.10f, h * 0.12f),
                    size = Size(w * 0.80f, h * 0.80f),
                    style = stroke
                )
                val arrow = Path().apply {
                    moveTo(w * 0.42f, h * 0.06f)
                    lineTo(w * 0.24f, h * 0.20f)
                    lineTo(w * 0.44f, h * 0.30f)
                }
                drawPath(arrow, color = Color.White.copy(alpha = 0.92f), style = stroke)
            }
        }
        Text(
            text = "$seconds",
            color = Color.White,
            fontSize = 7.5.sp,
            lineHeight = 8.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 1.dp)
        )
    }
}

@Composable
private fun LumoMinimalScrubber(
    progress: Float,
    buffered: Float,
    showBufferSubBar: Boolean = false,
    onScrubChange: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val shownProgress = if (dragging) dragFraction else progress
    val animatedBuffered by androidx.compose.animation.core.animateFloatAsState(
        targetValue = buffered.coerceIn(0f, 1f),
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 220),
        label = "scrubberBufferFill"
    )

    Box(
        modifier = modifier
            .height(if (showBufferSubBar) 32.dp else 26.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onScrubFinished(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        onScrubChange(frac)
                    },
                    onDragEnd = {
                        dragging = false
                        onScrubFinished(dragFraction)
                    },
                    onDragCancel = {
                        dragging = false
                        onScrubFinished(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        onScrubChange(frac)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(if (showBufferSubBar) 24.dp else 16.dp)) {
            val trackH = 3.dp.toPx()
            val mainCenterY = if (showBufferSubBar) 8.5.dp.toPx() else size.height / 2f
            val y = mainCenterY - trackH / 2f
            val r = CornerRadius(trackH / 2f, trackH / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, y),
                size = Size(size.width, trackH),
                cornerRadius = r
            )
            if (!showBufferSubBar && animatedBuffered > shownProgress) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.44f),
                    topLeft = Offset(0f, y),
                    size = Size(size.width * animatedBuffered, trackH),
                    cornerRadius = r
                )
            }
            val activeW = (size.width * shownProgress.coerceIn(0f, 1f)).coerceAtLeast(0f)
            drawRoundRect(
                color = LumoLavenderAccent,
                topLeft = Offset(0f, y),
                size = Size(activeW, trackH),
                cornerRadius = r
            )
            val thumbR = if (dragging) 7.dp.toPx() else 5.5.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = Offset(
                    activeW.coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR)),
                    mainCenterY
                )
            )

            // Dedicated thin white cache/buffer progress bar directly beneath the seekbar for network sources
            if (showBufferSubBar) {
                val bufH = 2.dp.toPx()
                val bufY = size.height - bufH - 1.dp.toPx()
                val bufR = CornerRadius(bufH / 2f, bufH / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(0f, bufY),
                    size = Size(size.width, bufH),
                    cornerRadius = bufR
                )
                val bufW = (size.width * animatedBuffered).coerceAtLeast(0f)
                if (bufW > 0.5f) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.92f),
                        topLeft = Offset(0f, bufY),
                        size = Size(bufW, bufH),
                        cornerRadius = bufR
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerFloatingOptionsCard(
    page: PlayerMenuPage,
    playbackState: PlaybackState,
    sessionMeta: PlayerSessionMeta,
    settings: AppSettings,
    editingExternalProfile: Boolean,
    subStyleReturnToSubTrack: Boolean,
    externalDisplayState: ExternalDisplayState,
    showStatsHud: Boolean,
    onSetEditingExternalProfile: (Boolean) -> Unit,
    onNavigate: (PlayerMenuPage) -> Unit,
    onClose: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSelectAudio: (String) -> Unit,
    onSetAudioDelay: (Long) -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onSetSubtitleDelay: (Long) -> Unit,
    onUpdateSubtitleStyle: (SubtitleStyleConfig) -> Unit,
    onSetAspectMode: (AspectMode) -> Unit,
    onSetVideoScale: (Float) -> Unit,
    onResetDisplayProfile: () -> Unit,
    onSyncDisplayProfileToOther: () -> Unit,
    onUpdateColorConfig: (VideoColorConfig) -> Unit,
    onSelectEpisode: (MediaFileEntity) -> Unit,
    onSkipIntro: () -> Unit,
    onSwitchEngine: (ActiveEngineType) -> Unit,
    onToggleStatsHud: () -> Unit,
    onEnterPip: () -> Unit,
    onLockScreen: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onSelectExternalDisplay: (Int) -> Unit,
    onSwitchToMirrorMode: () -> Unit,
    onEnterPhoneScreenOff: () -> Unit,
    onTogglePhoneLandscapeReversed: () -> Unit,
    onTogglePreventHdrBrightness: () -> Unit,
    onToggleAutoExternalOutput: () -> Unit
) {
    val activeIsExternal = externalDisplayState.isPresentationActive
    val editedAspectMode = settings.effectiveAspectMode(editingExternalProfile)
    val editedVideoScale = settings.effectiveVideoScale(editingExternalProfile)
    val editedSubtitleStyle = settings.effectiveSubtitleStyle(editingExternalProfile)

    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        // Popup Card Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (page != PlayerMenuPage.MAIN) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable {
                            val backTarget = when (page) {
                                PlayerMenuPage.SUBTITLE_STYLE ->
                                    if (subStyleReturnToSubTrack) PlayerMenuPage.SUBTITLE else PlayerMenuPage.DISPLAY_AND_SUBTITLE
                                PlayerMenuPage.ASPECT -> PlayerMenuPage.DISPLAY_AND_SUBTITLE
                                else -> PlayerMenuPage.MAIN
                            }
                            onNavigate(backTarget)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "返回",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = page.title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = OverlayMutedText,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        when (page) {
            PlayerMenuPage.MAIN -> {
                val activeSub = playbackState.subtitleTracks.firstOrNull { it.isSelected }?.title?.take(8)
                    ?: if (playbackState.subtitleTracks.isEmpty()) "自动" else "关闭"
                val activeAudio = playbackState.audioTracks.firstOrNull { it.isSelected }?.title?.take(8) ?: "默认音轨"
                val curEp = sessionMeta.episodes.getOrNull(sessionMeta.currentEpisodeIndex)
                val epLabel = if (curEp?.seasonNumber != null && curEp.episodeNumber != null) {
                    "第 ${curEp.seasonNumber} 季 · 第 ${curEp.episodeNumber} 集"
                } else if (sessionMeta.episodes.size > 1) {
                    "第 ${sessionMeta.currentEpisodeIndex + 1} / ${sessionMeta.episodes.size} 集"
                } else ""
                val activeScalePct = (settings.effectiveVideoScale(activeIsExternal) * 100f).roundToInt()
                val activeModeTag = if (activeIsExternal) "外接" else "普通"
                val displaySummary = "$activeModeTag · ${playbackState.aspectMode.label} $activeScalePct%"

                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    item {
                        if (externalDisplayState.connectedDisplays.isNotEmpty()) {
                            val outBadge = if (externalDisplayState.isPresentationActive) "独立直出" else "手机镜像"
                            OptionMenuRow("视频输出", outBadge) { onNavigate(PlayerMenuPage.VIDEO_OUTPUT) }
                        }
                        OptionMenuRow("播放速度", formatSpeedChip(playbackState.speed)) { onNavigate(PlayerMenuPage.SPEED) }
                        OptionMenuRow("字幕", activeSub) { onNavigate(PlayerMenuPage.SUBTITLE) }
                        OptionMenuRow("音轨", activeAudio) { onNavigate(PlayerMenuPage.AUDIO) }
                        OptionMenuRow("画面与字幕设置", displaySummary) {
                            onSetEditingExternalProfile(activeIsExternal)
                            onNavigate(PlayerMenuPage.DISPLAY_AND_SUBTITLE)
                        }
                        if (sessionMeta.episodes.size > 1) {
                            OptionMenuRow("选集", epLabel) { onNavigate(PlayerMenuPage.EPISODES) }
                        }
                        OptionMenuRow("跳过片头", "", onClick = onSkipIntro)
                        OptionMenuRow("内核与更多", playbackState.engine.badge, showDivider = false) {
                            onNavigate(PlayerMenuPage.ENGINE_TOOLS)
                        }
                    }
                }
            }

            PlayerMenuPage.DISPLAY_AND_SUBTITLE -> {
                val otherModeLabel = if (editingExternalProfile) "普通/镜像" else "外接输出"
                val scalePct = (editedVideoScale * 100f).roundToInt()
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        DisplayProfileModeBar(
                            editingExternalProfile = editingExternalProfile,
                            activeIsExternal = activeIsExternal,
                            onSelectExternal = onSetEditingExternalProfile
                        )
                    }
                    item {
                        OptionMenuRow(
                            title = "画面比例与大小",
                            value = "${editedAspectMode.label} · $scalePct%"
                        ) { onNavigate(PlayerMenuPage.ASPECT) }
                        OptionMenuRow(
                            title = "字幕样式与位置",
                            value = "${editedSubtitleStyle.fontSizeSp.roundToInt()}sp · ${formatSubtitlePosLabel(editedSubtitleStyle.bottomPaddingDp)}",
                            showDivider = false
                        ) { onNavigate(PlayerMenuPage.SUBTITLE_STYLE) }
                    }
                    item {
                        Spacer(Modifier.height(2.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SmallOverlayAction(
                                label = "同步到$otherModeLabel",
                                modifier = Modifier.weight(1f),
                                onClick = onSyncDisplayProfileToOther
                            )
                            SmallOverlayAction(
                                label = "恢复本模式默认",
                                modifier = Modifier.weight(1f),
                                onClick = onResetDisplayProfile
                            )
                        }
                    }
                }
            }

            PlayerMenuPage.SPEED -> {
                // Exact Lumo UI v2 Page 6 bottom: 2x3 speed pill grid!
                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                ) {
                    speeds.chunked(3).forEach { rowSpeeds ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowSpeeds.forEach { spd ->
                                val selected = abs(playbackState.speed - spd) < 0.02f
                                Surface(
                                    onClick = { onSetSpeed(spd) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) OverlaySelectedBg else OverlayTileBg,
                                    border = if (selected) null else BorderStroke(1.dp, OverlayCardBorder)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = formatSpeedChip(spd),
                                            color = if (selected) OverlaySelectedText else Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            PlayerMenuPage.SUBTITLE -> {
                val activeSubStyle = settings.effectiveSubtitleStyle(activeIsExternal)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        val badgeText = when {
                            playbackState.engine == ActiveEngineType.MPV -> "libmpv · 原生 libass 特效字幕"
                            playbackState.isAssSubtitleActive -> "Media3 · libass 特效字幕渲染中"
                            else -> "Media3 · 已启用 libass 特效字幕"
                        }
                        Text(
                            text = badgeText,
                            color = LumoLavenderAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                    item {
                        OptionSelectableTile(
                            title = "关闭字幕",
                            selected = playbackState.subtitleTracks.none { it.isSelected },
                            onClick = { onSelectSubtitle(null) }
                        )
                    }
                    items(playbackState.subtitleTracks) { sub ->
                        OptionSelectableTile(
                            title = sub.title,
                            subtitle = if (sub.isExternal) "外挂字幕" else sub.codec,
                            selected = sub.isSelected,
                            onClick = { onSelectSubtitle(sub.id) }
                        )
                    }
                    item {
                        Surface(
                            onClick = onPickExternalSubtitle,
                            shape = RoundedCornerShape(9.dp),
                            color = OverlayTileBg,
                            border = BorderStroke(1.dp, OverlayCardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "+ 加载本地外挂字幕 (.ass / .srt)",
                                color = LumoLavenderAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 9.dp)
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text("字幕延迟 (${playbackState.subtitleDelayMs} ms)", color = OverlayMutedText, fontSize = 11.5.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            SmallOverlayAction("-0.25s", Modifier.weight(1f)) { onSetSubtitleDelay(playbackState.subtitleDelayMs - 250L) }
                            SmallOverlayAction("归零", Modifier.weight(1f)) { onSetSubtitleDelay(0L) }
                            SmallOverlayAction("+0.25s", Modifier.weight(1f)) { onSetSubtitleDelay(playbackState.subtitleDelayMs + 250L) }
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        OptionMenuRow(
                            title = "样式与位置 (${if (activeIsExternal) "外接输出" else "普通/镜像"})",
                            value = "${activeSubStyle.fontSizeSp.roundToInt()}sp · ${formatSubtitlePosLabel(activeSubStyle.bottomPaddingDp)}",
                            showDivider = false
                        ) {
                            onSetEditingExternalProfile(activeIsExternal)
                            onNavigate(PlayerMenuPage.SUBTITLE_STYLE)
                        }
                    }
                }
            }

            PlayerMenuPage.SUBTITLE_STYLE -> {
                val activeVisual = SubtitleVisualStyle.fromString(editedSubtitleStyle.visualStyle)
                val decoded = remember(editedSubtitleStyle.textColorArgb) {
                    subtitleArgbToHsv3(editedSubtitleStyle.textColorArgb)
                }
                var heldHue by remember { mutableFloatStateOf(decoded.hue) }
                var heldVal by remember { mutableFloatStateOf(decoded.value) }
                LaunchedEffect(editedSubtitleStyle.textColorArgb) {
                    if (decoded.saturation > 0.02f) heldHue = decoded.hue
                    heldVal = decoded.value
                }
                val grayBase = Color(subtitleHsvToArgb(heldHue, 0f, heldVal))
                val pureHueColor = Color(subtitleHsvToArgb(heldHue, 1f, heldVal.coerceAtLeast(0.18f)))
                val currentTextColor = Color(editedSubtitleStyle.textColorArgb)

                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        DisplayProfileModeBar(
                            editingExternalProfile = editingExternalProfile,
                            activeIsExternal = activeIsExternal,
                            onSelectExternal = onSetEditingExternalProfile
                        )
                    }
                    if (playbackState.engine == ActiveEngineType.MEDIA3 && playbackState.isAssSubtitleActive) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = LumoLavenderAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, LumoLavenderAccent.copy(alpha = 0.42f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "当前为 ASS 特效字幕，由脚本排版；切换 MPV 可自由缩放与移动",
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        onClick = { onSwitchEngine(ActiveEngineType.MPV) },
                                        shape = RoundedCornerShape(7.dp),
                                        color = OverlaySelectedBg
                                    ) {
                                        Text(
                                            text = "切至 MPV",
                                            color = OverlaySelectedText,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("字幕样式", color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.height(5.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SubtitleVisualStyle.entries.chunked(3).forEach { rowPresets ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    rowPresets.forEach { preset ->
                                        val sel = activeVisual == preset
                                        Surface(
                                            onClick = {
                                                val nextColor = when (preset) {
                                                    SubtitleVisualStyle.PURE_BLACK, SubtitleVisualStyle.WHITE_BOX, SubtitleVisualStyle.WHITE_STROKE -> 0xFF101014L
                                                    else -> if ((editedSubtitleStyle.textColorArgb and 0xFFFFFFL) <= 0x222222L) 0xFFFFFFFFL else editedSubtitleStyle.textColorArgb
                                                }
                                                val nextAlpha = when (preset) {
                                                    SubtitleVisualStyle.BLACK_STROKE, SubtitleVisualStyle.WHITE_STROKE, SubtitleVisualStyle.PURE_BLACK -> 0f
                                                    SubtitleVisualStyle.WHITE_BOX -> 0.92f
                                                    SubtitleVisualStyle.BORDER_BOX -> 0.60f
                                                    SubtitleVisualStyle.CLASSIC -> if (editedSubtitleStyle.backgroundBoxAlpha < 0.05f) 0.45f else editedSubtitleStyle.backgroundBoxAlpha
                                                }
                                                onUpdateSubtitleStyle(
                                                    editedSubtitleStyle.copy(
                                                        visualStyle = preset.name,
                                                        textColorArgb = nextColor,
                                                        backgroundBoxAlpha = nextAlpha
                                                    )
                                                )
                                            },
                                            modifier = Modifier.weight(1f).height(30.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (sel) OverlaySelectedBg else OverlayTileBg,
                                            border = if (sel) null else BorderStroke(1.dp, OverlayCardBorder)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = preset.badge,
                                                    color = if (sel) OverlaySelectedText else Color.White,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        val sizeSp = editedSubtitleStyle.fontSizeSp.coerceIn(8f, 72f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("字号", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(
                                "${sizeSp.roundToInt()} sp",
                                color = LumoLavenderAccent,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            OverlayMiniStepButton("−") {
                                onUpdateSubtitleStyle(editedSubtitleStyle.copy(fontSizeSp = (sizeSp - 1f).coerceIn(8f, 72f)))
                            }
                            OverlayMiniStepButton("+") {
                                onUpdateSubtitleStyle(editedSubtitleStyle.copy(fontSizeSp = (sizeSp + 1f).coerceIn(8f, 72f)))
                            }
                        }
                        LumoContinuousSlider(
                            value = sizeSp,
                            valueRange = 8f..72f,
                            activeColor = LumoLavenderAccent,
                            inactiveColor = OverlayTileBg,
                            thumbBorderColor = OverlayCardBg,
                            onValueChange = { onUpdateSubtitleStyle(editedSubtitleStyle.copy(fontSizeSp = it)) }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(14f, 20f, 28f, 40f, 56f).forEach { presetSp ->
                                val isSel = abs(sizeSp - presetSp) < 1.1f
                                OverlayPresetPill(
                                    label = "${presetSp.roundToInt()}",
                                    selected = isSel,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    onUpdateSubtitleStyle(editedSubtitleStyle.copy(fontSizeSp = presetSp))
                                }
                            }
                        }
                    }
                    item {
                        val padDp = editedSubtitleStyle.bottomPaddingDp.coerceIn(0f, 200f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("垂直位置 (底→顶)", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(formatSubtitlePosLabel(padDp), color = LumoLavenderAccent, fontSize = 11.5.sp)
                            OverlayMiniStepButton("−") {
                                onUpdateSubtitleStyle(editedSubtitleStyle.copy(bottomPaddingDp = (padDp - 4f).coerceIn(0f, 200f)))
                            }
                            OverlayMiniStepButton("+") {
                                onUpdateSubtitleStyle(editedSubtitleStyle.copy(bottomPaddingDp = (padDp + 4f).coerceIn(0f, 200f)))
                            }
                        }
                        LumoContinuousSlider(
                            value = padDp,
                            valueRange = 0f..200f,
                            activeColor = LumoLavenderAccent,
                            inactiveColor = OverlayTileBg,
                            thumbBorderColor = OverlayCardBg,
                            onValueChange = { onUpdateSubtitleStyle(editedSubtitleStyle.copy(bottomPaddingDp = it)) }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("底边" to 0f, "偏下" to 24f, "居中" to 100f, "顶边" to 192f).forEach { (label, targetDp) ->
                                val isSel = abs(padDp - targetDp) < 6f
                                OverlayPresetPill(
                                    label = label,
                                    selected = isSel,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    onUpdateSubtitleStyle(editedSubtitleStyle.copy(bottomPaddingDp = targetDp))
                                }
                            }
                        }
                    }
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("调色盘", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Box(Modifier.size(13.dp).clip(CircleShape).background(currentTextColor).border(1.dp, OverlayCardBorder, CircleShape))
                            Text(formatArgbHex(editedSubtitleStyle.textColorArgb), color = OverlayMutedText, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        Spacer(Modifier.height(5.dp))
                        LumoColorPalette2D(
                            hue = heldHue,
                            saturation = decoded.saturation,
                            value = heldVal,
                            height = 68.dp,
                            onPickHueValue = { h, v ->
                                heldHue = h
                                heldVal = v
                                val s = if (decoded.saturation < 0.12f && v > 0.15f) 0.78f else decoded.saturation
                                onUpdateSubtitleStyle(editedSubtitleStyle.copy(textColorArgb = subtitleHsvToArgb(h, s, v)))
                            }
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("浓度", color = OverlayMutedText, fontSize = 11.sp)
                            LumoContinuousSlider(
                                value = decoded.saturation,
                                valueRange = 0f..1f,
                                trackBrush = Brush.horizontalGradient(listOf(grayBase, pureHueColor)),
                                thumbColor = currentTextColor,
                                thumbBorderColor = OverlayCardBg,
                                onValueChange = { s ->
                                    onUpdateSubtitleStyle(editedSubtitleStyle.copy(textColorArgb = subtitleHsvToArgb(heldHue, s, heldVal)))
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        val alphaPct = (editedSubtitleStyle.backgroundBoxAlpha.coerceIn(0f, 1f) * 100f).roundToInt()
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("背景透明度", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text("$alphaPct%", color = LumoLavenderAccent, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                        }
                        LumoContinuousSlider(
                            value = editedSubtitleStyle.backgroundBoxAlpha.coerceIn(0f, 1f),
                            valueRange = 0f..1f,
                            activeColor = LumoLavenderAccent,
                            inactiveColor = OverlayTileBg,
                            thumbBorderColor = OverlayCardBg,
                            onValueChange = { onUpdateSubtitleStyle(editedSubtitleStyle.copy(backgroundBoxAlpha = it)) }
                        )
                    }
                }
            }

            PlayerMenuPage.AUDIO -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (playbackState.audioTracks.isEmpty()) {
                        item { Text("当前流暂无可切换多音轨", color = OverlayMutedText, fontSize = 12.5.sp) }
                    } else {
                        items(playbackState.audioTracks) { track ->
                            OptionSelectableTile(
                                title = track.title,
                                subtitle = listOfNotNull(track.language, track.codec).joinToString(" · "),
                                selected = track.isSelected,
                                onClick = { onSelectAudio(track.id) }
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text("音频延迟 (${playbackState.audioDelayMs} ms)", color = OverlayMutedText, fontSize = 11.5.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            SmallOverlayAction("-100ms", Modifier.weight(1f)) { onSetAudioDelay(playbackState.audioDelayMs - 100L) }
                            SmallOverlayAction("重置", Modifier.weight(1f)) { onSetAudioDelay(0L) }
                            SmallOverlayAction("+100ms", Modifier.weight(1f)) { onSetAudioDelay(playbackState.audioDelayMs + 100L) }
                        }
                    }
                }
            }

            PlayerMenuPage.ASPECT -> {
                val modes = AspectMode.entries
                val scalePct = (editedVideoScale * 100f).roundToInt()
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        DisplayProfileModeBar(
                            editingExternalProfile = editingExternalProfile,
                            activeIsExternal = activeIsExternal,
                            onSelectExternal = onSetEditingExternalProfile
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("画面大小", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(
                                "$scalePct%",
                                color = LumoLavenderAccent,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            OverlayMiniStepButton("−") {
                                onSetVideoScale((editedVideoScale - 0.05f).coerceIn(0.50f, 1.50f))
                            }
                            OverlayMiniStepButton("+") {
                                onSetVideoScale((editedVideoScale + 0.05f).coerceIn(0.50f, 1.50f))
                            }
                        }
                        LumoContinuousSlider(
                            value = editedVideoScale.coerceIn(0.50f, 1.50f),
                            valueRange = 0.50f..1.50f,
                            activeColor = LumoLavenderAccent,
                            inactiveColor = OverlayTileBg,
                            thumbBorderColor = OverlayCardBg,
                            onValueChange = { raw ->
                                val snapped = if (abs(raw - 1.0f) < 0.018f) 1.0f else raw
                                onSetVideoScale(snapped)
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(0.75f, 0.90f, 1.00f, 1.10f, 1.25f).forEach { presetScale ->
                                val isSel = abs(editedVideoScale - presetScale) < 0.015f
                                OverlayPresetPill(
                                    label = "${(presetScale * 100f).roundToInt()}%",
                                    selected = isSel,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    onSetVideoScale(presetScale)
                                }
                            }
                        }
                    }
                    item {
                        Text("画面比例", color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.height(5.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            modes.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                                    pair.forEach { mode ->
                                        val selected = editedAspectMode == mode
                                        Surface(
                                            onClick = { onSetAspectMode(mode) },
                                            modifier = Modifier.weight(1f).height(33.dp),
                                            shape = RoundedCornerShape(9.dp),
                                            color = if (selected) OverlaySelectedBg else OverlayTileBg,
                                            border = if (selected) null else BorderStroke(1.dp, OverlayCardBorder)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = mode.label,
                                                    color = if (selected) OverlaySelectedText else Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            PlayerMenuPage.EPISODES -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(sessionMeta.episodes) { ep ->
                        val isCurrent = ep.id == sessionMeta.fileId
                        val epCode = if (ep.seasonNumber != null && ep.episodeNumber != null) {
                            "第 ${ep.seasonNumber} 季 · 第 ${ep.episodeNumber} 集"
                        } else ""
                        OptionSelectableTile(
                            title = listOf(epCode, ep.episodeTitle ?: ep.fileName).filter { it.isNotBlank() }.joinToString(" · "),
                            selected = isCurrent,
                            onClick = { onSelectEpisode(ep) }
                        )
                    }
                }
            }

            PlayerMenuPage.VIDEO_OUTPUT -> {
                val extScalePct = (settings.effectiveVideoScale(true) * 100f).roundToInt()
                val extAspect = settings.effectiveAspectMode(true)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (externalDisplayState.connectedDisplays.isEmpty()) {
                        item {
                            Text(
                                text = "未检测到 USB-C DP / HDMI / 无线外接显示器。接入扩展坞或便携屏后可自动开启独立全屏高清直出。",
                                color = OverlayMutedText,
                                fontSize = 11.5.sp
                            )
                        }
                    } else {
                        items(externalDisplayState.connectedDisplays) { disp ->
                            val selected = externalDisplayState.isPresentationActive &&
                                externalDisplayState.activeDisplayId == disp.displayId
                            OptionSelectableTile(
                                title = disp.name,
                                subtitle = "${disp.specBadge} · 独立全分辨率直出",
                                selected = selected,
                                onClick = { onSelectExternalDisplay(disp.displayId) }
                            )
                        }
                        item {
                            OptionSelectableTile(
                                title = "切回手机 / 系统镜像",
                                subtitle = "在手机屏幕渲染画面，外屏跟随镜像",
                                selected = !externalDisplayState.isPresentationActive,
                                onClick = onSwitchToMirrorMode
                            )
                        }
                        item {
                            Surface(
                                onClick = onEnterPhoneScreenOff,
                                shape = RoundedCornerShape(9.dp),
                                color = OverlaySelectedBg,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bedtime,
                                        contentDescription = null,
                                        tint = OverlaySelectedText,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (externalDisplayState.isPresentationActive) {
                                            "立即息屏投屏 (OLED 纯黑防误触)"
                                        } else {
                                            "切至独立直出并息屏"
                                        },
                                        color = OverlaySelectedText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(2.dp))
                        OptionMenuRow(
                            title = "外接画面与字幕独立配置",
                            value = "${extAspect.label} · $extScalePct%"
                        ) {
                            onSetEditingExternalProfile(true)
                            onNavigate(PlayerMenuPage.DISPLAY_AND_SUBTITLE)
                        }
                        OptionMenuRow(
                            title = "翻转手机手持方向 (180°)",
                            value = if (externalDisplayState.phoneLandscapeReversed) "反向横屏" else "标准横屏",
                            onClick = onTogglePhoneLandscapeReversed
                        )
                        OptionMenuRow(
                            title = "防 HDR 锁死最高亮度",
                            value = if (settings.preventHdrMaxBrightness) "已开启" else "已关闭",
                            onClick = onTogglePreventHdrBrightness
                        )
                        OptionMenuRow(
                            title = "接入外屏自动直出",
                            value = if (settings.autoExternalDisplayOutput) "已开启" else "已关闭",
                            showDivider = false,
                            onClick = onToggleAutoExternalOutput
                        )
                    }
                }
            }

            PlayerMenuPage.ENGINE_TOOLS -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    item {
                        Text("切换播放内核（双内核均支持 libass）", color = OverlayMutedText, fontSize = 11.sp)
                        Spacer(Modifier.height(5.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ActiveEngineType.entries.forEach { eng ->
                                val selected = playbackState.engine == eng
                                Surface(
                                    onClick = { onSwitchEngine(eng) },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (selected) OverlaySelectedBg else OverlayTileBg,
                                    border = if (selected) null else BorderStroke(1.dp, OverlayCardBorder)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = eng.badge,
                                            color = if (selected) OverlaySelectedText else Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        OptionMenuRow(
                            title = "防 HDR 锁死最高亮度",
                            value = if (settings.preventHdrMaxBrightness) "已开启" else "已关闭",
                            onClick = onTogglePreventHdrBrightness
                        )
                        OptionMenuRow(
                            title = "视频输出",
                            value = if (externalDisplayState.connectedDisplays.isNotEmpty()) {
                                if (externalDisplayState.isPresentationActive) "独立直出" else "手机镜像"
                            } else {
                                "未连接"
                            }
                        ) {
                            onNavigate(PlayerMenuPage.VIDEO_OUTPUT)
                        }
                        OptionMenuRow("视频调色", if (playbackState.colorConfig.isDefault) "默认" else "已调整") {
                            onNavigate(PlayerMenuPage.COLOR)
                        }
                        OptionMenuRow("媒体信息 HUD", if (showStatsHud) "已开启" else "已关闭", onClick = onToggleStatsHud)
                        OptionMenuRow("画中画 (PiP)", "", onClick = onEnterPip)
                        OptionMenuRow("锁屏防误触", "", onClick = onLockScreen)
                        OptionMenuRow("外部播放器打开", "", showDivider = false, onClick = onOpenExternalPlayer)
                    }
                }
            }

            PlayerMenuPage.COLOR -> {
                if (playbackState.engine != ActiveEngineType.MPV) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "实时 GPU 调色由 libmpv 驱动，当前为 Media3 内核。",
                            color = OverlayMutedText,
                            fontSize = 12.sp
                        )
                        Surface(
                            onClick = { onSwitchEngine(ActiveEngineType.MPV) },
                            shape = RoundedCornerShape(10.dp),
                            color = OverlaySelectedBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "无缝切换至 libmpv 调色",
                                color = OverlaySelectedText,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 9.dp)
                            )
                        }
                    }
                } else {
                    val c = playbackState.colorConfig
                    LazyColumn {
                        item {
                            CompactColorSlider("亮度", c.brightness) { onUpdateColorConfig(c.copy(brightness = it)) }
                            CompactColorSlider("对比度", c.contrast) { onUpdateColorConfig(c.copy(contrast = it)) }
                            CompactColorSlider("饱和度", c.saturation) { onUpdateColorConfig(c.copy(saturation = it)) }
                            CompactColorSlider("伽马", c.gamma) { onUpdateColorConfig(c.copy(gamma = it)) }
                            TextButton(onClick = { onUpdateColorConfig(VideoColorConfig()) }) {
                                Text("恢复默认色彩", color = LumoLavenderAccent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            PlayerMenuPage.NONE -> Unit
        }
    }
}

@Composable
private fun OptionMenuRow(
    title: String,
    value: String,
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.5.sp,
                modifier = Modifier.weight(1f)
            )
            if (value.isNotBlank()) {
                Text(
                    text = value,
                    color = OverlayMutedText,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(3.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = OverlayMutedText.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.6.dp, color = OverlayHairline)
        }
    }
}

@Composable
private fun OptionSelectableTile(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) OverlaySelectedBg else OverlayTileBg,
        border = if (selected) null else BorderStroke(1.dp, OverlayCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (selected) OverlaySelectedText else Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = if (selected) OverlaySelectedText.copy(alpha = 0.75f) else OverlayMutedText,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = OverlaySelectedText, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun DisplayProfileModeBar(
    editingExternalProfile: Boolean,
    activeIsExternal: Boolean,
    onSelectExternal: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(OverlayTileBg)
                .border(1.dp, OverlayCardBorder, RoundedCornerShape(9.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(false to "普通 / 镜像", true to "外接输出").forEach { (isExt, label) ->
                val selected = editingExternalProfile == isExt
                val isLive = activeIsExternal == isExt
                Surface(
                    onClick = { onSelectExternal(isExt) },
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp),
                    shape = RoundedCornerShape(7.dp),
                    color = if (selected) OverlaySelectedBg else Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isLive) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Color(0xFF10B981) else LumoLavenderAccent)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = label,
                            color = if (selected) OverlaySelectedText else Color.White.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
        val hintText = if (editingExternalProfile == activeIsExternal) {
            if (activeIsExternal) "当前外接独立输出中，调整即时生效并独立保存"
            else "当前普通/镜像模式中，调整即时生效并独立保存"
        } else {
            if (editingExternalProfile) "正在预设外接输出参数（接入独立直出时自动生效）"
            else "正在预设普通/镜像参数（切回手机/镜像时自动生效）"
        }
        Text(
            text = hintText,
            color = OverlayMutedText,
            fontSize = 10.sp,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun OverlayMiniStepButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(width = 26.dp, height = 22.dp),
        shape = RoundedCornerShape(6.dp),
        color = OverlayTileBg,
        border = BorderStroke(1.dp, OverlayCardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun OverlayPresetPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(25.dp),
        shape = RoundedCornerShape(7.dp),
        color = if (selected) OverlaySelectedBg else OverlayTileBg,
        border = if (selected) null else BorderStroke(1.dp, OverlayCardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) OverlaySelectedText else Color.White.copy(alpha = 0.90f),
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SmallOverlayAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(30.dp),
        shape = RoundedCornerShape(8.dp),
        color = OverlayTileBg,
        border = BorderStroke(1.dp, OverlayCardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun CompactColorSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(if (value > 0) "+$value" else "$value", color = LumoLavenderAccent, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = -50f..50f
        )
    }
}

private fun formatSpeedChip(speed: Float): String {
    return if (abs(speed - speed.roundToInt()) < 0.01f) {
        "${speed.roundToInt()}.0×"
    } else {
        val text = "%.2f".format(speed).trimEnd('0').trimEnd('.')
        "${text}×"
    }
}

private fun computeVideoSurfaceModifier(
    containerW: Dp,
    containerH: Dp,
    videoW: Int,
    videoH: Int,
    aspectMode: AspectMode,
    videoScale: Float = 1.0f,
    isMpvEngine: Boolean = false
): Modifier {
    // libmpv 在全屏 Surface 上直接完成比例、缩放与黑边区字幕渲染，避免双重缩放与裁切字幕。
    if (isMpvEngine) {
        return Modifier.fillMaxSize()
    }
    val scale = videoScale.coerceIn(0.50f, 1.50f)
    val cw = containerW.value.coerceAtLeast(1f)
    val ch = containerH.value.coerceAtLeast(1f)
    if (aspectMode == AspectMode.FILL) {
        return if (abs(scale - 1.0f) < 0.005f) {
            Modifier.fillMaxSize()
        } else {
            Modifier.size(width = (cw * scale).dp, height = (ch * scale).dp)
        }
    }
    val targetRatio = when (aspectMode) {
        AspectMode.RATIO_16_9 -> 16f / 9f
        AspectMode.RATIO_4_3 -> 4f / 3f
        AspectMode.RATIO_21_9 -> 21f / 9f
        AspectMode.FIT, AspectMode.ORIGINAL, AspectMode.ZOOM -> {
            if (videoW > 0 && videoH > 0) videoW.toFloat() / videoH.toFloat() else 16f / 9f
        }
        AspectMode.FILL -> 16f / 9f
    }
    val containerRatio = cw / ch

    val (w, h) = when (aspectMode) {
        AspectMode.ZOOM -> {
            if (targetRatio > containerRatio) (ch * targetRatio) to ch else cw to (cw / targetRatio)
        }
        AspectMode.ORIGINAL -> {
            val base = if (targetRatio > containerRatio) cw to (cw / targetRatio) else (ch * targetRatio) to ch
            (base.first * 0.92f) to (base.second * 0.92f)
        }
        else -> {
            if (targetRatio > containerRatio) cw to (cw / targetRatio) else (ch * targetRatio) to ch
        }
    }
    return Modifier.size(width = (w * scale).dp, height = (h * scale).dp)
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
