package io.github.cinevault.player.ui.screens.library

import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.cinevault.player.CineVaultApp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.PlaybackProgressEntity
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.ContinueWatchingItem
import io.github.cinevault.player.data.model.HomeSectionId
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.scraper.ScanStatus
import io.github.cinevault.player.data.scraper.sanitizeStillUrl
import io.github.cinevault.player.player.formatDuration
import io.github.cinevault.player.ui.components.BrandGlowMark
import io.github.cinevault.player.ui.components.CinemaArtwork
import io.github.cinevault.player.ui.components.LumoBrandLogo
import io.github.cinevault.player.ui.components.LumoIconType
import io.github.cinevault.player.ui.components.LumoOutlineIcon
import io.github.cinevault.player.ui.components.LumoPosterWallCard
import io.github.cinevault.player.ui.components.LumoPrimaryCapsuleButton
import io.github.cinevault.player.ui.components.LumoSegmentedBar
import io.github.cinevault.player.ui.screens.detail.AmbientPaletteResult
import io.github.cinevault.player.ui.screens.detail.VidHubMetadataPipeRow
import io.github.cinevault.player.ui.screens.detail.extractVidHubAmbientPalette
import io.github.cinevault.player.ui.screens.detail.upgradeToHdPosterUrl
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import io.github.cinevault.player.ui.theme.LumoLavenderAccent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryCategoryTab(val label: String, val mediaType: MediaType) {
    MOVIES("电影", MediaType.MOVIE),
    SERIES("电视剧", MediaType.SERIES),
    ANIME("动漫", MediaType.ANIME),
    OTHER("其他", MediaType.OTHER)
}

private enum class LibrarySortMode(val label: String) {
    RECENT_ADDED("最近添加"),
    TITLE_ASC("按名称"),
    RATING_DESC("按评分");

    companion object {
        fun fromString(raw: String): LibrarySortMode =
            entries.firstOrNull { it.name == raw } ?: RECENT_ADDED
    }
}

/**
 * Pure helper to decide whether a media item has been fully watched.
 * Single-file movies are watched once their file has `isWatched == true`;
 * series/anime are watched once all main episodes (Season > 0) are watched.
 */
fun isMediaItemWatched(
    files: List<MediaFileEntity>,
    progressByFileId: Map<String, PlaybackProgressEntity>
): Boolean {
    val clean = files.filter {
        !it.fileName.startsWith(".") && (it.fileKind == "STRM" || it.fileSize == 0L || it.fileSize >= 131_072L)
    }
    val main = clean.filter { (it.seasonNumber ?: 1) > 0 }.ifEmpty { clean }
    if (main.isEmpty()) return false
    return main.all { progressByFileId[it.id]?.isWatched == true }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    isTablet: Boolean,
    selectedCategory: LibraryCategoryTab,
    onSelectCategory: (LibraryCategoryTab) -> Unit,
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    allItems: List<MediaItemEntity>,
    filesByItemId: Map<String, List<MediaFileEntity>>,
    allProgress: List<PlaybackProgressEntity>,
    continueWatching: List<ContinueWatchingItem>,
    scanStatus: ScanStatus,
    externalExpandedSection: HomeSectionId? = null,
    onExpandedSectionChanged: (HomeSectionId?) -> Unit = {},
    onLightStatusBarChanged: (Boolean?) -> Unit = {},
    onOpenDetail: (String) -> Unit,
    onResumeFile: (fileId: String, mediaItemId: String) -> Unit,
    onPlayItem: (MediaItemEntity) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSources: () -> Unit,
    onQuickPickLocalFiles: () -> Unit,
    onLoadDemoCatalog: () -> Unit,
    onOpenLumoConsole: () -> Unit = {},
    onCancelScan: () -> Unit = {},
    onDismissScanError: () -> Unit = {}
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val sortMode = remember(settings.homeSortMode) { LibrarySortMode.fromString(settings.homeSortMode) }
    var showSectionManagerSheet by remember { mutableStateOf(false) }

    val progressByFileId = remember(allProgress) { allProgress.associateBy { it.fileId } }
    val continueByItemId = remember(continueWatching) { continueWatching.associateBy { it.mediaItemId } }
    val itemById = remember(allItems) { allItems.associateBy { it.id } }

    val cleanFilesByItemId = remember(filesByItemId) {
        filesByItemId.mapValues { (_, list) ->
            list.filter {
                !it.fileName.startsWith(".") && (it.fileKind == "STRM" || it.fileSize == 0L || it.fileSize >= 131_072L)
            }.distinctBy {
                "${it.seasonNumber ?: 1}|${it.episodeNumber ?: 0}|${it.fileName.lowercase()}|${it.fileSize}"
            }
        }
    }

    val watchedItemIds = remember(allItems, cleanFilesByItemId, progressByFileId) {
        allItems.filter { item ->
            isMediaItemWatched(cleanFilesByItemId[item.id].orEmpty(), progressByFileId)
        }.map { it.id }.toSet()
    }

    val groupedByCategory = remember(allItems, cleanFilesByItemId) {
        allItems.groupBy { item ->
            MediaCategoryClassifier.resolveCategory(item, cleanFilesByItemId[item.id].orEmpty())
        }
    }

    val sectionItemsMap = remember(allItems, groupedByCategory, watchedItemIds, sortMode, continueWatching, itemById) {
        mapOf(
            HomeSectionId.CONTINUE_WATCHING to continueWatching.mapNotNull { itemById[it.mediaItemId] },
            HomeSectionId.MOVIES to sortItems(groupedByCategory[MediaType.MOVIE].orEmpty(), sortMode),
            HomeSectionId.SERIES to sortItems(groupedByCategory[MediaType.SERIES].orEmpty(), sortMode),
            HomeSectionId.ANIME to sortItems(groupedByCategory[MediaType.ANIME].orEmpty(), sortMode),
            HomeSectionId.WATCHED to sortItems(allItems.filter { it.id in watchedItemIds }, sortMode),
            HomeSectionId.UNWATCHED to sortItems(allItems.filter { it.id !in watchedItemIds }, sortMode),
            HomeSectionId.OTHER to sortItems(groupedByCategory[MediaType.OTHER].orEmpty(), sortMode)
        )
    }

    // Hero carousel items: prioritize Continue Watching first, then items with artwork, up to 8 slides
    val heroItems = remember(allItems, continueWatching, itemById) {
        val fromContinue = continueWatching.mapNotNull { itemById[it.mediaItemId] }
        val restWithArt = allItems
            .filter { it.id !in fromContinue.mapTo(HashSet()) { c -> c.id } }
            .sortedWith(
                compareByDescending<MediaItemEntity> { !it.posterUrl.isNullOrBlank() || !it.backdropUrl.isNullOrBlank() }
                    .thenByDescending { it.rating ?: 0f }
                    .thenByDescending { it.addedAt }
            )
        (fromContinue + restWithArt).distinctBy { it.id }.take(8)
    }

    BackHandler(enabled = externalExpandedSection != null) {
        onExpandedSectionChanged(null)
    }

    // If user opened a category's full grid view (`全部 · N >`), render clean grid sub-page
    if (externalExpandedSection != null) {
        LaunchedEffect(Unit) { onLightStatusBarChanged(null) }
        LibraryCategoryFullGridPage(
            isTablet = isTablet,
            section = externalExpandedSection,
            items = sectionItemsMap[externalExpandedSection].orEmpty(),
            cleanFilesByItemId = cleanFilesByItemId,
            continueByItemId = continueByItemId,
            watchedItemIds = watchedItemIds,
            sortMode = sortMode,
            onCycleSort = {
                val entries = LibrarySortMode.entries
                val next = entries[(entries.indexOf(sortMode) + 1) % entries.size]
                onUpdateSettings { it.copy(homeSortMode = next.name) }
            },
            onBack = { onExpandedSectionChanged(null) },
            onOpenDetail = onOpenDetail,
            onPlayItem = onPlayItem,
            onResumeFile = onResumeFile
        )
        return
    }

    // Empty state: keep `// Lumo` top-left + Search & `⋯` top-right cleanly on standard canvas
    if (allItems.isEmpty() && !scanStatus.isScanning) {
        LaunchedEffect(Unit) { onLightStatusBarChanged(null) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ext.canvas)
                .statusBarsPadding()
                .padding(horizontal = if (isTablet) 28.dp else 18.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LumoBrandLogo(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenLumoConsole),
                    textSizeSp = 21f
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { showSectionManagerSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "管理分类",
                        tint = ext.textPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                BrandGlowMark(size = 82.dp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "还没有视频内容",
                    color = ext.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isTablet) {
                        "点左侧「添加来源」挂载本地目录、U 盘、网盘、SMB 或 Emby，开启你的私人影库。"
                    } else {
                        "点底部「来源」添加本地目录、U 盘、网盘、SMB 或 Emby 来源，开启你的私人影库。"
                    },
                    color = ext.textSecondary,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                LumoPrimaryCapsuleButton(
                    text = "添加视频来源",
                    onClick = onOpenSources,
                    horizontalPadding = 24.dp,
                    verticalPadding = 11.dp
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = onQuickPickLocalFiles) {
                        Text("打开本地视频", color = ext.iconAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onLoadDemoCatalog) {
                        Text("加载演示片单 (CC)", color = ext.textSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
        if (showSectionManagerSheet) {
            HomeSectionManagerBottomSheet(
                settings = settings,
                sectionCounts = HomeSectionId.entries.associateWith { 0 },
                sortMode = sortMode,
                onCommit = { visible, hidden, nextSort ->
                    onUpdateSettings { it.withHomeConfig(visible, hidden, nextSort.name) }
                },
                onDismiss = { showSectionManagerSheet = false }
            )
        }
        return
    }

    // =========================================================================
    // Populated Home Screen — Reference-Matched Ambient Hero Carousel + Horizontal Shelves
    // =========================================================================
    val pagerState = rememberPagerState(pageCount = { heroItems.size.coerceAtLeast(1) })
    val paletteByItemId = remember { mutableStateMapOf<String, AmbientPaletteResult>() }
    val activeHeroItem = heroItems.getOrNull(pagerState.currentPage) ?: heroItems.firstOrNull()
    val activePalette = activeHeroItem?.id?.let { paletteByItemId[it] }
        ?: AmbientPaletteResult(ambientColor = Color(0xFF1F232E), isLightTop = false)

    val ambientColor by animateColorAsState(
        targetValue = activePalette.ambientColor,
        animationSpec = tween(durationMillis = 420),
        label = "homeAmbientColor"
    )
    val isLightAmbient = ambientColor.luminance() > 0.44f
    val fgPrimary = if (isLightAmbient) Color(0xFF1B201E) else Color(0xFFF7F8FA)
    val fgSecondary = if (isLightAmbient) Color(0xFF3E4744) else Color.White.copy(alpha = 0.78f)
    val subtleGlassBg = if (activePalette.isLightTop) Color.White.copy(alpha = 0.84f) else Color.White.copy(alpha = 0.80f)
    val subtleGlassIcon = Color(0xFF1D2220)

    LaunchedEffect(activePalette.isLightTop, isTablet) {
        if (!isTablet) {
            onLightStatusBarChanged(activePalette.isLightTop)
        } else {
            onLightStatusBarChanged(null)
        }
    }

    val orderedSections = remember(settings.homeSectionOrder, settings.hiddenHomeSections) {
        settings.resolvedHomeSections().filter { settings.isHomeSectionVisible(it) }
    }
    val nonEmptyVisibleSections = remember(orderedSections, sectionItemsMap, continueWatching) {
        orderedSections.filter { sec ->
            if (sec == HomeSectionId.CONTINUE_WATCHING) continueWatching.isNotEmpty()
            else sectionItemsMap[sec].orEmpty().isNotEmpty()
        }
    }
    val hPadding = if (isTablet) 28.dp else 16.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ambientColor)
    ) {
        val contentMaxWidth = if (isTablet) 1120.dp else maxWidth
        val wideHeroHeight = (maxHeight * 0.62f).coerceIn(210.dp, 360.dp)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = if (isTablet) 40.dp else 108.dp)
        ) {
            // 1. Full-Bleed Edge-to-Edge Ambient Hero Carousel (Reference Image 2!)
            if (heroItems.isNotEmpty()) {
                item(key = "hero_carousel") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxWidth()
                        ) { pageIdx ->
                            val item = heroItems[pageIdx]
                            val files = cleanFilesByItemId[item.id].orEmpty()
                            val cw = continueByItemId[item.id]
                            val primaryFile = if (cw != null) {
                                files.firstOrNull { it.id == cw.fileId } ?: files.firstOrNull()
                            } else {
                                files.firstOrNull { (it.seasonNumber ?: 1) > 0 } ?: files.firstOrNull()
                            }
                            HomeAmbientHeroSlide(
                                item = item,
                                primaryFile = primaryFile,
                                continueItem = cw,
                                isTablet = isTablet,
                                wideHeroHeight = wideHeroHeight,
                                ambientColor = ambientColor,
                                fgPrimary = fgPrimary,
                                fgSecondary = fgSecondary,
                                isLightAmbient = isLightAmbient,
                                onPaletteExtracted = { res -> paletteByItemId[item.id] = res },
                                onOpenDetail = { onOpenDetail(item.id) },
                                onResume = {
                                    if (cw != null) onResumeFile(cw.fileId, cw.mediaItemId)
                                    else onPlayItem(item)
                                }
                            )
                        }

                        // Sleek Carousel Page Dots (exact match to Reference Image 2)
                        if (heroItems.size > 1) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(heroItems.size) { idx ->
                                    val active = idx == pagerState.currentPage
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(5.dp)
                                            .width(if (active) 16.dp else 5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active) fgPrimary.copy(alpha = 0.94f)
                                                else fgPrimary.copy(alpha = 0.34f)
                                            )
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                        } else {
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            } else {
                item { Spacer(Modifier.statusBarsPadding().height(64.dp)) }
            }

            // 2. Live Scan / Error Banner (if active)
            if (scanStatus.isScanning) {
                item(key = "scan_banner") {
                    HomeScanProgressBanner(
                        scanStatus = scanStatus,
                        fgPrimary = fgPrimary,
                        fgSecondary = fgSecondary,
                        isLightAmbient = isLightAmbient,
                        hPadding = hPadding,
                        onCancelScan = onCancelScan
                    )
                }
            } else if (!scanStatus.lastError.isNullOrBlank()) {
                item(key = "scan_error") {
                    HomeScanErrorBanner(
                        scanStatus = scanStatus,
                        fgPrimary = fgPrimary,
                        fgSecondary = fgSecondary,
                        hPadding = hPadding,
                        onOpenSources = onOpenSources,
                        onDismissScanError = onDismissScanError
                    )
                }
            }

            // 3. Configurable Vertical Category Shelves (Reference Image 1!)
            if (nonEmptyVisibleSections.isEmpty() && allItems.isNotEmpty()) {
                item(key = "all_hidden_hint") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPadding, vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "当前已启用的分类暂无内容",
                            color = fgPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            onClick = { showSectionManagerSheet = true },
                            shape = CircleShape,
                            color = fgPrimary.copy(alpha = 0.14f),
                            border = BorderStroke(0.9.dp, fgPrimary.copy(alpha = 0.26f))
                        ) {
                            Text(
                                text = "打开分类显示与排序",
                                color = fgPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            } else {
                items(nonEmptyVisibleSections, key = { it.name }) { section ->
                    if (section == HomeSectionId.CONTINUE_WATCHING) {
                        ContinueWatchingHorizontalShelf(
                            items = continueWatching,
                            cleanFilesByItemId = cleanFilesByItemId,
                            isTablet = isTablet,
                            hPadding = hPadding,
                            fgPrimary = fgPrimary,
                            fgSecondary = fgSecondary,
                            onSeeAll = { onExpandedSectionChanged(HomeSectionId.CONTINUE_WATCHING) },
                            onResume = onResumeFile,
                            onOpenDetail = onOpenDetail
                        )
                    } else {
                        val shelfItems = sectionItemsMap[section].orEmpty()
                        MediaPosterHorizontalShelf(
                            section = section,
                            items = shelfItems,
                            cleanFilesByItemId = cleanFilesByItemId,
                            continueByItemId = continueByItemId,
                            watchedItemIds = watchedItemIds,
                            isTablet = isTablet,
                            hPadding = hPadding,
                            fgPrimary = fgPrimary,
                            fgSecondary = fgSecondary,
                            onSeeAll = { onExpandedSectionChanged(section) },
                            onOpenDetail = onOpenDetail,
                            onPlayItem = onPlayItem
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }
        }

        // 4. Floating Edge-to-Edge Top Bar (`// Lumo` stays top-left; Search + `⋯` top-right!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = contentMaxWidth)
                .align(Alignment.TopCenter)
                .then(if (!isTablet) Modifier.statusBarsPadding() else Modifier)
                .padding(horizontal = hPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isTablet) {
                Surface(
                    onClick = onOpenLumoConsole,
                    shape = CircleShape,
                    color = subtleGlassBg,
                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.55f)),
                    shadowElevation = 2.dp
                ) {
                    Box(modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)) {
                        LumoBrandLogo(textSizeSp = 17f, textColor = subtleGlassIcon)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onOpenSearch,
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    color = subtleGlassBg,
                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.55f)),
                    shadowElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = subtleGlassIcon,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Surface(
                    onClick = { showSectionManagerSheet = true },
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    color = subtleGlassBg,
                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.55f)),
                    shadowElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "分类显示与排序",
                            tint = subtleGlassIcon,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSectionManagerSheet) {
        val counts = remember(sectionItemsMap, continueWatching) {
            HomeSectionId.entries.associateWith { sec ->
                if (sec == HomeSectionId.CONTINUE_WATCHING) continueWatching.size
                else sectionItemsMap[sec].orEmpty().size
            }
        }
        HomeSectionManagerBottomSheet(
            settings = settings,
            sectionCounts = counts,
            sortMode = sortMode,
            onCommit = { visible, hidden, nextSort ->
                onUpdateSettings { it.withHomeConfig(visible, hidden, nextSort.name) }
            },
            onDismiss = { showSectionManagerSheet = false }
        )
    }
}

@Composable
private fun HomeAmbientHeroSlide(
    item: MediaItemEntity,
    primaryFile: MediaFileEntity?,
    continueItem: ContinueWatchingItem?,
    isTablet: Boolean,
    wideHeroHeight: Dp,
    ambientColor: Color,
    fgPrimary: Color,
    fgSecondary: Color,
    isLightAmbient: Boolean,
    onPaletteExtracted: (AmbientPaletteResult) -> Unit,
    onOpenDetail: () -> Unit,
    onResume: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val thumbnailer = remember(context) {
        (context.applicationContext as? CineVaultApp)?.container?.videoThumbnailer
    }

    val rawHeroUrl = if (isTablet) {
        item.backdropUrl ?: sanitizeStillUrl(primaryFile?.stillUrl) ?: item.posterUrl
    } else {
        item.posterUrl ?: item.backdropUrl ?: sanitizeStillUrl(primaryFile?.stillUrl)
    }
    val hdHeroUrl = remember(rawHeroUrl) { upgradeToHdPosterUrl(rawHeroUrl) }
    var hdHeroLoaded by remember(hdHeroUrl) { mutableStateOf(false) }
    var hdHeroFailed by remember(hdHeroUrl) { mutableStateOf(false) }
    var fallbackFrameUri by remember(primaryFile?.id, rawHeroUrl) {
        mutableStateOf(
            sanitizeStillUrl(primaryFile?.stillUrl)
                ?: primaryFile?.id?.let { thumbnailer?.getCachedFrameUri(it) }
        )
    }

    LaunchedEffect(rawHeroUrl, hdHeroLoaded, hdHeroFailed, primaryFile?.id) {
        if (primaryFile == null || thumbnailer == null || !fallbackFrameUri.isNullOrBlank()) return@LaunchedEffect
        if (!rawHeroUrl.isNullOrBlank() && !hdHeroFailed) {
            delay(650L)
            if (hdHeroLoaded) return@LaunchedEffect
        }
        fallbackFrameUri = thumbnailer.getOrExtractFrameUri(primaryFile, preferEmbeddedCover = true)
    }

    val genresCompact = remember(item.genres) {
        item.genres.split(" / ", "/", "、", ",", "，")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(4)
            .joinToString(",")
    }
    val dateLabel = remember(item.releaseDate, item.year) {
        item.releaseDate?.takeIf { it.isNotBlank() } ?: item.year?.toString()
    }
    val specBadge = remember(item) {
        item.hdrBadge?.takeIf { it.isNotBlank() }
            ?: item.resolutionBadge?.takeIf { it.isNotBlank() }
            ?: if (item.mediaType == MediaType.SERIES.name || item.mediaType == MediaType.ANIME.name) "TV" else "HD"
    }
    val overviewText = remember(item.overview, item.title) {
        val clean = item.overview?.trim().orEmpty()
        if (clean.isNotBlank()) "「${item.title}」$clean" else ""
    }
    val titleShadow = if (isLightAmbient) {
        Shadow(Color.White.copy(alpha = 0.50f), Offset(0f, 1.5f), 8f)
    } else {
        Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 10f)
    }

    val compactLandscape = isTablet && wideHeroHeight < 270.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isTablet) Modifier.height(wideHeroHeight)
                else Modifier.aspectRatio(0.76f)
            )
            .clickable(onClick = onOpenDetail)
    ) {
        // Fallback local frame if no online poster exists yet
        if (!hdHeroLoaded && !fallbackFrameUri.isNullOrBlank()) {
            val frameReq = remember(fallbackFrameUri, context) {
                ImageRequest.Builder(context)
                    .data(fallbackFrameUri)
                    .allowHardware(false)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = frameReq,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                onSuccess = { state ->
                    val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                    if (bmp != null && !hdHeroLoaded) {
                        scope.launch {
                            val res = withContext(Dispatchers.Default) { extractVidHubAmbientPalette(bmp) }
                            onPaletteExtracted(res)
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Instant medium cached poster layer while HD loads
        if (!rawHeroUrl.isNullOrBlank() && rawHeroUrl != hdHeroUrl && !hdHeroLoaded) {
            AsyncImage(
                model = rawHeroUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Primary Retina HD Key Visual with allowHardware(false) for safe ambient sampling
        if (!hdHeroUrl.isNullOrBlank() && !hdHeroFailed) {
            val heroReq = remember(hdHeroUrl, context) {
                ImageRequest.Builder(context)
                    .data(hdHeroUrl)
                    .allowHardware(false)
                    .crossfade(220)
                    .build()
            }
            AsyncImage(
                model = heroReq,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                onSuccess = { state ->
                    hdHeroLoaded = true
                    val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                    if (bmp != null) {
                        scope.launch {
                            val res = withContext(Dispatchers.Default) { extractVidHubAmbientPalette(bmp) }
                            onPaletteExtracted(res)
                        }
                    }
                },
                onError = { hdHeroFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Seamless bottom gradient melt into ambient canvas color (exact Reference Image 2!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = 0.14f),
                        0.32f to Color.Transparent,
                        0.56f to ambientColor.copy(alpha = 0.30f),
                        0.76f to ambientColor.copy(alpha = 0.84f),
                        0.93f to ambientColor.copy(alpha = 0.98f),
                        1.00f to ambientColor
                    )
                )
        )

        // Centered Metadata Stack over Hero Bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = if (isTablet) 48.dp else 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (continueItem != null) {
                Surface(
                    onClick = onResume,
                    shape = CircleShape,
                    color = fgPrimary.copy(alpha = 0.16f),
                    border = BorderStroke(0.7.dp, fgPrimary.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "继续观看",
                            tint = fgPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "继续观看 · ${formatDuration(continueItem.positionMs)}",
                            color = fgPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Text(
                text = item.title,
                color = fgPrimary,
                fontSize = if (compactLandscape) 21.sp else if (isTablet) 28.sp else 26.sp,
                lineHeight = if (compactLandscape) 25.sp else if (isTablet) 34.sp else 31.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = if (compactLandscape) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = titleShadow)
            )

            if (!compactLandscape && !item.originalTitle.isNullOrBlank() && item.originalTitle != item.title) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.originalTitle,
                    color = fgSecondary.copy(alpha = 0.86f),
                    fontSize = 11.5.sp,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(if (compactLandscape) 5.dp else 8.dp))

            VidHubMetadataPipeRow(
                rating = item.rating,
                dateLabel = dateLabel,
                region = item.region,
                genresCompact = genresCompact,
                specBadge = specBadge,
                fgPrimary = fgPrimary,
                fgSecondary = fgSecondary,
                isLightAmbient = isLightAmbient
            )

            if (overviewText.isNotBlank()) {
                Spacer(Modifier.height(if (compactLandscape) 4.dp else 8.dp))
                Text(
                    text = overviewText,
                    color = fgPrimary.copy(alpha = 0.88f),
                    fontSize = 12.sp,
                    lineHeight = 17.5.sp,
                    maxLines = if (compactLandscape) 1 else 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!compactLandscape) {
                item.rating?.takeIf { it > 0f }?.let { score ->
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFFF5C518))
                                .padding(horizontal = 4.5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "评分",
                                color = Color(0xFF141414),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = "%.1f".format(score),
                            color = fgPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingHorizontalShelf(
    items: List<ContinueWatchingItem>,
    cleanFilesByItemId: Map<String, List<MediaFileEntity>>,
    isTablet: Boolean,
    hPadding: Dp,
    fgPrimary: Color,
    fgSecondary: Color,
    onSeeAll: () -> Unit,
    onResume: (fileId: String, mediaItemId: String) -> Unit,
    onOpenDetail: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfSectionHeader(
            title = HomeSectionId.CONTINUE_WATCHING.label,
            count = items.size,
            hPadding = hPadding,
            fgPrimary = fgPrimary,
            fgSecondary = fgSecondary,
            onSeeAll = onSeeAll
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = hPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "${it.mediaItemId}|${it.fileId}" }) { cw ->
                val files = cleanFilesByItemId[cw.mediaItemId].orEmpty()
                val file = files.firstOrNull { it.id == cw.fileId } ?: files.firstOrNull()
                ContinueWatchingShelfCard(
                    cw = cw,
                    file = file,
                    cardWidth = if (isTablet) 244.dp else 196.dp,
                    fgPrimary = fgPrimary,
                    fgSecondary = fgSecondary,
                    onClick = { onResume(cw.fileId, cw.mediaItemId) },
                    onLongClick = { onOpenDetail(cw.mediaItemId) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueWatchingShelfCard(
    cw: ContinueWatchingItem,
    file: MediaFileEntity?,
    cardWidth: Dp,
    fgPrimary: Color,
    fgSecondary: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
        ) {
            // Always supply cw.posterUrl as fallback so items without 16:9 backdrop/frame NEVER appear blank!
            CinemaArtwork(
                imageUrl = sanitizeStillUrl(file?.stillUrl) ?: sanitizeStillUrl(cw.backdropUrl),
                title = cw.title,
                fallbackFile = file,
                fallbackImageUrl = cw.posterUrl,
                fallbackAlignment = BiasAlignment(0f, -0.35f),
                isSeries = cw.mediaType == MediaType.SERIES || cw.mediaType == MediaType.ANIME,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.62f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 7.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatDuration(cw.positionMs),
                    color = Color.White.copy(alpha = 0.96f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(cw.progressFraction.coerceIn(0.05f, 1f))
                        .fillMaxHeight()
                        .background(LumoLavenderAccent)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = cw.title,
            color = fgPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = cw.subtitle,
            color = fgSecondary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MediaPosterHorizontalShelf(
    section: HomeSectionId,
    items: List<MediaItemEntity>,
    cleanFilesByItemId: Map<String, List<MediaFileEntity>>,
    continueByItemId: Map<String, ContinueWatchingItem>,
    watchedItemIds: Set<String>,
    isTablet: Boolean,
    hPadding: Dp,
    fgPrimary: Color,
    fgSecondary: Color,
    onSeeAll: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onPlayItem: (MediaItemEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfSectionHeader(
            title = section.label,
            count = items.size,
            hPadding = hPadding,
            fgPrimary = fgPrimary,
            fgSecondary = fgSecondary,
            onSeeAll = onSeeAll
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = hPadding),
            horizontalArrangement = Arrangement.spacedBy(if (isTablet) 14.dp else 10.dp)
        ) {
            items(items, key = { "${section.name}|${it.id}" }) { item ->
                val itemFiles = cleanFilesByItemId[item.id].orEmpty()
                val firstFile = itemFiles.firstOrNull { (it.seasonNumber ?: 1) > 0 } ?: itemFiles.firstOrNull()
                val isSeries = remember(item, itemFiles) { MediaCategoryClassifier.isEpisodic(item, itemFiles) }
                val seasonCount = remember(itemFiles) {
                    itemFiles.mapNotNull { it.seasonNumber?.takeIf { s -> s > 0 } }.distinct().size.coerceAtLeast(1)
                }
                val subtitleLine = remember(item, itemFiles, isSeries, seasonCount) {
                    if (isSeries) {
                        "共${seasonCount}季"
                    } else if (itemFiles.size > 1) {
                        "共${itemFiles.size}部"
                    } else {
                        item.year?.toString()
                            ?: item.releaseDate?.take(4)?.takeIf { it.isNotBlank() }
                            ?: item.genres.split(" / ").firstOrNull().orEmpty().ifBlank { MediaType.fromString(item.mediaType).label }
                    }
                }
                val isWatched = item.id in watchedItemIds
                val progressFrac = continueByItemId[item.id]?.progressFraction ?: 0f

                ReferenceShelfPosterCard(
                    item = item,
                    fallbackFile = firstFile,
                    subtitleText = subtitleLine,
                    isWatched = isWatched,
                    progressFraction = progressFrac,
                    cardWidth = if (isTablet) 136.dp else 108.dp,
                    fgPrimary = fgPrimary,
                    fgSecondary = fgSecondary,
                    onClick = { onOpenDetail(item.id) },
                    onLongClick = { onPlayItem(item) }
                )
            }
        }
    }
}

@Composable
private fun ShelfSectionHeader(
    title: String,
    count: Int,
    hPadding: Dp,
    fgPrimary: Color,
    fgSecondary: Color,
    onSeeAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = hPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = fgPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onSeeAll)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "全部 · $count",
                color = fgSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "查看全部",
                tint = fgSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReferenceShelfPosterCard(
    item: MediaItemEntity,
    fallbackFile: MediaFileEntity?,
    subtitleText: String,
    isWatched: Boolean,
    progressFraction: Float,
    cardWidth: Dp,
    fgPrimary: Color,
    fgSecondary: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val scoreLabel = item.rating?.takeIf { it > 0f }?.let { "%.1f".format(it) }
    val bottomRightBadge = scoreLabel ?: item.hdrBadge?.takeIf { it.isNotBlank() } ?: item.resolutionBadge

    Column(
        modifier = Modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
        ) {
            CinemaArtwork(
                imageUrl = item.posterUrl ?: item.backdropUrl,
                title = item.title,
                fallbackFile = fallbackFile,
                preferEmbeddedCover = true,
                isSeries = item.mediaType == MediaType.SERIES.name || item.mediaType == MediaType.ANIME.name,
                modifier = Modifier.fillMaxSize()
            )

            if (isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.58f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已观看",
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }

            if (!bottomRightBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 5.5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = bottomRightBadge,
                        color = Color.White.copy(alpha = 0.96f),
                        fontSize = 10.5.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            if (progressFraction > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0.04f, 1f))
                            .fillMaxHeight()
                            .background(LumoLavenderAccent)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = fgPrimary,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitleText.isNotBlank()) {
            Spacer(Modifier.height(1.5.dp))
            Text(
                text = subtitleText,
                color = fgSecondary,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LibraryCategoryFullGridPage(
    isTablet: Boolean,
    section: HomeSectionId,
    items: List<MediaItemEntity>,
    cleanFilesByItemId: Map<String, List<MediaFileEntity>>,
    continueByItemId: Map<String, ContinueWatchingItem>,
    watchedItemIds: Set<String>,
    sortMode: LibrarySortMode,
    onCycleSort: () -> Unit,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onPlayItem: (MediaItemEntity) -> Unit,
    onResumeFile: (fileId: String, mediaItemId: String) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val hPadding = if (isTablet) 28.dp else 18.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ext.canvas)
            .then(if (!isTablet) Modifier.statusBarsPadding() else Modifier)
    ) {
        val contentMaxWidth = if (isTablet) 1040.dp else maxWidth
        val gridCols = if (isTablet) {
            (contentMaxWidth / 152.dp).toInt().coerceIn(4, 6)
        } else if (maxWidth >= 460.dp) {
            4
        } else {
            3
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth)
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPadding, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "返回",
                        tint = ext.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${section.label} (${items.size})",
                    color = ext.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (section != HomeSectionId.CONTINUE_WATCHING) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCycleSort)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(sortMode.label, color = ext.textSecondary, fontSize = 12.5.sp)
                        LumoOutlineIcon(
                            type = LumoIconType.SORT_DESC,
                            tint = ext.textSecondary,
                            size = 14.dp,
                            strokeWidth = 1.4.dp
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无${section.label}", color = ext.textSecondary, fontSize = 14.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridCols),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(if (isTablet) 16.dp else 12.dp),
                    contentPadding = PaddingValues(
                        start = hPadding,
                        end = hPadding,
                        top = 14.dp,
                        bottom = 32.dp
                    )
                ) {
                    items(items, key = { it.id }) { item ->
                        val itemFiles = cleanFilesByItemId[item.id].orEmpty()
                        val firstFile = itemFiles.firstOrNull { (it.seasonNumber ?: 1) > 0 } ?: itemFiles.firstOrNull()
                        val isSeries = remember(item, itemFiles) { MediaCategoryClassifier.isEpisodic(item, itemFiles) }
                        val mainEps = remember(itemFiles) {
                            itemFiles.count { (it.seasonNumber ?: 1) > 0 }.takeIf { it > 0 } ?: itemFiles.size.coerceAtLeast(1)
                        }
                        val subtitleLine = remember(item, isSeries, mainEps) {
                            val dateOrYear = item.releaseDate?.takeIf { it.isNotBlank() } ?: item.year?.toString()
                            if (isSeries) dateOrYear ?: "共 $mainEps 集"
                            else dateOrYear ?: item.genres.split(" / ").firstOrNull().orEmpty()
                        }
                        val badge = item.hdrBadge?.takeIf { it.isNotBlank() } ?: item.resolutionBadge
                        val epBadge = if (isSeries) "${mainEps}集" else if (item.id in watchedItemIds) "已看" else null
                        val cw = continueByItemId[item.id]

                        LumoPosterWallCard(
                            item = item,
                            fallbackFile = firstFile,
                            subtitleText = subtitleLine,
                            badgeText = badge,
                            episodeCountBadge = epBadge,
                            progressFraction = cw?.progressFraction ?: 0f,
                            onClick = {
                                if (section == HomeSectionId.CONTINUE_WATCHING && cw != null) {
                                    onResumeFile(cw.fileId, cw.mediaItemId)
                                } else {
                                    onOpenDetail(item.id)
                                }
                            },
                            onLongClick = { onPlayItem(item) },
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeSectionManagerBottomSheet(
    settings: AppSettings,
    sectionCounts: Map<HomeSectionId, Int>,
    sortMode: LibrarySortMode,
    onCommit: (visible: List<HomeSectionId>, hidden: List<HomeSectionId>, sortMode: LibrarySortMode) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val rowHeightDp = 58.dp
    val dragHandleWidthDp = 54.dp
    val removeHitWidthDp = 54.dp
    val rowHeightPx = with(density) { rowHeightDp.toPx() }
    val dragHandleWidthPx = with(density) { dragHandleWidthDp.toPx() }
    val removeHitWidthPx = with(density) { removeHitWidthDp.toPx() }

    // Keep all edits in local memory while the sheet is open so tapping ⊖/⊕ or dragging
    // never triggers SharedPreferences I/O or full LibraryScreen background recompositions.
    val initialSnapshot = remember {
        val all = settings.resolvedHomeSections()
        Triple(
            all.filter { settings.isHomeSectionVisible(it) },
            all.filterNot { settings.isHomeSectionVisible(it) },
            sortMode
        )
    }
    val draftVisible = remember { mutableStateListOf<HomeSectionId>().apply { addAll(initialSnapshot.first) } }
    val draftHidden = remember { mutableStateListOf<HomeSectionId>().apply { addAll(initialSnapshot.second) } }
    var draftSortMode by remember { mutableStateOf(initialSnapshot.third) }

    var draggingSection by remember { mutableStateOf<HomeSectionId?>(null) }
    val dragYState = remember { mutableFloatStateOf(0f) }
    val rowYAnimatables = remember(rowHeightPx) {
        HomeSectionId.entries.associateWith { sec ->
            val idx = draftVisible.indexOf(sec).coerceAtLeast(0)
            Animatable(idx * rowHeightPx)
        }
    }

    var committedOnce by remember { mutableStateOf(false) }
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val commitIfDirty: () -> Unit = {
        if (!committedOnce) {
            committedOnce = true
            val nextVisible = draftVisible.toList()
            val nextHidden = draftHidden.toList()
            if (
                nextVisible != initialSnapshot.first ||
                nextHidden != initialSnapshot.second ||
                draftSortMode != initialSnapshot.third
            ) {
                latestOnCommit(nextVisible, nextHidden, draftSortMode)
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if (target == SheetValue.Hidden) draggingSection == null else true
        }
    )

    val topCardHeight by animateDpAsState(
        targetValue = if (draftVisible.isEmpty()) 68.dp else rowHeightDp * draftVisible.size,
        animationSpec = spring(
            dampingRatio = 0.90f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "homeSectionTopCardHeight"
    )

    ModalBottomSheet(
        onDismissRequest = {
            commitIfDirty()
            latestOnDismiss()
        },
        sheetState = sheetState,
        containerColor = ext.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(scrollState, enabled = draggingSection == null)
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "编辑首页分类",
                        color = ext.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "按住左侧 ≡ 上下拖动排序，点击 ⊖ 隐藏或 ⊕ 添加",
                        color = ext.textSecondary,
                        fontSize = 12.sp
                    )
                }
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val defaults = HomeSectionId.entries.toList()
                        defaults.forEachIndexed { idx, sec ->
                            if (sec !in draftVisible) {
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    rowYAnimatables[sec]?.snapTo(idx * rowHeightPx)
                                }
                            }
                        }
                        draftVisible.clear()
                        draftVisible.addAll(defaults)
                        draftHidden.clear()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("恢复默认", color = ext.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                Surface(
                    onClick = {
                        commitIfDirty()
                        scope.launch {
                            sheetState.hide()
                        }.invokeOnCompletion {
                            latestOnDismiss()
                        }
                    },
                    shape = CircleShape,
                    color = ext.iconAccent
                ) {
                    Text(
                        text = "完成",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Top Card: Active / Visible Categories (Drag `≡` + Icon + Name + Red `⊖`)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ext.card,
                border = BorderStroke(0.8.dp, ext.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topCardHeight)
                        // Single stationary container pointer handler:
                        // - Immune to layer-translation coordinate jitter
                        // - Immune to slot-swap pointer cancellation
                        // - Immediately claims touch on the left `≡` handle so ModalBottomSheet/scroll never fight it
                        .pointerInput(rowHeightPx, dragHandleWidthPx, removeHitWidthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (draftVisible.isEmpty()) return@awaitEachGesture
                                val hitIdx = (down.position.y / rowHeightPx).toInt()
                                if (hitIdx !in draftVisible.indices) return@awaitEachGesture

                                val inDragHandle = down.position.x <= dragHandleWidthPx
                                val inRemoveButton = down.position.x >= (size.width - removeHitWidthPx)
                                if (inRemoveButton) return@awaitEachGesture

                                val startPointerId = if (inDragHandle) {
                                    down.consume()
                                    down.id
                                } else {
                                    val longPress = awaitLongPressOrCancellation(down.id)
                                        ?: return@awaitEachGesture
                                    longPress.consume()
                                    longPress.id
                                }

                                val section = draftVisible.getOrNull(hitIdx) ?: return@awaitEachGesture
                                val initialRowY = rowYAnimatables[section]?.value ?: (hitIdx * rowHeightPx)
                                val touchOffsetInRow = (down.position.y - initialRowY).coerceIn(0f, rowHeightPx)
                                dragYState.floatValue = initialRowY
                                draggingSection = section
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                                try {
                                    drag(startPointerId) { change ->
                                        change.consume()
                                        val count = draftVisible.size
                                        if (count <= 0) return@drag
                                        val maxY = ((count - 1).coerceAtLeast(0)) * rowHeightPx
                                        val nextY = (change.position.y - touchOffsetInRow).coerceIn(0f, maxY)
                                        dragYState.floatValue = nextY
                                        if (count > 1) {
                                            val curIdx = draftVisible.indexOf(section)
                                            if (curIdx >= 0) {
                                                val targetIdx = ((nextY + rowHeightPx * 0.5f) / rowHeightPx)
                                                    .toInt()
                                                    .coerceIn(0, count - 1)
                                                if (targetIdx != curIdx) {
                                                    val moved = draftVisible.removeAt(curIdx)
                                                    draftVisible.add(targetIdx, moved)
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    val endIdx = draftVisible.indexOf(section)
                                    val releaseY = dragYState.floatValue
                                    if (endIdx >= 0) {
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            rowYAnimatables[section]?.snapTo(releaseY)
                                        }
                                    }
                                    draggingSection = null
                                }
                            }
                        }
                ) {
                    if (draftVisible.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无已显示分类，请点击下方 ⊕ 添加",
                                color = ext.textSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        // Iterate in fixed enum order with stable key(section) so Compose never moves
                        // or tears down row nodes during drag swaps; visual positions animate via graphicsLayer.
                        HomeSectionId.entries.forEach { section ->
                            val visualIndex = draftVisible.indexOf(section)
                            if (visualIndex >= 0) {
                                key(section) {
                                    val isDragging = draggingSection == section
                                    val count = sectionCounts[section] ?: 0
                                    val yAnim = rowYAnimatables.getValue(section)

                                    LaunchedEffect(visualIndex, isDragging, rowHeightPx) {
                                        if (!isDragging) {
                                            val targetY = visualIndex * rowHeightPx
                                            if (kotlin.math.abs(yAnim.value - targetY) > 0.5f) {
                                                yAnim.animateTo(
                                                    targetValue = targetY,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.86f,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                        }
                                    }

                                    val rowScale by animateFloatAsState(
                                        targetValue = if (isDragging) 1.015f else 1f,
                                        animationSpec = spring(
                                            dampingRatio = 0.82f,
                                            stiffness = Spring.StiffnessMedium
                                        ),
                                        label = "rowScale_${section.name}"
                                    )
                                    val rowElevation by animateDpAsState(
                                        targetValue = if (isDragging) 10.dp else 0.dp,
                                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                        label = "rowElev_${section.name}"
                                    )
                                    val dragRowShape = RoundedCornerShape(14.dp)

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(rowHeightDp)
                                            .zIndex(if (isDragging) 10f else 0f)
                                            .graphicsLayer {
                                                translationY = if (isDragging) dragYState.floatValue else yAnim.value
                                                scaleX = rowScale
                                                scaleY = rowScale
                                                shadowElevation = rowElevation.toPx()
                                                shape = dragRowShape
                                                clip = isDragging
                                            }
                                            .background(
                                                if (isDragging) ext.pillTrack else Color.Transparent,
                                                dragRowShape
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(end = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Visual `≡` handle (touch handled by stationary parent Box)
                                            Box(
                                                modifier = Modifier
                                                    .width(dragHandleWidthDp)
                                                    .fillMaxHeight(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DragHandle,
                                                    contentDescription = "拖动排序",
                                                    tint = if (isDragging) ext.iconAccent else ext.textSecondary.copy(alpha = 0.65f),
                                                    modifier = Modifier.size(21.dp)
                                                )
                                            }

                                            HomeSectionColorBadge(section = section)
                                            Spacer(Modifier.width(12.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = section.label,
                                                    color = ext.textPrimary,
                                                    fontSize = 15.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = "$count 项",
                                                    color = ext.textSecondary,
                                                    fontSize = 11.5.sp
                                                )
                                            }

                                            // Generous 48dp hit target wrapping the Red Minus Circle `⊖`
                                            Box(
                                                modifier = Modifier
                                                    .width(48.dp)
                                                    .fillMaxHeight()
                                                    .clickable {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        draftVisible.remove(section)
                                                        if (section !in draftHidden) {
                                                            draftHidden.add(section)
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(27.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFFE53935))
                                                        .border(1.3.dp, Color.White.copy(alpha = 0.90f), CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Remove,
                                                        contentDescription = "隐藏${section.label}",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (visualIndex < draftVisible.lastIndex && !isDragging) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = ext.hairline,
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .padding(start = 100.dp, end = 16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Card: Hidden / Available Categories (Icon + Name + Green `⊕`)
            AnimatedVisibility(
                visible = draftHidden.isNotEmpty(),
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(140)) + shrinkVertically(spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMediumLow))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "更多分类",
                        color = ext.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 6.dp, top = 2.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ext.card,
                        border = BorderStroke(0.8.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            draftHidden.forEachIndexed { idx, section ->
                                key(section) {
                                    val count = sectionCounts[section] ?: 0
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(rowHeightDp)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val appendIdx = draftVisible.size
                                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                    rowYAnimatables[section]?.snapTo(appendIdx * rowHeightPx)
                                                }
                                                draftHidden.remove(section)
                                                if (section !in draftVisible) {
                                                    draftVisible.add(section)
                                                }
                                            }
                                            .padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        HomeSectionColorBadge(section = section)
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = section.label,
                                                color = ext.textPrimary,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = "$count 项",
                                                color = ext.textSecondary,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                        // Reference Green Plus Circle `⊕`
                                        Box(
                                            modifier = Modifier
                                                .size(27.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF22C55E))
                                                .border(1.3.dp, Color.White.copy(alpha = 0.90f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "显示${section.label}",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    if (idx < draftHidden.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = ext.hairline,
                                            modifier = Modifier.padding(start = 62.dp, end = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            Text(
                text = "分类内默认排序",
                color = ext.textSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 6.dp)
            )
            LumoSegmentedBar(
                options = LibrarySortMode.entries.map { it.label },
                selectedIndex = LibrarySortMode.entries.indexOf(draftSortMode).coerceAtLeast(0),
                onSelect = { idx ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    draftSortMode = LibrarySortMode.entries[idx]
                }
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

private val HomeSectionBadgeBrushes: Map<HomeSectionId, Brush> = mapOf(
    HomeSectionId.CONTINUE_WATCHING to Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF5B21B6))),
    HomeSectionId.MOVIES to Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFDC2626))),
    HomeSectionId.SERIES to Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))),
    HomeSectionId.ANIME to Brush.linearGradient(listOf(Color(0xFFEC4899), Color(0xFFBE185D))),
    HomeSectionId.WATCHED to Brush.linearGradient(listOf(Color(0xFF10B981), Color(0xFF059669))),
    HomeSectionId.UNWATCHED to Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFD97706))),
    HomeSectionId.OTHER to Brush.linearGradient(listOf(Color(0xFF64748B), Color(0xFF475569)))
)

@Composable
private fun HomeSectionColorBadge(section: HomeSectionId) {
    val brush = HomeSectionBadgeBrushes[section]
        ?: HomeSectionBadgeBrushes.getValue(HomeSectionId.OTHER)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(brush),
        contentAlignment = Alignment.Center
    ) {
        when (section) {
            HomeSectionId.CONTINUE_WATCHING -> Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            HomeSectionId.WATCHED -> Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(19.dp)
            )
            else -> {
                val iconType = when (section) {
                    HomeSectionId.MOVIES -> LumoIconType.MOVIE_FILM
                    HomeSectionId.SERIES -> LumoIconType.TV_SERIES
                    HomeSectionId.ANIME -> LumoIconType.ANIME_SPARK
                    HomeSectionId.UNWATCHED -> LumoIconType.HISTORY_CLOCK
                    else -> LumoIconType.OTHER_GRID
                }
                LumoOutlineIcon(
                    type = iconType,
                    tint = Color.White,
                    size = 18.dp,
                    strokeWidth = 1.7.dp
                )
            }
        }
    }
}

@Composable
private fun HomeScanProgressBanner(
    scanStatus: ScanStatus,
    fgPrimary: Color,
    fgSecondary: Color,
    isLightAmbient: Boolean,
    hPadding: Dp,
    onCancelScan: () -> Unit
) {
    val bg = if (isLightAmbient) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.12f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = hPadding)
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "正在扫描「${scanStatus.sourceName}」",
                color = fgPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (scanStatus.totalDiscovered > 0 && scanStatus.scannedFiles > 0) {
                Text(
                    text = "${scanStatus.scannedFiles}/${scanStatus.totalDiscovered}",
                    color = LumoLavenderAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
            Text(
                text = "取消",
                color = fgSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onCancelScan)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        if (scanStatus.currentFile.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = scanStatus.currentFile,
                color = fgSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        if (scanStatus.totalDiscovered > 0 && scanStatus.scannedFiles > 0) {
            LinearProgressIndicator(
                progress = { scanStatus.scannedFiles.toFloat() / scanStatus.totalDiscovered.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                color = LumoLavenderAccent,
                trackColor = fgPrimary.copy(alpha = 0.16f)
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                color = LumoLavenderAccent,
                trackColor = fgPrimary.copy(alpha = 0.16f)
            )
        }
    }
}

@Composable
private fun HomeScanErrorBanner(
    scanStatus: ScanStatus,
    fgPrimary: Color,
    fgSecondary: Color,
    hPadding: Dp,
    onOpenSources: () -> Unit,
    onDismissScanError: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = hPadding)
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.20f))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "扫描「${scanStatus.sourceName}」未完成",
                color = fgPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "前往来源",
                color = LumoLavenderAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        onDismissScanError()
                        onOpenSources()
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "关闭",
                color = fgSecondary,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDismissScanError)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = scanStatus.lastError.orEmpty(),
            color = fgSecondary,
            fontSize = 12.sp
        )
    }
}

private fun sortItems(items: List<MediaItemEntity>, mode: LibrarySortMode): List<MediaItemEntity> = when (mode) {
    LibrarySortMode.RECENT_ADDED -> items.sortedByDescending { it.addedAt }
    LibrarySortMode.TITLE_ASC -> items.sortedBy { it.sortTitle.ifBlank { it.title }.lowercase() }
    LibrarySortMode.RATING_DESC -> items.sortedByDescending { it.rating ?: 0f }
}
