package io.github.cinevault.player.ui.components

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.scraper.ScanStatus
import io.github.cinevault.player.data.scraper.TmdbCandidate
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import kotlinx.coroutines.launch

/**
 * Functional Media Console opened by tapping the top-left `// Lumo` logo on Home.
 * Provides:
 * 1. Manual File Scanning (all sources, per-source scan, deep re-classify & ghost cleanup, quick mount)
 * 2. Poster Search & Match (1-tap batch fill missing posters + visual poster picker for any movie/series)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LumoMediaConsoleSheet(
    sources: List<MediaSourceEntity>,
    allItems: List<MediaItemEntity>,
    scanStatus: ScanStatus,
    onDismiss: () -> Unit,
    onScanAll: () -> Unit,
    onDeepRebuildAll: () -> Unit,
    onScanSource: (MediaSourceEntity) -> Unit,
    onCancelScan: () -> Unit,
    onPickSafDirectory: () -> Unit,
    onOpenSourcesPage: () -> Unit,
    onAutoFillPosters: (forceAll: Boolean) -> Unit,
    onToggleItemType: suspend (String) -> MediaItemEntity?,
    onSearchPosters: suspend (String) -> List<TmdbCandidate>,
    onApplyPosterMatch: suspend (itemId: String, tmdbId: Int, mediaType: MediaType, queryHint: String) -> Result<MediaItemEntity>
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = 扫描文件, 1 = 搜索海报

    val missingPosterCount = remember(allItems) {
        allItems.count { it.posterUrl.isNullOrBlank() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ext.card,
        contentColor = ext.textPrimary,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 660.dp)
                .padding(horizontal = 20.dp)
        ) {
            // Header + Segmented Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LumoBrandLogo(textSizeSp = 19f, modifier = Modifier.weight(1f))
                LumoInlineSegmentedPill(
                    options = listOf("扫描文件", "搜索海报"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }

            Spacer(Modifier.height(14.dp))

            // Live scan / poster batch progress banner inside console
            if (scanStatus.isScanning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ext.pillTrack)
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "正在执行：${scanStatus.sourceName}",
                            color = ext.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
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
                            text = "停止",
                            color = ext.textSecondary,
                            fontSize = 12.sp,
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

            if (selectedTab == 0) {
                ScanFilesTabContent(
                    sources = sources,
                    totalItems = allItems.size,
                    isScanning = scanStatus.isScanning,
                    onScanAll = onScanAll,
                    onDeepRebuildAll = onDeepRebuildAll,
                    onScanSource = onScanSource,
                    onPickSafDirectory = {
                        onDismiss()
                        onPickSafDirectory()
                    },
                    onOpenSourcesPage = {
                        onDismiss()
                        onOpenSourcesPage()
                    }
                )
            } else {
                PosterSearchTabContent(
                    allItems = allItems,
                    missingPosterCount = missingPosterCount,
                    isScanning = scanStatus.isScanning,
                    onAutoFillPosters = onAutoFillPosters,
                    onToggleItemType = { id -> scope.launch { onToggleItemType(id) } },
                    onSearchPosters = onSearchPosters,
                    onApplyPosterMatch = onApplyPosterMatch
                )
            }
        }
    }
}

@Composable
private fun ScanFilesTabContent(
    sources: List<MediaSourceEntity>,
    totalItems: Int,
    isScanning: Boolean,
    onScanAll: () -> Unit,
    onDeepRebuildAll: () -> Unit,
    onScanSource: (MediaSourceEntity) -> Unit,
    onPickSafDirectory: () -> Unit,
    onOpenSourcesPage: () -> Unit
) {
    val ext = LocalCineVaultColors.current

    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { if (!isScanning) onScanAll() },
                    shape = RoundedCornerShape(12.dp),
                    color = ext.accent,
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("扫描全部来源", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Surface(
                    onClick = { if (!isScanning) onDeepRebuildAll() },
                    shape = RoundedCornerShape(12.dp),
                    color = ext.tintedBg,
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text("深度整理与去重", color = ext.iconAccent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            Text(
                text = "已挂载来源（${sources.size} 个 · 片库共 $totalItems 部）",
                color = ext.textSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (sources.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.pillTrack,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("暂未挂载任何存储目录或网盘源", color = ext.textSecondary, fontSize = 13.sp)
                        LumoPrimaryCapsuleButton(text = "选择本地 / U盘目录", onClick = onPickSafDirectory)
                    }
                }
            }
        } else {
            items(sources, key = { it.id }) { src ->
                val sType = SourceType.fromString(src.type)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.pillTrack,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = src.name,
                                color = ext.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${sType.label} · ${src.itemCount} 个视频",
                                color = ext.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Surface(
                            onClick = { if (!isScanning) onScanSource(src) },
                            shape = CircleShape,
                            color = ext.tintedBg
                        ) {
                            Text(
                                text = "扫描",
                                color = ext.iconAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onPickSafDirectory,
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("+ 添加本地 / U盘目录", color = ext.textPrimary, fontSize = 12.5.sp)
                    }
                }
                Surface(
                    onClick = onOpenSourcesPage,
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("管理 SMB / WebDAV 来源", color = ext.textPrimary, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterSearchTabContent(
    allItems: List<MediaItemEntity>,
    missingPosterCount: Int,
    isScanning: Boolean,
    onAutoFillPosters: (Boolean) -> Unit,
    onToggleItemType: (String) -> Unit,
    onSearchPosters: suspend (String) -> List<TmdbCandidate>,
    onApplyPosterMatch: suspend (String, Int, MediaType, String) -> Result<MediaItemEntity>
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    // Sort items without posters first so user can fix missing/unmatched items immediately
    val sortedItems = remember(allItems) {
        allItems.sortedWith(
            compareBy<MediaItemEntity> { !it.posterUrl.isNullOrBlank() }
                .thenByDescending { it.updatedAt }
        )
    }

    var selectedItemId by remember(sortedItems.firstOrNull()?.id) {
        mutableStateOf(sortedItems.firstOrNull()?.id)
    }
    val selectedItem = remember(allItems, selectedItemId) {
        allItems.firstOrNull { it.id == selectedItemId } ?: sortedItems.firstOrNull()
    }

    var searchQuery by remember(selectedItem?.id) {
        mutableStateOf(selectedItem?.title.orEmpty())
    }
    var searching by remember { mutableStateOf(false) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<TmdbCandidate>>(emptyList()) }

    fun triggerPosterSearch(q: String) {
        if (q.isBlank() || searching) return
        scope.launch {
            searching = true
            feedbackMsg = null
            candidates = onSearchPosters(q.trim())
            if (candidates.isEmpty()) {
                feedbackMsg = "未搜到相关海报，可精简关键词（如去掉集数或副标题）再试"
            }
            searching = false
        }
    }

    LaunchedEffect(selectedItem?.id) {
        val initial = selectedItem?.title?.trim().orEmpty()
        if (initial.isNotEmpty()) {
            searchQuery = initial
            candidates = onSearchPosters(initial)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // 1. Batch Poster Auto-Fill Row
        Surface(
            onClick = {
                if (!isScanning) {
                    onAutoFillPosters(missingPosterCount == 0)
                }
            },
            shape = RoundedCornerShape(12.dp),
            color = ext.tintedBg,
            modifier = Modifier.fillMaxWidth().height(42.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = ext.iconAccent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (missingPosterCount > 0) {
                        "一键自动搜索补全缺失海报（待补全 $missingPosterCount 部）"
                    } else {
                        "重新在线刷新全库海报（共 ${allItems.size} 部）"
                    },
                    color = ext.iconAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        if (allItems.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("片库为空，请先在「扫描文件」页添加并扫描视频", color = ext.textSecondary, fontSize = 13.sp)
            }
            return
        }

        // 2. Horizontal Selector of Library Items (missing-poster items appear first)
        Text(
            text = "选择要换海报或改分类的影片：",
            color = ext.textSecondary,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(6.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(sortedItems, key = { it.id }) { item ->
                val isSelected = item.id == selectedItem?.id
                val lacksPoster = item.posterUrl.isNullOrBlank()
                Surface(
                    onClick = { selectedItemId = item.id },
                    shape = CircleShape,
                    color = if (isSelected) ext.accent else ext.pillTrack,
                    border = if (lacksPoster && !isSelected) BorderStroke(1.dp, ext.iconAccent.copy(alpha = 0.5f)) else null
                ) {
                    Text(
                        text = item.title,
                        color = if (isSelected) Color.White else ext.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .width(128.dp)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 3. Selected Item Quick Type Switch + Poster Search Input
        if (selectedItem != null) {
            val curIsSeries = selectedItem.mediaType == MediaType.SERIES.name
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("输入电影 / 剧集名称搜海报", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = { triggerPosterSearch(searchQuery) },
                    shape = RoundedCornerShape(10.dp),
                    color = ext.accent,
                    modifier = Modifier.height(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text(if (searching) "…" else "搜索", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    onClick = {
                        onToggleItemType(selectedItem.id)
                        feedbackMsg = "已切换为「${if (curIsSeries) "电影" else "电视剧"}」"
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = ext.pillTrack,
                    modifier = Modifier.height(52.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = "切换类型", tint = ext.iconAccent, modifier = Modifier.size(16.dp))
                        Text(if (curIsSeries) "电视剧" else "电影", color = ext.textPrimary, fontSize = 10.5.sp)
                    }
                }
            }
        }

        feedbackMsg?.let { msg ->
            Spacer(Modifier.height(6.dp))
            Text(msg, color = ext.iconAccent, fontSize = 12.sp)
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)
        Spacer(Modifier.height(10.dp))

        // 4. Visual 3-Column 2:3 Poster Candidate Grid (tap any poster to apply!)
        if (searching) {
            Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ext.accent, modifier = Modifier.size(28.dp))
            }
        } else if (candidates.isNotEmpty() && selectedItem != null) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxWidth().height(260.dp)
            ) {
                items(candidates, key = { "${it.tmdbId}_${it.title}" }) { cand ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                scope.launch {
                                    searching = true
                                    val res = onApplyPosterMatch(
                                        selectedItem.id,
                                        cand.tmdbId,
                                        cand.mediaType,
                                        searchQuery
                                    )
                                    searching = false
                                    res.onSuccess {
                                        feedbackMsg = "已应用《${cand.title}》海报与资料"
                                    }.onFailure {
                                        feedbackMsg = "应用失败：${it.message}"
                                    }
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(0.6.dp, ext.cardBorder, RoundedCornerShape(8.dp))
                        ) {
                            CinemaArtwork(
                                imageUrl = cand.posterUrl,
                                title = cand.title,
                                modifier = Modifier.fillMaxSize()
                            )
                            val tag = listOfNotNull(
                                cand.mediaType.label,
                                cand.rating?.takeIf { it > 0f }?.let { "%.1f".format(it) }
                            ).joinToString(" ")
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                        )
                                    )
                                    .padding(horizontal = 5.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = tag,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.align(Alignment.BottomEnd)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = cand.title,
                            color = ext.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = cand.year?.toString() ?: "未知年份",
                            color = ext.textSecondary,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }
    }
}
