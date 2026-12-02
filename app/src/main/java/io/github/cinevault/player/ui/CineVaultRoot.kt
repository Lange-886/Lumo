package io.github.cinevault.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.ContinueWatchingItem
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.scraper.DemoCatalogSeeder
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.sync.BackupPreview
import io.github.cinevault.player.data.vfs.AliyunDriveVfsProvider
import io.github.cinevault.player.data.vfs.EmbyJellyfinClient
import io.github.cinevault.player.data.vfs.LocalVfsProvider
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.Pan115VfsProvider
import io.github.cinevault.player.data.vfs.QuarkCloudVfsProvider
import io.github.cinevault.player.data.vfs.SmbVfsProvider
import io.github.cinevault.player.data.vfs.VfsFile
import io.github.cinevault.player.data.vfs.WebDavVfsProvider
import io.github.cinevault.player.data.vfs.WebDavXmlParser
import io.github.cinevault.player.di.AppContainer
import io.github.cinevault.player.player.ActiveEngineType
import io.github.cinevault.player.player.PlayerActivity
import io.github.cinevault.player.ui.components.CloudFolderEntry
import io.github.cinevault.player.ui.components.LumoBrandLogo
import io.github.cinevault.player.ui.components.LumoConfirmDialog
import io.github.cinevault.player.ui.components.LumoFloatingBottomNav
import io.github.cinevault.player.ui.components.LumoIconType
import io.github.cinevault.player.ui.components.LumoNavTabSpec
import io.github.cinevault.player.ui.components.LumoOutlineIcon
import io.github.cinevault.player.ui.components.LumoUpdateDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import io.github.cinevault.player.ui.screens.detail.MediaDetailScreen
import io.github.cinevault.player.ui.screens.library.LibraryCategoryTab
import io.github.cinevault.player.ui.screens.library.LibraryScreen
import io.github.cinevault.player.ui.screens.search.SearchScreen
import io.github.cinevault.player.ui.screens.settings.SettingsScreen
import io.github.cinevault.player.ui.screens.sources.SourcesScreen
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private enum class AppSection {
    HOME, SOURCES, SETTINGS
}

@Composable
fun CineVaultRoot(
    container: AppContainer,
    onRequestSafDirectory: () -> Unit,
    onRequestLocalVideoFiles: () -> Unit,
    onRequestLocalVideoPermission: () -> Unit,
    onRequestExportBackup: () -> Unit = {},
    onRequestImportBackup: () -> Unit = {},
    pendingBackupPreview: BackupPreview? = null,
    onConfirmRestoreBackup: (BackupPreview) -> Unit = {},
    onDismissRestoreBackup: () -> Unit = {},
    onDetailLightStatusBarChanged: (Boolean?) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = LocalCineVaultColors.current
    val json = remember { Json { encodeDefaults = true; ignoreUnknownKeys = true } }

    var activeSection by remember { mutableStateOf(AppSection.HOME) }
    var activeCategory by remember { mutableStateOf(LibraryCategoryTab.MOVIES) }
    var userPickedCategory by remember { mutableStateOf(false) }
    var activeDetailMediaId by remember { mutableStateOf<String?>(null) }
    var showSearchPage by remember { mutableStateOf(false) }
    var inChildSubPage by remember { mutableStateOf(false) }

    BackHandler(enabled = activeDetailMediaId != null) {
        activeDetailMediaId = null
    }
    BackHandler(enabled = activeDetailMediaId == null && showSearchPage) {
        showSearchPage = false
    }
    BackHandler(enabled = activeDetailMediaId == null && !showSearchPage && !inChildSubPage && activeSection != AppSection.HOME) {
        activeSection = AppSection.HOME
    }

    val settings by container.settingsStore.settings.collectAsState()
    val allItems by container.database.mediaItemDao().observeAll().collectAsState(initial = emptyList())
    val allFiles by container.database.mediaFileDao().observeAll().collectAsState(initial = emptyList())
    val sources by container.database.sourceDao().observeAll().collectAsState(initial = emptyList())
    val inProgress by container.database.progressDao().observeInProgress(16).collectAsState(initial = emptyList())
    val scanStatus by container.scannerAndScraper.scanStatus.collectAsState()
    val updateState by container.appUpdateManager.state.collectAsState()

    LaunchedEffect(Unit) {
        container.appUpdateManager.cleanupStaleApks()
        container.appUpdateManager.checkForUpdates(manual = false)
    }

    val itemMap = remember(allItems) { allItems.associateBy { it.id } }
    val fileMap = remember(allFiles) { allFiles.associateBy { it.id } }
    val filesByItemId = remember(allFiles) { allFiles.groupBy { it.mediaItemId ?: "" } }
    val sourceNameMap = remember(sources) { sources.associate { it.id to it.name } }

    fun triggerOneTapLumoSync() {
        when {
            scanStatus.isScanning -> {
                Toast.makeText(context, "正在执行扫描与海报补全，可在首页进度条点击取消", Toast.LENGTH_SHORT).show()
            }
            sources.isEmpty() -> {
                activeDetailMediaId = null
                showSearchPage = false
                activeSection = AppSection.SOURCES
                Toast.makeText(context, "请先在「来源」中添加本地目录或网络媒体源", Toast.LENGTH_SHORT).show()
            }
            else -> {
                Toast.makeText(context, "已一键启动：深度整理、全源扫描与海报补全…", Toast.LENGTH_SHORT).show()
                container.scannerAndScraper.launchOneTapSyncAndScrape()
            }
        }
    }

    LaunchedEffect(allItems, filesByItemId, userPickedCategory) {
        if (!userPickedCategory && allItems.isNotEmpty()) {
            val counts = allItems.groupingBy { item ->
                MediaCategoryClassifier.resolveCategory(item, filesByItemId[item.id].orEmpty())
            }.eachCount()
            val curCount = counts[activeCategory.mediaType] ?: 0
            if (curCount == 0) {
                LibraryCategoryTab.entries.firstOrNull { (counts[it.mediaType] ?: 0) > 0 }?.let {
                    activeCategory = it
                }
            }
        }
    }

    val continueWatching = remember(inProgress, itemMap, fileMap) {
        inProgress.mapNotNull { p ->
            val item = itemMap[p.mediaItemId] ?: return@mapNotNull null
            val file = fileMap[p.fileId]
            val epLabel = if (file != null && file.seasonNumber != null && file.episodeNumber != null) {
                val base = "第 ${file.seasonNumber} 季 · 第 ${file.episodeNumber} 集"
                val epTitle = file.episodeTitle?.takeIf { it.isNotBlank() }
                if (epTitle != null) "$base · $epTitle" else base
            } else {
                listOfNotNull(item.resolutionBadge, item.genres.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                    .ifBlank { MediaType.fromString(item.mediaType).label }
            }
            ContinueWatchingItem(
                mediaItemId = item.id,
                fileId = p.fileId,
                title = item.title,
                subtitle = epLabel,
                posterUrl = item.posterUrl,
                backdropUrl = file?.stillUrl ?: item.backdropUrl,
                mediaType = MediaType.fromString(item.mediaType),
                year = item.year,
                genres = item.genres,
                positionMs = p.positionMs,
                durationMs = p.durationMs,
                updatedAt = p.updatedAt,
                resolutionBadge = item.resolutionBadge,
                hdrBadge = item.hdrBadge
            )
        }.distinctBy { it.mediaItemId }
    }

    fun launchPlayer(fileId: String, mediaItemId: String?, forceEngine: ActiveEngineType? = null) {
        context.startActivity(PlayerActivity.createIntent(context, fileId, mediaItemId, forceEngine))
    }

    fun playFirstFileOfItem(mediaItemId: String) {
        scope.launch {
            val files = container.database.mediaFileDao().getByMediaItemId(mediaItemId)
                .filter { !it.fileName.startsWith(".") && (it.fileKind == "STRM" || it.fileSize == 0L || it.fileSize >= 131_072L) }
            val first = files.firstOrNull { (it.seasonNumber ?: 1) > 0 } ?: files.firstOrNull()
            if (first != null) {
                launchPlayer(first.id, mediaItemId)
            } else {
                activeDetailMediaId = mediaItemId
            }
        }
    }

    fun addDemoSourceAndSeed() {
        scope.launch {
            val demo = DemoCatalogSeeder.createDemoSource()
            container.database.sourceDao().upsert(demo)
            container.scannerAndScraper.launchScanSource(demo)
            activeSection = AppSection.HOME
            Toast.makeText(context, "已加载开源演示影院 (CC)", Toast.LENGTH_SHORT).show()
        }
    }

    fun playBrowsedFile(source: MediaSourceEntity, vfsFile: VfsFile) {
        scope.launch {
            val tempId = "browse:${source.id}:${vfsFile.path.hashCode()}"
            val entity = MediaFileEntity(
                id = tempId,
                sourceId = source.id,
                mediaItemId = null,
                remotePath = vfsFile.extraUri ?: vfsFile.path,
                fileName = vfsFile.name,
                parentFolder = vfsFile.path.substringBeforeLast('/', ""),
                fileSize = vfsFile.size,
                modifiedAt = vfsFile.modifiedAt,
                fileKind = if (MediaExtensions.isStrm(vfsFile.name)) "STRM" else "VIDEO",
                directStreamUrl = null
            )
            container.database.mediaFileDao().upsert(entity)
            launchPlayer(tempId, null)
        }
    }

    val testConnectionHandler: suspend (SourceType, io.github.cinevault.player.data.model.SourceConfig) -> Result<String> = { type, cfg ->
        when (type) {
            SourceType.QUARK -> QuarkCloudVfsProvider(cfg, container.httpClient).testConnection()
            SourceType.PAN115 -> Pan115VfsProvider(cfg, container.httpClient).testConnection()
            SourceType.ALIYUN -> AliyunDriveVfsProvider(cfg, container.httpClient).testConnection()
            SourceType.SMB -> SmbVfsProvider(cfg).testConnection()
            SourceType.WEBDAV -> WebDavVfsProvider(cfg, container.httpClient).testConnection()
            SourceType.EMBY, SourceType.JELLYFIN ->
                EmbyJellyfinClient(container.httpClient).authenticate(cfg)
                    .map { "登录成功 (UserId: ${it.userId.take(8)}…)" }
            SourceType.LOCAL_SAF, SourceType.LOCAL_FILES, SourceType.LOCAL_MEDIASTORE ->
                LocalVfsProvider(context, type, cfg).testConnection()
            else -> Result.success("本地源就绪")
        }
    }

    val listCloudFoldersHandler: suspend (
        SourceType,
        io.github.cinevault.player.data.model.SourceConfig,
        String,
        String
    ) -> Result<List<CloudFolderEntry>> = { type, cfg, folderId, path ->
        runCatching {
            when (type) {
                SourceType.QUARK -> {
                    QuarkCloudVfsProvider(cfg, container.httpClient)
                        .listDirectoryByFid(folderId, path)
                        .filter { it.isDirectory }
                        .map { f ->
                            CloudFolderEntry(
                                id = QuarkCloudVfsProvider.extractFidFromCloudId(f.extraUri.orEmpty()),
                                name = f.name,
                                path = f.path
                            )
                        }
                }

                SourceType.PAN115 -> {
                    Pan115VfsProvider(cfg, container.httpClient)
                        .listDirectoryByCid(folderId, path)
                        .filter { it.isDirectory }
                        .map { f ->
                            CloudFolderEntry(
                                id = f.extraUri?.removePrefix(Pan115VfsProvider.CLOUD_ID_PREFIX)?.trim().orEmpty(),
                                name = f.name,
                                path = f.path
                            )
                        }
                }

                SourceType.ALIYUN -> {
                    AliyunDriveVfsProvider(cfg, container.httpClient)
                        .listDirectoryByFolderId(folderId, path)
                        .filter { it.isDirectory }
                        .map { f ->
                            CloudFolderEntry(
                                id = AliyunDriveVfsProvider.parseCloudId(f.extraUri.orEmpty()).second,
                                name = f.name,
                                path = f.path
                            )
                        }
                }

                SourceType.WEBDAV -> {
                    val endpointPath = runCatching { java.net.URI(cfg.baseUrl.trim()).path }
                        .getOrNull()
                        ?.let { WebDavXmlParser.normalizePath(it) }
                        ?: "/"
                    WebDavVfsProvider(cfg, container.httpClient)
                        .listDirectory(folderId)
                        .filter { it.isDirectory }
                        .map { f ->
                            val rel = if (endpointPath != "/" && f.path.startsWith("$endpointPath/")) {
                                f.path.removePrefix(endpointPath)
                            } else {
                                f.path
                            }
                            CloudFolderEntry(
                                id = f.path,
                                name = f.name,
                                path = WebDavXmlParser.normalizePath(rel)
                            )
                        }
                }

                else -> emptyList()
            }
        }
    }

    val addSourceHandler: (String, SourceType, io.github.cinevault.player.data.model.SourceConfig) -> Unit = { name, type, config ->
        scope.launch {
            val entity = MediaSourceEntity(
                id = UUID.randomUUID().toString(),
                name = name,
                type = type.name,
                configJson = json.encodeToString(config),
                enabled = true,
                directMode = type.isMediaServer
            )
            container.database.sourceDao().upsert(entity)
            Toast.makeText(context, "已添加「$name」，正在扫描…", Toast.LENGTH_SHORT).show()
            container.scannerAndScraper.launchScanSource(entity)
        }
    }

    LaunchedEffect(activeDetailMediaId) {
        if (activeDetailMediaId == null) {
            onDetailLightStatusBarChanged(null)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ext.canvas)
    ) {
        val isTablet = maxWidth >= 600.dp

        val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Box(modifier = contentModifier) {
                val detailId = activeDetailMediaId
                if (detailId != null) {
                    val detailItem by container.database.mediaItemDao().observeById(detailId).collectAsState(initial = null)
                    val detailFiles by container.database.mediaFileDao().observeByMediaItemId(detailId).collectAsState(initial = emptyList())
                    val detailProgressList by container.database.progressDao().observeByMediaItemId(detailId).collectAsState(initial = emptyList())
                    val progressMap = remember(detailProgressList) { detailProgressList.associateBy { it.fileId } }

                    MediaDetailScreen(
                        isTablet = isTablet,
                        item = detailItem,
                        files = detailFiles,
                        progressMap = progressMap,
                        sourceNameMap = sourceNameMap,
                        hasTmdbKey = settings.tmdbApiKey.isNotBlank(),
                        onBack = { activeDetailMediaId = null },
                        onPlayFile = { fid, mid, eng -> launchPlayer(fid, mid, eng) },
                        onToggleFavorite = { fav ->
                            scope.launch { container.database.mediaItemDao().setFavorite(detailId, fav) }
                        },
                        onToggleWatched = { watched ->
                            scope.launch {
                                container.scannerAndScraper.setItemWatched(detailId, watched)
                                Toast.makeText(
                                    context,
                                    if (watched) "已标记为已看完" else "已标记为未看",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onUpdateSkipIntro = { sec ->
                            scope.launch { container.database.mediaItemDao().updateSkipMarkers(detailId, sec, 0) }
                        },
                        onToggleMediaType = {
                            scope.launch {
                                val updated = container.scannerAndScraper.toggleItemMediaType(detailId)
                                if (updated != null) {
                                    val label = MediaType.fromString(updated.mediaType).label
                                    Toast.makeText(context, "已归类为「$label」", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onSelectMediaType = { targetType ->
                            scope.launch {
                                val updated = container.scannerAndScraper.setItemMediaType(detailId, targetType)
                                if (updated != null) {
                                    Toast.makeText(context, "已归类为「${targetType.label}」", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onLightStatusBarChanged = { isLightTop ->
                            if (!isTablet) {
                                onDetailLightStatusBarChanged(isLightTop)
                            }
                        },
                        onSearchTmdb = { q -> container.scannerAndScraper.searchMetadataCandidates(q) },
                        onApplyManualMatch = { tmdbId, mType, qHint ->
                            container.scannerAndScraper.manualRematchItem(detailId, tmdbId, mType, qHint)
                        }
                    )
                } else if (showSearchPage) {
                    SearchScreen(
                        isTablet = isTablet,
                        allItems = allItems,
                        filesByItemId = filesByItemId,
                        bottomContentPadding = 20.dp,
                        onBack = { showSearchPage = false },
                        onOpenDetail = { activeDetailMediaId = it }
                    )
                } else {
                    when (activeSection) {
                        AppSection.HOME -> {
                            inChildSubPage = false
                            LibraryScreen(
                                isTablet = isTablet,
                                selectedCategory = activeCategory,
                                onSelectCategory = {
                                    userPickedCategory = true
                                    activeCategory = it
                                },
                                allItems = allItems,
                                filesByItemId = filesByItemId,
                                continueWatching = continueWatching,
                                scanStatus = scanStatus,
                                onOpenDetail = { activeDetailMediaId = it },
                                onResumeFile = { fid, mid -> launchPlayer(fid, mid) },
                                onPlayItem = { item -> playFirstFileOfItem(item.id) },
                                onOpenSearch = { showSearchPage = true },
                                onOpenSources = { activeSection = AppSection.SOURCES },
                                onQuickPickLocalFiles = onRequestLocalVideoFiles,
                                onLoadDemoCatalog = { addDemoSourceAndSeed() },
                                onOpenLumoConsole = { triggerOneTapLumoSync() },
                                onCancelScan = { container.scannerAndScraper.cancelScan() },
                                onDismissScanError = { container.scannerAndScraper.dismissError() }
                            )
                        }

                        AppSection.SOURCES -> SourcesScreen(
                            isTablet = isTablet,
                            sources = sources,
                            allItems = allItems,
                            allFiles = allFiles,
                            isScanning = scanStatus.isScanning,
                            onBack = null,
                            onAddSource = addSourceHandler,
                            onPickSafDirectory = onRequestSafDirectory,
                            onPickLocalVideoFiles = onRequestLocalVideoFiles,
                            onAddMediaStoreSource = onRequestLocalVideoPermission,
                            onAddDemoSource = { addDemoSourceAndSeed() },
                            onScanSource = { src -> container.scannerAndScraper.launchScanSource(src) },
                            onScanAllSources = {
                                container.scannerAndScraper.launchScanAllEnabledSources()
                            },
                            onToggleEnabled = { src, enabled ->
                                scope.launch { container.database.sourceDao().setEnabled(src.id, enabled) }
                            },
                            onDeleteSource = { src ->
                                scope.launch {
                                    container.database.mediaFileDao().deleteBySourceId(src.id)
                                    container.database.mediaItemDao().deleteBySourceId(src.id)
                                    container.database.sourceDao().deleteById(src.id)
                                }
                            },
                            onTestConnection = testConnectionHandler,
                            onListDirectory = { src, path ->
                                runCatching {
                                    val provider = container.vfsRegistry.createProvider(src)
                                        ?: error("当前源不支持目录浏览")
                                    provider.listDirectory(path)
                                }
                            },
                            onListCloudFolders = listCloudFoldersHandler,
                            onRenameFile = { src, path, newName ->
                                val provider = container.vfsRegistry.createProvider(src)
                                    ?: return@SourcesScreen Result.failure(UnsupportedOperationException("不支持重命名"))
                                provider.rename(path, newName)
                            },
                            onPlayBrowsedFile = { src, f -> playBrowsedFile(src, f) },
                            onSubPageStateChanged = { inChildSubPage = it }
                        )

                        AppSection.SETTINGS -> SettingsScreen(
                            isTablet = isTablet,
                            settings = settings,
                            updateState = updateState,
                            releasesPageUrl = container.appUpdateManager.releasesPageUrl,
                            primaryAbi = container.appUpdateManager.primaryAbi,
                            installedCertSha256 = remember { container.appUpdateManager.getInstalledSigningCertSha256() },
                            onBack = null,
                            onUpdateSettings = { container.settingsStore.update(it) },
                            onRescanAll = {
                                Toast.makeText(context, "开始刷新全部来源…", Toast.LENGTH_SHORT).show()
                                container.scannerAndScraper.launchScanAllEnabledSources()
                            },
                            onClearProgress = {
                                scope.launch {
                                    container.database.progressDao().clearAll()
                                    Toast.makeText(context, "已清空本地播放历史", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onLoadCacheStats = { container.backupAndCacheManager.computeStats() },
                            onClearMediaCaches = { container.backupAndCacheManager.clearMediaCaches() },
                            onExportBackup = onRequestExportBackup,
                            onImportBackup = onRequestImportBackup,
                            onSyncWebDav = { container.webDavSyncManager.syncBidirectional() },
                            onCheckUpdates = { container.appUpdateManager.checkForUpdates(manual = true) },
                            onSubPageStateChanged = { inChildSubPage = it }
                        )
                    }
                }
            }
        }

        if (isTablet) {
            // Tablet / Wide Landscape: Exact Lumo UI v2 Left Navigation Sidebar (Pages 7-10)
            Row(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(
                    modifier = Modifier
                        .width(196.dp)
                        .fillMaxHeight()
                        .background(ext.sidebar)
                        .padding(horizontal = 14.dp, vertical = 20.dp)
                ) {
                    LumoBrandLogo(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { triggerOneTapLumoSync() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        textSizeSp = 21f
                    )
                    Spacer(Modifier.height(26.dp))

                    LumoSidebarNavItem(
                        label = "电影",
                        icon = LumoIconType.MOVIE_FILM,
                        selected = activeSection == AppSection.HOME && activeCategory == LibraryCategoryTab.MOVIES && activeDetailMediaId == null && !showSearchPage,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            userPickedCategory = true
                            activeCategory = LibraryCategoryTab.MOVIES
                            activeSection = AppSection.HOME
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    LumoSidebarNavItem(
                        label = "电视剧",
                        icon = LumoIconType.TV_SERIES,
                        selected = activeSection == AppSection.HOME && activeCategory == LibraryCategoryTab.SERIES && activeDetailMediaId == null && !showSearchPage,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            userPickedCategory = true
                            activeCategory = LibraryCategoryTab.SERIES
                            activeSection = AppSection.HOME
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    LumoSidebarNavItem(
                        label = "动漫",
                        icon = LumoIconType.ANIME_SPARK,
                        selected = activeSection == AppSection.HOME && activeCategory == LibraryCategoryTab.ANIME && activeDetailMediaId == null && !showSearchPage,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            userPickedCategory = true
                            activeCategory = LibraryCategoryTab.ANIME
                            activeSection = AppSection.HOME
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    LumoSidebarNavItem(
                        label = "其他",
                        icon = LumoIconType.OTHER_GRID,
                        selected = activeSection == AppSection.HOME && activeCategory == LibraryCategoryTab.OTHER && activeDetailMediaId == null && !showSearchPage,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            userPickedCategory = true
                            activeCategory = LibraryCategoryTab.OTHER
                            activeSection = AppSection.HOME
                        }
                    )

                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = ext.hairline,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
                    )

                    LumoSidebarNavItem(
                        label = "添加来源",
                        icon = LumoIconType.PLUS,
                        selected = activeSection == AppSection.SOURCES && activeDetailMediaId == null,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            activeSection = AppSection.SOURCES
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    LumoSidebarNavItem(
                        label = "设置",
                        icon = LumoIconType.SLIDERS,
                        selected = activeSection == AppSection.SETTINGS && activeDetailMediaId == null,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            activeSection = AppSection.SETTINGS
                        }
                    )
                }

                VerticalDivider(thickness = 0.8.dp, color = ext.hairline)
                mainContent(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            // Phone Portrait: Content + Floating Pill Bottom Navigation (`播放` / `来源` / `设置`)
            val showPhoneBottomNav = activeDetailMediaId == null && !showSearchPage && !inChildSubPage
            val phoneTabs = remember {
                listOf(
                    LumoNavTabSpec(AppSection.HOME.name, "播放", LumoIconType.HOME),
                    LumoNavTabSpec(AppSection.SOURCES.name, "来源", LumoIconType.NAS),
                    LumoNavTabSpec(AppSection.SETTINGS.name, "设置", LumoIconType.SLIDERS)
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                mainContent(
                    if (activeDetailMediaId != null) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.fillMaxSize().safeDrawingPadding()
                    }
                )
                if (showPhoneBottomNav) {
                    LumoFloatingBottomNav(
                        tabs = phoneTabs,
                        selectedId = activeSection.name,
                        onSelect = { id ->
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            activeSection = AppSection.valueOf(id)
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .safeDrawingPadding()
                    )
                }
            }
        }

        pendingBackupPreview?.let { preview ->
            val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
            val s = preview.summary
            LumoConfirmDialog(
                title = "确认恢复 Lumo 备份",
                message = "备份版本：v${s.appVersionName}\n导出时间：${fmt.format(Date(s.exportedAt))}\n包含内容：全部 App 设置、${s.progressCount} 条观看历史、${s.preferenceCount} 条收藏/片头偏好、${s.sourceCount} 个来源配置。\n\n恢复将覆盖当前设置并合并观看记录，确定继续吗？",
                confirmText = "确认恢复",
                onConfirm = { onConfirmRestoreBackup(preview) },
                onDismiss = onDismissRestoreBackup
            )
        }

        LumoUpdateDialog(
            state = updateState,
            onStartDownload = { container.appUpdateManager.startDownload(it) },
            onCancelDownload = { container.appUpdateManager.cancelDownload() },
            onInstallApk = { container.appUpdateManager.prepareInstallAction(it) },
            onIgnoreVersion = { container.appUpdateManager.ignoreVersion(it) },
            onDismiss = { container.appUpdateManager.dismiss() }
        )
    }
}

@Composable
private fun LumoSidebarNavItem(
    label: String,
    icon: LumoIconType,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ext.tintedBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LumoOutlineIcon(
            type = icon,
            tint = if (selected) ext.iconAccent else ext.textSecondary,
            size = 18.dp,
            strokeWidth = 1.6.dp
        )
        Text(
            text = label,
            color = if (selected) ext.textPrimary else ext.textSecondary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
