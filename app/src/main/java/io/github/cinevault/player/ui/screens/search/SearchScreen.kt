package io.github.cinevault.player.ui.screens.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.ui.components.LumoPosterWallCard
import io.github.cinevault.player.ui.components.LumoSubpageHeader
import io.github.cinevault.player.ui.theme.LocalCineVaultColors

@Composable
fun SearchScreen(
    isTablet: Boolean,
    allItems: List<MediaItemEntity>,
    filesByItemId: Map<String, List<MediaFileEntity>> = emptyMap(),
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit
) {
    val ext = LocalCineVaultColors.current
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf<MediaType?>(null) }
    var resolutionFilter by remember { mutableStateOf<String?>(null) }
    var hdrOnly by remember { mutableStateOf(false) }

    val results = remember(allItems, filesByItemId, query, typeFilter, resolutionFilter, hdrOnly) {
        val q = query.trim().lowercase()
        allItems.filter { item ->
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                (item.originalTitle?.lowercase()?.contains(q) == true) ||
                item.genres.lowercase().contains(q) ||
                (item.overview?.lowercase()?.contains(q) == true) ||
                (item.year?.toString()?.contains(q) == true)
            val resolvedType = MediaCategoryClassifier.resolveCategory(item, filesByItemId[item.id].orEmpty())
            val matchesType = typeFilter == null || resolvedType == typeFilter
            val matchesRes = resolutionFilter == null || item.resolutionBadge.equals(resolutionFilter, ignoreCase = true)
            val matchesHdr = !hdrOnly || !item.hdrBadge.isNullOrBlank()
            matchesQuery && matchesType && matchesRes && matchesHdr
        }
    }

    val hPadding = if (isTablet) 24.dp else 18.dp
    val cols = if (isTablet) 5 else 3

    Column(modifier = Modifier.fillMaxSize()) {
        LumoSubpageHeader(title = "搜索", onBack = onBack)

        Surface(
            shape = CircleShape,
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPadding)
                .height(46.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = ext.textSecondary, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("搜索片名、原名、年份、类型…", color = ext.textSecondary, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = ext.textPrimary, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(ext.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "清除", tint = ext.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = hPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SearchPillChip("电影", typeFilter == MediaType.MOVIE) {
                    typeFilter = if (typeFilter == MediaType.MOVIE) null else MediaType.MOVIE
                }
            }
            item {
                SearchPillChip("电视剧", typeFilter == MediaType.SERIES) {
                    typeFilter = if (typeFilter == MediaType.SERIES) null else MediaType.SERIES
                }
            }
            item {
                SearchPillChip("动漫", typeFilter == MediaType.ANIME) {
                    typeFilter = if (typeFilter == MediaType.ANIME) null else MediaType.ANIME
                }
            }
            item {
                SearchPillChip("其他", typeFilter == MediaType.OTHER) {
                    typeFilter = if (typeFilter == MediaType.OTHER) null else MediaType.OTHER
                }
            }
            items(listOf("4K", "1080P", "720P")) { res ->
                SearchPillChip(res, resolutionFilter == res) {
                    resolutionFilter = if (resolutionFilter == res) null else res
                }
            }
            item { SearchPillChip("HDR", hdrOnly) { hdrOnly = !hdrOnly } }
        }

        Spacer(Modifier.height(14.dp))

        if (results.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(bottom = bottomContentPadding), contentAlignment = Alignment.Center) {
                Text(
                    text = if (allItems.isEmpty()) "暂无影片，请先添加来源" else "未找到匹配的影片",
                    color = ext.textSecondary,
                    fontSize = 13.5.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                contentPadding = PaddingValues(start = hPadding, end = hPadding, bottom = bottomContentPadding + 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(results, key = { it.id }) { item ->
                    val itemFiles = filesByItemId[item.id].orEmpty()
                    val resolvedCategory = MediaCategoryClassifier.resolveCategory(item, itemFiles)
                    val isSeries = MediaCategoryClassifier.isEpisodic(item, itemFiles)
                    val sub = if (isSeries) {
                        "全 ${itemFiles.size.coerceAtLeast(1)} 集"
                    } else {
                        item.year?.toString() ?: item.resolutionBadge ?: resolvedCategory.label
                    }
                    val badge = when {
                        item.rating != null && item.rating > 0f -> "★ ${"%.1f".format(item.rating)}"
                        !item.resolutionBadge.isNullOrBlank() -> item.resolutionBadge
                        else -> null
                    }
                    LumoPosterWallCard(
                        item = item,
                        fallbackFile = itemFiles.firstOrNull(),
                        subtitleText = sub,
                        badgeText = badge,
                        onClick = { onOpenDetail(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Surface(
        shape = CircleShape,
        color = if (selected) ext.accent else ext.pillTrack,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else ext.textSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
