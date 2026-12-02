package io.github.cinevault.player.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.ContinueWatchingItem
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.scraper.ScanStatus
import io.github.cinevault.player.player.formatDuration
import io.github.cinevault.player.ui.components.BrandGlowMark
import io.github.cinevault.player.ui.components.CinemaArtwork
import io.github.cinevault.player.ui.components.LumoBrandLogo
import io.github.cinevault.player.ui.components.LumoIconType
import io.github.cinevault.player.ui.components.LumoOutlineIcon
import io.github.cinevault.player.ui.components.LumoPosterWallCard
import io.github.cinevault.player.ui.components.LumoPrimaryCapsuleButton
import io.github.cinevault.player.ui.components.LumoUnderlineTabSpec
import io.github.cinevault.player.ui.components.LumoUnderlineTabs
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import io.github.cinevault.player.ui.theme.LumoHeroPlayBg
import io.github.cinevault.player.ui.theme.LumoHeroPlayIcon
import io.github.cinevault.player.ui.theme.LumoLavenderAccent

enum class LibraryCategoryTab(val label: String, val mediaType: MediaType) {
    MOVIES("电影", MediaType.MOVIE),
    SERIES("电视剧", MediaType.SERIES),
    ANIME("动漫", MediaType.ANIME),
    OTHER("其他", MediaType.OTHER)
}

private enum class LibrarySortMode(val label: String) {
    RECENT_ADDED("最近添加"),
    TITLE_ASC("按名称"),
    RATING_DESC("按评分")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    isTablet: Boolean,
    selectedCategory: LibraryCategoryTab,
    onSelectCategory: (LibraryCategoryTab) -> Unit,
    allItems: List<MediaItemEntity>,
    filesByItemId: Map<String, List<MediaFileEntity>>,
    continueWatching: List<ContinueWatchingItem>,
    scanStatus: ScanStatus,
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
    var sortMode by remember { mutableStateOf(LibrarySortMode.RECENT_ADDED) }

    val groupedByCategory = remember(allItems, filesByItemId) {
        allItems.groupBy { item ->
            MediaCategoryClassifier.resolveCategory(item, filesByItemId[item.id].orEmpty())
        }
    }
    val movies = remember(groupedByCategory, sortMode) {
        sortItems(groupedByCategory[MediaType.MOVIE].orEmpty(), sortMode)
    }
    val series = remember(groupedByCategory, sortMode) {
        sortItems(groupedByCategory[MediaType.SERIES].orEmpty(), sortMode)
    }
    val anime = remember(groupedByCategory, sortMode) {
        sortItems(groupedByCategory[MediaType.ANIME].orEmpty(), sortMode)
    }
    val others = remember(groupedByCategory, sortMode) {
        sortItems(groupedByCategory[MediaType.OTHER].orEmpty(), sortMode)
    }
    val activeList = when (selectedCategory) {
        LibraryCategoryTab.MOVIES -> movies
        LibraryCategoryTab.SERIES -> series
        LibraryCategoryTab.ANIME -> anime
        LibraryCategoryTab.OTHER -> others
    }

    val continueByItemId = remember(continueWatching) {
        continueWatching.associateBy { it.mediaItemId }
    }
    val heroContinue = continueWatching.firstOrNull()
    val heroFallbackItem = remember(allItems) { allItems.maxByOrNull { it.addedAt } }
    val heroFallbackFile = remember(heroContinue, heroFallbackItem, filesByItemId) {
        if (heroContinue != null) {
            filesByItemId[heroContinue.mediaItemId]?.firstOrNull { it.id == heroContinue.fileId }
                ?: filesByItemId[heroContinue.mediaItemId]?.firstOrNull()
        } else if (heroFallbackItem != null) {
            filesByItemId[heroFallbackItem.id]?.firstOrNull()
        } else {
            null
        }
    }

    val hPadding = if (isTablet) 28.dp else 18.dp

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val contentMaxWidth = if (isTablet) 1040.dp else maxWidth
        val gridCols = if (isTablet) {
            (contentMaxWidth / 152.dp).toInt().coerceIn(4, 6)
        } else if (maxWidth >= 460.dp) {
            4
        } else {
            3
        }
        val hSpacing = if (isTablet) 16.dp else 12.dp

        LazyVerticalGrid(
            columns = GridCells.Fixed(gridCols),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.spacedBy(hSpacing),
            contentPadding = PaddingValues(
                start = hPadding,
                end = hPadding,
                top = if (isTablet) 20.dp else 12.dp,
                bottom = if (isTablet) 36.dp else 104.dp
            )
        ) {
            // 1. Top Bar
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (!isTablet) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            LumoBrandLogo(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onOpenLumoConsole),
                                textSizeSp = 21f
                            )
                        }
                        if (allItems.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onOpenSearch),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "搜索",
                                    tint = ext.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedCategory.label,
                            color = ext.textPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenSearch),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "搜索",
                                tint = ext.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // 2. Live Scanning / Error Banner
            if (scanStatus.isScanning) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ext.pillTrack)
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "正在扫描「${scanStatus.sourceName}」",
                                color = ext.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (scanStatus.totalDiscovered > 0 && scanStatus.scannedFiles > 0) {
                                Text(
                                    text = "${scanStatus.scannedFiles}/${scanStatus.totalDiscovered}",
                                    color = ext.iconAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                            }
                            Text(
                                text = "取消",
                                color = ext.textSecondary,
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
                                color = ext.textSecondary,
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
                                color = ext.accent,
                                trackColor = ext.hairline
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                color = ext.accent,
                                trackColor = ext.hairline
                            )
                        }
                    }
                }
            } else if (!scanStatus.lastError.isNullOrBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "扫描「${scanStatus.sourceName}」未完成",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "前往来源",
                                color = ext.iconAccent,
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
                                color = ext.textSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onDismissScanError)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = scanStatus.lastError,
                            color = ext.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if (allItems.isEmpty() && !scanStatus.isScanning) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BrandGlowMark(size = 82.dp)
                        Text(
                            text = "还没有视频内容",
                            color = ext.textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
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
                        Spacer(Modifier.height(8.dp))
                        LumoPrimaryCapsuleButton(
                            text = "添加视频来源",
                            onClick = onOpenSources,
                            horizontalPadding = 24.dp,
                            verticalPadding = 11.dp
                        )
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
            } else {
                // 3. Continue Watching 16:9 Hero Card (prefers 16:9 backdrop or real 16:9 video frame so heads aren't cropped!)
                if (heroContinue != null || heroFallbackItem != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            LumoContinueHeroCard(
                                continueItem = heroContinue,
                                fallbackItem = heroFallbackItem,
                                fallbackFile = heroFallbackFile,
                                isTablet = isTablet,
                                onPlay = {
                                    if (heroContinue != null) {
                                        onResumeFile(heroContinue.fileId, heroContinue.mediaItemId)
                                    } else if (heroFallbackItem != null) {
                                        onPlayItem(heroFallbackItem)
                                    }
                                },
                                onOpenDetail = {
                                    val targetId = heroContinue?.mediaItemId ?: heroFallbackItem?.id
                                    if (targetId != null) onOpenDetail(targetId)
                                }
                            )
                            Spacer(Modifier.height(18.dp))
                        }
                    }
                }

                // 4. Category Underlined Tabs + Sort Trigger
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val sortTrailing: @Composable () -> Unit = {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    val entries = LibrarySortMode.entries
                                    sortMode = entries[(entries.indexOf(sortMode) + 1) % entries.size]
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = sortMode.label,
                                color = ext.textSecondary,
                                fontSize = 12.5.sp
                            )
                            LumoOutlineIcon(
                                type = LumoIconType.SORT_DESC,
                                tint = ext.textSecondary,
                                size = 14.dp,
                                strokeWidth = 1.4.dp
                            )
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                        if (!isTablet) {
                            LumoUnderlineTabs(
                                tabs = listOf(
                                    LumoUnderlineTabSpec(LibraryCategoryTab.MOVIES.name, "电影", movies.size),
                                    LumoUnderlineTabSpec(LibraryCategoryTab.SERIES.name, "电视剧", series.size),
                                    LumoUnderlineTabSpec(LibraryCategoryTab.ANIME.name, "动漫", anime.size),
                                    LumoUnderlineTabSpec(LibraryCategoryTab.OTHER.name, "其他", others.size)
                                ),
                                selectedId = selectedCategory.name,
                                onSelect = { onSelectCategory(LibraryCategoryTab.valueOf(it)) },
                                trailing = sortTrailing
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "共 ${activeList.size} 部",
                                    color = ext.textSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                sortTrailing()
                            }
                            HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)
                        }
                    }
                }

                // 5. 2:3 Cinema Poster Wall Grid
                if (activeList.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无${selectedCategory.label}，可切换上方分类或在「来源」中添加",
                                color = ext.textSecondary,
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(activeList, key = { it.id }) { item ->
                        val rawFiles = filesByItemId[item.id].orEmpty()
                        val itemFiles = remember(rawFiles) {
                            rawFiles.filter { !it.fileName.startsWith(".") && (it.fileKind == "STRM" || it.fileSize == 0L || it.fileSize >= 131_072L) }
                                .distinctBy { "${it.seasonNumber ?: 1}|${it.episodeNumber ?: 0}|${it.fileName.lowercase()}|${it.fileSize}" }
                        }
                        val firstFile = itemFiles.firstOrNull { (it.seasonNumber ?: 1) > 0 } ?: itemFiles.firstOrNull()
                        val isSeries = remember(item, itemFiles) {
                            MediaCategoryClassifier.isEpisodic(item, itemFiles)
                        }

                        val mainEps = remember(itemFiles) {
                            itemFiles.count { (it.seasonNumber ?: 1) > 0 }.takeIf { it > 0 } ?: itemFiles.size.coerceAtLeast(1)
                        }
                        val subtitleLine = remember(item, itemFiles, isSeries, mainEps, selectedCategory) {
                            val dateOrYear = item.releaseDate?.takeIf { it.isNotBlank() } ?: item.year?.toString()
                            if (isSeries) {
                                dateOrYear ?: "共 $mainEps 集"
                            } else {
                                dateOrYear
                                    ?: item.genres.split(" / ").firstOrNull().orEmpty().ifBlank { selectedCategory.label }
                            }
                        }

                        val badge = remember(item) {
                            when {
                                !item.hdrBadge.isNullOrBlank() -> item.hdrBadge
                                !item.resolutionBadge.isNullOrBlank() -> item.resolutionBadge
                                else -> null
                            }
                        }

                        val epBadge = if (isSeries) "${mainEps}集" else null
                        val itemProg = continueByItemId[item.id]?.progressFraction ?: 0f

                        LumoPosterWallCard(
                            item = item,
                            fallbackFile = firstFile,
                            subtitleText = subtitleLine,
                            badgeText = badge,
                            episodeCountBadge = epBadge,
                            progressFraction = itemProg,
                            onClick = { onOpenDetail(item.id) },
                            onLongClick = { onPlayItem(item) },
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LumoContinueHeroCard(
    continueItem: ContinueWatchingItem?,
    fallbackItem: MediaItemEntity?,
    fallbackFile: MediaFileEntity?,
    isTablet: Boolean,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val title = continueItem?.title ?: fallbackItem?.title ?: return
    // For 16:9 Hero Banner, prefer 16:9 backdrop/still or real 16:9 video frame so vertical 2:3 posters aren't cropped awkwardly
    val landscapeUrl = continueItem?.backdropUrl
        ?: fallbackFile?.stillUrl
        ?: fallbackItem?.backdropUrl
        ?: if (fallbackFile == null) (continueItem?.posterUrl ?: fallbackItem?.posterUrl) else null

    val isSeries = (continueItem?.mediaType == MediaType.SERIES) ||
        (fallbackItem?.mediaType == MediaType.SERIES.name)
    val subtitle = continueItem?.subtitle
        ?: listOfNotNull(fallbackItem?.genres?.takeIf { it.isNotBlank() }, fallbackItem?.resolutionBadge)
            .joinToString(" · ")
            .ifBlank { if (isSeries) "电视剧" else "电影" }
    val progressLabel = if (continueItem != null) {
        "上次看到 ${formatDuration(continueItem.positionMs)}"
    } else {
        "点击立即播放"
    }
    val progressFraction = continueItem?.progressFraction ?: 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isTablet) Modifier.height(226.dp)
                else Modifier.aspectRatio(16f / 9f).heightIn(max = 204.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onPlay)
    ) {
        CinemaArtwork(
            imageUrl = landscapeUrl,
            title = title,
            fallbackFile = fallbackFile,
            preferEmbeddedCover = false,
            isSeries = isSeries,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.25f),
                        0.45f to Color.Black.copy(alpha = 0.14f),
                        1f to Color.Black.copy(alpha = 0.82f)
                    )
                )
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            LumoOutlineIcon(
                type = LumoIconType.HISTORY_CLOCK,
                tint = Color.White.copy(alpha = 0.88f),
                size = 14.dp,
                strokeWidth = 1.5.dp
            )
            Text(
                text = if (continueItem != null) "继续观看" else "最近推荐",
                color = Color.White.copy(alpha = 0.90f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenDetail)
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = if (isTablet) 24.sp else 21.sp,
                        lineHeight = if (isTablet) 28.sp else 25.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = progressLabel,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.5.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Surface(
                    onClick = onPlay,
                    modifier = Modifier.height(38.dp),
                    shape = CircleShape,
                    color = Color(0xFFECEEF1)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = Color(0xFF1A1D21),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "播放",
                            color = Color(0xFF1A1D21),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (continueItem != null) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .background(LumoLavenderAccent)
                    )
                }
            }
        }
    }
}

private fun sortItems(items: List<MediaItemEntity>, mode: LibrarySortMode): List<MediaItemEntity> = when (mode) {
    LibrarySortMode.RECENT_ADDED -> items.sortedByDescending { it.addedAt }
    LibrarySortMode.TITLE_ASC -> items.sortedBy { it.sortTitle.ifBlank { it.title }.lowercase() }
    LibrarySortMode.RATING_DESC -> items.sortedByDescending { it.rating ?: 0f }
}

private fun formatRuntimeZh(minutes: Int): String {
    if (minutes <= 0) return ""
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "$h 小时 $m 分"
        h > 0 -> "$h 小时"
        else -> "$m 分钟"
    }
}
