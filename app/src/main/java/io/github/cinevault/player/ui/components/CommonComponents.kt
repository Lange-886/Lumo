package io.github.cinevault.player.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.github.cinevault.player.CineVaultApp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.ContinueWatchingItem
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.sanitizeStillUrl
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import kotlinx.coroutines.delay

/**
 * Loads official/local posters with instant local video frame fallback so cards never sit blank
 * even on slow cellular networks or offline USB drives.
 */
@Composable
fun CinemaArtwork(
    imageUrl: String?,
    title: String,
    fallbackFile: MediaFileEntity? = null,
    fallbackImageUrl: String? = null,
    preferEmbeddedCover: Boolean = false,
    isSeries: Boolean = false,
    showFallbackText: Boolean = false,
    variantOverride: Int? = null,
    contentAlignment: Alignment = Alignment.Center,
    fallbackAlignment: Alignment = Alignment.TopCenter,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    val thumbnailer = remember(context) {
        (context.applicationContext as? CineVaultApp)?.container?.videoThumbnailer
    }

    val cleanPrimaryUrl = remember(imageUrl) { sanitizeStillUrl(imageUrl) }
    val cleanFallbackUrl = remember(fallbackImageUrl) { sanitizeStillUrl(fallbackImageUrl) }

    var primaryLoaded by remember(cleanPrimaryUrl) { mutableStateOf(false) }
    var primaryFailed by remember(cleanPrimaryUrl) { mutableStateOf(false) }
    var fallbackLoaded by remember(cleanFallbackUrl) { mutableStateOf(false) }

    var localFrameUri by remember(fallbackFile?.id, fallbackFile?.stillUrl, preferEmbeddedCover) {
        mutableStateOf(
            sanitizeStillUrl(fallbackFile?.stillUrl)
                ?: fallbackFile?.id?.let { thumbnailer?.getCachedFrameUri(it) }
        )
    }

    LaunchedEffect(cleanPrimaryUrl, primaryLoaded, primaryFailed, fallbackFile?.id, preferEmbeddedCover) {
        if (fallbackFile == null || thumbnailer == null || !localFrameUri.isNullOrBlank()) return@LaunchedEffect
        if (!cleanPrimaryUrl.isNullOrBlank() && !primaryFailed) {
            // Give fast domestic poster CDN 550ms head start; if still downloading, extract local video frame underneath!
            delay(550L)
            if (primaryLoaded) return@LaunchedEffect
        }
        localFrameUri = thumbnailer.getOrExtractFrameUri(fallbackFile, preferEmbeddedCover)
    }

    var frameLoaded by remember(localFrameUri) { mutableStateOf(false) }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(ext.pillTrack, ext.card))
        ),
        contentAlignment = Alignment.Center
    ) {
        if (!primaryLoaded && !frameLoaded && !fallbackLoaded) {
            LumoOutlineIcon(
                type = if (isSeries) LumoIconType.TV_SERIES else LumoIconType.MOVIE_FILM,
                tint = ext.textSecondary.copy(alpha = 0.24f),
                size = 24.dp,
                strokeWidth = 1.5.dp
            )
        }

        // Layer 0: Fallback poster artwork (e.g. show poster for episode cards / continue hero when no 16:9 frame exists)
        if (!primaryLoaded && !frameLoaded && !cleanFallbackUrl.isNullOrBlank() && cleanFallbackUrl != cleanPrimaryUrl) {
            AsyncImage(
                model = cleanFallbackUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                alignment = fallbackAlignment,
                onSuccess = { fallbackLoaded = true },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Layer 1: Local verified non-black video frame / embedded cover fallback
        if (!primaryLoaded && !localFrameUri.isNullOrBlank()) {
            AsyncImage(
                model = localFrameUri,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                alignment = contentAlignment,
                onSuccess = { frameLoaded = true },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Layer 2: Official / Local High-Res Poster or Episode Still (seamless top layer)
        if (!cleanPrimaryUrl.isNullOrBlank() && !primaryFailed) {
            AsyncImage(
                model = cleanPrimaryUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                alignment = contentAlignment,
                onSuccess = { primaryLoaded = true },
                onError = {
                    primaryLoaded = false
                    primaryFailed = true
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * VidHub-inspired 2:3 Cinema Poster Wall Card:
 * - Crisp 2:3 rounded-10dp poster with subtle top-right episode count pill for TV series
 * - Bottom-right smooth gradient scrim + gold star score (`★ 8.3`) or spec badge (`4K`)
 * - Optional playback progress bar along the bottom edge
 * - Clean 1-line title + release date / episode subtitle below
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LumoPosterWallCard(
    item: MediaItemEntity,
    fallbackFile: MediaFileEntity?,
    subtitleText: String,
    badgeText: String? = null,
    episodeCountBadge: String? = null,
    progressFraction: Float = 0f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val isSeries = !episodeCountBadge.isNullOrBlank() || item.mediaType == MediaType.SERIES.name
    val scoreLabel = item.rating?.takeIf { it > 0f }?.let { "%.1f".format(it) }
    val bottomRightText = scoreLabel ?: badgeText

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .border(0.6.dp, ext.cardBorder.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
        ) {
            CinemaArtwork(
                imageUrl = item.posterUrl ?: item.backdropUrl,
                title = item.title,
                fallbackFile = fallbackFile,
                preferEmbeddedCover = true,
                isSeries = isSeries,
                modifier = Modifier.fillMaxSize()
            )

            if (!episodeCountBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 6.5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = episodeCountBadge,
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            if (!bottomRightText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(38.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 7.dp, vertical = if (progressFraction > 0.02f) 7.dp else 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (scoreLabel != null) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFC107),
                            modifier = Modifier.size(11.5.dp)
                        )
                    }
                    Text(
                        text = bottomRightText,
                        color = Color.White.copy(alpha = 0.96f),
                        fontSize = if (scoreLabel != null) 11.5.sp else 10.sp,
                        lineHeight = 13.sp,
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
                            .background(ext.progressFill)
                    )
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            text = item.title,
            color = ext.textPrimary,
            fontSize = 13.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitleText.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitleText,
                color = ext.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SpecBadge(
    text: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val bg = if (highlighted) ext.tintedBg else ext.pillTrack
    val fg = if (highlighted) ext.iconAccent else ext.textSecondary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
fun LumoLandscapeMediaCard(
    item: MediaItemEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallbackFile: MediaFileEntity? = null,
    cardWidth: Dp? = null,
    variantOverride: Int? = null
) {
    val ext = LocalCineVaultColors.current
    Column(
        modifier = modifier
            .then(if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth())
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .border(0.6.dp, ext.cardBorder.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
        ) {
            CinemaArtwork(
                imageUrl = item.backdropUrl ?: item.posterUrl,
                title = item.title,
                fallbackFile = fallbackFile,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = item.title,
            color = ext.textPrimary,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val sub = item.year?.toString()
            ?: item.genres.split(" / ").firstOrNull()?.takeIf { it.isNotBlank() }
            ?: ""
        if (sub.isNotBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = sub,
                color = ext.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PosterCard(
    item: MediaItemEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp? = null
) {
    LumoLandscapeMediaCard(item = item, onClick = onClick, modifier = modifier, cardWidth = cardWidth)
}

@Composable
fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    onPlayClick: () -> Unit,
    onDetailClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallbackFile: MediaFileEntity? = null,
    cardWidth: Dp? = null
) {
    val ext = LocalCineVaultColors.current
    Column(
        modifier = modifier
            .then(if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth())
            .clickable(onClick = onPlayClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
        ) {
            CinemaArtwork(
                imageUrl = item.backdropUrl ?: item.posterUrl,
                title = item.title,
                fallbackFile = fallbackFile,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.5.dp)
                    .align(Alignment.BottomCenter)
                    .background(ext.pillTrack.copy(alpha = 0.85f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(item.progressFraction.coerceIn(0.04f, 1f))
                        .fillMaxHeight()
                        .background(ext.progressFill)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(modifier = Modifier.clickable(onClick = onDetailClick)) {
            Text(
                text = item.title,
                color = ext.textPrimary,
                fontSize = 14.5.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = formatRemainingTime(item.remainingMs),
                color = ext.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun formatRemainingTime(remainingMs: Long): String {
    if (remainingMs <= 0L) return "即将看完"
    val totalMin = ((remainingMs + 30_000L) / 60_000L).coerceAtLeast(1L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return when {
        h > 0L && m > 0L -> "剩余 $h 小时 $m 分"
        h > 0L -> "剩余 $h 小时"
        else -> "剩余 $m 分钟"
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "-"
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> "%.2f GB".format(bytes / gb)
        bytes >= mb -> "%.1f MB".format(bytes / mb)
        bytes >= kb -> "%.0f KB".format(bytes / kb)
        else -> "$bytes B"
    }
}
