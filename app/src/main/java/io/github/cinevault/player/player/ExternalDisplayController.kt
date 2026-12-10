package io.github.cinevault.player.player

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.model.SubtitleVisualStyle
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.widget.AssSubtitleView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ExternalOutputMode(val label: String) {
    INDEPENDENT_PRESENTATION("独立全屏直出"),
    MIRROR_PHONE("跟随手机镜像")
}

data class ExternalDisplayInfo(
    val displayId: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val refreshRateHz: Float
) {
    val specBadge: String
        get() {
            val hz = if (abs(refreshRateHz - refreshRateHz.roundToInt()) < 0.05f) {
                "${refreshRateHz.roundToInt()}Hz"
            } else {
                "%.2fHz".format(refreshRateHz)
            }
            return if (width > 0 && height > 0) "${width}×${height} $hz" else hz
        }
}

data class ExternalDisplayState(
    val connectedDisplays: List<ExternalDisplayInfo> = emptyList(),
    val activeDisplayId: Int? = null,
    val outputMode: ExternalOutputMode = ExternalOutputMode.INDEPENDENT_PRESENTATION,
    val isPhoneScreenOff: Boolean = false,
    val phoneLandscapeReversed: Boolean = false
) {
    val isPresentationActive: Boolean
        get() = activeDisplayId != null && outputMode == ExternalOutputMode.INDEPENDENT_PRESENTATION

    val activeDisplay: ExternalDisplayInfo?
        get() = connectedDisplays.firstOrNull { it.displayId == activeDisplayId }
            ?: connectedDisplays.firstOrNull()
}

internal fun computeExternalSurfaceSizePx(
    containerW: Int,
    containerH: Int,
    videoW: Int,
    videoH: Int,
    aspectMode: AspectMode,
    videoScale: Float = 1.0f,
    isMpvEngine: Boolean = false
): Pair<Int, Int> {
    val cw = containerW.coerceAtLeast(1)
    val ch = containerH.coerceAtLeast(1)
    if (isMpvEngine) {
        // libmpv renders video-zoom / aspect / margins natively on GPU so keeping SurfaceView full-screen
        // prevents double-scaling conflicts and preserves full 0..100% subtitle margin area.
        return cw to ch
    }
    val scale = videoScale.coerceIn(0.50f, 1.50f)
    if (aspectMode == AspectMode.FILL) {
        return (cw * scale).roundToInt().coerceAtLeast(1) to (ch * scale).roundToInt().coerceAtLeast(1)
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
    val containerRatio = cw.toFloat() / ch.toFloat()
    val (baseW, baseH) = when (aspectMode) {
        AspectMode.ZOOM -> {
            if (targetRatio > containerRatio) (ch * targetRatio) to ch.toFloat()
            else cw.toFloat() to (cw / targetRatio)
        }
        AspectMode.ORIGINAL -> {
            val fit = if (targetRatio > containerRatio) cw.toFloat() to (cw / targetRatio)
            else (ch * targetRatio) to ch.toFloat()
            (fit.first * 0.92f) to (fit.second * 0.92f)
        }
        else -> {
            if (targetRatio > containerRatio) cw.toFloat() to (cw / targetRatio)
            else (ch * targetRatio) to ch.toFloat()
        }
    }
    return (baseW * scale).roundToInt().coerceAtLeast(1) to (baseH * scale).roundToInt().coerceAtLeast(1)
}

internal fun computeExternalSubtitleFontPx(fontSizeSp: Float, containerHeightPx: Int): Float {
    val safeH = containerHeightPx.coerceAtLeast(360)
    // Normalize relative to 390dp phone landscape reference height so external 720p/1080p/4K monitors
    // render consistent readable sizes across the full 8sp..72sp range regardless of ROM scaledDensity.
    return (fontSizeSp.coerceIn(8f, 72f) * (safeH / 390f))
        .coerceIn(14f, safeH * 0.24f)
}

internal fun computeExternalSubtitleBottomMarginPx(
    bottomPaddingDp: Float,
    containerHeightPx: Int,
    subtitleHeightPx: Int
): Int {
    val maxBottom = (containerHeightPx - subtitleHeightPx).coerceAtLeast(0)
    val posFrac = (bottomPaddingDp / 200f).coerceIn(0f, 1f)
    return (maxBottom * posFrac).roundToInt().coerceIn(0, maxBottom)
}

/**
 * Dedicated full-resolution hardware-accelerated external monitor Presentation window
 * for USB-C DisplayPort / HDMI / Miracast secondary displays.
 */
class LumoExternalVideoPresentation(
    outerContext: Context,
    display: Display,
    private val onExternalSurfaceReady: (SurfaceView) -> Unit,
    private val onExternalSurfaceDestroyed: (SurfaceView) -> Unit
) : Presentation(outerContext, display) {

    private var rootLayout: FrameLayout? = null
    private var videoContainer: FrameLayout? = null
    var surfaceView: SurfaceView? = null
        private set
    private var assOverlayContainer: FrameLayout? = null
    private var mountedAssHandler: AssHandler? = null
    private var mountedAssView: AssSubtitleView? = null
    private var subtitleTextView: TextView? = null

    private var latestPlaybackState: PlaybackState = PlaybackState()
    private var latestAssHandler: AssHandler? = null
    private var latestSubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig()

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            val sv = surfaceView ?: return
            if (holder.surface?.isValid == true) {
                onExternalSurfaceReady(sv)
            }
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            val sv = surfaceView ?: return
            onExternalSurfaceDestroyed(sv)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window?.let { win ->
            win.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            )
            win.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            win.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            WindowCompat.setDecorFitsSystemWindows(win, false)
            val controller = WindowInsetsControllerCompat(win, win.decorView)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val root = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            clipChildren = true
            isClickable = false
            isFocusable = false
        }

        val vContainer = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            clipChildren = true
        }

        val sv = SurfaceView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            holder.addCallback(surfaceCallback)
        }
        vContainer.addView(sv)

        val assHost = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            isClickable = false
            isFocusable = false
        }
        vContainer.addView(assHost)

        val initialW = display.mode?.physicalWidth?.takeIf { it > 0 } ?: 1920
        val initialH = display.mode?.physicalHeight?.takeIf { it > 0 } ?: 1080
        val (initTargetW, initTargetH) = computeExternalSurfaceSizePx(
            containerW = initialW,
            containerH = initialH,
            videoW = latestPlaybackState.videoWidth,
            videoH = latestPlaybackState.videoHeight,
            aspectMode = latestPlaybackState.aspectMode,
            videoScale = latestPlaybackState.videoScale,
            isMpvEngine = latestPlaybackState.engine == ActiveEngineType.MPV
        )
        root.addView(
            vContainer,
            FrameLayout.LayoutParams(initTargetW, initTargetH, Gravity.CENTER)
        )

        val subTv = TextView(context).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            isClickable = false
            isFocusable = false
            val hPad = dpToPx(18f)
            val vPad = dpToPx(7f)
            setPadding(hPad, vPad, hPad, vPad)
        }
        root.addView(
            subTv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                leftMargin = dpToPx(32f)
                rightMargin = dpToPx(32f)
                bottomMargin = dpToPx(36f)
            }
        )

        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                updateVideoDimensions()
                updateTextSubtitleView()
            }
        }

        rootLayout = root
        videoContainer = vContainer
        surfaceView = sv
        assOverlayContainer = assHost
        subtitleTextView = subTv

        setContentView(root)
        applyPresentationState()

        if (sv.holder.surface?.isValid == true && sv.width > 0 && sv.height > 0) {
            onExternalSurfaceReady(sv)
        }
    }

    fun updateState(
        playbackState: PlaybackState,
        assHandler: AssHandler?,
        subtitleStyle: SubtitleStyleConfig
    ) {
        latestPlaybackState = playbackState
        latestAssHandler = assHandler
        latestSubtitleStyle = subtitleStyle
        if (rootLayout != null) {
            applyPresentationState()
        }
    }

    private fun applyPresentationState() {
        updateVideoDimensions()
        updateAssOverlayView()
        updateTextSubtitleView()
    }

    private fun updateVideoDimensions() {
        val root = rootLayout ?: return
        val vContainer = videoContainer ?: return
        val cw = root.width.takeIf { it > 0 }
            ?: display.mode?.physicalWidth?.takeIf { it > 0 }
            ?: 1920
        val ch = root.height.takeIf { it > 0 }
            ?: display.mode?.physicalHeight?.takeIf { it > 0 }
            ?: 1080
        val (targetW, targetH) = computeExternalSurfaceSizePx(
            containerW = cw,
            containerH = ch,
            videoW = latestPlaybackState.videoWidth,
            videoH = latestPlaybackState.videoHeight,
            aspectMode = latestPlaybackState.aspectMode,
            videoScale = latestPlaybackState.videoScale,
            isMpvEngine = latestPlaybackState.engine == ActiveEngineType.MPV
        )
        val lp = vContainer.layoutParams as? FrameLayout.LayoutParams
        if (lp == null || lp.width != targetW || lp.height != targetH) {
            vContainer.layoutParams = FrameLayout.LayoutParams(targetW, targetH, Gravity.CENTER)
        }
    }

    private fun updateAssOverlayView() {
        val assHost = assOverlayContainer ?: return
        val wantAss = latestPlaybackState.engine == ActiveEngineType.MEDIA3 && latestAssHandler != null
        if (!wantAss) {
            if (mountedAssView != null) {
                assHost.removeAllViews()
                mountedAssView = null
                mountedAssHandler = null
            }
            assHost.visibility = View.INVISIBLE
            return
        }

        val handler = latestAssHandler!!
        if (mountedAssHandler !== handler || mountedAssView == null) {
            assHost.removeAllViews()
            val assView = AssSubtitleView(context, handler).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                isClickable = false
                isFocusable = false
            }
            assHost.addView(assView)
            mountedAssHandler = handler
            mountedAssView = assView
        }
        val visible = latestPlaybackState.isAssSubtitleActive
        assHost.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        mountedAssView?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    private fun updateTextSubtitleView() {
        val tv = subtitleTextView ?: return
        val st = latestPlaybackState
        val showPlainSub = st.engine == ActiveEngineType.MEDIA3 &&
            !st.isAssSubtitleActive &&
            st.activeSubtitleText.isNotBlank()
        if (!showPlainSub) {
            if (tv.visibility != View.GONE) {
                tv.visibility = View.GONE
            }
            return
        }

        val style = latestSubtitleStyle
        val visual = SubtitleVisualStyle.fromString(style.visualStyle)
        val rootW = rootLayout?.width?.takeIf { it > 0 }
            ?: display.mode?.physicalWidth?.takeIf { it > 0 }
            ?: 1920
        val rootH = rootLayout?.height?.takeIf { it > 0 }
            ?: display.mode?.physicalHeight?.takeIf { it > 0 }
            ?: 1080
        tv.text = st.activeSubtitleText
        val fontPx = computeExternalSubtitleFontPx(style.fontSizeSp, rootH)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, fontPx)
        val typefaceStyle = when {
            style.boldText && style.italicText -> Typeface.BOLD_ITALIC
            style.boldText -> Typeface.BOLD
            style.italicText -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        tv.setTypeface(Typeface.DEFAULT, typefaceStyle)

        val rgb = (style.textColorArgb.toInt() and 0x00FFFFFF) or (0xFF shl 24)
        val fgColor = when (visual) {
            SubtitleVisualStyle.PURE_BLACK,
            SubtitleVisualStyle.WHITE_BOX,
            SubtitleVisualStyle.WHITE_STROKE -> Color.rgb(0x10, 0x10, 0x14)
            else -> rgb
        }
        tv.setTextColor(fgColor)

        val bgDrawable = GradientDrawable().apply {
            cornerRadius = dpToPx(8f).toFloat()
            when (visual) {
                SubtitleVisualStyle.BLACK_STROKE -> {
                    setColor(Color.TRANSPARENT)
                    tv.setShadowLayer(6f, 0f, 2f, Color.BLACK)
                }
                SubtitleVisualStyle.WHITE_STROKE -> {
                    setColor(Color.argb(190, 255, 255, 255))
                    tv.setShadowLayer(4f, 0f, 1f, Color.WHITE)
                }
                SubtitleVisualStyle.PURE_BLACK -> {
                    val a = (style.backgroundBoxAlpha.coerceIn(0f, 1f) * 0.75f * 255f).roundToInt().coerceIn(0, 255)
                    setColor(Color.argb(a, 255, 255, 255))
                    tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                }
                SubtitleVisualStyle.WHITE_BOX -> {
                    val a = (style.backgroundBoxAlpha.coerceAtLeast(0.82f) * 255f).roundToInt().coerceIn(0, 255)
                    setColor(Color.argb(a, 255, 255, 255))
                    tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                }
                SubtitleVisualStyle.BORDER_BOX -> {
                    val a = (style.backgroundBoxAlpha.coerceAtLeast(0.55f) * 255f).roundToInt().coerceIn(0, 255)
                    setColor(Color.argb(a, 0x14, 0x13, 0x1A))
                    setStroke(dpToPx(1.5f), Color.rgb(0xC8, 0xB4, 0xFA))
                    tv.setShadowLayer(3f, 0f, 1f, Color.BLACK)
                }
                SubtitleVisualStyle.CLASSIC -> {
                    val a = (style.backgroundBoxAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                    setColor(Color.argb(a, 0, 0, 0))
                    tv.setShadowLayer(4f, 0f, 1.5f, Color.argb(210, 0, 0, 0))
                }
            }
        }
        tv.background = bgDrawable

        val maxSubWidth = (rootW - dpToPx(32f)).coerceAtLeast(120)
        tv.measure(
            View.MeasureSpec.makeMeasureSpec(maxSubWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(rootH, View.MeasureSpec.AT_MOST)
        )
        val subH = tv.measuredHeight.coerceAtLeast(dpToPx(24f))
        val bottomMarginPx = computeExternalSubtitleBottomMarginPx(
            bottomPaddingDp = style.bottomPaddingDp,
            containerHeightPx = rootH,
            subtitleHeightPx = subH
        )
        val lp = tv.layoutParams as? FrameLayout.LayoutParams
        if (lp != null && lp.bottomMargin != bottomMarginPx) {
            lp.bottomMargin = bottomMarginPx
            tv.layoutParams = lp
        }
        if (tv.visibility != View.VISIBLE) {
            tv.visibility = View.VISIBLE
        }
    }

    override fun onStop() {
        surfaceView?.let { sv ->
            sv.holder.removeCallback(surfaceCallback)
            onExternalSurfaceDestroyed(sv)
        }
        assOverlayContainer?.removeAllViews()
        mountedAssView = null
        mountedAssHandler = null
        super.onStop()
    }

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)
            .roundToInt()
}

/**
 * Observes DisplayManager for USB-C DP / HDMI / Wireless Presentation displays,
 * manages LumoExternalVideoPresentation lifecycle, and exposes reactive ExternalDisplayState.
 */
class ExternalDisplayController(
    private val activityContext: Context,
    private val autoOutputEnabledProvider: () -> Boolean,
    private val onExternalSurfaceReady: (SurfaceView) -> Unit,
    private val onExternalSurfaceDestroyed: (SurfaceView) -> Unit,
    private val onExternalDisplayDisconnected: () -> Unit,
    private val onStateChanged: (ExternalDisplayState) -> Unit = {},
    private val onBannerMessage: (String) -> Unit = {}
) {
    private val displayManager =
        activityContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(ExternalDisplayState())
    val state: StateFlow<ExternalDisplayState> = _state.asStateFlow()

    private var activePresentation: LumoExternalVideoPresentation? = null
    private var started = false
    private var userChoseMirrorForSession = false

    private var cachedPlaybackState: PlaybackState = PlaybackState()
    private var cachedAssHandler: AssHandler? = null
    private var cachedSubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig()

    val currentPresentationSurfaceView: SurfaceView?
        get() = activePresentation?.surfaceView

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) return
            refreshDisplays(triggerAutoConnect = true, newlyAddedId = displayId)
        }

        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) return
            refreshDisplays(triggerAutoConnect = false, newlyAddedId = null)
        }

        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) return
            handleDisplayRemoved(displayId)
        }
    }

    fun start() {
        if (started) return
        started = true
        displayManager.registerDisplayListener(displayListener, mainHandler)
        refreshDisplays(triggerAutoConnect = true, newlyAddedId = null)
    }

    fun syncPlaybackAndSubtitles(
        playbackState: PlaybackState,
        assHandler: AssHandler?,
        subtitleStyle: SubtitleStyleConfig
    ) {
        cachedPlaybackState = playbackState
        cachedAssHandler = assHandler
        cachedSubtitleStyle = subtitleStyle
        activePresentation?.updateState(playbackState, assHandler, subtitleStyle)
    }

    fun selectExternalDisplay(displayId: Int) {
        userChoseMirrorForSession = false
        val targetDisplay = findDisplayById(displayId) ?: return
        showPresentationOnDisplay(targetDisplay, notifyBanner = true)
    }

    fun switchToMirrorMode() {
        userChoseMirrorForSession = true
        dismissPresentationInternal()
        updateStateAndNotify {
            it.copy(
                activeDisplayId = null,
                outputMode = ExternalOutputMode.MIRROR_PHONE,
                isPhoneScreenOff = false
            )
        }
        onBannerMessage("已切换回手机屏幕 / 系统镜像输出")
    }

    fun setPhoneScreenOff(enabled: Boolean) {
        if (enabled && !_state.value.isPresentationActive) {
            // Guard against turning both phone & external screen black while in Mirror mode
            val candidate = _state.value.connectedDisplays.firstOrNull()
            if (candidate != null) {
                selectExternalDisplay(candidate.displayId)
            }
        }
        val canTurnOff = enabled && _state.value.isPresentationActive
        if (_state.value.isPhoneScreenOff == canTurnOff) return
        updateStateAndNotify {
            it.copy(isPhoneScreenOff = canTurnOff)
        }
    }

    fun togglePhoneLandscapeReversed() {
        updateStateAndNotify {
            val next = !it.phoneLandscapeReversed
            onBannerMessage(if (next) "已翻转手机手持方向 (180°)" else "已恢复默认横屏手持方向")
            it.copy(phoneLandscapeReversed = next)
        }
    }

    private fun refreshDisplays(triggerAutoConnect: Boolean, newlyAddedId: Int?) {
        val presentationDisplays = runCatching {
            displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)?.toList().orEmpty()
        }.getOrDefault(emptyList())
            .filter { it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF }

        val fallbackDisplays = runCatching {
            displayManager.displays?.toList().orEmpty()
        }.getOrDefault(emptyList())
            .filter { it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF }

        val mergedMap = LinkedHashMap<Int, Display>()
        presentationDisplays.forEach { mergedMap[it.displayId] = it }
        fallbackDisplays.forEach { mergedMap.putIfAbsent(it.displayId, it) }

        val infos = mergedMap.values.map { it.toExternalDisplayInfo() }
        val presentationIds = presentationDisplays.map { it.displayId }.toSet()

        if (infos.isEmpty()) {
            val hadDisplayBefore = _state.value.connectedDisplays.isNotEmpty() || activePresentation != null
            dismissPresentationInternal()
            userChoseMirrorForSession = false
            updateStateAndNotify {
                it.copy(
                    connectedDisplays = emptyList(),
                    activeDisplayId = null,
                    isPhoneScreenOff = false
                )
            }
            if (hadDisplayBefore) {
                onExternalDisplayDisconnected()
            }
            return
        }

        val currentActiveId = _state.value.activeDisplayId
        val activeStillPresent = currentActiveId != null && mergedMap.containsKey(currentActiveId)
        if (!activeStillPresent && activePresentation != null) {
            dismissPresentationInternal()
        }

        updateStateAndNotify {
            it.copy(
                connectedDisplays = infos,
                activeDisplayId = if (activeStillPresent) currentActiveId else null
            )
        }

        val shouldAutoStart = triggerAutoConnect &&
            !activeStillPresent &&
            !userChoseMirrorForSession &&
            autoOutputEnabledProvider()

        if (shouldAutoStart) {
            val candidateDisplay = (newlyAddedId?.takeIf { it in presentationIds }?.let { mergedMap[it] })
                ?: presentationDisplays.firstOrNull()
                ?: mergedMap.values.firstOrNull()
            if (candidateDisplay != null) {
                showPresentationOnDisplay(candidateDisplay, notifyBanner = true)
            }
        }
    }

    private fun handleDisplayRemoved(removedDisplayId: Int) {
        val wasActivePresentation = _state.value.activeDisplayId == removedDisplayId
        if (wasActivePresentation) {
            dismissPresentationInternal()
        }

        refreshDisplays(triggerAutoConnect = wasActivePresentation && !userChoseMirrorForSession, newlyAddedId = null)

        if (_state.value.connectedDisplays.isEmpty()) {
            updateStateAndNotify {
                it.copy(
                    activeDisplayId = null,
                    isPhoneScreenOff = false
                )
            }
            onExternalDisplayDisconnected()
            onBannerMessage("外接显示器已断开，已无缝切回手机屏幕续播")
        } else if (wasActivePresentation && _state.value.activeDisplayId == null) {
            onExternalDisplayDisconnected()
        }
    }

    private fun showPresentationOnDisplay(display: Display, notifyBanner: Boolean) {
        if (activePresentation?.display?.displayId == display.displayId && activePresentation?.isShowing == true) {
            updateStateAndNotify {
                it.copy(
                    activeDisplayId = display.displayId,
                    outputMode = ExternalOutputMode.INDEPENDENT_PRESENTATION
                )
            }
            return
        }

        dismissPresentationInternal()

        val presentation = LumoExternalVideoPresentation(
            outerContext = activityContext,
            display = display,
            onExternalSurfaceReady = onExternalSurfaceReady,
            onExternalSurfaceDestroyed = onExternalSurfaceDestroyed
        )
        presentation.updateState(cachedPlaybackState, cachedAssHandler, cachedSubtitleStyle)

        runCatching {
            presentation.show()
        }.onSuccess {
            activePresentation = presentation
            val info = display.toExternalDisplayInfo()
            updateStateAndNotify {
                it.copy(
                    activeDisplayId = display.displayId,
                    outputMode = ExternalOutputMode.INDEPENDENT_PRESENTATION
                )
            }
            if (notifyBanner) {
                onBannerMessage("已输出至 ${info.name} (${info.specBadge})")
            }
        }.onFailure {
            runCatching { presentation.dismiss() }
            activePresentation = null
            updateStateAndNotify {
                it.copy(
                    activeDisplayId = null,
                    outputMode = ExternalOutputMode.MIRROR_PHONE
                )
            }
        }
    }

    private fun dismissPresentationInternal() {
        val existing = activePresentation ?: return
        activePresentation = null
        existing.surfaceView?.let { sv ->
            onExternalSurfaceDestroyed(sv)
        }
        runCatching { existing.dismiss() }
    }

    private fun findDisplayById(displayId: Int): Display? {
        return runCatching { displayManager.getDisplay(displayId) }.getOrNull()
            ?.takeIf { it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF }
    }

    private fun Display.toExternalDisplayInfo(): ExternalDisplayInfo {
        val m = mode
        val w = m?.physicalWidth ?: 0
        val h = m?.physicalHeight ?: 0
        val hz = m?.refreshRate?.takeIf { it > 0f } ?: refreshRate
        val safeName = name?.takeIf { it.isNotBlank() } ?: "外接显示器 #$displayId"
        return ExternalDisplayInfo(
            displayId = displayId,
            name = safeName,
            width = maxOf(w, h),
            height = minOf(w, h),
            refreshRateHz = hz
        )
    }

    private fun updateStateAndNotify(transform: (ExternalDisplayState) -> ExternalDisplayState) {
        _state.update(transform)
        onStateChanged(_state.value)
    }

    fun release() {
        if (started) {
            started = false
            runCatching { displayManager.unregisterDisplayListener(displayListener) }
        }
        dismissPresentationInternal()
    }
}
