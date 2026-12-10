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
import androidx.compose.material.icons.rounded.Add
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
import io.github.cinevault.player.ui.components.CloudFolderListing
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

private enum class NetworkStoragePreset(
    val title: String,
    val sourceType: SourceType
) {
    SMB("SMB", SourceType.SMB),
    WEBDAV("WebDAV", SourceType.WEBDAV),
    SYNOLOGY("群晖 NAS", SourceType.WEBDAV),
    EMBY("Emby", SourceType.EMBY),
    JELLYFIN("Jellyfin", SourceType.JELLYFIN)
}

private sealed interface SourcesSubPage {
    data object Root : SourcesSubPage
    data object AddSourceMenu : SourcesSubPage
    data class DirectCloud(val brand: DirectCloudBrand, val fromMenu: Boolean = true) : SourcesSubPage
    data class NetworkForm(val preset: NetworkStoragePreset) : SourcesSubPage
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
    onUpdateSourceConfig: (MediaSourceEntity, String, SourceConfig, Boolean) -> Unit = { _, _, _, _ -> },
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
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<CloudFolderListing> = { _, _, _, _ ->
        Result.success(CloudFolderListing(emptyList()))
    },
    onRenameFile: suspend (MediaSourceEntity, String, String) -> Result<String>,
    onPlayBrowsedFile: (MediaSourceEntity, VfsFile) -> Unit,
    onSubPageStateChanged: (Boolean) -> Unit
) {
    val json = remember { Json { ignoreUnknownKeys = true } }
    var subPage by remember { mutableStateOf<SourcesSubPage>(SourcesSubPage.Root) }
    var tabletSelectedSourceId by remember { mutableStateOf<String?>(null) }

    // Instant multi-folder picker for an already-logged-in cloud drive (reuses saved credentials without affecting existing mounted folders)
    var quickAddCloudBrand by remember { mutableStateOf<DirectCloudBrand?>(null) }

    LaunchedEffect(subPage) {
        onSubPageStateChanged(subPage != SourcesSubPage.Root)
    }

    BackHandler(enabled = subPage != SourcesSubPage.Root) {
        subPage = when (val cur = subPage) {
            is SourcesSubPage.DirectCloud -> if (cur.fromMenu) SourcesSubPage.AddSourceMenu else SourcesSubPage.Root
            is SourcesSubPage.NetworkForm -> SourcesSubPage.AddSourceMenu
            else -> SourcesSubPage.Root
        }
    }

    fun handleSelectCloudBrand(brand: DirectCloudBrand, fromMenu: Boolean) {
        val reusable = findReusableCloudConfig(sources, brand, json)
        if (reusable != null) {
            quickAddCloudBrand = brand
        } else {
            subPage = SourcesSubPage.DirectCloud(brand = brand, fromMenu = fromMenu)
        }
    }

    when (val page = subPage) {
        SourcesSubPage.AddSourceMenu -> {
            AddSourceMenuScreen(
                sources = sources,
                onBack = { subPage = SourcesSubPage.Root },
                onPickNetworkPreset = { preset ->
                    subPage = SourcesSubPage.NetworkForm(preset)
                },
                onPickCloudBrand = { brand ->
                    handleSelectCloudBrand(brand, fromMenu = true)
                },
                onPickSafDirectory = {
                    subPage = SourcesSubPage.Root
                    onPickSafDirectory()
                },
                onPickLocalVideoFiles = {
                    subPage = SourcesSubPage.Root
                    onPickLocalVideoFiles()
                }
            )
        }

        is SourcesSubPage.DirectCloud -> {
            val (mountedIds, mountedPaths) = remember(sources, page.brand) {
                extractMountedCloudFolderKeys(sources, page.brand, json)
            }
            DirectCloudSourceScreen(
                initialBrand = page.brand,
                mountedFolderIds = mountedIds,
                mountedFolderPaths = mountedPaths,
                onBack = {
                    subPage = if (page.fromMenu) SourcesSubPage.AddSourceMenu else SourcesSubPage.Root
                },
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
                preset = page.preset,
                onBack = { subPage = SourcesSubPage.AddSourceMenu },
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
                    onListCloudFolders = onListCloudFolders,
                    onUpdateSourceConfig = { newName, newCfg, rescan ->
                        onUpdateSourceConfig(target, newName, newCfg, rescan)
                    },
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
                            onOpenAddSourceMenu = { subPage = SourcesSubPage.AddSourceMenu },
                            onAddMoreCloudFolder = { brand -> handleSelectCloudBrand(brand, fromMenu = false) },
                            onAddMediaStoreSource = onAddMediaStoreSource,
                            onAddDemoSource = onAddDemoSource,
                            onScanAll = onScanAllSources,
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
                            onListCloudFolders = onListCloudFolders,
                            onUpdateSourceConfig = { newName, newCfg, rescan ->
                                onUpdateSourceConfig(activeSource, newName, newCfg, rescan)
                            },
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
                    onOpenAddSourceMenu = { subPage = SourcesSubPage.AddSourceMenu },
                    onAddMoreCloudFolder = { brand -> handleSelectCloudBrand(brand, fromMenu = false) },
                    onAddMediaStoreSource = onAddMediaStoreSource,
                    onAddDemoSource = onAddDemoSource,
                    onScanAll = onScanAllSources,
                    onSelectSource = { subPage = SourcesSubPage.Browse(it.id) }
                )
            }
        }
    }

    // Instant Multi-Folder Cloud Picker Dialog (reuses logged-in credentials, adds a NEW independent folder source)
    val activeQuickBrand = quickAddCloudBrand
    if (activeQuickBrand != null) {
        val savedCfg = remember(sources, activeQuickBrand) {
            findReusableCloudConfig(sources, activeQuickBrand, json)
        }
        if (savedCfg == null) {
            quickAddCloudBrand = null
            subPage = SourcesSubPage.DirectCloud(brand = activeQuickBrand, fromMenu = subPage == SourcesSubPage.AddSourceMenu)
        } else {
            val browseCfg = remember(savedCfg, activeQuickBrand) {
                buildCloudRootBrowsingConfig(savedCfg, activeQuickBrand)
            }
            val (mountedIds, mountedPaths) = remember(sources, activeQuickBrand) {
                extractMountedCloudFolderKeys(sources, activeQuickBrand, json)
            }
            CloudFolderPickerDialog(
                title = "添加${activeQuickBrand.title}文件夹",
                rootFolderId = activeQuickBrand.rootFolderId(),
                rootDisplayName = "${activeQuickBrand.title}根目录",
                mountedFolderIds = mountedIds,
                mountedFolderPaths = mountedPaths,
                confirmButtonText = "添加此文件夹",
                secondaryActionLabel = "切换账号",
                onSecondaryAction = {
                    val reopenFromMenu = subPage == SourcesSubPage.AddSourceMenu
                    quickAddCloudBrand = null
                    subPage = SourcesSubPage.DirectCloud(brand = activeQuickBrand, fromMenu = reopenFromMenu)
                },
                listFolders = { folderId, path ->
                    onListCloudFolders(activeQuickBrand.sourceType, browseCfg, folderId, path)
                },
                onSelectFolder = { folderId, path, displayName ->
                    val newCfg = buildAdditionalCloudFolderConfig(savedCfg, activeQuickBrand, folderId, path)
                    val newName = buildAdditionalFolderSourceName(activeQuickBrand, path, displayName)
                    quickAddCloudBrand = null
                    onAddSource(newName, activeQuickBrand.sourceType, newCfg)
                    subPage = SourcesSubPage.Root
                },
                onDismiss = { quickAddCloudBrand = null }
            )
        }
    }
}

/**
 * Sources overview — Ordered strictly as: 已添加 -> 文件统计 -> 添加来源 -> 其他.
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
    onOpenAddSourceMenu: () -> Unit,
    onAddMoreCloudFolder: (DirectCloudBrand) -> Unit,
    onAddMediaStoreSource: () -> Unit,
    onAddDemoSource: () -> Unit,
    onScanAll: () -> Unit,
    onSelectSource: (MediaSourceEntity) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val json = remember { Json { ignoreUnknownKeys = true } }

    val parsedEntries = remember(sources) {
        sources.map { src ->
            val cfg = runCatching { json.decodeFromString<SourceConfig>(src.configJson) }.getOrDefault(SourceConfig())
            val brand = DirectCloudBrand.fromSource(src, cfg)
            Triple(src, cfg, brand)
        }
    }
    val cloudBrandGroups = remember(parsedEntries) {
        val grouped = LinkedHashMap<DirectCloudBrand, MutableList<Pair<MediaSourceEntity, SourceConfig>>>()
        for ((src, cfg, brand) in parsedEntries) {
            if (brand != null) {
                grouped.getOrPut(brand) { mutableListOf() }.add(src to cfg)
            }
        }
        grouped.entries.map { it.key to it.value.toList() }
    }
    val nonCloudEntries = remember(parsedEntries) {
        parsedEntries.filter { it.third == null }.map { it.first to it.second }
    }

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
            // 1. 已添加 (Cloud drives show brand header + concrete mounted folders underneath)
            item { LumoFlatSectionTitle("已添加") }
            if (sources.isEmpty()) {
                item {
                    LumoFlatRow(
                        title = "暂无已添加来源",
                        subtitle = "点击下方「添加来源」挂载网盘、本地目录或 NAS",
                        leadingIcon = LumoIconType.FOLDER,
                        trailingValue = "去添加",
                        onClick = onOpenAddSourceMenu
                    )
                }
            } else {
                // Cloud drive groups: show concrete folders under each cloud brand + quick "+ 添加文件夹"
                items(cloudBrandGroups, key = { "cloud_group_${it.first.name}" }) { (brand, folderList) ->
                    Spacer(Modifier.height(6.dp))
                    GroupedCard {
                        // Brand header row with "+ 添加文件夹"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StorageBrandBadge(kind = brand.badgeKind(), size = 26.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = brand.title,
                                    color = ext.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "已挂载 ${folderList.size} 个文件夹",
                                    color = ext.textSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                            Surface(
                                onClick = { onAddMoreCloudFolder(brand) },
                                shape = CircleShape,
                                color = ext.tintedBg,
                                border = BorderStroke(1.dp, ext.accent.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = ext.iconAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "添加文件夹",
                                        color = ext.iconAccent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // Concrete mounted folders under this cloud drive
                        folderList.forEach { (src, cfg) ->
                            GroupedHairline(startIndent = 14.dp)
                            val (folderTitle, folderSubtitle) = remember(src.name, src.configJson) {
                                formatMountedCloudFolderDisplay(src, cfg, brand)
                            }
                            val isSelected = src.id == selectedSourceId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) ext.tintedBg else Color.Transparent)
                                    .clickable { onSelectSource(src) }
                                    .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = ext.iconAccent,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folderTitle,
                                        color = ext.textPrimary,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        text = folderSubtitle,
                                        color = ext.textSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                val statusText = when {
                                    !src.enabled -> "已停用"
                                    src.itemCount > 0 -> "${src.itemCount} 项"
                                    else -> "浏览"
                                }
                                Text(
                                    text = statusText,
                                    color = ext.textSecondary,
                                    fontSize = 12.5.sp
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = ext.textSecondary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                // Local / SMB / Standard WebDAV / Emby / Jellyfin / Demo sources
                if (nonCloudEntries.isNotEmpty()) {
                    item(key = "non_cloud_group") {
                        Spacer(Modifier.height(6.dp))
                        GroupedCard {
                            nonCloudEntries.forEachIndexed { idx, (src, cfg) ->
                                val type = SourceType.fromString(src.type)
                                val badgeKind = when (type) {
                                    SourceType.LOCAL_SAF, SourceType.LOCAL_MEDIASTORE -> StorageBadgeKind.LOCAL_FOLDER
                                    SourceType.LOCAL_FILES -> StorageBadgeKind.LOCAL_FILE
                                    SourceType.SMB -> StorageBadgeKind.SMB
                                    SourceType.WEBDAV -> if (cfg.presetTag == "SYNOLOGY") StorageBadgeKind.SYNOLOGY else StorageBadgeKind.WEBDAV
                                    SourceType.EMBY -> StorageBadgeKind.EMBY
                                    SourceType.JELLYFIN -> StorageBadgeKind.JELLYFIN
                                    SourceType.DEMO -> StorageBadgeKind.DEMO
                                    else -> StorageBadgeKind.WEBDAV
                                }
                                val rightLabel = when (type) {
                                    SourceType.DEMO -> "示例目录"
                                    SourceType.LOCAL_SAF -> "本地目录"
                                    SourceType.LOCAL_FILES -> "已选文件"
                                    SourceType.LOCAL_MEDIASTORE -> "本机媒体库"
                                    SourceType.SMB -> "SMB"
                                    SourceType.WEBDAV -> when (cfg.presetTag) {
                                        "OPENLIST" -> "OpenList"
                                        "CLOUDDRIVE2" -> "CloudDrive2"
                                        "SYNOLOGY" -> "群晖 NAS"
                                        else -> "WebDAV"
                                    }
                                    SourceType.EMBY -> "Emby"
                                    SourceType.JELLYFIN -> "Jellyfin"
                                    else -> type.label
                                }
                                val concreteSubtitle = when (type) {
                                    SourceType.SMB -> buildString {
                                        append(cfg.host.ifBlank { "SMB" })
                                        if (cfg.shareName.isNotBlank()) append("/${cfg.shareName}")
                                        if (cfg.basePath.isNotBlank() && cfg.basePath != "/") append(cfg.basePath)
                                    }
                                    SourceType.WEBDAV, SourceType.EMBY, SourceType.JELLYFIN ->
                                        cfg.baseUrl.removePrefix("https://").removePrefix("http://").ifBlank { rightLabel }
                                    SourceType.LOCAL_FILES -> "已选 ${cfg.fileUris.size} 个本地视频"
                                    SourceType.LOCAL_SAF -> "已授权文件夹 · ${src.itemCount} 项"
                                    SourceType.LOCAL_MEDIASTORE -> "系统视频库 · ${src.itemCount} 项"
                                    SourceType.DEMO -> "Blender 开源影院 (CC)"
                                    else -> ""
                                }
                                val isSelected = src.id == selectedSourceId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isSelected) ext.tintedBg else Color.Transparent)
                                        .clickable { onSelectSource(src) }
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StorageBrandBadge(kind = badgeKind, size = 28.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = src.name,
                                            color = ext.textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (concreteSubtitle.isNotBlank()) {
                                            Spacer(Modifier.height(1.dp))
                                            Text(
                                                text = concreteSubtitle,
                                                color = ext.textSecondary,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = rightLabel,
                                        color = ext.textSecondary,
                                        fontSize = 12.5.sp,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = ext.textSecondary.copy(alpha = 0.6f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (idx < nonCloudEntries.lastIndex) {
                                    GroupedHairline(startIndent = 54.dp)
                                }
                            }
                        }
                    }
                }
            }

            // 2. 文件统计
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

            // 3. 添加来源 (Secondary Menu Entry)
            item { LumoFlatSectionTitle("添加来源") }
            item {
                LumoFlatRow(
                    title = "添加存储与媒体源",
                    subtitle = "SMB · WebDAV · 夸克 · 百度 · 阿里 · 115 · 本地目录",
                    leadingIcon = LumoIconType.PLUS,
                    trailingValue = "全部",
                    showChevron = true,
                    onClick = onOpenAddSourceMenu
                )
            }

            // 4. 其他
            item { LumoFlatSectionTitle("其他") }
            item {
                LumoFlatRow(
                    title = if (isScanning) "正在扫描全部来源…" else "重新扫描全部来源",
                    leadingIcon = LumoIconType.REFRESH,
                    trailingValue = null,
                    showChevron = true,
                    onClick = if (isScanning) null else onScanAll
                )
            }
            item {
                LumoFlatRow(
                    title = "扫描本机相册 / 视频库",
                    leadingIcon = LumoIconType.FOLDER,
                    trailingValue = "一键导入",
                    showChevron = true,
                    onClick = onAddMediaStoreSource
                )
            }
            item {
                LumoFlatRow(
                    title = "开源演示影院 (CC)",
                    leadingIcon = LumoIconType.CLOUD,
                    trailingValue = "加载示例",
                    showChevron = true,
                    showDivider = true,
                    onClick = onAddDemoSource
                )
            }
        }
    }
}

/**
 * Secondary Menu — "添加来源" in clean iOS/VidHub grouped list layout (matching IMG_2417.HEIC).
 */
@Composable
private fun AddSourceMenuScreen(
    sources: List<MediaSourceEntity>,
    onBack: () -> Unit,
    onPickNetworkPreset: (NetworkStoragePreset) -> Unit,
    onPickCloudBrand: (DirectCloudBrand) -> Unit,
    onPickSafDirectory: () -> Unit,
    onPickLocalVideoFiles: () -> Unit
) {
    val json = remember { Json { ignoreUnknownKeys = true } }
    val cloudLoggedInMap = remember(sources) {
        DirectCloudBrand.entries.associateWith { brand ->
            findReusableCloudConfig(sources, brand, json) != null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(title = "添加来源", onBack = onBack)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Section 1: 本地存储
            item { GroupedSectionHeader("本地存储") }
            item {
                GroupedCard {
                    AddStorageListRow(
                        badge = StorageBadgeKind.LOCAL_FOLDER,
                        title = "本地目录 / U 盘",
                        onClick = onPickSafDirectory
                    )
                    GroupedHairline(startIndent = 58.dp)
                    AddStorageListRow(
                        badge = StorageBadgeKind.LOCAL_FILE,
                        title = "本地视频文件",
                        onClick = onPickLocalVideoFiles
                    )
                }
            }

            // Section 2: 云盘存储
            item { GroupedSectionHeader("云盘存储") }
            item {
                GroupedCard {
                    val cloudBrands = listOf(
                        DirectCloudBrand.QUARK,
                        DirectCloudBrand.BAIDU,
                        DirectCloudBrand.ALIYUN,
                        DirectCloudBrand.PAN115,
                        DirectCloudBrand.PAN123,
                        DirectCloudBrand.PIKPAK,
                        DirectCloudBrand.JIANGUOYUN
                    )
                    cloudBrands.forEachIndexed { idx, brand ->
                        val hasAccount = cloudLoggedInMap[brand] == true
                        AddStorageListRow(
                            badge = brand.badgeKind(),
                            title = brand.title,
                            trailingHint = if (hasAccount) "添加文件夹" else null,
                            accentTrailing = hasAccount,
                            onClick = { onPickCloudBrand(brand) }
                        )
                        if (idx < cloudBrands.lastIndex) {
                            GroupedHairline(startIndent = 58.dp)
                        }
                    }
                }
            }

            // Section 3: 网络存储
            item { GroupedSectionHeader("网络存储") }
            item {
                GroupedCard {
                    AddStorageListRow(
                        badge = StorageBadgeKind.SMB,
                        title = "SMB",
                        onClick = { onPickNetworkPreset(NetworkStoragePreset.SMB) }
                    )
                    GroupedHairline(startIndent = 58.dp)
                    AddStorageListRow(
                        badge = StorageBadgeKind.WEBDAV,
                        title = "WebDAV",
                        trailingHint = "OpenList · CD2",
                        onClick = { onPickNetworkPreset(NetworkStoragePreset.WEBDAV) }
                    )
                    GroupedHairline(startIndent = 58.dp)
                    AddStorageListRow(
                        badge = StorageBadgeKind.SYNOLOGY,
                        title = "群晖 NAS",
                        onClick = { onPickNetworkPreset(NetworkStoragePreset.SYNOLOGY) }
                    )
                    GroupedHairline(startIndent = 58.dp)
                    AddStorageListRow(
                        badge = StorageBadgeKind.EMBY,
                        title = "Emby",
                        onClick = { onPickNetworkPreset(NetworkStoragePreset.EMBY) }
                    )
                    GroupedHairline(startIndent = 58.dp)
                    AddStorageListRow(
                        badge = StorageBadgeKind.JELLYFIN,
                        title = "Jellyfin",
                        onClick = { onPickNetworkPreset(NetworkStoragePreset.JELLYFIN) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AddStorageListRow(
    badge: StorageBadgeKind,
    title: String,
    trailingHint: String? = null,
    accentTrailing: Boolean = false,
    onClick: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StorageBrandBadge(kind = badge, size = 30.dp)
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            color = ext.textPrimary,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!trailingHint.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingHint,
                color = if (accentTrailing) ext.iconAccent else ext.textSecondary,
                fontSize = 12.5.sp,
                fontWeight = if (accentTrailing) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = ext.textSecondary.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp)
        )
    }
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
    initialBrand: DirectCloudBrand,
    mountedFolderIds: Set<String> = emptySet(),
    mountedFolderPaths: Set<String> = emptySet(),
    onBack: () -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<CloudFolderListing>,
    onSave: (String, SourceType, SourceConfig) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    val selectedBrand = initialBrand
    var name by remember(initialBrand) { mutableStateOf(initialBrand.title) }

    // Direct API Cloud Auth State (Quark / Baidu / 115 / Aliyun)
    var authCookie by remember(initialBrand) { mutableStateOf("") }
    var accessToken by remember(initialBrand) { mutableStateOf("") }
    var refreshToken by remember(initialBrand) { mutableStateOf("") }
    var capturedDefaultDriveId by remember(initialBrand) { mutableStateOf("") }
    var capturedResourceDriveId by remember(initialBrand) { mutableStateOf("") }
    var manualDriveId by remember(initialBrand) { mutableStateOf("") }
    var userAgent by remember(initialBrand) { mutableStateOf("") }
    var nickName by remember(initialBrand) { mutableStateOf("") }
    var aliyunDriveSpaceIdx by remember(initialBrand) { mutableStateOf(0) } // 0 = 资源库, 1 = 备份盘

    // WebDAV Cloud State (123 / PikPak / 坚果云)
    var webDavEndpoint by remember(initialBrand) {
        mutableStateOf(initialBrand.defaultWebDavEndpoint.ifBlank { DirectCloudBrand.PAN123.defaultWebDavEndpoint })
    }
    var username by remember(initialBrand) { mutableStateOf("") }
    var password by remember(initialBrand) { mutableStateOf("") }

    // Selected Folder State
    var selectedFolderId by remember(initialBrand) { mutableStateOf(initialBrand.rootFolderId()) }
    var selectedFolderPath by remember(initialBrand) { mutableStateOf("/") }
    var showManualCredentialFields by remember(initialBrand) { mutableStateOf(false) }

    // Dialog States
    var showWebLoginDialog by remember(initialBrand) { mutableStateOf(false) }
    var showFolderPickerDialog by remember(initialBrand) { mutableStateOf(false) }

    // Connection Test State
    var testing by remember(initialBrand) { mutableStateOf(false) }
    var testMessage by remember(initialBrand) { mutableStateOf<String?>(null) }
    var testSuccess by remember(initialBrand) { mutableStateOf<Boolean?>(null) }

    val effectiveAliyunDriveId = when {
        manualDriveId.trim().isNotBlank() -> manualDriveId.trim()
        aliyunDriveSpaceIdx == 0 -> capturedResourceDriveId.ifBlank { capturedDefaultDriveId }
        else -> capturedDefaultDriveId.ifBlank { capturedResourceDriveId }
    }

    fun buildConfig(forFolderBrowsing: Boolean = false): SourceConfig = when (selectedBrand) {
        DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> SourceConfig(
            authCookie = authCookie.trim(),
            rootFolderId = if (forFolderBrowsing) "0" else selectedFolderId.trim().ifBlank { "0" },
            basePath = if (forFolderBrowsing) "/" else WebDavXmlParser.normalizePath(selectedFolderPath),
            userAgent = userAgent.trim(),
            presetTag = selectedBrand.presetTag
        )

        DirectCloudBrand.BAIDU -> SourceConfig(
            authCookie = authCookie.trim(),
            accessToken = accessToken.trim(),
            rootFolderId = if (forFolderBrowsing) "/" else WebDavXmlParser.normalizePath(selectedFolderPath),
            basePath = if (forFolderBrowsing) "/" else WebDavXmlParser.normalizePath(selectedFolderPath),
            userAgent = userAgent.trim(),
            presetTag = selectedBrand.presetTag
        )

        DirectCloudBrand.ALIYUN -> SourceConfig(
            accessToken = accessToken.trim(),
            refreshToken = refreshToken.trim(),
            driveId = effectiveAliyunDriveId,
            rootFolderId = if (forFolderBrowsing) "root" else selectedFolderId.trim().ifBlank { "root" },
            basePath = if (forFolderBrowsing) "/" else WebDavXmlParser.normalizePath(selectedFolderPath),
            userAgent = userAgent.trim(),
            presetTag = if (aliyunDriveSpaceIdx == 0) "ALIYUN_RESOURCE" else "ALIYUN_BACKUP"
        )

        DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN -> SourceConfig(
            baseUrl = if (forFolderBrowsing) {
                webDavEndpoint.trim()
            } else {
                appendEncodedWebDavSubpath(webDavEndpoint, selectedFolderPath)
            },
            basePath = if (forFolderBrowsing) "/" else WebDavXmlParser.normalizePath(selectedFolderPath),
            username = username.trim(),
            password = password,
            presetTag = selectedBrand.presetTag
        )
    }

    val hasValidAuth = when (selectedBrand) {
        DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> authCookie.isNotBlank()
        DirectCloudBrand.BAIDU -> authCookie.isNotBlank() || accessToken.isNotBlank()
        DirectCloudBrand.ALIYUN -> refreshToken.isNotBlank() || accessToken.isNotBlank()
        DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN ->
            webDavEndpoint.isNotBlank() && username.isNotBlank() && password.isNotBlank()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(
            title = "添加${selectedBrand.title}",
            onBack = onBack,
            trailing = {
                LumoPrimaryCapsuleButton(
                    text = "保存",
                    enabled = hasValidAuth,
                    onClick = {
                        val finalName = name.trim().ifBlank {
                            buildAdditionalFolderSourceName(selectedBrand, selectedFolderPath, "")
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
            // Brand header banner
            item {
                GroupedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StorageBrandBadge(kind = selectedBrand.badgeKind(), size = 34.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedBrand.title,
                                color = ext.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${selectedBrand.badge} · 零 NAS / 零 Docker 原画直连",
                                color = ext.textSecondary,
                                fontSize = 12.sp
                            )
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
                                    "已解锁二维码放大，支持夸克 App 扫码或短信登录，登录后自动弹出文件夹选择"
                                } else {
                                    "支持 115 App 扫码或账号登录，登录完成自动弹出文件夹选择"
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
                                    placeholder = if (selectedBrand == DirectCloudBrand.QUARK) "含 __pus / __puus 的完整 Cookie" else "含 UID=...; CID=...; SEID=..."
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

                DirectCloudBrand.BAIDU -> {
                    item { GroupedSectionHeader("百度网盘账号授权") }
                    item {
                        GroupedCard {
                            SettingsArrowRow(
                                title = "一键内置扫码 / 网页登录",
                                subtitle = "支持百度网盘 App 扫码、短信或密码登录，登录完成自动选择挂载目录",
                                trailingValue = if (authCookie.isNotBlank() || accessToken.isNotBlank()) "已登录 ✓" else "立即登录",
                                accentTrailing = true,
                                onClick = { showWebLoginDialog = true }
                            )
                            GroupedHairline()
                            SettingsArrowRow(
                                title = if (showManualCredentialFields) "收起手动填写凭证" else "手动粘贴 Cookie / Access Token（备选）",
                                subtitle = "支持 BDUSS+STOKEN 或开放平台 access_token",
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
                                    placeholder = "含 BDUSS=...; STOKEN=... 的网页 Cookie"
                                )
                                GroupedHairline()
                                GroupedFormInputRow(
                                    label = "AccessToken",
                                    value = accessToken,
                                    onValueChange = {
                                        accessToken = it.trim()
                                        testMessage = null
                                    },
                                    placeholder = "可选：百度开放平台 access_token"
                                )
                                GroupedHairline()
                                GroupedFormInputRow(
                                    label = "挂载路径",
                                    value = selectedFolderPath,
                                    onValueChange = {
                                        val norm = if (it.startsWith("/")) it else "/$it"
                                        selectedFolderPath = norm
                                        selectedFolderId = norm
                                    },
                                    placeholder = "默认 /（如 /电影 或 /动漫）"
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
                                subtitle = "支持阿里云盘扫码或短信登录，登录后自动选择挂载目录",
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
                            "推荐：点进存放电影/番剧的专属子文件夹（后续可随时追加其他文件夹）"
                        } else if (selectedBrand.sourceType.isCloudDrive) {
                            "点击可直接启动${selectedBrand.title}登录，登录完成后自动打开目录浏览器"
                        } else {
                            "请先填写上方账号与应用密码后再浏览网盘目录"
                        },
                        trailingValue = if (hasValidAuth) selectedFolderPath else "先登录再选",
                        accentTrailing = true,
                        onClick = {
                            if (hasValidAuth) {
                                showFolderPickerDialog = true
                            } else if (selectedBrand.sourceType.isCloudDrive) {
                                showWebLoginDialog = true
                            } else {
                                testSuccess = false
                                testMessage = "请先填写账号与应用密码，再点选网盘文件夹"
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
                    text = "隐私与多目录说明：登录凭证仅加密保存在本机设备；添加完第一个文件夹后，再次进入「添加来源 → ${selectedBrand.title}」即可免重复登录直接追加其他文件夹。",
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
                testMessage = "${selectedBrand.title}登录成功！请选择要挂载的网盘文件夹（或直接挂载根目录）"
                showFolderPickerDialog = true
            }
        )
    }

    if (showFolderPickerDialog) {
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
            rootFolderId = selectedBrand.rootFolderId(),
            rootDisplayName = "${selectedBrand.title}根目录",
            mountedFolderIds = mountedFolderIds,
            mountedFolderPaths = mountedFolderPaths,
            listFolders = { folderId, path ->
                onListCloudFolders(selectedBrand.sourceType, browseCfg, folderId, path)
            },
            onSelectFolder = { folderId, path, displayName ->
                showFolderPickerDialog = false
                selectedFolderId = folderId
                selectedFolderPath = path
                name = buildAdditionalFolderSourceName(selectedBrand, path, displayName)
            },
            onDismiss = { showFolderPickerDialog = false }
        )
    }
}

@Composable
private fun NetworkSourceFormScreen(
    preset: NetworkStoragePreset,
    onBack: () -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<CloudFolderListing> = { _, _, _, _ ->
        Result.success(CloudFolderListing(emptyList()))
    },
    onSave: (String, SourceType, SourceConfig) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    // WebDAV supports Standard / OpenList / CloudDrive2 quick templates; Synology supports WebDAV / SMB toggle
    var webDavPresetIdx by remember(preset) { mutableStateOf(0) } // 0=标准WebDAV, 1=OpenList, 2=CD2
    var synologyProtoIdx by remember(preset) { mutableStateOf(0) } // 0=WebDAV(5006), 1=SMB(445)

    val sourceType = when (preset) {
        NetworkStoragePreset.SMB -> SourceType.SMB
        NetworkStoragePreset.WEBDAV -> SourceType.WEBDAV
        NetworkStoragePreset.SYNOLOGY -> if (synologyProtoIdx == 1) SourceType.SMB else SourceType.WEBDAV
        NetworkStoragePreset.EMBY -> SourceType.EMBY
        NetworkStoragePreset.JELLYFIN -> SourceType.JELLYFIN
    }

    var name by remember(preset) {
        mutableStateOf(
            when (preset) {
                NetworkStoragePreset.SYNOLOGY -> "群晖 NAS"
                NetworkStoragePreset.WEBDAV -> "WebDAV"
                NetworkStoragePreset.EMBY -> "Emby"
                NetworkStoragePreset.JELLYFIN -> "Jellyfin"
                NetworkStoragePreset.SMB -> ""
            }
        )
    }
    var host by remember(preset) { mutableStateOf("") }
    var port by remember(preset) { mutableStateOf("445") }
    var shareName by remember(preset) { mutableStateOf("") }
    var basePath by remember(preset) { mutableStateOf("/") }
    var baseUrl by remember(preset) {
        mutableStateOf(
            when (preset) {
                NetworkStoragePreset.SYNOLOGY -> "https://192.168.1.10:5006/"
                NetworkStoragePreset.WEBDAV -> "https://nas:5006/dav"
                NetworkStoragePreset.EMBY, NetworkStoragePreset.JELLYFIN -> "http://192.168.1.10:8096"
                NetworkStoragePreset.SMB -> ""
            }
        )
    }
    var username by remember(preset) { mutableStateOf("") }
    var password by remember(preset) { mutableStateOf("") }
    var domain by remember(preset) { mutableStateOf("") }
    var ignoreSslErrors by remember(preset) { mutableStateOf(preset == NetworkStoragePreset.SYNOLOGY) }
    var showWebDavFolderPicker by remember(preset) { mutableStateOf(false) }

    var testing by remember(preset) { mutableStateOf(false) }
    var testMessage by remember(preset) { mutableStateOf<String?>(null) }
    var testSuccess by remember(preset) { mutableStateOf<Boolean?>(null) }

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
            preset == NetworkStoragePreset.SYNOLOGY -> "SYNOLOGY"
            preset == NetworkStoragePreset.WEBDAV && webDavPresetIdx == 1 -> "OPENLIST"
            preset == NetworkStoragePreset.WEBDAV && webDavPresetIdx == 2 -> "CLOUDDRIVE2"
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
            title = "添加 ${preset.title}",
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
            if (preset == NetworkStoragePreset.WEBDAV) {
                item {
                    GroupedCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("快捷预设", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                            LumoInlineSegmentedPill(
                                options = listOf("WebDAV", "OpenList", "CD2"),
                                selectedIndex = webDavPresetIdx,
                                onSelect = { idx ->
                                    webDavPresetIdx = idx
                                    testMessage = null
                                    baseUrl = when (idx) {
                                        1 -> "http://192.168.1.10:5244/dav"
                                        2 -> "http://192.168.1.10:19798/dav"
                                        else -> "https://nas:5006/dav"
                                    }
                                    if (name.isBlank() || name in setOf("WebDAV", "OpenList 网盘", "CloudDrive2")) {
                                        name = when (idx) {
                                            1 -> "OpenList 网盘"
                                            2 -> "CloudDrive2"
                                            else -> "WebDAV"
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (preset == NetworkStoragePreset.SYNOLOGY) {
                item {
                    GroupedCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("群晖连接协议", color = ext.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                            LumoInlineSegmentedPill(
                                options = listOf("WebDAV", "SMB"),
                                selectedIndex = synologyProtoIdx,
                                onSelect = { idx ->
                                    synologyProtoIdx = idx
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
                            else -> "如 群晖 / OpenList"
                        }
                    )
                    GroupedHairline()
                    if (sourceType == SourceType.SMB) {
                        GroupedFormInputRow(label = "主机地址", value = host, onValueChange = { host = it }, placeholder = "如 192.168.1.8")
                        GroupedHairline()
                        GroupedFormInputRow(label = "共享目录", value = shareName, onValueChange = { shareName = it }, placeholder = "如 Movies 或 video")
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
                                else -> "https://192.168.1.10:5006/"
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
                    if (name.isBlank() || name in setOf("OpenList 网盘", "CloudDrive2", "WebDAV", "群晖 NAS")) {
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
    onListCloudFolders: suspend (SourceType, SourceConfig, String, String) -> Result<CloudFolderListing> = { _, _, _, _ ->
        Result.success(CloudFolderListing(emptyList()))
    },
    onUpdateSourceConfig: (String, SourceConfig, Boolean) -> Unit = { _, _, _ -> },
    onRenameFile: suspend (MediaSourceEntity, String, String) -> Result<String>,
    onPlayFile: (VfsFile) -> Unit,
    onScanSource: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDeleteSource: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()
    val json = remember { Json { ignoreUnknownKeys = true } }
    val sourceType = SourceType.fromString(source.type)
    val parsedConfig = remember(source.configJson) {
        runCatching { json.decodeFromString<SourceConfig>(source.configJson) }.getOrDefault(SourceConfig())
    }
    var currentPath by remember(source.id) { mutableStateOf("/") }
    var files by remember(source.id) { mutableStateOf<List<VfsFile>>(emptyList()) }
    var loading by remember(source.id) { mutableStateOf(false) }
    var errorMsg by remember(source.id) { mutableStateOf<String?>(null) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showCloudFolderPicker by remember { mutableStateOf(false) }
    var showCloudRelogin by remember { mutableStateOf(false) }

    val supportsDirBrowsing = sourceType in setOf(
        SourceType.LOCAL_SAF,
        SourceType.LOCAL_FILES,
        SourceType.LOCAL_MEDIASTORE,
        SourceType.QUARK,
        SourceType.BAIDU,
        SourceType.PAN115,
        SourceType.ALIYUN,
        SourceType.SMB,
        SourceType.WEBDAV
    )
    val supportsRename = sourceType in setOf(SourceType.LOCAL_SAF, SourceType.SMB, SourceType.WEBDAV)
    val supportsFolderMountPick = sourceType.isCloudDrive || sourceType == SourceType.WEBDAV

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

    LaunchedEffect(source.id, source.configJson, currentPath) {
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
            val mountedLabel = if (sourceType.isCloudDrive) {
                "挂载 ${parsedConfig.basePath.ifBlank { "/" }} · 当前 $currentPath"
            } else {
                "${sourceType.label} · $currentPath"
            }
            Text(
                text = mountedLabel,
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
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (sourceType.isCloudDrive) {
                            GlassPillButton(
                                text = "重新登录",
                                accentText = true,
                                onClick = { showCloudRelogin = true }
                            )
                        }
                        GlassPillButton(text = "重试", accentText = true, onClick = { refreshDir(currentPath) })
                    }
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
                        if (supportsFolderMountPick) {
                            GroupedHairline()
                            SettingsArrowRow(
                                title = "切换当前挂载目录",
                                subtitle = "修改此条来源扫描的文件夹（如需保留原目录并新增，请回上一页点「添加文件夹」）",
                                trailingValue = parsedConfig.basePath.ifBlank { "/" },
                                accentTrailing = true,
                                onClick = { showCloudFolderPicker = true }
                            )
                        }
                        if (sourceType.isCloudDrive) {
                            GroupedHairline()
                            SettingsArrowRow(
                                title = "更新登录凭证",
                                subtitle = "Cookie 或 Token 过期时重新扫码刷新，同账号全部文件夹同步生效",
                                trailingValue = "重新登录",
                                accentTrailing = true,
                                onClick = { showCloudRelogin = true }
                            )
                        }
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

    if (showCloudRelogin && sourceType.isCloudDrive) {
        CloudWebLoginDialog(
            sourceType = sourceType,
            onDismiss = { showCloudRelogin = false },
            onLoginSuccess = { res ->
                showCloudRelogin = false
                val updatedCfg = parsedConfig.copy(
                    authCookie = res.cookie.ifBlank { parsedConfig.authCookie },
                    accessToken = res.accessToken.ifBlank { parsedConfig.accessToken },
                    refreshToken = res.refreshToken.ifBlank { parsedConfig.refreshToken },
                    driveId = when {
                        sourceType != SourceType.ALIYUN -> parsedConfig.driveId
                        parsedConfig.presetTag == "ALIYUN_BACKUP" ->
                            res.defaultDriveId.ifBlank { res.resourceDriveId }.ifBlank { parsedConfig.driveId }
                        else ->
                            res.resourceDriveId.ifBlank { res.defaultDriveId }.ifBlank { parsedConfig.driveId }
                    },
                    userAgent = res.userAgent.ifBlank { parsedConfig.userAgent }
                )
                onUpdateSourceConfig(source.name, updatedCfg, false)
            }
        )
    }

    if (showCloudFolderPicker && supportsFolderMountPick) {
        val cloudBrand = DirectCloudBrand.fromSource(source, parsedConfig)
        val rootId = cloudBrand?.rootFolderId() ?: "/"
        val browseCfg = remember(parsedConfig, sourceType, cloudBrand) {
            if (cloudBrand != null) {
                buildCloudRootBrowsingConfig(parsedConfig, cloudBrand)
            } else {
                parsedConfig
            }
        }
        CloudFolderPickerDialog(
            title = "切换${sourceType.label}挂载目录",
            rootFolderId = rootId,
            rootDisplayName = "${sourceType.label}根目录",
            listFolders = { folderId, path ->
                onListCloudFolders(sourceType, browseCfg, folderId, path)
            },
            onSelectFolder = { folderId, path, displayName ->
                showCloudFolderPicker = false
                val updatedCfg = if (cloudBrand != null) {
                    buildAdditionalCloudFolderConfig(parsedConfig, cloudBrand, folderId, path)
                } else if (sourceType == SourceType.WEBDAV && path != "/") {
                    parsedConfig.copy(
                        baseUrl = appendEncodedWebDavSubpath(parsedConfig.baseUrl, path),
                        basePath = WebDavXmlParser.normalizePath(path)
                    )
                } else {
                    parsedConfig
                }
                val newName = if (cloudBrand != null &&
                    (source.name == cloudBrand.title || source.name.startsWith("${cloudBrand.title} · "))
                ) {
                    buildAdditionalFolderSourceName(cloudBrand, path, displayName)
                } else {
                    source.name
                }
                currentPath = "/"
                onUpdateSourceConfig(newName, updatedCfg, true)
            },
            onDismiss = { showCloudFolderPicker = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("移除视频来源？") },
            text = { Text("移除「${source.name}」将同时清理该文件夹在片库中的索引记录（不会删除网盘原文件，也不会影响同一网盘的其他已添加文件夹）。") },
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
