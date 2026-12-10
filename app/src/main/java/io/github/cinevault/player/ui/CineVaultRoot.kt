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
import io.github.cinevault.player.data.model.HomeSectionId
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.scraper.DemoCatalogSeeder
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.scraper.sanitizeStillUrl
import io.github.cinevault.player.data.sync.BackupPreview
import io.github.cinevault.player.data.vfs.AliyunDriveVfsProvider
import io.github.cinevault.player.data.vfs.BaiduNetdiskVfsProvider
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
import io.github.cinevault.player.ui.components.CloudFolderListing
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
    var expandedHomeSection by remember { mutableStateOf<HomeSectionId?>(null) }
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
    val allProgress by container.database.progressDao().observeAll().collectAsState(initial = emptyList())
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

    LaunchedEffect(scanStatus.lastSummary) {
        val summary = scanStatus.lastSummary
        if (!summary.isNullOrBlank() && !scanStatus.isScanning) {
            Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
            container.scannerAndScraper.dismissSummary()
        }
    }

    fun triggerOneTapLumoSync() {
        when {
            scanStatus.isScanning -> {
                Toast.makeText(context, "正在执行增量扫描，可在首页进度条点击取消", Toast.LENGTH_SHORT).show()
            }
            sources.isEmpty() -> {
                activeDetailMediaId = null
                showSearchPage = false
                activeSection = AppSection.SOURCES
                Toast.makeText(context, "请先在「来源」中添加本地目录或网络媒体源", Toast.LENGTH_SHORT).show()
            }
            else -> {
                Toast.makeText(context, "正在增量扫描视频源变更（仅匹配新增海报）…", Toast.LENGTH_SHORT).show()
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
                backdropUrl = sanitizeStillUrl(file?.stillUrl) ?: item.backdropUrl,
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
            SourceType.BAIDU -> BaiduNetdiskVfsProvider(cfg, container.httpClient).testConnection()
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
    ) -> Result<CloudFolderListing> = { type, cfg, folderId, path ->
        runCatching {
            val rawFiles: List<VfsFile> = when (type) {
                SourceType.QUARK -> QuarkCloudVfsProvider(cfg, container.httpClient).listDirectoryByFid(folderId, path)
                SourceType.BAIDU -> BaiduNetdiskVfsProvider(cfg, container.httpClient).listDirectoryByPath(folderId, path)
                SourceType.PAN115 -> Pan115VfsProvider(cfg, container.httpClient).listDirectoryByCid(folderId, path)
                SourceType.ALIYUN -> AliyunDriveVfsProvider(cfg, container.httpClient).listDirectoryByFolderId(folderId, path)
                SourceType.WEBDAV -> WebDavVfsProvider(cfg, container.httpClient).listDirectory(folderId)
                else -> emptyList()
            }

            val endpointPath = if (type == SourceType.WEBDAV) {
                runCatching { java.net.URI(cfg.baseUrl.trim()).path }
                    .getOrNull()
                    ?.let { WebDavXmlParser.normalizePath(it) }
                    ?: "/"
            } else {
                "/"
            }

            val folders = rawFiles.filter { it.isDirectory }.map { f ->
                when (type) {
                    SourceType.QUARK -> CloudFolderEntry(
                        id = QuarkCloudVfsProvider.extractFidFromCloudId(f.extraUri.orEmpty()),
                        name = f.name,
                        path = f.path
                    )

                    SourceType.BAIDU -> {
                        val (_, realBaiduPath) = BaiduNetdiskVfsProvider.parseCloudId(f.extraUri.orEmpty())
                        CloudFolderEntry(
                            id = realBaiduPath.ifBlank { f.path },
                            name = f.name,
                            path = realBaiduPath.ifBlank { f.path }
                        )
                    }

                    SourceType.PAN115 -> CloudFolderEntry(
                        id = f.extraUri?.removePrefix(Pan115VfsProvider.CLOUD_ID_PREFIX)?.trim().orEmpty(),
                        name = f.name,
                        path = f.path
                    )

                    SourceType.ALIYUN -> CloudFolderEntry(
                        id = AliyunDriveVfsProvider.parseCloudId(f.extraUri.orEmpty()).second,
                        name = f.name,
                        path = f.path
                    )

                    SourceType.WEBDAV -> {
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

                    else -> CloudFolderEntry(id = f.path, name = f.name, path = f.path)
                }
            }
            val videoCount = rawFiles.count { !it.isDirectory && MediaExtensions.isPlayableMedia(it.name) }
            val otherFileCount = rawFiles.count { !it.isDirectory && !MediaExtensions.isPlayableMedia(it.name) }
            CloudFolderListing(
                folders = folders,
                videoCount = videoCount,
                otherFileCount = otherFileCount
            )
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

    val updateSourceConfigHandler: (MediaSourceEntity, String, io.github.cinevault.player.data.model.SourceConfig, Boolean) -> Unit =
        { source, newName, newConfig, shouldRescan ->
            scope.launch {
                val oldConfig = runCatching {
                    json.decodeFromString<io.github.cinevault.player.data.model.SourceConfig>(source.configJson)
                }.getOrDefault(io.github.cinevault.player.data.model.SourceConfig())
                val updated = source.copy(
                    name = newName.ifBlank { source.name },
                    configJson = json.encodeToString(newConfig)
                )
                container.database.sourceDao().upsert(updated)

                // If cloud credentials were refreshed, keep sibling mounted folders of the same account in sync
                val sType = SourceType.fromString(source.type)
                val credentialsChanged = sType.isCloudDrive && (
                    (newConfig.authCookie.isNotBlank() && newConfig.authCookie != oldConfig.authCookie) ||
                        (newConfig.refreshToken.isNotBlank() && newConfig.refreshToken != oldConfig.refreshToken) ||
                        (newConfig.accessToken.isNotBlank() && newConfig.accessToken != oldConfig.accessToken)
                    )
                if (credentialsChanged) {
                    val siblings = container.database.sourceDao().getAll()
                        .filter { it.id != source.id && it.type == source.type }
                    for (sib in siblings) {
                        val sibCfg = runCatching {
                            json.decodeFromString<io.github.cinevault.player.data.model.SourceConfig>(sib.configJson)
                        }.getOrNull() ?: continue
                        val sameAccount = (oldConfig.authCookie.isNotBlank() && sibCfg.authCookie == oldConfig.authCookie) ||
                            (oldConfig.refreshToken.isNotBlank() && sibCfg.refreshToken == oldConfig.refreshToken) ||
                            (oldConfig.accessToken.isNotBlank() && sibCfg.accessToken == oldConfig.accessToken)
                        if (sameAccount) {
                            val syncedCfg = sibCfg.copy(
                                authCookie = newConfig.authCookie.ifBlank { sibCfg.authCookie },
                                accessToken = newConfig.accessToken.ifBlank { sibCfg.accessToken },
                                refreshToken = newConfig.refreshToken.ifBlank { sibCfg.refreshToken },
                                userAgent = newConfig.userAgent.ifBlank { sibCfg.userAgent }
                            )
                            container.database.sourceDao().upsert(sib.copy(configJson = json.encodeToString(syncedCfg)))
                        }
                    }
                }

                if (shouldRescan) {
                    Toast.makeText(context, "已更新「${updated.name}」，正在重新扫描…", Toast.LENGTH_SHORT).show()
                    container.scannerAndScraper.launchScanSource(updated)
                } else {
                    Toast.makeText(context, "已更新「${updated.name}」配置", Toast.LENGTH_SHORT).show()
                }
            }
        }

    LaunchedEffect(activeDetailMediaId, activeSection, showSearchPage) {
        if (activeDetailMediaId == null && (activeSection != AppSection.HOME || showSearchPage)) {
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
                        hasTmdbKey = settings.hasTmdbAccess,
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
                        onEnrichSeasonEpisodes = { mid, season ->
                            container.scannerAndScraper.enrichSeasonEpisodesIfNeeded(mid, season)
                        },
                        onSearchTmdb = { q -> container.scannerAndScraper.searchMetadataCandidates(q) },
                        onApplyManualMatch = { tmdbId, mType, qHint ->
                            container.scannerAndScraper.manualRematchItem(detailId, tmdbId, mType, qHint)
                        },
                        onRenameDisplayOnly = { newTitle, newYear, newType, alsoRematch ->
                            container.scannerAndScraper.renameItemDisplayOnly(
                                itemId = detailId,
                                newTitle = newTitle,
                                newYear = newYear,
                                newType = newType,
                                alsoRematchPoster = alsoRematch
                            )
                        },
                        onFetchCandidateSeasons = { tmdbId, mType ->
                            container.scannerAndScraper.fetchCandidateSeasons(tmdbId, mType)
                        },
                        onFetchCandidateSeasonEpisodes = { tmdbId, seasonNum ->
                            container.scannerAndScraper.fetchCandidateSeasonEpisodes(tmdbId, seasonNum)
                        },
                        onApplyManualMatchWithEpisodes = { tmdbId, mType, qHint, bindings ->
                            container.scannerAndScraper.manualRematchItemWithEpisodes(
                                currentItemId = detailId,
                                tmdbId = tmdbId,
                                mediaType = mType,
                                queryHint = qHint,
                                fileEpisodeBindings = bindings
                            )
                        },
                        onUpdateFileDisplayAndEpisode = { fileId, customTitle, seasonNum, epNum ->
                            container.scannerAndScraper.updateFileDisplayAndEpisode(
                                fileId = fileId,
                                customDisplayTitle = customTitle,
                                seasonNumber = seasonNum,
                                episodeNumber = epNum
                            )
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
                            inChildSubPage = expandedHomeSection != null
                            LibraryScreen(
                                isTablet = isTablet,
                                selectedCategory = activeCategory,
                                onSelectCategory = {
                                    userPickedCategory = true
                                    activeCategory = it
                                },
                                settings = settings,
                                onUpdateSettings = { container.settingsStore.update(it) },
                                allItems = allItems,
                                filesByItemId = filesByItemId,
                                allProgress = allProgress,
                                continueWatching = continueWatching,
                                scanStatus = scanStatus,
                                externalExpandedSection = expandedHomeSection,
                                onExpandedSectionChanged = { sec ->
                                    expandedHomeSection = sec
                                    inChildSubPage = sec != null
                                },
                                onLightStatusBarChanged = { isLightTop ->
                                    if (!isTablet) {
                                        onDetailLightStatusBarChanged(isLightTop)
                                    }
                                },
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
                            onUpdateSourceConfig = updateSourceConfigHandler,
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
                                    // Preserve posters of items in this source inside permanent PosterVault before removing
                                    val sourceItems = container.database.mediaItemDao().getAll().filter { it.sourceId == src.id }
                                    for (item in sourceItems) {
                                        if (!item.posterUrl.isNullOrBlank() && !container.posterVault.isVaultUri(item.posterUrl)) {
                                            runCatching { container.posterVault.archiveItem(item, forceReplace = false) }
                                        }
                                    }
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
                                Toast.makeText(context, "开始补全缺失海报与单集剧照…", Toast.LENGTH_SHORT).show()
                                container.scannerAndScraper.launchRefreshPosters(forceAll = false)
                            },
                            onClearProgress = {
                                scope.launch {
                                    container.database.progressDao().clearAll()
                                    Toast.makeText(context, "已清空本地播放历史", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onLoadCacheStats = { container.backupAndCacheManager.computeStats() },
                            onClearMediaCaches = { container.backupAndCacheManager.clearMediaCaches() },
                            onLoadPosterVault = {
                                container.posterVault.listVaultRecords(container.database.mediaItemDao().getAll())
                            },
                            onDeletePosterVaultEntries = { keys ->
                                container.posterVault.deleteVaultEntries(keys, container.database)
                            },
                            onExportBackup = onRequestExportBackup,
                            onImportBackup = onRequestImportBackup,
                            onSyncWebDav = { container.webDavSyncManager.syncBidirectional() },
                            onTestTmdbConnection = { draftSettings ->
                                container.tmdbClient.testConnection(draftSettings)
                            },
                            onCheckUpdates = { container.appUpdateManager.checkForUpdates(manual = true) },
                            onSubPageStateChanged = { inChildSubPage = it }
                        )
                    }
                }
            }
        }

        if (isTablet) {
            // Tablet / Wide Landscape: Compact Left Navigation Sidebar (ONLY 播放 / 来源 / 设置)
            val isCompactHeight = maxHeight < 500.dp
            val sidebarWidth = if (isCompactHeight) 168.dp else 196.dp
            val sidebarVPadding = if (isCompactHeight) 14.dp else 20.dp
            Row(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(
                    modifier = Modifier
                        .width(sidebarWidth)
                        .fillMaxHeight()
                        .background(ext.sidebar)
                        .padding(horizontal = 12.dp, vertical = sidebarVPadding)
                ) {
                    LumoBrandLogo(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { triggerOneTapLumoSync() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        textSizeSp = 20f
                    )
                    Spacer(Modifier.height(if (isCompactHeight) 16.dp else 24.dp))

                    LumoSidebarNavItem(
                        label = "播放",
                        icon = LumoIconType.HOME,
                        selected = activeSection == AppSection.HOME && activeDetailMediaId == null && !showSearchPage,
                        onClick = {
                            activeDetailMediaId = null
                            showSearchPage = false
                            inChildSubPage = false
                            expandedHomeSection = null
                            activeSection = AppSection.HOME
                        }
                    )

                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = ext.hairline,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                    )

                    LumoSidebarNavItem(
                        label = "来源",
                        icon = LumoIconType.NAS,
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
                val isEdgeToEdgeHome = activeDetailMediaId == null &&
                    !showSearchPage &&
                    activeSection == AppSection.HOME &&
                    expandedHomeSection == null
                mainContent(
                    if (activeDetailMediaId != null || isEdgeToEdgeHome) {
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
                            expandedHomeSection = null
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
