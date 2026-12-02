package io.github.cinevault.player.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.BuildConfig
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.EnginePreference
import io.github.cinevault.player.data.model.ExternalSubRule
import io.github.cinevault.player.data.model.HardwareAccelMode
import io.github.cinevault.player.data.model.HdrOutputMode
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.model.SubtitleVisualStyle
import io.github.cinevault.player.data.model.UpdateDownloadRoute
import io.github.cinevault.player.data.sync.AppCacheStats
import io.github.cinevault.player.data.update.AppUpdateUiState
import io.github.cinevault.player.player.formatDuration
import io.github.cinevault.player.ui.components.CinemaArtwork
import io.github.cinevault.player.ui.components.formatFileSize
import io.github.cinevault.player.ui.components.GroupedCard
import io.github.cinevault.player.ui.components.GroupedFormInputRow
import io.github.cinevault.player.ui.components.GroupedHairline
import io.github.cinevault.player.ui.components.GroupedSectionHeader
import io.github.cinevault.player.ui.components.LumoColorPalette2D
import io.github.cinevault.player.ui.components.LumoConfirmDialog
import io.github.cinevault.player.ui.components.LumoContinuousSlider
import io.github.cinevault.player.ui.components.LumoFlatHeader
import io.github.cinevault.player.ui.components.LumoFlatRow
import io.github.cinevault.player.ui.components.LumoFlatSectionTitle
import io.github.cinevault.player.ui.components.LumoFlatSwitchRow
import io.github.cinevault.player.ui.components.LumoIconType
import io.github.cinevault.player.ui.components.LumoInlineSegmentedPill
import io.github.cinevault.player.ui.components.LumoOutlineIcon
import io.github.cinevault.player.ui.components.LumoRadioPickerDialog
import io.github.cinevault.player.ui.components.LumoSegmentedBar
import io.github.cinevault.player.ui.components.LumoSegmentedSettingRow
import io.github.cinevault.player.ui.components.LumoStyledSubtitlePill
import io.github.cinevault.player.ui.components.LumoUnderlineTabSpec
import io.github.cinevault.player.ui.components.LumoUnderlineTabs
import io.github.cinevault.player.ui.components.SettingsSwitchRow
import io.github.cinevault.player.ui.components.formatArgbHex
import io.github.cinevault.player.ui.components.formatSubtitlePosLabel
import io.github.cinevault.player.ui.components.subtitleArgbToHsv3
import io.github.cinevault.player.ui.components.subtitleHsvToArgb
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import io.github.cinevault.player.ui.theme.LumoLavenderAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PhoneSettingsRoute(val title: String) {
    MAIN("设置"),
    PLAYER_SETTINGS("播放器设置"),
    APP_CACHE("App 缓存"),
    SUBTITLE_STYLE("字幕样式"),
    APPEARANCE("外观主题"),
    SCRAPER_TMDB("TMDB 刮削"),
    WEBDAV_SYNC("WebDAV 同步"),
    ABOUT("更新与关于")
}

private enum class TabletSettingsTab(val label: String) {
    PLAYBACK("播放"),
    SUBTITLE_AUDIO("字幕与音轨"),
    PLAYER("播放器设置"),
    APP_CACHE("App 缓存"),
    APPEARANCE("外观"),
    MORE("更多")
}

@Composable
fun SettingsScreen(
    isTablet: Boolean,
    settings: AppSettings,
    updateState: AppUpdateUiState,
    releasesPageUrl: String?,
    primaryAbi: String,
    installedCertSha256: String,
    onBack: (() -> Unit)?,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRescanAll: () -> Unit,
    onClearProgress: () -> Unit,
    onLoadCacheStats: suspend () -> AppCacheStats = { AppCacheStats() },
    onClearMediaCaches: suspend () -> Long = { 0L },
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onSyncWebDav: suspend () -> Result<String>,
    onCheckUpdates: () -> Unit,
    onSubPageStateChanged: (Boolean) -> Unit
) {
    if (isTablet) {
        LaunchedEffect(Unit) { onSubPageStateChanged(false) }
        TabletSettingsScreen(
            settings = settings,
            updateState = updateState,
            releasesPageUrl = releasesPageUrl,
            primaryAbi = primaryAbi,
            installedCertSha256 = installedCertSha256,
            onUpdate = onUpdateSettings,
            onRescanAll = onRescanAll,
            onClearProgress = onClearProgress,
            onLoadCacheStats = onLoadCacheStats,
            onClearMediaCaches = onClearMediaCaches,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onSyncWebDav = onSyncWebDav,
            onCheckUpdates = onCheckUpdates
        )
    } else {
        PhoneSettingsScreen(
            settings = settings,
            updateState = updateState,
            releasesPageUrl = releasesPageUrl,
            primaryAbi = primaryAbi,
            installedCertSha256 = installedCertSha256,
            onBackToHome = onBack,
            onUpdate = onUpdateSettings,
            onRescanAll = onRescanAll,
            onClearProgress = onClearProgress,
            onLoadCacheStats = onLoadCacheStats,
            onClearMediaCaches = onClearMediaCaches,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onSyncWebDav = onSyncWebDav,
            onCheckUpdates = onCheckUpdates,
            onSubPageStateChanged = onSubPageStateChanged
        )
    }
}

// ---------------------------------------------------------------------------
// PHONE SETTINGS (Exact Lumo UI v2 Page 5 — Clean Flat Hairline Lists)
// ---------------------------------------------------------------------------

@Composable
private fun PhoneSettingsScreen(
    settings: AppSettings,
    updateState: AppUpdateUiState,
    releasesPageUrl: String?,
    primaryAbi: String,
    installedCertSha256: String,
    onBackToHome: (() -> Unit)?,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRescanAll: () -> Unit,
    onClearProgress: () -> Unit,
    onLoadCacheStats: suspend () -> AppCacheStats,
    onClearMediaCaches: suspend () -> Long,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onSyncWebDav: suspend () -> Result<String>,
    onCheckUpdates: () -> Unit,
    onSubPageStateChanged: (Boolean) -> Unit
) {
    var route by remember { mutableStateOf(PhoneSettingsRoute.MAIN) }

    LaunchedEffect(route) {
        onSubPageStateChanged(route != PhoneSettingsRoute.MAIN)
    }

    BackHandler(enabled = route != PhoneSettingsRoute.MAIN) {
        route = PhoneSettingsRoute.MAIN
    }

    var pickerState by remember { mutableStateOf<PickerSpec?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        LumoFlatHeader(
            title = route.title,
            onBack = if (route == PhoneSettingsRoute.MAIN) {
                onBackToHome
            } else {
                { route = PhoneSettingsRoute.MAIN }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 2.dp,
                bottom = if (route == PhoneSettingsRoute.MAIN) 96.dp else 36.dp
            )
        ) {
            when (route) {
                PhoneSettingsRoute.MAIN -> {
                    item { LumoFlatSectionTitle("播放") }
                    item {
                        LumoFlatRow(
                            title = "快进 / 快退",
                            trailingValue = "${settings.fastForwardSec} 秒",
                            onClick = {
                                val opts = listOf(5, 10, 15, 30)
                                pickerState = PickerSpec(
                                    title = "快进 / 快退",
                                    options = opts.map { "$it 秒" },
                                    selectedIndex = opts.indexOf(settings.fastForwardSec).coerceAtLeast(0),
                                    onSelect = { idx ->
                                        val s = opts[idx]
                                        onUpdate { it.copy(fastForwardSec = s, rewindSec = s, doubleTapSeekSec = s) }
                                    }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "长按倍速",
                            trailingValue = formatSpeedValue(settings.longPressSpeed),
                            onClick = {
                                val opts = listOf(1.5f, 2.0f, 3.0f)
                                pickerState = PickerSpec(
                                    title = "长按倍速",
                                    options = opts.map { formatSpeedValue(it) },
                                    selectedIndex = opts.indexOfFirst { abs(it - settings.longPressSpeed) < 0.15f }.coerceAtLeast(0),
                                    onSelect = { idx -> onUpdate { it.copy(longPressSpeed = opts[idx]) } }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatSwitchRow(
                            title = "自动跳过片头片尾",
                            checked = settings.autoSkipIntroOutro,
                            onCheckedChange = { v -> onUpdate { it.copy(autoSkipIntroOutro = v) } }
                        )
                    }
                    item {
                        LumoFlatSwitchRow(
                            title = "连续播放",
                            checked = settings.autoPlayNextEpisode,
                            onCheckedChange = { v -> onUpdate { it.copy(autoPlayNextEpisode = v) } }
                        )
                    }
                    item {
                        LumoFlatSwitchRow(
                            title = "记住播放速度",
                            checked = settings.rememberPlaybackSpeed,
                            onCheckedChange = { v -> onUpdate { it.copy(rememberPlaybackSpeed = v) } }
                        )
                    }

                    item { LumoFlatSectionTitle("字幕与音轨") }
                    item {
                        LumoFlatRow(
                            title = "默认音轨",
                            trailingValue = settings.preferredAudioLanguage,
                            onClick = {
                                val langs = listOf("自动", "简体中文", "English", "日本語")
                                pickerState = PickerSpec(
                                    title = "优先音轨",
                                    options = langs,
                                    selectedIndex = langs.indexOf(settings.preferredAudioLanguage).coerceAtLeast(0),
                                    onSelect = { idx -> onUpdate { it.copy(preferredAudioLanguage = langs[idx]) } }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatSwitchRow(
                            title = "自动加载内置字幕",
                            checked = settings.autoLoadEmbeddedSub,
                            onCheckedChange = { v -> onUpdate { it.copy(autoLoadEmbeddedSub = v) } }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "外挂字幕规则",
                            trailingValue = ExternalSubRule.fromString(settings.autoLoadExternalSubRule).label,
                            onClick = {
                                val rules = ExternalSubRule.entries
                                pickerState = PickerSpec(
                                    title = "外挂字幕规则",
                                    options = rules.map { it.label },
                                    selectedIndex = rules.indexOf(ExternalSubRule.fromString(settings.autoLoadExternalSubRule)),
                                    onSelect = { idx -> onUpdate { it.copy(autoLoadExternalSubRule = rules[idx].name) } }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "字幕样式与语言",
                            trailingValue = subtitleStyleSummaryShort(settings.subtitleStyle),
                            onClick = { route = PhoneSettingsRoute.SUBTITLE_STYLE }
                        )
                    }

                    item { LumoFlatSectionTitle("播放器设置") }
                    item {
                        LumoFlatRow(
                            title = "解码与画面",
                            onClick = { route = PhoneSettingsRoute.PLAYER_SETTINGS }
                        )
                    }

                    item { LumoFlatSectionTitle("App 缓存") }
                    item {
                        LumoFlatRow(
                            title = "网络缓存、备份与历史数据",
                            trailingValue = "缓存 · 备份",
                            onClick = { route = PhoneSettingsRoute.APP_CACHE }
                        )
                    }

                    item { LumoFlatSectionTitle("外观") }
                    item {
                        val themeLabel = when (settings.darkThemeMode) {
                            "DARK" -> "深色"
                            "LIGHT" -> "浅色"
                            else -> "跟随系统"
                        }
                        LumoFlatRow(
                            title = "主题",
                            leadingIcon = LumoIconType.SUN,
                            trailingValue = themeLabel,
                            onClick = { route = PhoneSettingsRoute.APPEARANCE }
                        )
                    }

                    item { LumoFlatSectionTitle("片库与同步") }
                    item {
                        LumoFlatRow(
                            title = "TMDB 刮削配置",
                            trailingValue = if (settings.tmdbApiKey.isNotBlank()) "已配置" else "BYOK",
                            onClick = { route = PhoneSettingsRoute.SCRAPER_TMDB }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "WebDAV 进度同步",
                            trailingValue = if (settings.webDavSyncUrl.isNotBlank()) "已启用" else "未配置",
                            onClick = { route = PhoneSettingsRoute.WEBDAV_SYNC }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "检查更新与关于 Lumo",
                            trailingValue = "v${BuildConfig.VERSION_NAME}",
                            showDivider = false,
                            onClick = { route = PhoneSettingsRoute.ABOUT }
                        )
                    }
                }

                PhoneSettingsRoute.PLAYER_SETTINGS -> {
                    item { LumoFlatSectionTitle("视频解码") }
                    item {
                        LumoFlatRow(
                            title = "硬件加速",
                            trailingValue = HardwareAccelMode.fromString(settings.hardwareAccelMode).label,
                            onClick = {
                                val modes = HardwareAccelMode.entries
                                pickerState = PickerSpec(
                                    title = "硬件加速",
                                    options = modes.map { it.label },
                                    selectedIndex = modes.indexOf(HardwareAccelMode.fromString(settings.hardwareAccelMode)),
                                    onSelect = { idx ->
                                        val m = modes[idx]
                                        onUpdate { it.copy(hardwareAccelMode = m.name, hardwareDecoding = m != HardwareAccelMode.OFF) }
                                    }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "播放内核",
                            trailingValue = EnginePreference.fromString(settings.enginePreference).shortLabel,
                            subtitle = "Media3（libass + FFmpeg）与 libmpv 均完整可用",
                            onClick = {
                                val prefs = EnginePreference.entries
                                pickerState = PickerSpec(
                                    title = "默认播放内核",
                                    options = prefs.map { it.label },
                                    selectedIndex = prefs.indexOf(EnginePreference.fromString(settings.enginePreference)),
                                    onSelect = { idx -> onUpdate { it.copy(enginePreference = prefs[idx].name) } }
                                )
                            }
                        )
                    }

                    item { LumoFlatSectionTitle("画面") }
                    item {
                        LumoFlatRow(
                            title = "画面比例",
                            trailingValue = AspectMode.fromString(settings.defaultAspectMode).label,
                            onClick = {
                                val modes = AspectMode.PRIMARY_MODES
                                pickerState = PickerSpec(
                                    title = "画面比例",
                                    options = modes.map { it.label },
                                    selectedIndex = modes.indexOf(AspectMode.fromString(settings.defaultAspectMode)).coerceAtLeast(0),
                                    onSelect = { idx -> onUpdate { it.copy(defaultAspectMode = modes[idx].name) } }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatRow(
                            title = "HDR 输出",
                            trailingValue = HdrOutputMode.fromString(settings.hdrOutputMode).label,
                            onClick = {
                                val modes = HdrOutputMode.entries
                                pickerState = PickerSpec(
                                    title = "HDR 输出",
                                    options = modes.map { it.label },
                                    selectedIndex = modes.indexOf(HdrOutputMode.fromString(settings.hdrOutputMode)),
                                    onSelect = { idx ->
                                        val m = modes[idx]
                                        onUpdate { it.copy(hdrOutputMode = m.name, mpvToneMapping = true) }
                                    }
                                )
                            }
                        )
                    }
                    item {
                        LumoFlatSwitchRow(
                            title = "防 HDR 锁死最高亮度",
                            subtitle = "避免手机屏幕播放 HDR 视频时强制锁定峰值最高亮度",
                            checked = settings.preventHdrMaxBrightness,
                            onCheckedChange = { v -> onUpdate { it.copy(preventHdrMaxBrightness = v) } }
                        )
                    }
                    item {
                        LumoFlatSwitchRow(
                            title = "外接显示器自动独立输出",
                            subtitle = "连接 USB-C DP / HDMI 显示器时自动独立投屏并固定方向",
                            checked = settings.autoExternalDisplayOutput,
                            showDivider = false,
                            onCheckedChange = { v -> onUpdate { it.copy(autoExternalDisplayOutput = v) } }
                        )
                    }
                }

                PhoneSettingsRoute.APP_CACHE -> {
                    item {
                        AppCacheManagementSection(
                            settings = settings,
                            onUpdate = onUpdate,
                            onRequestPicker = { pickerState = it },
                            onLoadCacheStats = onLoadCacheStats,
                            onClearMediaCaches = onClearMediaCaches,
                            onExportBackup = onExportBackup,
                            onImportBackup = onImportBackup,
                            onClearProgress = onClearProgress
                        )
                    }
                }

                PhoneSettingsRoute.SUBTITLE_STYLE -> {
                    item {
                        Spacer(Modifier.height(6.dp))
                        SubtitleLivePreviewCard(style = settings.subtitleStyle)
                        Spacer(Modifier.height(14.dp))
                        SubtitleStyleControlsColumn(
                            settings = settings,
                            onUpdate = onUpdate,
                            onRequestPicker = { pickerState = it }
                        )
                    }
                }

                PhoneSettingsRoute.APPEARANCE -> {
                    item {
                        Spacer(Modifier.height(8.dp))
                        ThemeVisualCardsGrid(
                            selectedMode = settings.darkThemeMode,
                            isTablet = false,
                            onSelect = { mode -> onUpdate { it.copy(darkThemeMode = mode) } }
                        )
                    }
                }

                PhoneSettingsRoute.SCRAPER_TMDB -> {
                    item { ScraperTmdbSection(settings = settings, onUpdate = onUpdate, onRescanAll = onRescanAll) }
                }

                PhoneSettingsRoute.WEBDAV_SYNC -> {
                    item { WebDavSyncSection(settings = settings, onUpdate = onUpdate, onSyncWebDav = onSyncWebDav) }
                }

                PhoneSettingsRoute.ABOUT -> {
                    item {
                        AboutComplianceSection(
                            settings = settings,
                            updateState = updateState,
                            releasesPageUrl = releasesPageUrl,
                            primaryAbi = primaryAbi,
                            installedCertSha256 = installedCertSha256,
                            onUpdate = onUpdate,
                            onCheckUpdates = onCheckUpdates
                        )
                    }
                }
            }
        }
    }

    pickerState?.let { spec ->
        LumoRadioPickerDialog(
            title = spec.title,
            options = spec.options,
            selectedIndex = spec.selectedIndex,
            onSelect = spec.onSelect,
            onDismiss = { pickerState = null }
        )
    }
}

// ---------------------------------------------------------------------------
// TABLET SETTINGS (Exact Lumo UI v2 Pages 7, 8, 9, 10 — Underlined Tabs + Live Preview)
// ---------------------------------------------------------------------------

@Composable
private fun TabletSettingsScreen(
    settings: AppSettings,
    updateState: AppUpdateUiState,
    releasesPageUrl: String?,
    primaryAbi: String,
    installedCertSha256: String,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRescanAll: () -> Unit,
    onClearProgress: () -> Unit,
    onLoadCacheStats: suspend () -> AppCacheStats,
    onClearMediaCaches: suspend () -> Long,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onSyncWebDav: suspend () -> Result<String>,
    onCheckUpdates: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    var activeTab by remember { mutableStateOf(TabletSettingsTab.PLAYBACK) }
    var showResetDialog by remember { mutableStateOf(false) }
    var pickerState by remember { mutableStateOf<PickerSpec?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 22.dp)
    ) {
        // Header: `设置` + `恢复本页默认`
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "设置",
                color = ext.textPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (activeTab != TabletSettingsTab.MORE) {
                Text(
                    text = "恢复本页默认",
                    color = ext.textSecondary,
                    fontSize = 13.5.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showResetDialog = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Underlined Tabs: 播放 | 字幕与音轨 | 播放器设置 | 外观 | 更多
        LumoUnderlineTabs(
            tabs = TabletSettingsTab.entries.map { LumoUnderlineTabSpec(it.name, it.label) },
            selectedId = activeTab.name,
            onSelect = { activeTab = TabletSettingsTab.valueOf(it) }
        )

        Spacer(Modifier.height(18.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            when (activeTab) {
                TabletSettingsTab.PLAYBACK -> {
                    // Exact Lumo UI v2 Page 7: Left Controls + Right Interactive `试播片段`
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1.35f)) {
                                Text("手势", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

                                val seekSteps = listOf(5, 10, 15, 30)
                                val seekIdx = seekSteps.indexOf(settings.fastForwardSec).coerceAtLeast(0)
                                TabletInlineSegmentRow(
                                    label = "快进 / 快退",
                                    options = seekSteps.map { "$it 秒" },
                                    selectedIndex = seekIdx,
                                    onSelect = { idx ->
                                        val s = seekSteps[idx]
                                        onUpdate { it.copy(fastForwardSec = s, rewindSec = s, doubleTapSeekSec = s) }
                                    }
                                )

                                val speedSteps = listOf(1.5f, 2.0f, 3.0f)
                                val speedIdx = speedSteps.indexOfFirst { abs(it - settings.longPressSpeed) < 0.15f }.coerceAtLeast(0)
                                TabletInlineSegmentRow(
                                    label = "长按倍速",
                                    options = speedSteps.map { formatSpeedValue(it) },
                                    selectedIndex = speedIdx,
                                    onSelect = { idx -> onUpdate { it.copy(longPressSpeed = speedSteps[idx]) } }
                                )

                                Spacer(Modifier.height(22.dp))
                                Text("播放行为", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

                                LumoFlatRow(
                                    title = "默认倍速",
                                    trailingValue = formatSpeedValue(settings.defaultPlaybackSpeed),
                                    onClick = {
                                        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                        pickerState = PickerSpec(
                                            title = "默认倍速",
                                            options = speeds.map { formatSpeedValue(it) },
                                            selectedIndex = speeds.indexOfFirst { abs(it - settings.defaultPlaybackSpeed) < 0.05f }.coerceAtLeast(2),
                                            onSelect = { idx -> onUpdate { it.copy(defaultPlaybackSpeed = speeds[idx]) } }
                                        )
                                    }
                                )
                                LumoFlatSwitchRow(
                                    title = "记住上次倍速",
                                    checked = settings.rememberPlaybackSpeed,
                                    onCheckedChange = { v -> onUpdate { it.copy(rememberPlaybackSpeed = v) } }
                                )
                                LumoFlatSwitchRow(
                                    title = "连续播放下一集",
                                    checked = settings.autoPlayNextEpisode,
                                    onCheckedChange = { v -> onUpdate { it.copy(autoPlayNextEpisode = v) } }
                                )
                                LumoFlatSwitchRow(
                                    title = "自动跳过片头片尾",
                                    checked = settings.autoSkipIntroOutro,
                                    onCheckedChange = { v -> onUpdate { it.copy(autoSkipIntroOutro = v) } }
                                )
                            }

                            // Right Column: Interactive Mini Preview Card (`试播片段`)
                            Column(modifier = Modifier.weight(0.95f)) {
                                Text("试播片段", color = ext.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(10.dp))
                                PlaybackDemoPreviewCard(seekStepSec = settings.fastForwardSec)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "双击画面两侧快进或快退，长按画面临时加速。",
                                    color = ext.textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }

                TabletSettingsTab.SUBTITLE_AUDIO -> {
                    // Exact Lumo UI v2 Page 8: Left Controls + Right Live `字幕预览`
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1.35f)) {
                                SubtitleStyleControlsColumn(
                                    settings = settings,
                                    onUpdate = onUpdate,
                                    onRequestPicker = { pickerState = it }
                                )
                            }
                            Column(modifier = Modifier.weight(0.95f)) {
                                Text("字幕预览", color = ext.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(10.dp))
                                SubtitleLivePreviewCard(style = settings.subtitleStyle)
                            }
                        }
                    }
                }

                TabletSettingsTab.PLAYER -> {
                    // Exact Lumo UI v2 Page 9: Visual Aspect Cards + Decode/Output + Network/Cache + Live `画面预览`
                    item {
                        val currentAspect = AspectMode.fromString(settings.defaultAspectMode)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1.35f)) {
                                Text("画面比例", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AspectMode.PRIMARY_MODES.forEach { mode ->
                                        val selected = currentAspect == mode
                                        val icon = when (mode) {
                                            AspectMode.FIT -> LumoIconType.ASPECT_FIT
                                            AspectMode.ORIGINAL -> LumoIconType.ASPECT_ORIGINAL
                                            else -> LumoIconType.ASPECT_FILL
                                        }
                                        Surface(
                                            onClick = { onUpdate { it.copy(defaultAspectMode = mode.name) } },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(76.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) ext.tintedBg else ext.card,
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) ext.accent else ext.cardBorder
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.fillMaxSize(),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                LumoOutlineIcon(
                                                    type = icon,
                                                    tint = if (selected) ext.iconAccent else ext.textSecondary,
                                                    size = 24.dp,
                                                    strokeWidth = 1.6.dp
                                                )
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    text = mode.label,
                                                    color = if (selected) ext.textPrimary else ext.textSecondary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(22.dp))
                                Text("解码与输出", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

                                LumoFlatRow(
                                    title = "硬件加速",
                                    trailingValue = HardwareAccelMode.fromString(settings.hardwareAccelMode).label,
                                    onClick = {
                                        val modes = HardwareAccelMode.entries
                                        pickerState = PickerSpec(
                                            title = "硬件加速",
                                            options = modes.map { it.label },
                                            selectedIndex = modes.indexOf(HardwareAccelMode.fromString(settings.hardwareAccelMode)),
                                            onSelect = { idx ->
                                                val m = modes[idx]
                                                onUpdate { it.copy(hardwareAccelMode = m.name, hardwareDecoding = m != HardwareAccelMode.OFF) }
                                            }
                                        )
                                    }
                                )
                                LumoFlatRow(
                                    title = "HDR 输出",
                                    trailingValue = HdrOutputMode.fromString(settings.hdrOutputMode).label,
                                    onClick = {
                                        val modes = HdrOutputMode.entries
                                        pickerState = PickerSpec(
                                            title = "HDR 输出",
                                            options = modes.map { it.label },
                                            selectedIndex = modes.indexOf(HdrOutputMode.fromString(settings.hdrOutputMode)),
                                            onSelect = { idx ->
                                                val m = modes[idx]
                                                onUpdate { it.copy(hdrOutputMode = m.name, mpvToneMapping = true) }
                                            }
                                        )
                                    }
                                )
                                LumoFlatRow(
                                    title = "播放内核",
                                    trailingValue = EnginePreference.fromString(settings.enginePreference).shortLabel,
                                    subtitle = "Media3（含 libass + FFmpeg）与 libmpv 均完整可用",
                                    onClick = {
                                        val prefs = EnginePreference.entries
                                        pickerState = PickerSpec(
                                            title = "默认播放内核",
                                            options = prefs.map { it.label },
                                            selectedIndex = prefs.indexOf(EnginePreference.fromString(settings.enginePreference)),
                                            onSelect = { idx -> onUpdate { it.copy(enginePreference = prefs[idx].name) } }
                                        )
                                    }
                                )
                                LumoFlatSwitchRow(
                                    title = "防 HDR 锁死最高亮度",
                                    subtitle = "避免手机屏幕播放 HDR 视频时强制锁定峰值最高亮度",
                                    checked = settings.preventHdrMaxBrightness,
                                    onCheckedChange = { v -> onUpdate { it.copy(preventHdrMaxBrightness = v) } }
                                )
                                LumoFlatSwitchRow(
                                    title = "外接显示器自动独立输出",
                                    subtitle = "连接 USB-C DP / HDMI 显示器时自动独立投屏并固定方向",
                                    checked = settings.autoExternalDisplayOutput,
                                    showDivider = false,
                                    onCheckedChange = { v -> onUpdate { it.copy(autoExternalDisplayOutput = v) } }
                                )
                            }

                            // Right Column: Live `画面预览` Card
                            Column(modifier = Modifier.weight(0.95f)) {
                                Text("画面预览", color = ext.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(10.dp))
                                AspectLivePreviewCard(aspectMode = currentAspect)
                            }
                        }
                    }
                }

                TabletSettingsTab.APP_CACHE -> {
                    item {
                        Box(modifier = Modifier.widthIn(max = 680.dp)) {
                            AppCacheManagementSection(
                                settings = settings,
                                onUpdate = onUpdate,
                                onRequestPicker = { pickerState = it },
                                onLoadCacheStats = onLoadCacheStats,
                                onClearMediaCaches = onClearMediaCaches,
                                onExportBackup = onExportBackup,
                                onImportBackup = onImportBackup,
                                onClearProgress = onClearProgress
                            )
                        }
                    }
                }

                TabletSettingsTab.APPEARANCE -> {
                    // Exact Lumo UI v2 Page 10: 3 Visual Theme Cards
                    item {
                        Text("主题", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(14.dp))
                        ThemeVisualCardsGrid(
                            selectedMode = settings.darkThemeMode,
                            isTablet = true,
                            onSelect = { mode -> onUpdate { it.copy(darkThemeMode = mode) } }
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "切换后立即应用到整个界面。",
                            color = ext.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                TabletSettingsTab.MORE -> {
                    item {
                        Column(
                            modifier = Modifier.widthIn(max = 680.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            ScraperTmdbSection(settings = settings, onUpdate = onUpdate, onRescanAll = onRescanAll)
                            WebDavSyncSection(settings = settings, onUpdate = onUpdate, onSyncWebDav = onSyncWebDav)
                            AboutComplianceSection(
                                settings = settings,
                                updateState = updateState,
                                releasesPageUrl = releasesPageUrl,
                                primaryAbi = primaryAbi,
                                installedCertSha256 = installedCertSha256,
                                onUpdate = onUpdate,
                                onCheckUpdates = onCheckUpdates
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        LumoConfirmDialog(
            title = "恢复本页默认设置",
            message = "将「${activeTab.label}」中的选项恢复为初始值。",
            confirmText = "恢复默认",
            onConfirm = {
                val def = AppSettings()
                when (activeTab) {
                    TabletSettingsTab.PLAYBACK -> onUpdate {
                        it.copy(
                            fastForwardSec = def.fastForwardSec,
                            rewindSec = def.rewindSec,
                            doubleTapSeekSec = def.doubleTapSeekSec,
                            longPressSpeed = def.longPressSpeed,
                            defaultPlaybackSpeed = def.defaultPlaybackSpeed,
                            rememberPlaybackSpeed = def.rememberPlaybackSpeed,
                            autoPlayNextEpisode = def.autoPlayNextEpisode,
                            autoSkipIntroOutro = def.autoSkipIntroOutro
                        )
                    }
                    TabletSettingsTab.SUBTITLE_AUDIO -> onUpdate {
                        it.copy(
                            subtitleStyle = def.subtitleStyle,
                            preferredSubLanguage = def.preferredSubLanguage,
                            preferredAudioLanguage = def.preferredAudioLanguage,
                            autoLoadEmbeddedSub = def.autoLoadEmbeddedSub,
                            autoLoadExternalSubRule = def.autoLoadExternalSubRule
                        )
                    }
                    TabletSettingsTab.PLAYER -> onUpdate {
                        it.copy(
                            defaultAspectMode = def.defaultAspectMode,
                            hardwareAccelMode = def.hardwareAccelMode,
                            hardwareDecoding = def.hardwareDecoding,
                            hdrOutputMode = def.hdrOutputMode,
                            enginePreference = def.enginePreference,
                            preventHdrMaxBrightness = def.preventHdrMaxBrightness,
                            autoExternalDisplayOutput = def.autoExternalDisplayOutput
                        )
                    }
                    TabletSettingsTab.APP_CACHE -> onUpdate {
                        it.copy(
                            networkBufferSec = def.networkBufferSec,
                            cacheLimitMb = def.cacheLimitMb
                        )
                    }
                    TabletSettingsTab.APPEARANCE -> onUpdate {
                        it.copy(darkThemeMode = def.darkThemeMode)
                    }
                    TabletSettingsTab.MORE -> Unit
                }
            },
            onDismiss = { showResetDialog = false }
        )
    }

    pickerState?.let { spec ->
        LumoRadioPickerDialog(
            title = spec.title,
            options = spec.options,
            selectedIndex = spec.selectedIndex,
            onSelect = spec.onSelect,
            onDismiss = { pickerState = null }
        )
    }
}

// ---------------------------------------------------------------------------
// Shared Settings Building Blocks & Live Preview Cards (Pages 7, 8, 9, 10)
// ---------------------------------------------------------------------------

private data class PickerSpec(
    val title: String,
    val options: List<String>,
    val selectedIndex: Int,
    val onSelect: (Int) -> Unit
)

@Composable
private fun TabletInlineSegmentRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val ext = LocalCineVaultColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = label,
                color = ext.textPrimary,
                fontSize = 14.5.sp,
                modifier = Modifier.width(104.dp)
            )
            LumoSegmentedBar(
                options = options,
                selectedIndex = selectedIndex,
                onSelect = onSelect,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)
    }
}

@Composable
private fun PlaybackDemoPreviewCard(seekStepSec: Int) {
    val ext = LocalCineVaultColors.current
    var playing by remember { mutableStateOf(false) }
    var posSec by remember { mutableIntStateOf(32) }
    val totalSec = 120

    LaunchedEffect(playing) {
        while (playing) {
            delay(1000L)
            posSec = (posSec + 1) % totalSec
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ext.card,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9.5f)
            ) {
                CinemaArtwork(
                    imageUrl = null,
                    title = "群山之间",
                    isSeries = true,
                    variantOverride = 4,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.5f to Color.Black.copy(alpha = 0.15f),
                                1f to Color.Black.copy(alpha = 0.78f)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                ) {
                    Text("群山之间", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("第 1 季 · 雪线之上", color = Color.White.copy(alpha = 0.78f), fontSize = 11.5.sp)
                }
            }

            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val frac = (posSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(ext.pillTrack)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .background(LumoLavenderAccent)
                        )
                    }
                    Text(
                        text = "${formatDuration(posSec * 1000L)} / 2:00",
                        color = ext.textSecondary,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "−$seekStepSec",
                        color = ext.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { posSec = (posSec - seekStepSec).coerceAtLeast(0) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Surface(
                        onClick = { playing = !playing },
                        shape = CircleShape,
                        color = ext.tintedBg,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playing) "暂停试播" else "开始试播",
                                tint = ext.iconAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = "+$seekStepSec",
                        color = ext.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { posSec = (posSec + seekStepSec).coerceAtMost(totalSec) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleStyleControlsColumn(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRequestPicker: (PickerSpec) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val st = settings.subtitleStyle
    val activeStyle = SubtitleVisualStyle.fromString(st.visualStyle)
    val decoded = remember(st.textColorArgb) { subtitleArgbToHsv3(st.textColorArgb) }
    var heldHue by remember { mutableFloatStateOf(decoded.hue) }
    var heldVal by remember { mutableFloatStateOf(decoded.value) }
    LaunchedEffect(st.textColorArgb) {
        if (decoded.saturation > 0.02f) heldHue = decoded.hue
        heldVal = decoded.value
    }
    val grayBase = Color(subtitleHsvToArgb(heldHue, 0f, heldVal))
    val pureHueColor = Color(subtitleHsvToArgb(heldHue, 1f, heldVal.coerceAtLeast(0.18f)))
    val currentTextColor = Color(st.textColorArgb)

    Text("字幕样式（剪辑预设）", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))

    // Editor-style 3x2 Visual Subtitle Preset Cards
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtitleVisualStyle.entries.chunked(3).forEach { rowStyles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowStyles.forEach { preset ->
                    val selected = activeStyle == preset
                    val sampleStyle = st.copy(
                        visualStyle = preset.name,
                        backgroundBoxAlpha = when (preset) {
                            SubtitleVisualStyle.WHITE_BOX -> 0.92f
                            SubtitleVisualStyle.PURE_BLACK -> 0.0f
                            SubtitleVisualStyle.BLACK_STROKE, SubtitleVisualStyle.WHITE_STROKE -> 0.0f
                            SubtitleVisualStyle.BORDER_BOX -> 0.65f
                            SubtitleVisualStyle.CLASSIC -> 0.55f
                        }
                    )
                    Surface(
                        onClick = {
                            onUpdate { cur ->
                                val s = cur.subtitleStyle
                                val nextColor = when (preset) {
                                    SubtitleVisualStyle.PURE_BLACK, SubtitleVisualStyle.WHITE_BOX, SubtitleVisualStyle.WHITE_STROKE -> 0xFF101014L
                                    SubtitleVisualStyle.BLACK_STROKE, SubtitleVisualStyle.CLASSIC, SubtitleVisualStyle.BORDER_BOX ->
                                        if ((s.textColorArgb and 0xFFFFFFL) <= 0x222222L) 0xFFFFFFFFL else s.textColorArgb
                                }
                                val nextAlpha = when (preset) {
                                    SubtitleVisualStyle.BLACK_STROKE, SubtitleVisualStyle.WHITE_STROKE, SubtitleVisualStyle.PURE_BLACK -> 0f
                                    SubtitleVisualStyle.WHITE_BOX -> 0.92f
                                    SubtitleVisualStyle.BORDER_BOX -> 0.60f
                                    SubtitleVisualStyle.CLASSIC -> if (s.backgroundBoxAlpha < 0.05f) 0.45f else s.backgroundBoxAlpha
                                }
                                cur.copy(
                                    subtitleStyle = s.copy(
                                        visualStyle = preset.name,
                                        textColorArgb = nextColor,
                                        backgroundBoxAlpha = nextAlpha
                                    )
                                )
                            }
                        },
                        modifier = Modifier.weight(1f).height(66.dp),
                        shape = RoundedCornerShape(11.dp),
                        color = if (selected) ext.tintedBg else ext.pillTrack,
                        border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) ext.accent else ext.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (preset == SubtitleVisualStyle.PURE_BLACK) Color(0xFFD8D5E2) else Color(0xFF282534)),
                                contentAlignment = Alignment.Center
                            ) {
                                LumoStyledSubtitlePill(
                                    text = "字幕",
                                    style = sampleStyle,
                                    fontSize = 12.sp,
                                    horizontalPadding = 7.dp,
                                    verticalPadding = 2.dp
                                )
                            }
                            Text(
                                text = preset.label,
                                color = if (selected) ext.textPrimary else ext.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Text("参数无极调节", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

    // 1. Font Size (12 sp ~ 36 sp continuous)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("字号", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
            Text(
                text = "${st.fontSizeSp.roundToInt()} sp",
                color = ext.iconAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
        LumoContinuousSlider(
            value = st.fontSizeSp.coerceIn(12f, 36f),
            valueRange = 12f..36f,
            onValueChange = { sz ->
                onUpdate { it.copy(subtitleStyle = it.subtitleStyle.copy(fontSizeSp = sz)) }
            }
        )
    }
    HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

    // 2. Subtitle Vertical Position (0% bottom black bar ~ 100% top black bar — allows leaving video region!)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("字幕位置（可移出画面）", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
            Text(
                text = formatSubtitlePosLabel(st.bottomPaddingDp),
                color = ext.iconAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("底边", color = ext.textSecondary, fontSize = 11.sp)
            LumoContinuousSlider(
                value = st.bottomPaddingDp.coerceIn(0f, 200f),
                valueRange = 0f..200f,
                onValueChange = { pad ->
                    onUpdate { it.copy(subtitleStyle = it.subtitleStyle.copy(bottomPaddingDp = pad)) }
                },
                modifier = Modifier.weight(1f)
            )
            Text("顶边", color = ext.textSecondary, fontSize = 11.sp)
        }
    }
    HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

    // 3. Text Color (2D Palette + Concentration Slider + Quick Swatches)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("文字颜色", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
            val quickSwatches = listOf(0xFFFFFFFFL, 0xFFFDE68AL, 0xFFFFE042L, 0xFF7DD3FCL, 0xFF101014L)
            quickSwatches.forEach { swArgb ->
                val isMatch = (st.textColorArgb and 0xFFFFFFL) == (swArgb and 0xFFFFFFL)
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(swArgb))
                        .border(if (isMatch) 2.dp else 1.dp, if (isMatch) ext.accent else ext.cardBorder, CircleShape)
                        .clickable {
                            onUpdate { it.copy(subtitleStyle = it.subtitleStyle.copy(textColorArgb = swArgb)) }
                        }
                )
            }
            Text(
                text = formatArgbHex(st.textColorArgb),
                color = ext.textSecondary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(8.dp))
        LumoColorPalette2D(
            hue = heldHue,
            saturation = decoded.saturation,
            value = heldVal,
            onPickHueValue = { h, v ->
                heldHue = h
                heldVal = v
                val targetSat = if (decoded.saturation < 0.12f && v > 0.15f) 0.78f else decoded.saturation
                val argb = subtitleHsvToArgb(h, targetSat, v)
                onUpdate { it.copy(subtitleStyle = it.subtitleStyle.copy(textColorArgb = argb)) }
            }
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("浓度", color = ext.textSecondary, fontSize = 11.5.sp, modifier = Modifier.width(30.dp))
            LumoContinuousSlider(
                value = decoded.saturation,
                valueRange = 0f..1f,
                trackBrush = Brush.horizontalGradient(listOf(grayBase, pureHueColor)),
                thumbColor = currentTextColor,
                onValueChange = { s ->
                    val argb = subtitleHsvToArgb(heldHue, s, heldVal)
                    onUpdate { it.copy(subtitleStyle = it.subtitleStyle.copy(textColorArgb = argb)) }
                },
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(decoded.saturation * 100f).roundToInt()}%",
                color = ext.textSecondary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.width(34.dp),
                textAlign = TextAlign.End
            )
        }
    }
    HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

    // 4. Background Opacity (0% Transparent ~ 100% Solid)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        val alphaPct = (st.backgroundBoxAlpha.coerceIn(0f, 1f) * 100f).roundToInt()
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("背景透明度", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
            Text(
                text = if (alphaPct == 0) "0%（无背景）" else "$alphaPct%",
                color = ext.iconAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
        LumoContinuousSlider(
            value = st.backgroundBoxAlpha.coerceIn(0f, 1f),
            valueRange = 0f..1f,
            onValueChange = { alpha ->
                onUpdate { it.copy(subtitleStyle = it.subtitleStyle.copy(backgroundBoxAlpha = alpha)) }
            }
        )
    }
    HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

    Spacer(Modifier.height(20.dp))
    Text("语言与加载", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

    LumoFlatRow(
        title = "默认字幕",
        trailingValue = settings.preferredSubLanguage,
        onClick = {
            val opts = listOf("自动", "简体中文", "English", "关闭")
            onRequestPicker(
                PickerSpec(
                    title = "默认字幕",
                    options = opts,
                    selectedIndex = opts.indexOf(settings.preferredSubLanguage).coerceAtLeast(0),
                    onSelect = { idx -> onUpdate { it.copy(preferredSubLanguage = opts[idx]) } }
                )
            )
        }
    )
    LumoFlatRow(
        title = "优先音轨",
        trailingValue = settings.preferredAudioLanguage,
        onClick = {
            val opts = listOf("自动", "简体中文", "English", "日本語")
            onRequestPicker(
                PickerSpec(
                    title = "优先音轨",
                    options = opts,
                    selectedIndex = opts.indexOf(settings.preferredAudioLanguage).coerceAtLeast(0),
                    onSelect = { idx -> onUpdate { it.copy(preferredAudioLanguage = opts[idx]) } }
                )
            )
        }
    )
    LumoFlatSwitchRow(
        title = "自动加载内置字幕",
        checked = settings.autoLoadEmbeddedSub,
        onCheckedChange = { v -> onUpdate { it.copy(autoLoadEmbeddedSub = v) } }
    )
    LumoFlatRow(
        title = "外挂字幕规则",
        trailingValue = ExternalSubRule.fromString(settings.autoLoadExternalSubRule).label,
        onClick = {
            val rules = ExternalSubRule.entries
            onRequestPicker(
                PickerSpec(
                    title = "外挂字幕规则",
                    options = rules.map { it.label },
                    selectedIndex = rules.indexOf(ExternalSubRule.fromString(settings.autoLoadExternalSubRule)),
                    onSelect = { idx -> onUpdate { it.copy(autoLoadExternalSubRule = rules[idx].name) } }
                )
            )
        }
    )
}

@Composable
private fun SubtitleLivePreviewCard(style: SubtitleStyleConfig) {
    val ext = LocalCineVaultColors.current
    val visual = SubtitleVisualStyle.fromString(style.visualStyle)
    val previewSp = (style.fontSizeSp * 0.70f).coerceIn(9.5f, 25f).sp
    val posFrac = (style.bottomPaddingDp / 200f).coerceIn(0f, 1f)
    val verticalBias = 1.0f - posFrac * 2.0f
    val alphaPct = (style.backgroundBoxAlpha.coerceIn(0f, 1f) * 100f).roundToInt()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ext.pillTrack,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            // Letterboxed 16:10 canvas with 2.35:1 cinema video inside so top/bottom black bars are visible
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(Color.Black)
            ) {
                CinemaArtwork(
                    imageUrl = null,
                    title = "山谷晨光",
                    isSeries = false,
                    variantOverride = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.66f)
                        .align(Alignment.Center)
                )
                LumoStyledSubtitlePill(
                    text = "山谷里，天刚刚亮。",
                    style = style,
                    fontSize = previewSp,
                    horizontalPadding = 10.dp,
                    verticalPadding = 3.dp,
                    modifier = Modifier
                        .align(BiasAlignment(0f, verticalBias))
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                )
            }
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text(
                    text = "${visual.label} · ${style.fontSizeSp.roundToInt()} sp · ${formatArgbHex(style.textColorArgb)}",
                    color = ext.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "背景 $alphaPct% · 位置 ${formatSubtitlePosLabel(style.bottomPaddingDp)}",
                    color = ext.textSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun AspectLivePreviewCard(aspectMode: AspectMode) {
    val ext = LocalCineVaultColors.current
    val desc = when (aspectMode) {
        AspectMode.FIT -> "完整显示画面，保留原始比例。"
        AspectMode.ORIGINAL -> "按源分辨率居中展示，不拉伸裁切。"
        AspectMode.FILL -> "铺满整个屏幕区域，轻微裁切边缘。"
        else -> "使用自定义比例适配屏幕。"
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ext.card,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val frameModifier = when (aspectMode) {
                    AspectMode.FIT -> Modifier.fillMaxWidth().fillMaxHeight(0.84f)
                    AspectMode.ORIGINAL -> Modifier.fillMaxWidth(0.76f).fillMaxHeight(0.66f)
                    else -> Modifier.fillMaxSize()
                }
                CinemaArtwork(
                    imageUrl = null,
                    title = "山谷预览",
                    isSeries = false,
                    variantOverride = 3,
                    modifier = frameModifier
                )
            }
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text(aspectMode.label, color = ext.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text(desc, color = ext.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ThemeVisualCardsGrid(
    selectedMode: String,
    isTablet: Boolean,
    onSelect: (String) -> Unit
) {
    val modes = listOf(
        Triple("SYSTEM", "跟随系统", 0),
        Triple("LIGHT", "浅色", 1),
        Triple("DARK", "深色", 2)
    )
    if (isTablet) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            modes.forEach { (id, label, kind) ->
                ThemePreviewCard(
                    label = label,
                    previewKind = kind,
                    selected = selectedMode == id,
                    onClick = { onSelect(id) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            modes.forEach { (id, label, kind) ->
                ThemePreviewCard(
                    label = label,
                    previewKind = kind,
                    selected = selectedMode == id,
                    onClick = { onSelect(id) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    label: String,
    previewKind: Int, // 0 = split, 1 = light, 2 = dark
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10.5f)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) ext.accent else ext.cardBorder,
                    shape = RoundedCornerShape(14.dp)
                )
                .background(if (previewKind == 1) Color(0xFFF6F4FB) else Color(0xFF181620))
                .padding(8.dp)
        ) {
            when (previewKind) {
                0 -> {
                    // Split Dark/Light mini mockup (Exact Lumo UI v2 Page 10)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                    ) {
                        MiniThemeMockup(dark = true, modifier = Modifier.weight(1f).fillMaxHeight())
                        MiniThemeMockup(dark = false, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
                1 -> MiniThemeMockup(
                    dark = false,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                )
                else -> MiniThemeMockup(
                    dark = true,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = ext.textPrimary,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(ext.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = ext.onAccent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .border(1.5.dp, ext.cardBorder, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun MiniThemeMockup(dark: Boolean, modifier: Modifier = Modifier) {
    val bg = if (dark) Color(0xFF14131A) else Color(0xFFFFFFFF)
    val rail = if (dark) Color(0xFF1E1C28) else Color(0xFFF2EFFA)
    val hero = if (dark) Color(0xFFC8B4FA) else Color(0xFF6B46B8)
    val line = if (dark) Color(0xFF454059) else Color(0xFFD5CFE4)
    val tile = if (dark) Color(0xFF282536) else Color(0xFFE7E2F3)

    Row(modifier = modifier.background(bg)) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(24.dp)
                .background(rail)
                .padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(line))
            Box(Modifier.fillMaxWidth(0.7f).height(3.dp).clip(CircleShape).background(line))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.fillMaxWidth(0.45f).height(4.dp).clip(CircleShape).background(line))
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(5.dp)).background(hero))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(tile))
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(tile))
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(tile))
            }
        }
    }
}

@Composable
private fun ScraperTmdbSection(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRescanAll: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val metaLangs = listOf("zh-CN" to "简中", "zh-TW" to "繁中", "en-US" to "EN")
    val metaIdx = metaLangs.indexOfFirst { it.first == settings.metadataLanguage }.coerceAtLeast(0)

    Column {
        GroupedSectionHeader("刮削策略")
        GroupedCard {
            SettingsSwitchRow(
                title = "自动联网匹配海报（免配置）",
                subtitle = "自动匹配公开影视/番剧海报；未命中或无网时自动从视频截帧",
                checked = settings.autoFetchOnlinePosters,
                onCheckedChange = { v -> onUpdate { it.copy(autoFetchOnlinePosters = v) } }
            )
            GroupedHairline()
            SettingsSwitchRow(
                title = "优先读取同目录 .nfo 与本地海报",
                subtitle = "支持 Kodi / Emby / TinyMediaManager，零联网",
                checked = settings.preferLocalNfo,
                onCheckedChange = { v -> onUpdate { it.copy(preferLocalNfo = v) } }
            )
            GroupedHairline()
            LumoSegmentedSettingRow(
                title = "元数据语言",
                options = metaLangs.map { it.second },
                selectedIndex = metaIdx,
                onSelect = { idx -> onUpdate { it.copy(metadataLanguage = metaLangs[idx].first) } }
            )
        }

        GroupedSectionHeader("TMDB API（BYOK 仅本地保存）")
        GroupedCard {
            GroupedFormInputRow(
                label = "API Key",
                value = settings.tmdbApiKey,
                onValueChange = { v -> onUpdate { it.copy(tmdbApiKey = v.trim()) } },
                placeholder = "填入个人 v3 Key 或 v4 Token",
                isPassword = true
            )
            GroupedHairline()
            GroupedFormInputRow(
                label = "API 地址",
                value = settings.tmdbApiBaseUrl,
                onValueChange = { v -> onUpdate { it.copy(tmdbApiBaseUrl = v.trim()) } },
                placeholder = "https://api.themoviedb.org/3"
            )
            GroupedHairline()
            GroupedFormInputRow(
                label = "图片镜像",
                value = settings.tmdbImageBaseUrl,
                onValueChange = { v -> onUpdate { it.copy(tmdbImageBaseUrl = v.trim()) } },
                placeholder = "https://image.tmdb.org/t/p"
            )
        }

        Spacer(Modifier.height(12.dp))
        Surface(
            onClick = onRescanAll,
            shape = RoundedCornerShape(12.dp),
            color = ext.tintedBg,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("应用并刷新全部来源", color = ext.iconAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            text = "为遵守 TMDB 非商业条款，开源版不硬编码任何密钥。请在 themoviedb.org 申请个人免费 Key 填入上方。",
            color = ext.textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun WebDavSyncSection(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onSyncWebDav: suspend () -> Result<String>
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    Column {
        GroupedSectionHeader("WebDAV 跨设备进度同步（零自建后端）")
        GroupedCard {
            GroupedFormInputRow(
                label = "同步目录",
                value = settings.webDavSyncUrl,
                onValueChange = { v -> onUpdate { it.copy(webDavSyncUrl = v.trim()) } },
                placeholder = "http://nas:5005/lumo-sync"
            )
            GroupedHairline()
            GroupedFormInputRow(
                label = "用户名",
                value = settings.webDavSyncUser,
                onValueChange = { v -> onUpdate { it.copy(webDavSyncUser = v.trim()) } },
                placeholder = "WebDAV 账号"
            )
            GroupedHairline()
            GroupedFormInputRow(
                label = "密码",
                value = settings.webDavSyncPassword,
                onValueChange = { v -> onUpdate { it.copy(webDavSyncPassword = v) } },
                placeholder = "WebDAV 密码",
                isPassword = true
            )
        }

        Spacer(Modifier.height(12.dp))
        Surface(
            onClick = {
                if (!syncing && settings.webDavSyncUrl.isNotBlank()) {
                    scope.launch {
                        syncing = true
                        status = null
                        val res = onSyncWebDav()
                        status = res.fold(onSuccess = { it }, onFailure = { "同步失败：${it.message}" })
                        syncing = false
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            color = ext.tintedBg,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (syncing) "正在双向合并进度…" else "立即双向同步",
                    color = if (settings.webDavSyncUrl.isNotBlank()) ext.iconAccent else ext.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (settings.lastSyncTimeMs > 0L) {
            val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }
            Text("上次同步：${fmt.format(Date(settings.lastSyncTimeMs))}", color = ext.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        status?.let {
            Text(it, color = ext.iconAccent, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun AboutComplianceSection(
    settings: AppSettings,
    updateState: AppUpdateUiState,
    releasesPageUrl: String?,
    primaryAbi: String,
    installedCertSha256: String,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onCheckUpdates: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    val routes = UpdateDownloadRoute.entries
    val selectedRoute = UpdateDownloadRoute.fromString(settings.updateDownloadRoute)
    val routeIdx = routes.indexOf(selectedRoute).coerceAtLeast(0)

    fun openExternal(url: String?) {
        val target = url?.takeIf { it.isNotBlank() } ?: return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupedSectionHeader("软件版本与自动更新")
        GroupedCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Lumo v${BuildConfig.VERSION_NAME}",
                            color = ext.textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Build ${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_TYPE} · $primaryAbi · ${BuildConfig.BUILD_COMMIT_SHA}",
                            color = ext.textSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Surface(
                        onClick = onCheckUpdates,
                        shape = RoundedCornerShape(10.dp),
                        color = ext.tintedBg
                    ) {
                        Text(
                            text = when (updateState) {
                                is AppUpdateUiState.Checking -> "检查中…"
                                is AppUpdateUiState.Downloading -> "下载中…"
                                else -> "检查更新"
                            },
                            color = ext.iconAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                if (updateState is AppUpdateUiState.UpToDate) {
                    Text(
                        text = "已是最新版本（校验来源：${updateState.checkedSource}）",
                        color = ext.iconAccent,
                        fontSize = 12.sp
                    )
                }

                if (installedCertSha256.isNotBlank()) {
                    val shortFp = "${installedCertSha256.take(12)}…${installedCertSha256.takeLast(8)}"
                    Text(
                        text = "当前安装证书 SHA-256：$shortFp",
                        color = ext.textSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            GroupedHairline()
            SettingsSwitchRow(
                title = "启动时自动检查更新",
                subtitle = "每 12 小时静默检查一次正式版更新，支持 SHA-256 与签名双校验",
                checked = settings.autoCheckUpdates,
                onCheckedChange = { v -> onUpdate { it.copy(autoCheckUpdates = v) } }
            )
            GroupedHairline()
            LumoSegmentedSettingRow(
                title = "更新下载线路",
                options = routes.map { it.shortLabel },
                selectedIndex = routeIdx,
                onSelect = { idx -> onUpdate { it.copy(updateDownloadRoute = routes[idx].name) } }
            )
            if (selectedRoute == UpdateDownloadRoute.CUSTOM || settings.customUpdateMirrorPrefix.isNotBlank()) {
                GroupedHairline()
                GroupedFormInputRow(
                    label = "加速代理",
                    value = settings.customUpdateMirrorPrefix,
                    onValueChange = { v -> onUpdate { it.copy(customUpdateMirrorPrefix = v.trim()) } },
                    placeholder = "https://gh-proxy.org/"
                )
            }
            if (!releasesPageUrl.isNullOrBlank()) {
                GroupedHairline()
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    LumoFlatRow(
                        title = "历史版本与 Obtainium 发布页",
                        trailingValue = "GitHub",
                        showDivider = false,
                        onClick = { openExternal(releasesPageUrl) }
                    )
                }
            }
        }

        GroupedSectionHeader("开源声明与双内核架构")
        GroupedCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lumo 开源视频播放器 · GNU GPL-3.0-or-later", color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    "• Media3 (ExoPlayer 1.8.0) + ass-media (libass 特效字幕) + Jellyfin FFmpeg 音频软解\n" +
                        "• libmpv (FFmpeg + libass + GPU 实时调色 + HDR 色调映射)\n" +
                        "• 纯净开源、零广告、零内购、零内置片源、零外部遥测。\n" +
                        "• 兼容 Obtainium 第三方更新工具，覆盖升级完整保留片库、U 盘权限与播放进度。\n" +
                        "• This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    color = ext.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
            }
        }
    }
}

@Composable
private fun AppCacheManagementSection(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRequestPicker: (PickerSpec) -> Unit,
    onLoadCacheStats: suspend () -> AppCacheStats,
    onClearMediaCaches: suspend () -> Long,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearProgress: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<AppCacheStats?>(null) }
    var clearingCache by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        stats = onLoadCacheStats()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Network & Buffer Cache
        GroupedSectionHeader("网络与缓存")
        GroupedCard {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                val bufLabel = if (settings.networkBufferSec <= 0) "自动" else "${settings.networkBufferSec} 秒"
                LumoFlatRow(
                    title = "网络缓冲",
                    trailingValue = bufLabel,
                    onClick = {
                        val vals = listOf(0, 5, 15, 30)
                        onRequestPicker(
                            PickerSpec(
                                title = "网络缓冲",
                                options = listOf("自动", "5 秒", "15 秒", "30 秒"),
                                selectedIndex = vals.indexOf(settings.networkBufferSec).coerceAtLeast(0),
                                onSelect = { idx -> onUpdate { it.copy(networkBufferSec = vals[idx]) } }
                            )
                        )
                    }
                )
            }
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                val cacheLabel = if (settings.cacheLimitMb <= 0) "自动" else "${settings.cacheLimitMb} MB"
                LumoFlatRow(
                    title = "缓存上限",
                    trailingValue = cacheLabel,
                    showDivider = false,
                    onClick = {
                        val vals = listOf(0, 128, 256)
                        onRequestPicker(
                            PickerSpec(
                                title = "缓存上限",
                                options = listOf("自动", "128 MB", "256 MB"),
                                selectedIndex = vals.indexOf(settings.cacheLimitMb).coerceAtLeast(0),
                                onSelect = { idx -> onUpdate { it.copy(cacheLimitMb = vals[idx]) } }
                            )
                        )
                    }
                )
            }
        }

        // 2. Local Poster & Frame Cache
        GroupedSectionHeader("本地图片与截帧缓存")
        GroupedCard {
            val cur = stats
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                LumoFlatRow(
                    title = "海报图片缓存",
                    trailingValue = cur?.let { if (it.imageCacheBytes > 0L) formatFileSize(it.imageCacheBytes) else "0 KB" } ?: "计算中…",
                    showChevron = false,
                    onClick = null
                )
            }
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                LumoFlatRow(
                    title = "视频截帧缓存",
                    trailingValue = cur?.let { if (it.frameCacheBytes > 0L) formatFileSize(it.frameCacheBytes) else "0 KB" } ?: "计算中…",
                    showChevron = false,
                    onClick = null
                )
            }
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                LumoFlatRow(
                    title = "总缓存占用",
                    trailingValue = cur?.let { if (it.totalCacheBytes > 0L) formatFileSize(it.totalCacheBytes) else "0 KB" } ?: "计算中…",
                    showChevron = false,
                    showDivider = false,
                    onClick = null
                )
            }
        }
        Surface(
            onClick = {
                if (!clearingCache) {
                    scope.launch {
                        clearingCache = true
                        val freed = onClearMediaCaches()
                        stats = onLoadCacheStats()
                        clearingCache = false
                        val tip = if (freed > 0L) "已清理缓存，释放 ${formatFileSize(freed)}" else "媒体缓存已清空"
                        Toast.makeText(context, tip, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            color = ext.tintedBg,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (clearingCache) "正在清理缓存…" else "清理图片与截帧缓存（不影响设置与观影记录）",
                    color = ext.iconAccent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 3. Backup & Restore
        GroupedSectionHeader("备份与恢复")
        GroupedCard {
            val cur = stats
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "本地数据备份（JSON 文件）",
                    color = ext.textPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (cur != null) {
                        "当前可导出：全部 App 设置 · ${cur.historyCount} 条观看历史 · ${cur.favoriteCount} 部收藏 · ${cur.sourceCount} 个来源配置"
                    } else {
                        "包含全部 App 设置、播放进度与已看记录、收藏、跳过片头偏好及来源配置"
                    },
                    color = ext.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
            GroupedHairline()
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                LumoFlatRow(
                    title = "导出备份（App 设置与观看历史）",
                    trailingValue = "导出 JSON",
                    onClick = onExportBackup
                )
            }
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                LumoFlatRow(
                    title = "从备份文件恢复",
                    trailingValue = "选择文件",
                    showDivider = false,
                    onClick = onImportBackup
                )
            }
        }

        // 4. Cautious Danger Zone: Clear Local Playback History (with mandatory confirmation dialog!)
        GroupedSectionHeader("谨慎操作")
        GroupedCard {
            val historyCount = stats?.historyCount ?: 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showClearHistoryConfirm = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "清空本地播放历史",
                        color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "永久删除全部 $historyCount 条观看进度与已看标记，操作前建议先上方导出备份",
                        color = ext.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    if (showClearHistoryConfirm) {
        val historyCount = stats?.historyCount ?: 0
        LumoConfirmDialog(
            title = "谨慎确认：清空本地播放历史",
            message = "即将永久删除本地全部 $historyCount 条影片播放进度、已看完标记与音轨/字幕记忆，此操作无法撤销。\n\n建议先点击「导出备份」保存历史记录，确定仍要清空吗？",
            confirmText = "确认永久清空",
            destructive = true,
            onConfirm = {
                onClearProgress()
                scope.launch {
                    delay(180L)
                    stats = onLoadCacheStats()
                }
            },
            onDismiss = { showClearHistoryConfirm = false }
        )
    }
}

private fun formatSpeedValue(speed: Float): String {
    return if (abs(speed - speed.toInt()) < 0.01f) {
        "${speed.toInt()}.0×"
    } else {
        "${"%.2f".format(speed).trimEnd('0').trimEnd('.')}×"
    }
}

private fun subtitleStyleSummaryShort(style: SubtitleStyleConfig): String {
    val visual = SubtitleVisualStyle.fromString(style.visualStyle)
    return "${visual.badge} · ${style.fontSizeSp.roundToInt()} sp · ${formatSubtitlePosLabel(style.bottomPaddingDp)}"
}
