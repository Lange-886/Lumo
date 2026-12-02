package io.github.cinevault.player.ui.screens.sources

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.vfs.BatchRenameEngine
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.VfsFile
import io.github.cinevault.player.data.vfs.WebDavXmlParser
import io.github.cinevault.player.ui.components.BrandGlowMark
import io.github.cinevault.player.ui.components.CloudFolderEntry
import io.github.cinevault.player.ui.components.CloudFolderPickerDialog
import io.github.cinevault.player.ui.components.CloudWebLoginDialog
import io.github.cinevault.player.ui.components.GlassCircleButton
import io.github.cinevault.player.ui.components.GlassPillButton
import io.github.cinevault.player.ui.components.GroupedCard
import io.github.cinevault.player.ui.components.GroupedFormInputRow
import io.github.cinevault.player.ui.components.GroupedHairline
import io.github.cinevault.player.ui.components.GroupedSectionHeader
import io.github.cinevault.player.ui.components.LumoFlatHeader
import io.github.cinevault.player.ui.components.LumoFlatRow
import io.github.cinevault.player.ui.components.LumoFlatSectionTitle
import io.github.cinevault.player.ui.components.LumoIconType
import io.github.cinevault.player.ui.components.LumoInlineSegmentedPill
import io.github.cinevault.player.ui.components.LumoOutlineIcon
import io.github.cinevault.player.ui.components.LumoPrimaryCapsuleButton
import io.github.cinevault.player.ui.components.LumoSubpageHeader
import io.github.cinevault.player.ui.components.SettingsArrowRow
import io.github.cinevault.player.ui.components.SettingsSwitchRow
import io.github.cinevault.player.ui.components.formatFileSize
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private enum class QuickAddKind {
    LOCAL, DIRECT_CLOUD, CLOUD_OPENLIST, NAS_AND_SERVER, WEBDAV
}

private sealed interface SourcesSubPage {
    data object Root : SourcesSubPage
    data object LocalPicker : SourcesSubPage
    data object DirectCloud : SourcesSubPage
    data class NetworkForm(val kind: QuickAddKind) : SourcesSubPage
    data class Browse(val sourceId: String) : SourcesSubPage
}

@Composable
fun SourcesScreen(
    isTablet: Boolean,
    sources: List<MediaSourceEntity>,
    allItems: List<MediaItemEntity>,
    allFiles: List<MediaFileEntity>,
    isScanning: Boolean,
    onBack: (() -> Unit)?,
    onAddSource: (name: String, type: SourceType, config: SourceConfig) -> Unit,
    onPickSafDirectory: () -> Unit,
    onPickLocalVideoFiles: () -> Unit,
    onAddMediaStoreSource: () -> Unit,
    onAddDemoSource: () -> Unit,
    onScanSource: (MediaSourceEntity) -> Unit,
    onScanAllSources: () -> Unit,
    onToggleEnabled: (MediaSourceEntity, Boolean) -> Unit,
    onDeleteSource: (MediaSourceEntity) -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onListDirectory: suspend (MediaSourceEntity, String) -> Result<List<VfsFile>>,
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<List<CloudFolderEntry>> = { _, _, _, _ ->
        Result.success(emptyList())
    },
    onRenameFile: suspend (MediaSourceEntity, String, String) -> Result<String>,
    onPlayBrowsedFile: (MediaSourceEntity, VfsFile) -> Unit,
    onSubPageStateChanged: (Boolean) -> Unit
) {
    var subPage by remember { mutableStateOf<SourcesSubPage>(SourcesSubPage.Root) }
    var tabletSelectedSourceId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(subPage) {
        onSubPageStateChanged(subPage != SourcesSubPage.Root)
    }

    BackHandler(enabled = subPage != SourcesSubPage.Root) {
        subPage = SourcesSubPage.Root
    }

    when (val page = subPage) {
        SourcesSubPage.LocalPicker -> {
            LocalSourcePickerScreen(
                onBack = { subPage = SourcesSubPage.Root },
                onPickSafDirectory = {
                    subPage = SourcesSubPage.Root
                    onPickSafDirectory()
                },
                onPickLocalVideoFiles = {
                    subPage = SourcesSubPage.Root
                    onPickLocalVideoFiles()
                },
                onAddMediaStoreSource = {
                    subPage = SourcesSubPage.Root
                    onAddMediaStoreSource()
                },
                onAddDemoSource = {
                    subPage = SourcesSubPage.Root
                    onAddDemoSource()
                }
            )
        }

        SourcesSubPage.DirectCloud -> {
            DirectCloudSourceScreen(
                onBack = { subPage = SourcesSubPage.Root },
                onTestConnection = onTestConnection,
                onListCloudFolders = onListCloudFolders,
                onSave = { name, type, cfg ->
                    onAddSource(name, type, cfg)
                    subPage = SourcesSubPage.Root
                }
            )
        }

        is SourcesSubPage.NetworkForm -> {
            NetworkSourceFormScreen(
                kind = page.kind,
                onBack = { subPage = SourcesSubPage.Root },
                onTestConnection = onTestConnection,
                onListCloudFolders = onListCloudFolders,
                onSave = { name, type, cfg ->
                    onAddSource(name, type, cfg)
                    subPage = SourcesSubPage.Root
                }
            )
        }

        is SourcesSubPage.Browse -> {
            val target = sources.firstOrNull { it.id == page.sourceId }
            if (target == null) {
                subPage = SourcesSubPage.Root
            } else {
                DirectoryBrowserView(
                    source = target,
                    showBackButton = true,
                    bottomContentPadding = 24.dp,
                    onBack = { subPage = SourcesSubPage.Root },
                    onListDirectory = onListDirectory,
                    onRenameFile = onRenameFile,
                    onPlayFile = { onPlayBrowsedFile(target, it) },
                    onScanSource = { onScanSource(target) },
                    onToggleEnabled = { onToggleEnabled(target, it) },
                    onDeleteSource = {
                        onDeleteSource(target)
                        subPage = SourcesSubPage.Root
                    }
                )
            }
        }

        SourcesSubPage.Root -> {
            val routeAddNetwork: (QuickAddKind) -> Unit = { kind ->
                subPage = if (kind == QuickAddKind.DIRECT_CLOUD) {
                    SourcesSubPage.DirectCloud
                } else {
                    SourcesSubPage.NetworkForm(kind)
                }
            }
            if (isTablet && sources.isNotEmpty()) {
                val activeSource = sources.firstOrNull { it.id == tabletSelectedSourceId } ?: sources.first()
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.width(400.dp).fillMaxHeight()) {
                        LumoSourcesOverview(
                            sources = sources,
                            allItems = allItems,
                            allFiles = allFiles,
                            isScanning = isScanning,
                            selectedSourceId = activeSource.id,
                            bottomContentPadding = 36.dp,
                            onBack = null,
                            onPickSafDirectory = onPickSafDirectory,
                            onPickLocalVideoFiles = onPickLocalVideoFiles,
                            onAddMediaStoreSource = onAddMediaStoreSource,
                            onAddDemoSource = onAddDemoSource,
                            onScanAll = onScanAllSources,
                            onQuickAddNetwork = routeAddNetwork,
                            onSelectSource = { tabletSelectedSourceId = it.id }
                        )
                    }
                    VerticalDivider(thickness = 0.8.dp, color = LocalCineVaultColors.current.hairline)
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        DirectoryBrowserView(
                            source = activeSource,
                            showBackButton = false,
                            bottomContentPadding = 24.dp,
                            onBack = {},
                            onListDirectory = onListDirectory,
                            onRenameFile = onRenameFile,
                            onPlayFile = { onPlayBrowsedFile(activeSource, it) },
                            onScanSource = { onScanSource(activeSource) },
                            onToggleEnabled = { onToggleEnabled(activeSource, it) },
                            onDeleteSource = {
                                if (tabletSelectedSourceId == activeSource.id) tabletSelectedSourceId = null
                                onDeleteSource(activeSource)
                            }
                        )
                    }
                }
            } else {
                LumoSourcesOverview(
                    sources = sources,
                    allItems = allItems,
                    allFiles = allFiles,
                    isScanning = isScanning,
                    selectedSourceId = null,
                    bottomContentPadding = if (isTablet) 36.dp else 96.dp,
                    onBack = onBack,
                    onPickSafDirectory = onPickSafDirectory,
                    onPickLocalVideoFiles = onPickLocalVideoFiles,
                    onAddMediaStoreSource = onAddMediaStoreSource,
                    onAddDemoSource = onAddDemoSource,
                    onScanAll = onScanAllSources,
                    onQuickAddNetwork = routeAddNetwork,
                    onSelectSource = { subPage = SourcesSubPage.Browse(it.id) }
                )
            }
        }
    }
}

/**
 * Exact Lumo UI v2 Page 4 — 视频来源 (Clean flat hairline sections: 添加来源 / 已添加 / 文件统计).
 */
@Composable
private fun LumoSourcesOverview(
    sources: List<MediaSourceEntity>,
    allItems: List<MediaItemEntity>,
    allFiles: List<MediaFileEntity>,
    isScanning: Boolean,
    selectedSourceId: String?,
    bottomContentPadding: Dp,
    onBack: (() -> Unit)?,
    onPickSafDirectory: () -> Unit,
    onPickLocalVideoFiles: () -> Unit,
    onAddMediaStoreSource: () -> Unit,
    onAddDemoSource: () -> Unit,
    onScanAll: () -> Unit,
    onQuickAddNetwork: (QuickAddKind) -> Unit,
    onSelectSource: (MediaSourceEntity) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val json = remember { Json { ignoreUnknownKeys = true } }

    val filesByItemId = remember(allFiles) { allFiles.groupBy { it.mediaItemId ?: "" } }
    val categorized = remember(allItems, filesByItemId) {
        allItems.groupBy { MediaCategoryClassifier.resolveCategory(it, filesByItemId[it.id].orEmpty()) }
    }
    val movieCount = categorized[MediaType.MOVIE]?.size ?: 0
    val seriesItems = categorized[MediaType.SERIES].orEmpty()
    val seriesItemIds = remember(seriesItems) { seriesItems.map { it.id }.toSet() }
    val seriesEpisodeCount = remember(allFiles, seriesItemIds) {
        allFiles.count { it.mediaItemId in seriesItemIds }
    }
    val animeItems = categorized[MediaType.ANIME].orEmpty()
    val animeItemIds = remember(animeItems) { animeItems.map { it.id }.toSet() }
    val animeFileCount = remember(allFiles, animeItemIds) {
        allFiles.count { it.mediaItemId in animeItemIds }
    }
    val otherCount = categorized[MediaType.OTHER]?.size ?: 0

    Column(modifier = Modifier.fillMaxSize()) {
        LumoFlatHeader(title = "视频来源", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 2.dp, bottom = bottomContentPadding)
        ) {
            // 1. 添加来源 (Direct Commercial Cloud / Local SAF / Local Files / WebDAV Gateway / NAS SMB·Emby·Jellyfin)
            item { LumoFlatSectionTitle("添加来源") }
            item {
                LumoFlatRow(
                    title = "直连商业网盘",
                    leadingIcon = LumoIconType.CLOUD,
                    trailingValue = "夸克 · 115 · 阿里 · 123 · PikPak",
                    onClick = { onQuickAddNetwork(QuickAddKind.DIRECT_CLOUD) }
                )
            }
            item {
                LumoFlatRow(
                    title = "本地目录 / U 盘",
                    leadingIcon = LumoIconType.FOLDER,
                    trailingValue = "选择文件夹",
                    onClick = onPickSafDirectory
                )
            }
            item {
                LumoFlatRow(
                    title = "本地视频文件",
                    leadingIcon = LumoIconType.FOLDER,
                    trailingValue = "选择单个或多个",
                    onClick = onPickLocalVideoFiles
                )
            }
            item {
                LumoFlatRow(
                    title = "网盘网关 / WebDAV",
                    leadingIcon = LumoIconType.CLOUD,
                    trailingValue = "OpenList · CD2 · 群晖",
                    onClick = { onQuickAddNetwork(QuickAddKind.CLOUD_OPENLIST) }
                )
            }
            item {
                LumoFlatRow(
                    title = "NAS / 媒体服务器",
                    leadingIcon = LumoIconType.NAS,
                    trailingValue = "SMB · Emby · Jellyfin",
                    onClick = { onQuickAddNetwork(QuickAddKind.NAS_AND_SERVER) }
                )
            }

            // 2. 已添加
            item { LumoFlatSectionTitle("已添加") }
            if (sources.isEmpty()) {
                item {
                    LumoFlatRow(
                        title = "本机视频库",
                        leadingIcon = LumoIconType.FOLDER,
                        trailingValue = "一键导入",
                        onClick = onAddMediaStoreSource
                    )
                }
                item {
                    LumoFlatRow(
                        title = "示例目录（开源演示影院）",
                        leadingIcon = LumoIconType.CLOUD,
                        trailingValue = "加载 CC 片单",
                        onClick = onAddDemoSource
                    )
                }
            } else {
                items(sources, key = { it.id }) { src ->
                    val type = SourceType.fromString(src.type)
                    val cfg = remember(src.configJson) {
                        runCatching { json.decodeFromString<SourceConfig>(src.configJson) }.getOrDefault(SourceConfig())
                    }
                    val iconType = when (type) {
                        SourceType.LOCAL_SAF, SourceType.LOCAL_FILES, SourceType.LOCAL_MEDIASTORE -> LumoIconType.FOLDER
                        SourceType.SMB, SourceType.EMBY, SourceType.JELLYFIN -> LumoIconType.NAS
                        SourceType.QUARK, SourceType.PAN115, SourceType.ALIYUN, SourceType.WEBDAV, SourceType.DEMO -> LumoIconType.CLOUD
                    }
                    val rightLabel = when (type) {
                        SourceType.DEMO -> "示例目录"
                        SourceType.LOCAL_SAF -> "本地目录"
                        SourceType.LOCAL_FILES -> "已选文件"
                        SourceType.LOCAL_MEDIASTORE -> "本机媒体库"
                        SourceType.QUARK -> "夸克网盘"
                        SourceType.PAN115 -> "115网盘"
                        SourceType.ALIYUN -> "阿里云盘"
                        SourceType.SMB -> cfg.host.ifBlank { "SMB" }
                        SourceType.WEBDAV -> when (cfg.presetTag) {
                            "OPENLIST" -> "OpenList"
                            "CLOUDDRIVE2" -> "CloudDrive2"
                            "PAN123" -> "123云盘"
                            "PIKPAK" -> "PikPak"
                            "JIANGUOYUN" -> "坚果云"
                            else -> "WebDAV"
                        }
                        SourceType.EMBY -> "Emby"
                        SourceType.JELLYFIN -> "Jellyfin"
                    }
                    val isSelected = src.id == selectedSourceId
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) ext.tintedBg else Color.Transparent)
                    ) {
                        LumoFlatRow(
                            title = src.name,
                            leadingIcon = iconType,
                            trailingValue = rightLabel,
                            showChevron = true,
                            onClick = { onSelectSource(src) }
                        )
                    }
                }
            }

            // 3. 文件统计 (Exact Lumo UI v2 Page 4)
            item { LumoFlatSectionTitle("文件统计") }
            item {
                LumoFlatRow(
                    title = "电影",
                    trailingValue = "$movieCount 部",
                    showChevron = false,
                    onClick = null
                )
            }
            item {
                val seriesStat = if (seriesItems.isNotEmpty()) {
                    "${seriesItems.size} 部 · $seriesEpisodeCount 集"
                } else {
                    "0 部"
                }
                LumoFlatRow(
                    title = "电视剧",
                    trailingValue = seriesStat,
                    showChevron = false,
                    onClick = null
                )
            }
            item {
                val animeStat = if (animeItems.isNotEmpty() && animeFileCount > animeItems.size) {
                    "${animeItems.size} 部 · $animeFileCount 话"
                } else {
                    "${animeItems.size} 部"
                }
                LumoFlatRow(
                    title = "动漫",
                    trailingValue = animeStat,
                    showChevron = false,
                    onClick = null
                )
            }
            item {
                LumoFlatRow(
                    title = "其他",
                    trailingValue = "$otherCount 个",
                    showChevron = false,
                    onClick = null
                )
            }
            item {
                LumoFlatRow(
                    title = if (isScanning) "正在扫描…" else "重新扫描",
                    leadingIcon = LumoIconType.REFRESH,
                    trailingValue = null,
                    showChevron = true,
                    showDivider = true,
                    onClick = if (isScanning) null else onScanAll
                )
            }
        }
    }
}

@Composable
private fun SourceStatChip(text: String) {
    val ext = LocalCineVaultColors.current
    Surface(
        shape = CircleShape,
        color = ext.pillTrack
    ) {
        Text(
            text = text,
            color = ext.textSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun QuickAddTile(
    label: String,
    icon: LumoIconType,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(82.dp),
        shape = RoundedCornerShape(16.dp),
        color = ext.card,
        border = BorderStroke(1.dp, ext.cardBorder),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LumoOutlineIcon(
                type = icon,
                tint = ext.iconAccent,
                size = 24.dp,
                strokeWidth = 1.7.dp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                color = ext.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LocalSourcePickerScreen(
    onBack: () -> Unit,
    onPickSafDirectory: () -> Unit,
    onPickLocalVideoFiles: () -> Unit,
    onAddMediaStoreSource: () -> Unit,
    onAddDemoSource: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(title = "本地目录", onBack = onBack)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { GroupedSectionHeader("选择导入方式") }
            item {
                GroupedCard {
                    SettingsArrowRow(
                        title = "挂载本地文件夹 (SAF)",
                        subtitle = "推荐：自动读取同目录字幕、.nfo 元数据，支持批量重命名",
                        onClick = onPickSafDirectory
                    )
                    GroupedHairline()
                    SettingsArrowRow(
                        title = "多选本地视频文件",
                        subtitle = "快速挑选手机或平板中的单个或多个视频入库",
                        onClick = onPickLocalVideoFiles
                    )
                    GroupedHairline()
                    SettingsArrowRow(
                        title = "扫描本机相册 / 视频库",
                        subtitle = "一键自动发现设备中的视频文件",
                        onClick = onAddMediaStoreSource
                    )
                }
            }

            item { GroupedSectionHeader("开源演示片库") }
            item {
                GroupedCard {
                    SettingsArrowRow(
                        title = "Blender 开源影院 (CC)",
                        subtitle = "零版权风险 CC BY 3.0 影片，快速体验首页与双内核播放",
                        onClick = onAddDemoSource
                    )
                }
            }
            item {
                Text(
                    text = "所有本地文件均在设备端直接解析与播放，不上传任何文件路径或个人数据。",
                    color = ext.textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }
        }
    }
}

private enum class DirectCloudBrand(
    val title: String,
    val badge: String,
    val sourceType: SourceType,
    val presetTag: String,
    val defaultWebDavEndpoint: String = ""
) {
    QUARK("夸克网盘", "内置扫码", SourceType.QUARK, "QUARK"),
    PAN115("115网盘", "内置扫码", SourceType.PAN115, "PAN115"),
    ALIYUN("阿里云盘", "自动提取", SourceType.ALIYUN, "ALIYUN_RESOURCE"),
    PAN123("123云盘", "官方WebDAV", SourceType.WEBDAV, "PAN123", "https://webdav.123pan.cn/webdav"),
    PIKPAK("PikPak", "官方WebDAV", SourceType.WEBDAV, "PIKPAK", "https://dav.mypikpak.com"),
    JIANGUOYUN("坚果云", "官方WebDAV", SourceType.WEBDAV, "JIANGUOYUN", "https://dav.jianguoyun.com/dav/")
}

internal fun appendEncodedWebDavSubpath(endpointUrl: String, subPath: String): String {
    val cleanEndpoint = endpointUrl.trim()
    val normSub = WebDavXmlParser.normalizePath(subPath)
    if (cleanEndpoint.isEmpty() || normSub == "/") return cleanEndpoint
    val uri = runCatching { URI(cleanEndpoint) }.getOrNull()
    if (uri != null && uri.scheme != null && uri.host != null) {
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        val origin = "${uri.scheme}://${uri.host}$portPart"
        val basePath = WebDavXmlParser.normalizePath(uri.path ?: "/")
        val combined = when {
            basePath == "/" -> normSub
            normSub == basePath || normSub.startsWith("$basePath/") -> normSub
            else -> WebDavXmlParser.normalizePath("$basePath/$normSub")
        }
        val encoded = combined.split('/').joinToString("/") { seg ->
            if (seg.isEmpty()) "" else URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        return "$origin$encoded"
    }
    val encodedSub = normSub.split('/').joinToString("/") { seg ->
        if (seg.isEmpty()) "" else URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
    }
    return cleanEndpoint.trimEnd('/') + encodedSub
}

@Composable
private fun DirectCloudSourceScreen(
    onBack: () -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<List<CloudFolderEntry>>,
    onSave: (String, SourceType, SourceConfig) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    var selectedBrand by remember { mutableStateOf(DirectCloudBrand.QUARK) }
    var name by remember { mutableStateOf("夸克网盘") }

    // Direct API Cloud Auth State (Quark / 115 / Aliyun)
    var authCookie by remember { mutableStateOf("") }
    var accessToken by remember { mutableStateOf("") }
    var refreshToken by remember { mutableStateOf("") }
    var capturedDefaultDriveId by remember { mutableStateOf("") }
    var capturedResourceDriveId by remember { mutableStateOf("") }
    var manualDriveId by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf("") }
    var nickName by remember { mutableStateOf("") }
    var aliyunDriveSpaceIdx by remember { mutableStateOf(0) } // 0 = 资源库, 1 = 备份盘

    // WebDAV Cloud State (123 / PikPak / 坚果云)
    var webDavEndpoint by remember { mutableStateOf(DirectCloudBrand.PAN123.defaultWebDavEndpoint) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    // Selected Folder State
    var selectedFolderId by remember { mutableStateOf("0") }
    var selectedFolderPath by remember { mutableStateOf("/") }
    var showManualCredentialFields by remember { mutableStateOf(false) }

    // Dialog States
    var showWebLoginDialog by remember { mutableStateOf(false) }
    var showFolderPickerDialog by remember { mutableStateOf(false) }

    // Connection Test State
    var testing by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun switchBrand(brand: DirectCloudBrand) {
        if (brand == selectedBrand) return
        val prevDefaultPrefix = selectedBrand.title
        selectedBrand = brand
        testMessage = null
        testSuccess = null
        showManualCredentialFields = false
        selectedFolderPath = "/"
        selectedFolderId = when (brand.sourceType) {
            SourceType.QUARK, SourceType.PAN115 -> "0"
            SourceType.ALIYUN -> "root"
            else -> "/"
        }
        if (brand.sourceType == SourceType.WEBDAV) {
            webDavEndpoint = brand.defaultWebDavEndpoint
        }
        if (name.isBlank() || name.startsWith(prevDefaultPrefix) || DirectCloudBrand.entries.any { name == it.title }) {
            name = brand.title
        }
    }

    val effectiveAliyunDriveId = when {
        manualDriveId.trim().isNotBlank() -> manualDriveId.trim()
        aliyunDriveSpaceIdx == 0 -> capturedResourceDriveId.ifBlank { capturedDefaultDriveId }
        else -> capturedDefaultDriveId.ifBlank { capturedResourceDriveId }
    }

    fun buildConfig(forFolderBrowsing: Boolean = false): SourceConfig = when (selectedBrand) {
        DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> SourceConfig(
            authCookie = authCookie.trim(),
            rootFolderId = if (forFolderBrowsing) "0" else selectedFolderId.trim().ifBlank { "0" },
            basePath = if (forFolderBrowsing) "/" else selectedFolderPath,
            userAgent = userAgent.trim(),
            presetTag = selectedBrand.presetTag
        )

        DirectCloudBrand.ALIYUN -> SourceConfig(
            accessToken = accessToken.trim(),
            refreshToken = refreshToken.trim(),
            driveId = effectiveAliyunDriveId,
            rootFolderId = if (forFolderBrowsing) "root" else selectedFolderId.trim().ifBlank { "root" },
            basePath = if (forFolderBrowsing) "/" else selectedFolderPath,
            userAgent = userAgent.trim(),
            presetTag = if (aliyunDriveSpaceIdx == 0) "ALIYUN_RESOURCE" else "ALIYUN_BACKUP"
        )

        DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN -> SourceConfig(
            baseUrl = if (forFolderBrowsing) {
                webDavEndpoint.trim()
            } else {
                appendEncodedWebDavSubpath(webDavEndpoint, selectedFolderPath)
            },
            basePath = "/",
            username = username.trim(),
            password = password,
            presetTag = selectedBrand.presetTag
        )
    }

    val hasValidAuth = when (selectedBrand) {
        DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> authCookie.isNotBlank()
        DirectCloudBrand.ALIYUN -> refreshToken.isNotBlank() || accessToken.isNotBlank()
        DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN ->
            webDavEndpoint.isNotBlank() && username.isNotBlank() && password.isNotBlank()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(
            title = "直连商业网盘",
            onBack = onBack,
            trailing = {
                LumoPrimaryCapsuleButton(
                    text = "保存",
                    enabled = hasValidAuth,
                    onClick = {
                        val finalName = name.trim().ifBlank {
                            if (selectedFolderPath != "/") {
                                "${selectedBrand.title} · ${selectedFolderPath.substringAfterLast('/')}"
                            } else {
                                selectedBrand.title
                            }
                        }
                        onSave(finalName, selectedBrand.sourceType, buildConfig(forFolderBrowsing = false))
                    }
                )
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { GroupedSectionHeader("选择网盘服务商（零 NAS · 零 Docker 原画直连）") }

            // 3x2 Brand Selector Grid
            item {
                val rows = DirectCloudBrand.entries.chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowBrands ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowBrands.forEach { brand ->
                                val selected = brand == selectedBrand
                                Surface(
                                    onClick = { switchBrand(brand) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) ext.tintedBg else ext.card,
                                    border = BorderStroke(
                                        width = if (selected) 1.4.dp else 1.dp,
                                        color = if (selected) ext.accent else ext.cardBorder
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = brand.title,
                                            color = if (selected) ext.iconAccent else ext.textPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = brand.badge,
                                            color = if (selected) ext.iconAccent.copy(alpha = 0.85f) else ext.textSecondary,
                                            fontSize = 10.5.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            when (selectedBrand) {
                DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> {
                    item { GroupedSectionHeader("账号授权") }
                    item {
                        GroupedCard {
                            SettingsArrowRow(
                                title = "一键内置扫码 / 网页登录",
                                subtitle = if (selectedBrand == DirectCloudBrand.QUARK) {
                                    "支持夸克 App 扫码或短信验证，登录完成自动提取凭证"
                                } else {
                                    "支持 115 App 扫码或账号登录，登录完成自动提取凭证"
                                },
                                trailingValue = if (authCookie.isNotBlank()) "已登录 ✓" else "立即登录",
                                accentTrailing = true,
                                onClick = { showWebLoginDialog = true }
                            )
                            GroupedHairline()
                            SettingsArrowRow(
                                title = if (showManualCredentialFields) "收起手动填写 Cookie" else "手动粘贴 Cookie（高级备选）",
                                subtitle = "已有浏览器 Cookie 时可直接粘贴",
                                showChevron = false,
                                trailingValue = if (showManualCredentialFields) "收起" else "展开",
                                onClick = { showManualCredentialFields = !showManualCredentialFields }
                            )
                            if (showManualCredentialFields) {
                                GroupedHairline()
                                GroupedFormInputRow(
                                    label = "Cookie",
                                    value = authCookie,
                                    onValueChange = {
                                        authCookie = it
                                        testMessage = null
                                    },
                                    placeholder = if (selectedBrand == DirectCloudBrand.QUARK) "含 __puus=... 的完整 Cookie" else "含 UID=...; CID=...; SEID=..."
                                )
                                GroupedHairline()
                                GroupedFormInputRow(
                                    label = if (selectedBrand == DirectCloudBrand.QUARK) "目录 FID" else "目录 CID",
                                    value = selectedFolderId,
                                    onValueChange = { selectedFolderId = it.trim() },
                                    placeholder = "默认 0（根目录）"
                                )
                            }
                        }
                    }
                }

                DirectCloudBrand.ALIYUN -> {
                    item { GroupedSectionHeader("账号授权与空间") }
                    item {
                        GroupedCard {
                            SettingsArrowRow(
                                title = "一键内置网页登录（自动提取 Token）",
                                subtitle = "支持阿里云盘扫码或短信登录，无需手动抓包复制 Token",
                                trailingValue = when {
                                    nickName.isNotBlank() -> "$nickName ✓"
                                    refreshToken.isNotBlank() || accessToken.isNotBlank() -> "已授权 ✓"
                                    else -> "立即登录"
                                },
                                accentTrailing = true,
                                onClick = { showWebLoginDialog = true }
                            )
                            GroupedHairline()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("网盘空间", color = ext.textPrimary, fontSize = 14.5.sp)
                                    Text("影视资源通常存放在「资源库」", color = ext.textSecondary, fontSize = 11.5.sp)
                                }
                                LumoInlineSegmentedPill(
                                    options = listOf("资源库", "备份盘"),
                                    selectedIndex = aliyunDriveSpaceIdx,
                                    onSelect = { idx ->
                                        if (idx != aliyunDriveSpaceIdx) {
                                            aliyunDriveSpaceIdx = idx
                                            selectedFolderId = "root"
                                            selectedFolderPath = "/"
                                            testMessage = null
                                        }
                                    }
                                )
                            }
                            GroupedHairline()
                            SettingsArrowRow(
                                title = if (showManualCredentialFields) "收起手动填写 Token" else "手动粘贴 Refresh Token（备选）",
                                showChevron = false,
                                trailingValue = if (showManualCredentialFields) "收起" else "展开",
                                onClick = { showManualCredentialFields = !showManualCredentialFields }
                            )
                            if (showManualCredentialFields) {
                                GroupedHairline()
                                GroupedFormInputRow(
                                    label = "RefreshToken",
                                    value = refreshToken,
                                    onValueChange = {
                                        refreshToken = it.trim()
                                        testMessage = null
                                    },
                                    placeholder = "32位或长串 refresh_token"
                                )
                                GroupedHairline()
                                GroupedFormInputRow(
                                    label = "Drive ID",
                                    value = manualDriveId,
                                    onValueChange = { manualDriveId = it.trim() },
                                    placeholder = "留空自动发现"
                                )
                            }
                        }
                    }
                }

                DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN -> {
                    item { GroupedSectionHeader("官方 WebDAV 凭证") }
                    item {
                        GroupedCard {
                            GroupedFormInputRow(
                                label = "服务器地址",
                                value = webDavEndpoint,
                                onValueChange = {
                                    webDavEndpoint = it
                                    testMessage = null
                                },
                                placeholder = selectedBrand.defaultWebDavEndpoint
                            )
                            GroupedHairline()
                            GroupedFormInputRow(
                                label = "账号",
                                value = username,
                                onValueChange = {
                                    username = it
                                    testMessage = null
                                },
                                placeholder = when (selectedBrand) {
                                    DirectCloudBrand.PAN123 -> "123云盘手机号 / 账号"
                                    DirectCloudBrand.PIKPAK -> "PikPak WebDAV 用户名"
                                    else -> "坚果云注册邮箱"
                                }
                            )
                            GroupedHairline()
                            GroupedFormInputRow(
                                label = "应用密码",
                                value = password,
                                onValueChange = {
                                    password = it
                                    testMessage = null
                                },
                                placeholder = when (selectedBrand) {
                                    DirectCloudBrand.PAN123 -> "网页端 设置 → WebDAV 生成的应用密码"
                                    DirectCloudBrand.PIKPAK -> "PikPak 设置 → WebDAV 专属密码"
                                    else -> "安全选项中生成的第三方应用密码"
                                },
                                isPassword = true
                            )
                        }
                    }
                }
            }

            item { GroupedSectionHeader("影视目录与名称") }
            item {
                GroupedCard {
                    SettingsArrowRow(
                        title = "可视化选择影视目录",
                        subtitle = if (hasValidAuth) {
                            "推荐：仅挂载存放电影/剧集的专用文件夹（如 /影视/4K电影）"
                        } else {
                            "请先完成上方账号登录或填写凭证后再浏览网盘目录"
                        },
                        trailingValue = selectedFolderPath,
                        accentTrailing = selectedFolderPath != "/",
                        onClick = {
                            if (hasValidAuth) {
                                showFolderPickerDialog = true
                            } else {
                                testSuccess = false
                                testMessage = "请先完成账号登录或填写密码，再点选网盘文件夹"
                            }
                        }
                    )
                    GroupedHairline()
                    GroupedFormInputRow(
                        label = "来源名称",
                        value = name,
                        onValueChange = { name = it },
                        placeholder = "如 ${selectedBrand.title} · 4K影库"
                    )
                }
            }

            // Test Connection Button
            item {
                Spacer(Modifier.height(4.dp))
                Surface(
                    onClick = {
                        if (!testing && hasValidAuth) {
                            scope.launch {
                                testing = true
                                testMessage = null
                                val res = onTestConnection(selectedBrand.sourceType, buildConfig(forFolderBrowsing = false))
                                testSuccess = res.isSuccess
                                testMessage = res.fold(onSuccess = { it }, onFailure = { it.message ?: "连接失败" })
                                testing = false
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = ext.card,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (testing) "正在验证网盘连接…" else "测试连接",
                            color = if (hasValidAuth) ext.iconAccent else ext.textSecondary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (testMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (testSuccess == true) ext.tintedBg else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = (if (testSuccess == true) "验证通过：" else "提示：") + testMessage!!,
                            color = if (testSuccess == true) ext.iconAccent else MaterialTheme.colorScheme.error,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            item {
                Text(
                    text = "隐私与防风控说明：登录凭证仅加密保存在您的本机设备，不经过任何第三方中转服务器；目录扫描内置自适应限频保护，起播时实时换取高码率原画 CDN 直链。",
                    color = ext.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }
        }
    }

    if (showWebLoginDialog && selectedBrand.sourceType.isCloudDrive) {
        CloudWebLoginDialog(
            sourceType = selectedBrand.sourceType,
            onDismiss = { showWebLoginDialog = false },
            onLoginSuccess = { res ->
                showWebLoginDialog = false
                if (res.cookie.isNotBlank()) authCookie = res.cookie
                if (res.accessToken.isNotBlank()) accessToken = res.accessToken
                if (res.refreshToken.isNotBlank()) refreshToken = res.refreshToken
                if (res.defaultDriveId.isNotBlank()) capturedDefaultDriveId = res.defaultDriveId
                if (res.resourceDriveId.isNotBlank()) capturedResourceDriveId = res.resourceDriveId
                if (res.userAgent.isNotBlank()) userAgent = res.userAgent
                if (res.nickName.isNotBlank()) nickName = res.nickName
                testSuccess = true
                testMessage = "${selectedBrand.title}登录成功，现在可点击「可视化选择影视目录」挑选要挂载的文件夹！"
            }
        )
    }

    if (showFolderPickerDialog) {
        val rootId = when (selectedBrand.sourceType) {
            SourceType.QUARK, SourceType.PAN115 -> "0"
            SourceType.ALIYUN -> "root"
            else -> "/"
        }
        val browseCfg = remember(
            selectedBrand,
            authCookie,
            accessToken,
            refreshToken,
            effectiveAliyunDriveId,
            userAgent,
            webDavEndpoint,
            username,
            password
        ) {
            buildConfig(forFolderBrowsing = true)
        }
        CloudFolderPickerDialog(
            title = "选择${selectedBrand.title}影视目录",
            rootFolderId = rootId,
            rootDisplayName = "${selectedBrand.title}根目录",
            listFolders = { folderId, path ->
                onListCloudFolders(selectedBrand.sourceType, browseCfg, folderId, path)
            },
            onSelectFolder = { folderId, path, displayName ->
                showFolderPickerDialog = false
                selectedFolderId = folderId
                selectedFolderPath = path
                if (path != "/" && (name.isBlank() || name == selectedBrand.title || name.startsWith("${selectedBrand.title} · "))) {
                    name = "${selectedBrand.title} · $displayName"
                }
            },
            onDismiss = { showFolderPickerDialog = false }
        )
    }
}

@Composable
private fun NetworkSourceFormScreen(
    kind: QuickAddKind,
    onBack: () -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<List<CloudFolderEntry>> = { _, _, _, _ ->
        Result.success(emptyList())
    },
    onSave: (String, SourceType, SourceConfig) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    // NAS tile supports SMB / Emby / Jellyfin seamlessly via Lumo segmented pill
    var nasProtocolIdx by remember { mutableStateOf(0) } // 0=SMB, 1=Emby, 2=Jellyfin
    var cloudPresetIdx by remember { mutableStateOf(0) } // 0=OpenList/AList, 1=CloudDrive2, 2=标准WebDAV

    val sourceType = when (kind) {
        QuickAddKind.NAS_AND_SERVER -> when (nasProtocolIdx) {
            1 -> SourceType.EMBY
            2 -> SourceType.JELLYFIN
            else -> SourceType.SMB
        }
        QuickAddKind.CLOUD_OPENLIST, QuickAddKind.WEBDAV, QuickAddKind.DIRECT_CLOUD -> SourceType.WEBDAV
        QuickAddKind.LOCAL -> SourceType.LOCAL_SAF
    }

    val pageTitle = when (kind) {
        QuickAddKind.CLOUD_OPENLIST -> "网盘网关 / WebDAV"
        QuickAddKind.NAS_AND_SERVER -> "添加 NAS / 服务器"
        QuickAddKind.WEBDAV, QuickAddKind.DIRECT_CLOUD -> "添加 WebDAV"
        QuickAddKind.LOCAL -> "本地目录"
    }

    var name by remember(kind) { mutableStateOf(if (kind == QuickAddKind.CLOUD_OPENLIST) "OpenList 网盘" else "") }
    var host by remember { mutableStateOf("") }
    var port by remember(kind) { mutableStateOf(if (kind == QuickAddKind.NAS_AND_SERVER) "445" else "5244") }
    var shareName by remember { mutableStateOf("") }
    var basePath by remember(kind) { mutableStateOf(if (kind == QuickAddKind.CLOUD_OPENLIST) "/dav" else "/") }
    var baseUrl by remember(kind) {
        mutableStateOf(if (kind == QuickAddKind.CLOUD_OPENLIST) "http://192.168.1.10:5244/dav" else "")
    }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var ignoreSslErrors by remember { mutableStateOf(false) }
    var showWebDavFolderPicker by remember { mutableStateOf(false) }

    var testing by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun buildConfig(): SourceConfig = SourceConfig(
        host = host.trim(),
        port = port.toIntOrNull() ?: 0,
        shareName = shareName.trim(),
        basePath = basePath.trim().ifBlank { "/" },
        baseUrl = baseUrl.trim(),
        username = username.trim(),
        password = password,
        domain = domain.trim(),
        ignoreSslErrors = ignoreSslErrors,
        presetTag = when {
            kind == QuickAddKind.CLOUD_OPENLIST && cloudPresetIdx == 0 -> "OPENLIST"
            kind == QuickAddKind.CLOUD_OPENLIST && cloudPresetIdx == 1 -> "CLOUDDRIVE2"
            else -> sourceType.name
        }
    )

    val canSave = when (sourceType) {
        SourceType.SMB -> host.isNotBlank() && shareName.isNotBlank()
        SourceType.EMBY, SourceType.JELLYFIN -> baseUrl.isNotBlank() && username.isNotBlank()
        else -> baseUrl.isNotBlank()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(
            title = pageTitle,
            onBack = onBack,
            trailing = {
                LumoPrimaryCapsuleButton(
                    text = "保存",
                    enabled = canSave,
                    onClick = {
                        val finalName = name.trim().ifBlank {
                            if (sourceType == SourceType.SMB) "${host.trim()}/${shareName.trim()}"
                            else baseUrl.trim().removePrefix("http://").removePrefix("https://").substringBefore('/')
                        }
                        onSave(finalName, sourceType, buildConfig())
                    }
                )
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (kind == QuickAddKind.CLOUD_OPENLIST) {
                item {
                    GroupedCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("网盘网关", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                            LumoInlineSegmentedPill(
                                options = listOf("OpenList", "CD2", "WebDAV"),
                                selectedIndex = cloudPresetIdx,
                                onSelect = { idx ->
                                    cloudPresetIdx = idx
                                    testMessage = null
                                    baseUrl = when (idx) {
                                        0 -> "http://192.168.1.10:5244/dav"
                                        1 -> "http://192.168.1.10:19798/dav"
                                        else -> "https://nas:5006/dav"
                                    }
                                    if (name.isBlank() || name in setOf("我的网盘", "OpenList 网盘", "CloudDrive2", "WebDAV 网盘")) {
                                        name = when (idx) {
                                            0 -> "OpenList 网盘"
                                            1 -> "CloudDrive2"
                                            else -> "WebDAV 网盘"
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (kind == QuickAddKind.NAS_AND_SERVER) {
                item {
                    GroupedCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("连接协议", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                            LumoInlineSegmentedPill(
                                options = listOf("SMB", "Emby", "Jellyfin"),
                                selectedIndex = nasProtocolIdx,
                                onSelect = {
                                    nasProtocolIdx = it
                                    testMessage = null
                                }
                            )
                        }
                    }
                }
            }

            item { GroupedSectionHeader("连接信息") }
            item {
                GroupedCard {
                    GroupedFormInputRow(
                        label = "名称",
                        value = name,
                        onValueChange = { name = it },
                        placeholder = when (sourceType) {
                            SourceType.SMB -> "如 家庭 NAS"
                            SourceType.EMBY -> "如 家庭 Emby"
                            SourceType.JELLYFIN -> "如 Jellyfin 影库"
                            else -> "如 OpenList 网盘 / 群晖"
                        }
                    )
                    GroupedHairline()
                    if (sourceType == SourceType.SMB) {
                        GroupedFormInputRow(label = "主机地址", value = host, onValueChange = { host = it }, placeholder = "如 192.168.1.8")
                        GroupedHairline()
                        GroupedFormInputRow(label = "共享目录", value = shareName, onValueChange = { shareName = it }, placeholder = "如 Movies 或 Video")
                        GroupedHairline()
                        GroupedFormInputRow(label = "端口", value = port, onValueChange = { port = it.filter(Char::isDigit) }, placeholder = "默认 445")
                        GroupedHairline()
                        GroupedFormInputRow(label = "子路径", value = basePath, onValueChange = { basePath = it }, placeholder = "默认 /")
                    } else {
                        GroupedFormInputRow(
                            label = "服务器地址",
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            placeholder = when (sourceType) {
                                SourceType.EMBY, SourceType.JELLYFIN -> "http://192.168.1.8:8096"
                                else -> if (kind == QuickAddKind.CLOUD_OPENLIST) "http://ip:5244/dav" else "https://nas:5006/dav"
                            }
                        )
                        if (sourceType == SourceType.WEBDAV && baseUrl.isNotBlank()) {
                            GroupedHairline()
                            SettingsArrowRow(
                                title = "可视化选择挂载子目录",
                                subtitle = "浏览 WebDAV 目录并点选专属影视文件夹",
                                trailingValue = "浏览",
                                accentTrailing = true,
                                onClick = { showWebDavFolderPicker = true }
                            )
                        }
                    }
                }
            }

            item { GroupedSectionHeader("账号鉴权") }
            item {
                GroupedCard {
                    GroupedFormInputRow(
                        label = "用户名",
                        value = username,
                        onValueChange = { username = it },
                        placeholder = if (sourceType == SourceType.SMB) "留空为访客" else "输入用户名"
                    )
                    GroupedHairline()
                    GroupedFormInputRow(
                        label = "密码",
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "输入密码",
                        isPassword = true
                    )
                    if (sourceType == SourceType.SMB) {
                        GroupedHairline()
                        GroupedFormInputRow(label = "工作组/域", value = domain, onValueChange = { domain = it }, placeholder = "可选，如 WORKGROUP")
                    } else {
                        GroupedHairline()
                        SettingsSwitchRow(
                            title = "忽略自签名 HTTPS 证书",
                            subtitle = "连接内网自签 SSL（如群晖 / OpenList / Jellyfin HTTPS）时开启",
                            checked = ignoreSslErrors,
                            onCheckedChange = { ignoreSslErrors = it }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Surface(
                    onClick = {
                        if (!testing && canSave) {
                            scope.launch {
                                testing = true
                                testMessage = null
                                val res = onTestConnection(sourceType, buildConfig())
                                testSuccess = res.isSuccess
                                testMessage = res.fold(onSuccess = { it }, onFailure = { it.message ?: "连接失败" })
                                testing = false
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = ext.card,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (testing) "正在测试连接…" else "测试连接",
                            color = if (canSave) ext.iconAccent else ext.textSecondary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (testMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (testSuccess == true) ext.tintedBg else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = (if (testSuccess == true) "连接成功：" else "连接失败：") + testMessage!!,
                            color = if (testSuccess == true) ext.iconAccent else MaterialTheme.colorScheme.error,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (kind == QuickAddKind.CLOUD_OPENLIST) {
                item {
                    Text(
                        text = "提示：已部署 OpenList / AList / CloudDrive2 的局域网用户可通过此项接入，自动跟随多跳 302 直链播放。",
                        color = ext.textSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showWebDavFolderPicker && sourceType == SourceType.WEBDAV) {
        val currentCfg = remember(baseUrl, username, password, ignoreSslErrors) { buildConfig() }
        CloudFolderPickerDialog(
            title = "选择 WebDAV 挂载目录",
            rootFolderId = "/",
            rootDisplayName = "WebDAV 根目录",
            listFolders = { folderId, path ->
                onListCloudFolders(SourceType.WEBDAV, currentCfg, folderId, path)
            },
            onSelectFolder = { _, path, displayName ->
                showWebDavFolderPicker = false
                if (path != "/") {
                    baseUrl = appendEncodedWebDavSubpath(baseUrl, path)
                    if (name.isBlank() || name in setOf("OpenList 网盘", "CloudDrive2", "WebDAV 网盘", "我的网盘")) {
                        name = "$name · $displayName"
                    }
                }
            },
            onDismiss = { showWebDavFolderPicker = false }
        )
    }
}

@Composable
private fun DirectoryBrowserView(
    source: MediaSourceEntity,
    showBackButton: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onListDirectory: suspend (MediaSourceEntity, String) -> Result<List<VfsFile>>,
    onRenameFile: suspend (MediaSourceEntity, String, String) -> Result<String>,
    onPlayFile: (VfsFile) -> Unit,
    onScanSource: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDeleteSource: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()
    val sourceType = SourceType.fromString(source.type)
    var currentPath by remember(source.id) { mutableStateOf("/") }
    var files by remember(source.id) { mutableStateOf<List<VfsFile>>(emptyList()) }
    var loading by remember(source.id) { mutableStateOf(false) }
    var errorMsg by remember(source.id) { mutableStateOf<String?>(null) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val supportsDirBrowsing = sourceType in setOf(
        SourceType.LOCAL_SAF,
        SourceType.LOCAL_FILES,
        SourceType.LOCAL_MEDIASTORE,
        SourceType.QUARK,
        SourceType.PAN115,
        SourceType.ALIYUN,
        SourceType.SMB,
        SourceType.WEBDAV
    )
    val supportsRename = sourceType in setOf(SourceType.LOCAL_SAF, SourceType.SMB, SourceType.WEBDAV)

    fun refreshDir(path: String) {
        if (!supportsDirBrowsing) return
        scope.launch {
            loading = true
            errorMsg = null
            onListDirectory(source, path)
                .onSuccess { files = it }
                .onFailure { errorMsg = it.message ?: "目录读取失败" }
            loading = false
        }
    }

    LaunchedEffect(source.id, currentPath) {
        if (supportsDirBrowsing) refreshDir(currentPath)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(
            title = source.name,
            onBack = if (showBackButton) onBack else null,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (supportsRename && files.any { !it.isDirectory }) {
                        GlassCircleButton(
                            icon = Icons.Rounded.DriveFileRenameOutline,
                            contentDescription = "批量改名",
                            onClick = { showBatchRename = true }
                        )
                    }
                    GlassCircleButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "扫描刷新",
                        onClick = {
                            onScanSource()
                            if (supportsDirBrowsing) refreshDir(currentPath)
                        }
                    )
                    GlassCircleButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "移除来源",
                        onClick = { showDeleteConfirm = true }
                    )
                }
            }
        )

        if (supportsDirBrowsing) {
            Text(
                text = "${sourceType.label} · $currentPath",
                color = ext.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
            )
        }

        if (!supportsDirBrowsing) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GroupedCard {
                    SettingsSwitchRow(
                        title = "启用此来源",
                        subtitle = "关闭后将暂停自动扫描与同步",
                        checked = source.enabled,
                        onCheckedChange = onToggleEnabled
                    )
                    GroupedHairline()
                    SettingsArrowRow(
                        title = "立即重新同步片库",
                        trailingValue = "${source.itemCount} 部",
                        onClick = onScanSource
                    )
                }
                GroupedCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrandGlowMark(size = 76.dp)
                        Text("${sourceType.label} 已直连同步至首页", color = ext.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("该来源通过标准直连 API 同步海报与播放进度，可直接返回「首页」点播。", color = ext.textSecondary, fontSize = 12.5.sp)
                    }
                }
            }
        } else if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ext.accent)
            }
        } else if (errorMsg != null) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("无法访问目录", color = MaterialTheme.colorScheme.error, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(errorMsg!!, color = ext.textSecondary, fontSize = 13.sp)
                    GlassPillButton(text = "重试", accentText = true, onClick = { refreshDir(currentPath) })
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomContentPadding + 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    GroupedCard {
                        SettingsSwitchRow(
                            title = "启用此来源",
                            checked = source.enabled,
                            onCheckedChange = onToggleEnabled
                        )
                    }
                }
                item {
                    GroupedCard {
                        if (currentPath != "/") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val parent = currentPath.trimEnd('/').substringBeforeLast('/', "")
                                        currentPath = if (parent.isEmpty()) "/" else parent
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, tint = ext.iconAccent)
                                Spacer(Modifier.width(12.dp))
                                Text("返回上一级", color = ext.textPrimary, fontSize = 14.5.sp)
                            }
                            if (files.isNotEmpty()) GroupedHairline()
                        }
                        if (files.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                                Text("当前目录为空", color = ext.textSecondary, fontSize = 13.5.sp)
                            }
                        } else {
                            files.forEachIndexed { idx, f ->
                                val playable = !f.isDirectory && MediaExtensions.isPlayableMedia(f.name)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (f.isDirectory) currentPath = f.path
                                            else if (playable) onPlayFile(f)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = when {
                                            f.isDirectory -> Icons.Rounded.Folder
                                            playable -> Icons.Rounded.Movie
                                            else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            f.isDirectory -> ext.iconAccent
                                            playable -> ext.accent
                                            else -> ext.textSecondary
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(f.name, color = ext.textPrimary, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (!f.isDirectory) {
                                            Text("${formatFileSize(f.size)} · ${MediaExtensions.extOf(f.name).uppercase()}", color = ext.textSecondary, fontSize = 11.5.sp)
                                        }
                                    }
                                    if (f.isDirectory) {
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = ext.textSecondary.copy(alpha = 0.6f))
                                    }
                                }
                                if (idx < files.lastIndex) GroupedHairline()
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("移除视频来源？") },
            text = { Text("移除「${source.name}」将同时清理该来源在片库中的索引记录（不会删除您的原始视频文件）。") },
            confirmButton = {
                Button(onClick = { showDeleteConfirm = false; onDeleteSource() }) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showBatchRename) {
        BatchRenameDialog(
            files = files.filter { !it.isDirectory },
            onDismiss = { showBatchRename = false },
            onExecute = { items ->
                scope.launch {
                    for (item in items) {
                        if (item.changed && item.error == null) {
                            onRenameFile(source, item.originalPath, item.newName)
                        }
                    }
                    showBatchRename = false
                    refreshDir(currentPath)
                }
            }
        )
    }
}

@Composable
private fun BatchRenameDialog(
    files: List<VfsFile>,
    onDismiss: () -> Unit,
    onExecute: (List<io.github.cinevault.player.data.vfs.RenamePreviewItem>) -> Unit
) {
    var pattern by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(true) }

    val preview = remember(files, pattern, replacement, useRegex) {
        BatchRenameEngine.preview(files, pattern, replacement, isRegex = useRegex)
    }
    val changedCount = preview.count { it.changed && it.error == null }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("批量正则重命名 (${files.size} 个文件)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(BatchRenameEngine.PRESETS) { preset ->
                        FilterChip(
                            selected = pattern == preset.pattern,
                            onClick = {
                                pattern = preset.pattern
                                replacement = preset.replacement
                                useRegex = preset.isRegex
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(value = pattern, onValueChange = { pattern = it }, label = { Text("查找模式") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = replacement, onValueChange = { replacement = it }, label = { Text("替换为（支持 $1）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用正则", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = useRegex, onCheckedChange = { useRegex = it })
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.height(160.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(preview) { item ->
                        Column {
                            Text(item.originalName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = item.error ?: "→ ${item.newName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    item.error != null -> MaterialTheme.colorScheme.error
                                    item.changed -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = changedCount > 0, onClick = { onExecute(preview) }) {
                Text("执行修改 ($changedCount)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
