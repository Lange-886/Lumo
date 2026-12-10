package io.github.cinevault.player.ui.screens.detail

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.cinevault.player.CineVaultApp
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.PlaybackProgressEntity
import io.github.cinevault.player.data.model.CastMember
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.DetailedVideoParams
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.scraper.MediaFilenameParser
import io.github.cinevault.player.data.scraper.TmdbCandidate
import io.github.cinevault.player.data.scraper.TmdbEpisodeInfo
import io.github.cinevault.player.data.scraper.TmdbSeasonSummary
import io.github.cinevault.player.data.scraper.VideoTechInspector
import io.github.cinevault.player.data.scraper.sanitizeStillUrl
import io.github.cinevault.player.player.ActiveEngineType
import io.github.cinevault.player.player.formatDuration
import io.github.cinevault.player.ui.components.CinemaArtwork
import io.github.cinevault.player.ui.components.LumoIconType
import io.github.cinevault.player.ui.components.LumoOutlineIcon
import io.github.cinevault.player.ui.components.LumoRadioPickerDialog
import io.github.cinevault.player.ui.components.formatFileSize
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal data class AmbientPaletteResult(
    val ambientColor: Color,
    val isLightTop: Boolean
)

/**
 * VidHub-grade Immersive Full-Bleed Poster Detail & Episode Selection Screen:
 * - Edge-to-edge unblurred HD poster starting behind the system status bar
 * - Dynamic dominant-color ambient canvas extraction (warm taupe / obsidian black / twilight indigo / soft celadon mist)
 *   with automatic dark/light foreground contrast switching
 * - Off-white full-width capsule Play CTA + borderless 3-icon row (Favorite / Quick Manage / Watched Flag)
 * - Inline 「片名·第X季」 synopsis + gold/purple score badges
 * - Season dropdown (`第1季 ⌄`) + `查看全部 >` sheet + horizontal 16:9 episode cards + `1-10` / `11-13` range pills
 * - `演职人员` portrait strip + `类型` & file details footer
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    isTablet: Boolean,
    item: MediaItemEntity?,
    files: List<MediaFileEntity>,
    progressMap: Map<String, PlaybackProgressEntity>,
    sourceNameMap: Map<String, String> = emptyMap(),
    hasTmdbKey: Boolean,
    onBack: () -> Unit,
    onPlayFile: (fileId: String, mediaItemId: String, forceEngine: ActiveEngineType?) -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onToggleWatched: (Boolean) -> Unit = {},
    onUpdateSkipIntro: (Int) -> Unit,
    onToggleMediaType: () -> Unit = {},
    onSelectMediaType: ((MediaType) -> Unit)? = null,
    onLightStatusBarChanged: (Boolean) -> Unit = {},
    onEnrichSeasonEpisodes: suspend (mediaItemId: String, seasonNumber: Int) -> Unit = { _, _ -> },
    onSearchTmdb: suspend (String) -> List<TmdbCandidate>,
    onApplyManualMatch: suspend (tmdbId: Int, mediaType: MediaType, queryHint: String) -> Result<MediaItemEntity>,
    onRenameDisplayOnly: suspend (newTitle: String, newYear: Int?, newType: MediaType?, alsoRematch: Boolean) -> Result<MediaItemEntity> = { _, _, _, _ ->
        Result.failure(UnsupportedOperationException("不支持修改显示名"))
    },
    onFetchCandidateSeasons: suspend (tmdbId: Int, mediaType: MediaType) -> List<TmdbSeasonSummary> = { _, _ -> emptyList() },
    onFetchCandidateSeasonEpisodes: suspend (tmdbId: Int, seasonNumber: Int) -> List<TmdbEpisodeInfo> = { _, _ -> emptyList() },
    onApplyManualMatchWithEpisodes: suspend (tmdbId: Int, mediaType: MediaType, queryHint: String, fileEpisodeBindings: Map<String, Pair<Int, Int>>) -> Result<MediaItemEntity> = { id, t, q, _ ->
        onApplyManualMatch(id, t, q)
    },
    onUpdateFileDisplayAndEpisode: suspend (fileId: String, customDisplayTitle: String?, seasonNumber: Int?, episodeNumber: Int?) -> Result<MediaFileEntity> = { _, _, _, _ ->
        Result.failure(UnsupportedOperationException("不支持修改单集信息"))
    }
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val json = remember { Json { ignoreUnknownKeys = true } }

    if (item == null) {
        Box(modifier = Modifier.fillMaxSize().background(ext.canvas), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = ext.accent)
        }
        return
    }

    val resolvedCategory = remember(item, files) { MediaCategoryClassifier.resolveCategory(item, files) }
    val isSeries = remember(item, files) { MediaCategoryClassifier.isEpisodic(item, files) }

    // Filter out any lingering dot/stub files, deduplicate by filename+size, and sort movie versions by quality/size desc
    val cleanFiles = remember(files, isSeries) {
        val base = files.filter { !it.fileName.startsWith(".") && (it.fileKind == "STRM" || it.fileSize == 0L || it.fileSize >= 131_072L) }
            .distinctBy { "${it.seasonNumber ?: 1}|${it.episodeNumber ?: 0}|${it.fileName.lowercase()}|${it.fileSize}" }
        if (!isSeries && base.size > 1) {
            base.sortedWith(
                compareByDescending<MediaFileEntity> { movieVersionQualityScore(it) }
                    .thenByDescending { it.fileSize }
                    .thenBy { it.fileName.lowercase() }
            )
        } else {
            base
        }
    }

    // Sort main seasons (1, 2, 3...) BEFORE Season 0 ("特典")
    val seasons = remember(cleanFiles) {
        cleanFiles.map { it.seasonNumber ?: 1 }
            .distinct()
            .sortedWith(compareBy<Int> { if (it == 0) Int.MAX_VALUE else it })
    }
    var selectedSeason by remember(seasons) { mutableIntStateOf(seasons.firstOrNull() ?: 1) }
    val visibleFiles = remember(cleanFiles, seasons, selectedSeason) {
        if (seasons.isEmpty()) cleanFiles else cleanFiles.filter { (it.seasonNumber ?: 1) == selectedSeason }
    }

    val activeProgressFile = remember(cleanFiles, progressMap) {
        cleanFiles.maxByOrNull { progressMap[it.id]?.updatedAt ?: 0L }
            ?.takeIf { (progressMap[it.id]?.positionMs ?: 0L) > 2000L && progressMap[it.id]?.isWatched != true }
    }
    val defaultPlayFile = activeProgressFile
        ?: cleanFiles.firstOrNull { (it.seasonNumber ?: 1) > 0 }
        ?: cleanFiles.firstOrNull()
    var selectedFileId by remember(item.id, defaultPlayFile?.id) {
        mutableStateOf(defaultPlayFile?.id)
    }
    val primaryPlayFile = remember(cleanFiles, selectedFileId, defaultPlayFile) {
        cleanFiles.firstOrNull { it.id == selectedFileId } ?: defaultPlayFile
    }

    val mainFiles = remember(cleanFiles) {
        cleanFiles.filter { (it.seasonNumber ?: 1) > 0 }.ifEmpty { cleanFiles }
    }
    val isItemWatched = remember(mainFiles, progressMap) {
        mainFiles.isNotEmpty() && mainFiles.all { progressMap[it.id]?.isWatched == true }
    }

    val castMembers = remember(item.castJson) {
        runCatching { json.decodeFromString<List<CastMember>>(item.castJson) }
            .getOrDefault(emptyList())
            .filter { it.name.isNotBlank() }
    }

    val genreTags = remember(item.genres) {
        item.genres.split(" / ", "/", ",", "，", "·")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    // Dynamic ambient color state sampled from the poster/frame bitmap
    val defaultSeedColor = remember(item.id) { Color(0xFF1A1E29) }
    var targetAmbient by remember(item.id) { mutableStateOf(defaultSeedColor) }
    var isLightTopArtwork by remember(item.id) { mutableStateOf(false) }

    val ambientColor by animateColorAsState(
        targetValue = targetAmbient,
        animationSpec = tween(durationMillis = 420),
        label = "vidhub_ambient_bg"
    )
    val isLightAmbient = ambientColor.luminance() > 0.44f

    LaunchedEffect(isLightTopArtwork) {
        onLightStatusBarChanged(isLightTopArtwork)
    }

    val fgPrimary = if (isLightAmbient) Color(0xFF1B201E) else Color(0xFFF7F8FA)
    val fgSecondary = if (isLightAmbient) Color(0xFF454E4B) else Color.White.copy(alpha = 0.76f)
    val fgMuted = if (isLightAmbient) Color(0xFF636D69) else Color.White.copy(alpha = 0.54f)
    val subtleSurface = if (isLightAmbient) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f)
    val subtleBorder = if (isLightAmbient) Color.Black.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.28f)
    val topBarIconTint = if (isLightTopArtwork) Color(0xFF1D2220) else Color.White

    // Hero artwork URLs (instant cached medium poster + upgraded Retina HD poster)
    val rawHeroUrl = if (isTablet) {
        item.backdropUrl ?: item.posterUrl
    } else {
        item.posterUrl ?: item.backdropUrl
    }
    val hdHeroUrl = remember(rawHeroUrl) { upgradeToHdPosterUrl(rawHeroUrl) }

    // Local video frame fallback if no online poster exists yet
    val thumbnailer = remember(context) {
        (context.applicationContext as? CineVaultApp)?.container?.videoThumbnailer
    }
    var heroFallbackFrameUri by remember(primaryPlayFile?.id, rawHeroUrl) {
        mutableStateOf(
            sanitizeStillUrl(primaryPlayFile?.stillUrl)
                ?: primaryPlayFile?.id?.let { thumbnailer?.getCachedFrameUri(it) }
        )
    }
    var hdHeroLoaded by remember(hdHeroUrl) { mutableStateOf(false) }
    var hdHeroFailed by remember(hdHeroUrl) { mutableStateOf(false) }

    LaunchedEffect(rawHeroUrl, hdHeroLoaded, hdHeroFailed, primaryPlayFile?.id) {
        if (primaryPlayFile == null || thumbnailer == null || !heroFallbackFrameUri.isNullOrBlank()) return@LaunchedEffect
        if (!rawHeroUrl.isNullOrBlank() && !hdHeroFailed) {
            delay(650L)
            if (hdHeroLoaded) return@LaunchedEffect
        }
        heroFallbackFrameUri = thumbnailer.getOrExtractFrameUri(primaryPlayFile, preferEmbeddedCover = true)
    }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showQuickManageSheet by remember { mutableStateOf(false) }
    var showAllEpisodesSheet by remember { mutableStateOf(false) }
    var showSeasonMenu by remember { mutableStateOf(false) }
    var showMatchDialog by remember { mutableStateOf(false) }
    var showRenameDisplayDialog by remember { mutableStateOf(false) }
    var editingFileEpisode by remember { mutableStateOf<MediaFileEntity?>(null) }
    var showSkipIntroDialog by remember { mutableStateOf(false) }
    var showCategoryPickerDialog by remember { mutableStateOf(false) }
    var expandOverview by remember { mutableStateOf(false) }
    var inspectingFile by remember { mutableStateOf<MediaFileEntity?>(null) }
    var episodeViewOverride by remember(item.id) { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(item.id, selectedSeason, hasTmdbKey, isSeries) {
        if (isSeries && selectedSeason > 0 && hasTmdbKey) {
            onEnrichSeasonEpisodes(item.id, selectedSeason)
        }
    }

    val hPadding = if (isTablet) 32.dp else 18.dp
    val episodeRowState = rememberLazyListState()

    val activeChunkIndex by remember {
        derivedStateOf { episodeRowState.firstVisibleItemIndex / 10 }
    }

    // Metadata pipe row segments: 2018/1/11 | 日本 | 动画,剧情
    val dateLabel = remember(item.releaseDate, item.year) {
        item.releaseDate?.takeIf { it.isNotBlank() } ?: item.year?.toString()
    }
    val genreCompact = remember(genreTags) {
        genreTags.take(4).joinToString(",")
    }
    val rightSpecBadge = remember(item) {
        item.hdrBadge?.takeIf { it.isNotBlank() }
            ?: item.resolutionBadge?.takeIf { it.isNotBlank() }
            ?: if (isSeries) "TV" else "HD"
    }

    // Completeness / File Size sub-line (`共13集 (找到2集)` or `6.92 GB · 2 个版本`)
    val subStatusLine = remember(item.totalEpisodes, mainFiles, cleanFiles, primaryPlayFile, isSeries, item.runtimeMinutes) {
        if (isSeries) {
            val localEps = mainFiles.size.coerceAtLeast(1)
            val totalEps = item.totalEpisodes?.takeIf { it > 0 }
            when {
                totalEps != null && totalEps > localEps -> "共${totalEps}集 (找到${localEps}集)"
                totalEps != null -> "共${totalEps}集"
                else -> "共${localEps}集"
            }
        } else {
            val activeBytes = primaryPlayFile?.fileSize ?: cleanFiles.firstOrNull()?.fileSize ?: 0L
            val versionSuffix = if (cleanFiles.size > 1) " · ${cleanFiles.size} 个画质版本" else ""
            when {
                activeBytes > 0L -> "${formatFileSize(activeBytes)}$versionSuffix"
                item.runtimeMinutes != null && item.runtimeMinutes > 0 -> "${item.runtimeMinutes} 分钟$versionSuffix"
                cleanFiles.size > 1 -> "${cleanFiles.size} 个画质版本"
                else -> ""
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ambientColor)
    ) {
        val contentMaxWidth = if (isTablet) 960.dp else maxWidth

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // =========================================================================
            // 1. Edge-to-Edge Full-Bleed Key Visual + VidHub Hero Controls
            // =========================================================================
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(if (isTablet) 16f / 9.2f else 0.71f)
                    ) {
                        // Base placeholder when neither poster nor frame is ready yet
                        if (!hdHeroLoaded && rawHeroUrl.isNullOrBlank() && heroFallbackFrameUri.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFF252A3A), ambientColor)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                LumoOutlineIcon(
                                    type = if (isSeries) LumoIconType.TV_SERIES else LumoIconType.MOVIE_FILM,
                                    tint = fgSecondary.copy(alpha = 0.25f),
                                    size = 42.dp,
                                    strokeWidth = 1.6.dp
                                )
                            }
                        }

                        // Fallback Layer: Local video frame (also drives ambient color when offline!)
                        if (!hdHeroLoaded && !heroFallbackFrameUri.isNullOrBlank()) {
                            val frameReq = remember(heroFallbackFrameUri, context) {
                                ImageRequest.Builder(context)
                                    .data(heroFallbackFrameUri)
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
                                            val extracted = withContext(Dispatchers.Default) {
                                                extractVidHubAmbientPalette(bmp)
                                            }
                                            targetAmbient = extracted.ambientColor
                                            isLightTopArtwork = extracted.isLightTop
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Instant Layer: Cached grid-size poster while Retina HD loads
                        if (!rawHeroUrl.isNullOrBlank() && rawHeroUrl != hdHeroUrl && !hdHeroLoaded) {
                            AsyncImage(
                                model = rawHeroUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Top Layer: Unblurred Retina HD Key Visual (`l_ratio_poster` / `w780`)
                        if (!hdHeroUrl.isNullOrBlank() && !hdHeroFailed) {
                            val heroRequest = remember(hdHeroUrl, context) {
                                ImageRequest.Builder(context)
                                    .data(hdHeroUrl)
                                    .allowHardware(false)
                                    .crossfade(240)
                                    .build()
                            }
                            AsyncImage(
                                model = heroRequest,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                onSuccess = { state ->
                                    hdHeroLoaded = true
                                    val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                                    if (bmp != null) {
                                        scope.launch {
                                            val extracted = withContext(Dispatchers.Default) {
                                                extractVidHubAmbientPalette(bmp)
                                            }
                                            targetAmbient = extracted.ambientColor
                                            isLightTopArtwork = extracted.isLightTop
                                        }
                                    }
                                },
                                onError = {
                                    hdHeroFailed = true
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Subtle top status-bar protection vignette
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        0f to if (isLightTopArtwork) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.34f),
                                        1f to Color.Transparent
                                    )
                                )
                        )

                        // Seamless multi-stop bottom melt into dynamic `ambientColor`
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.54f)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        0.00f to Color.Transparent,
                                        0.36f to ambientColor.copy(alpha = 0.28f),
                                        0.68f to ambientColor.copy(alpha = 0.78f),
                                        0.90f to ambientColor.copy(alpha = 0.96f),
                                        1.00f to ambientColor
                                    )
                                )
                        )

                        // Title + Pipe Metadata Bar + Episode/Size Sub-line anchored inside the lower poster melt!
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = hPadding, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = item.title,
                                color = fgPrimary,
                                fontSize = if (isTablet) 28.sp else 24.sp,
                                lineHeight = if (isTablet) 33.sp else 29.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    shadow = if (!isLightAmbient) {
                                        Shadow(
                                            color = Color.Black.copy(alpha = 0.45f),
                                            offset = Offset(0f, 2f),
                                            blurRadius = 8f
                                        )
                                    } else null
                                )
                            )

                            val orig = item.originalTitle?.trim()
                            if (!orig.isNullOrBlank() && !orig.equals(item.title.trim(), ignoreCase = true)) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = orig,
                                    color = fgSecondary.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    letterSpacing = 1.1.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.height(10.dp))

                            // VidHub Pipe-Separated Metadata Row: ★ 8.0 | 2018/1/11 | 日本 | 动画,剧情 | [4K]
                            VidHubMetadataPipeRow(
                                rating = item.rating,
                                dateLabel = dateLabel,
                                region = item.region,
                                genresCompact = genreCompact,
                                specBadge = rightSpecBadge,
                                fgPrimary = fgPrimary,
                                fgSecondary = fgSecondary,
                                isLightAmbient = isLightAmbient
                            )

                            if (subStatusLine.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = subStatusLine,
                                    color = fgSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Below-Melt Controls: Full-Width Off-White Play Capsule + 3 Icons + Inline Synopsis + Score Badges
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPadding),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(10.dp))

                        // Signature VidHub Off-White Capsule Play Button (`▶ 播放`)
                        if (primaryPlayFile != null) {
                            val playLabel = when {
                                activeProgressFile != null && isSeries && activeProgressFile.episodeNumber != null ->
                                    "继续播放 · 第${activeProgressFile.episodeNumber}集"
                                activeProgressFile != null -> "继续播放"
                                else -> "播放"
                            }
                            Surface(
                                onClick = { onPlayFile(primaryPlayFile.id, item.id, null) },
                                shape = CircleShape,
                                color = if (isLightAmbient) Color(0xFFF3F5F4) else Color(0xFFECEEF1),
                                shadowElevation = if (isLightAmbient) 2.dp else 0.dp,
                                modifier = Modifier
                                    .padding(horizontal = if (isTablet) 48.dp else 10.dp)
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = Color(0xFF1A1D21),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = playLabel,
                                        color = Color(0xFF1A1D21),
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Borderless 3-Icon Action Row: ♡ (Favorite)   ☰+ (Manage/Match)   ⚑ (Watched Flag)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(46.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            VidHubBareActionIcon(
                                icon = if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = if (item.isFavorite) "取消收藏" else "收藏",
                                tint = if (item.isFavorite) Color(0xFFFF5A6E) else fgPrimary,
                                onClick = { onToggleFavorite(!item.isFavorite) }
                            )
                            VidHubBareActionIcon(
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = "片源与海报管理",
                                tint = fgPrimary,
                                iconSizeDp = 26,
                                onClick = { showQuickManageSheet = true }
                            )
                            VidHubBareActionIcon(
                                icon = if (isItemWatched) Icons.Rounded.Flag else Icons.Outlined.Flag,
                                contentDescription = if (isItemWatched) "标记为未看" else "标记为已看",
                                tint = if (isItemWatched) Color(0xFFFFC107) else fgPrimary,
                                onClick = { onToggleWatched(!isItemWatched) }
                            )
                        }

                        // Inline-Prefixed Synopsis (`「紫罗兰永恒花园·第1季」...`)
                        val cleanOverview = item.overview?.trim().orEmpty()
                        if (cleanOverview.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            val prefixTag = remember(item.title, isSeries, selectedSeason) {
                                when {
                                    isSeries && selectedSeason > 0 -> "「${item.title}·第${selectedSeason}季」"
                                    isSeries && selectedSeason == 0 -> "「${item.title}·特典」"
                                    else -> "「${item.title}」"
                                }
                            }
                            val annotatedSynopsis = remember(prefixTag, cleanOverview, fgPrimary, fgSecondary) {
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = fgPrimary, fontWeight = FontWeight.SemiBold)) {
                                        append(prefixTag)
                                    }
                                    append(" ")
                                    withStyle(SpanStyle(color = fgSecondary)) {
                                        append(cleanOverview)
                                    }
                                }
                            }
                            Text(
                                text = annotatedSynopsis,
                                fontSize = 13.sp,
                                lineHeight = 19.5.sp,
                                maxLines = if (expandOverview) 40 else 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { expandOverview = !expandOverview }
                            )
                        }

                        // Centered Gold & Purple Score Badges (`[评分] 8.4  (✓) 8.4`)
                        if (item.rating != null && item.rating > 0f) {
                            Spacer(Modifier.height(10.dp))
                            val scoreStr = "%.1f".format(item.rating)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(0xFFF5C518))
                                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = if ((item.tmdbId ?: 0) > 0) "TMDB" else "豆瓣",
                                        color = Color(0xFF141414),
                                        fontSize = 9.5.sp,
                                        lineHeight = 11.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = scoreStr,
                                    color = fgPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF7B61FF)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                                Text(
                                    text = scoreStr,
                                    color = fgPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Unmatched / Missing-Poster Inline Fallback Card (e.g. obfuscated filenames like LXHZJ)
                        if (!item.isMatched || item.posterUrl.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = subtleSurface,
                                border = BorderStroke(0.9.dp, subtleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = hPadding)
                                    .padding(bottom = 14.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "识别不准或原文件名是缩写？可直接改显示名或手动选剧集匹配（原始文件不动）",
                                        color = fgPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 17.sp
                                    )
                                    primaryPlayFile?.fileName?.takeIf { it.isNotBlank() }?.let { rawName ->
                                        Text(
                                            text = "原文件：$rawName",
                                            color = fgSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            onClick = { showRenameDisplayDialog = true },
                                            shape = CircleShape,
                                            color = fgPrimary.copy(alpha = 0.14f),
                                            border = BorderStroke(0.8.dp, fgPrimary.copy(alpha = 0.28f))
                                        ) {
                                            Text(
                                                text = "改显示名",
                                                color = fgPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            )
                                        }
                                        Surface(
                                            onClick = { showMatchDialog = true },
                                            shape = CircleShape,
                                            color = ext.iconAccent
                                        ) {
                                            Text(
                                                text = "搜索匹配 / 选剧集",
                                                color = Color.White,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }

            // =========================================================================
            // 2. VidHub Horizontal 16:9 Episode Strip + Season Dropdown + Range Pills (Series)
            // =========================================================================
            if (isSeries) {
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Header Row: `第1季 ⌄` on left + `查看全部 >` on right
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = hPadding),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = seasons.size > 1) { showSeasonMenu = true }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val seasonLabel = when {
                                        !isSeries -> "版本 / 分段 (${visibleFiles.size})"
                                        selectedSeason == 0 -> "特典"
                                        else -> "第${selectedSeason}季"
                                    }
                                    Text(
                                        text = seasonLabel,
                                        color = fgPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (isSeries) {
                                        Spacer(Modifier.width(3.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "切换季",
                                            tint = fgPrimary.copy(alpha = if (seasons.size > 1) 0.9f else 0.55f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showSeasonMenu,
                                    onDismissRequest = { showSeasonMenu = false }
                                ) {
                                    seasons.forEach { s ->
                                        val countInS = cleanFiles.count { (it.seasonNumber ?: 1) == s }
                                        val sTitle = if (s == 0) "特典 ($countInS)" else "第${s}季 ($countInS 集)"
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = sTitle,
                                                    fontWeight = if (s == selectedSeason) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                selectedSeason = s
                                                showSeasonMenu = false
                                                scope.launch { episodeRowState.scrollToItem(0) }
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            val distinctStillCount = remember(visibleFiles, thumbnailer) {
                                visibleFiles.mapNotNull { f ->
                                    sanitizeStillUrl(f.stillUrl) ?: thumbnailer?.getCachedFrameUri(f.id)
                                }.distinct().size
                            }
                            val hasUniqueEpisodeVisuals = distinctStillCount >= 2 ||
                                (visibleFiles.size == 1 && distinctStillCount == 1)
                            val showLandscapeThumbCards = episodeViewOverride ?: hasUniqueEpisodeVisuals

                            Surface(
                                onClick = { episodeViewOverride = !showLandscapeThumbCards },
                                shape = CircleShape,
                                color = subtleSurface,
                                border = BorderStroke(0.7.dp, subtleBorder.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = if (showLandscapeThumbCards) "数字集" else "剧照",
                                    color = fgSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showAllEpisodesSheet = true }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "查看全部",
                                    color = fgSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = fgSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        val distinctStillCountRow = remember(visibleFiles, thumbnailer) {
                            visibleFiles.mapNotNull { f ->
                                sanitizeStillUrl(f.stillUrl) ?: thumbnailer?.getCachedFrameUri(f.id)
                            }.distinct().size
                        }
                        val hasUniqueVisualsRow = distinctStillCountRow >= 2 ||
                            (visibleFiles.size == 1 && distinctStillCountRow == 1)
                        val showLandscapeRow = episodeViewOverride ?: hasUniqueVisualsRow

                        // Horizontal Episode Strip: 16:9 stills when distinct visuals exist, else clean compact numbered cards
                        LazyRow(
                            state = episodeRowState,
                            contentPadding = PaddingValues(horizontal = hPadding),
                            horizontalArrangement = Arrangement.spacedBy(if (showLandscapeRow) 12.dp else 10.dp)
                        ) {
                            itemsIndexed(visibleFiles, key = { _, f -> f.id }) { idx, file ->
                                val prog = progressMap[file.id]
                                val epTitle = remember(file, isSeries, idx) {
                                    formatVidHubEpisodeCardTitle(file, isSeries, idx)
                                }
                                if (showLandscapeRow) {
                                    VidHubEpisodeLandscapeCard(
                                        file = file,
                                        backdropFallback = item.backdropUrl,
                                        posterFallback = item.posterUrl,
                                        title = epTitle,
                                        progress = prog,
                                        isCurrentActive = file.id == activeProgressFile?.id,
                                        fgPrimary = fgPrimary,
                                        fgSecondary = fgSecondary,
                                        subtleBorder = subtleBorder,
                                        cardWidth = if (isTablet) 236.dp else 206.dp,
                                        onClick = { onPlayFile(file.id, item.id, null) }
                                    )
                                } else {
                                    VidHubEpisodeCompactCard(
                                        file = file,
                                        index = idx,
                                        title = epTitle,
                                        progress = prog,
                                        isCurrentActive = file.id == activeProgressFile?.id,
                                        fgPrimary = fgPrimary,
                                        fgSecondary = fgSecondary,
                                        subtleSurface = subtleSurface,
                                        subtleBorder = subtleBorder,
                                        onClick = { onPlayFile(file.id, item.id, null) }
                                    )
                                }
                            }
                        }

                        if (!hasTmdbKey && !hasUniqueVisualsRow) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "可在「设置 → TMDB 刮削与单集剧照」填写个人 Key 与中转地址，自动补全每集 16:9 官方剧照",
                                color = fgMuted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = hPadding)
                            )
                        }

                        // Episode Chunk Range Pills (`1-10`, `11-13`, `21-30`)
                        if (visibleFiles.size > 6) {
                            Spacer(Modifier.height(12.dp))
                            val chunkCount = (visibleFiles.size + 9) / 10
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = hPadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(chunkCount) { chunkIdx ->
                                    val startIdx = chunkIdx * 10
                                    val endIdx = minOf(startIdx + 10, visibleFiles.size) - 1
                                    val startEp = visibleFiles[startIdx].episodeNumber ?: (startIdx + 1)
                                    val endEp = visibleFiles[endIdx].episodeNumber ?: (endIdx + 1)
                                    val rangeLabel = if (startEp <= endEp && startEp > 0) {
                                        if (startEp == endEp) "$startEp" else "$startEp-$endEp"
                                    } else {
                                        "${startIdx + 1}-${endIdx + 1}"
                                    }
                                    val selected = activeChunkIndex == chunkIdx
                                    Surface(
                                        onClick = {
                                            scope.launch { episodeRowState.animateScrollToItem(startIdx) }
                                        },
                                        shape = CircleShape,
                                        color = if (selected) fgPrimary.copy(alpha = 0.16f) else Color.Transparent,
                                        border = BorderStroke(
                                            width = 0.9.dp,
                                            color = if (selected) fgPrimary.copy(alpha = 0.65f) else subtleBorder
                                        )
                                    ) {
                                        Text(
                                            text = rangeLabel,
                                            color = if (selected) fgPrimary else fgSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                    }
                }
            }

            // =========================================================================
            // 3. `演职人员` (Cast & Crew) Portrait Strip
            // =========================================================================
            if (castMembers.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "演职人员",
                            color = fgPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = hPadding)
                        )
                        Spacer(Modifier.height(12.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = hPadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(castMembers, key = { "${it.name}|${it.character}" }) { person ->
                                VidHubCastPortraitCard(
                                    member = person,
                                    fgPrimary = fgPrimary,
                                    fgSecondary = fgSecondary,
                                    subtleSurface = subtleSurface,
                                    subtleBorder = subtleBorder
                                )
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }
            }

            // =========================================================================
            // 4. `类型` & Media File Technical Footer
            // =========================================================================
            if (genreTags.isNotEmpty() || primaryPlayFile != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPadding)
                            .navigationBarsPadding()
                    ) {
                        if (genreTags.isNotEmpty()) {
                            Text(
                                text = "类型",
                                color = fgPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                genreTags.forEach { tag ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = subtleSurface,
                                        border = BorderStroke(0.7.dp, subtleBorder.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = tag,
                                            color = fgPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                        }

                        if (primaryPlayFile != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "媒体信息",
                                    color = fgPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { inspectingFile = primaryPlayFile },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                        contentDescription = "查看视频详细参数",
                                        tint = fgSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val primaryTags = remember(primaryPlayFile.fileName) {
                                MediaFilenameParser.extractEditionLabels(primaryPlayFile.fileName)
                            }
                            Surface(
                                onClick = { inspectingFile = primaryPlayFile },
                                shape = RoundedCornerShape(12.dp),
                                color = subtleSurface,
                                border = BorderStroke(0.7.dp, subtleBorder.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = primaryPlayFile.fileName,
                                        color = fgPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val specsLine = (
                                        primaryTags.ifEmpty {
                                            listOfNotNull(
                                                item.resolutionBadge,
                                                item.hdrBadge,
                                                item.codecBadge,
                                                item.audioBadge
                                            )
                                        } + listOfNotNull(primaryPlayFile.fileSize.takeIf { it > 0L }?.let { formatFileSize(it) })
                                        ).distinct().joinToString(" · ")
                                    if (specsLine.isNotBlank()) {
                                        Text(
                                            text = specsLine,
                                            color = fgMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }

                            // Video File / Multi-Quality Versions List directly below 「媒体信息」
                            val fileListForDisplay = if (isSeries) visibleFiles else cleanFiles
                            if (fileListForDisplay.isNotEmpty()) {
                                Spacer(Modifier.height(18.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (!isSeries && fileListForDisplay.size > 1) {
                                            "视频文件（${fileListForDisplay.size} 个画质版本）"
                                        } else {
                                            "视频文件（${fileListForDisplay.size}）"
                                        },
                                        color = fgPrimary,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!isSeries && fileListForDisplay.size > 1) {
                                        Text(
                                            text = "点击直接播放",
                                            color = fgMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    fileListForDisplay.forEachIndexed { idx, file ->
                                        val isCurrent = file.id == primaryPlayFile.id
                                        val prog = progressMap[file.id]
                                        val tags = remember(file.fileName) {
                                            MediaFilenameParser.extractEditionLabels(file.fileName)
                                        }
                                        val statusLabel = when {
                                            prog != null && prog.positionMs > 2000L && !prog.isWatched ->
                                                "看到 ${formatDuration(prog.positionMs)}"
                                            prog?.isWatched == true -> "已看完"
                                            file.durationMs > 0L -> formatDuration(file.durationMs)
                                            else -> null
                                        }
                                        Surface(
                                            onClick = {
                                                selectedFileId = file.id
                                                onPlayFile(file.id, item.id, null)
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isCurrent) fgPrimary.copy(alpha = 0.12f) else subtleSurface,
                                            border = BorderStroke(
                                                width = if (isCurrent) 1.dp else 0.7.dp,
                                                color = if (isCurrent) fgPrimary.copy(alpha = 0.45f) else subtleBorder.copy(alpha = 0.30f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    if (tags.isNotEmpty() || (!isSeries && fileListForDisplay.size > 1)) {
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            if (!isSeries && fileListForDisplay.size > 1) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .background(if (isCurrent) fgPrimary.copy(alpha = 0.22f) else fgPrimary.copy(alpha = 0.10f))
                                                                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "版本 ${idx + 1}",
                                                                        color = fgPrimary,
                                                                        fontSize = 10.sp,
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                            }
                                                            tags.take(5).forEach { tag ->
                                                                Box(
                                                                    modifier = Modifier
                                                                        .border(0.7.dp, subtleBorder.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                                ) {
                                                                    Text(
                                                                        text = tag,
                                                                        color = fgSecondary,
                                                                        fontSize = 10.sp,
                                                                        fontWeight = FontWeight.SemiBold
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }

                                                    Text(
                                                        text = file.fileName,
                                                        color = fgPrimary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )

                                                    val metaText = listOfNotNull(
                                                        file.fileSize.takeIf { it > 0L }?.let { formatFileSize(it) },
                                                        statusLabel,
                                                        sourceNameMap[file.sourceId]?.takeIf { it.isNotBlank() }
                                                    ).joinToString(" · ")
                                                    if (metaText.isNotBlank()) {
                                                        Text(
                                                            text = metaText,
                                                            color = fgMuted,
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }

                                                // Per-file `?` detailed video technical specs button
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .clickable {
                                                            selectedFileId = file.id
                                                            inspectingFile = file
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                                        contentDescription = "查看此视频详细参数",
                                                        tint = fgSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }

                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(fgPrimary.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = "播放此版本",
                                                        tint = fgPrimary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // =========================================================================
        // Pinned Floating Top Bar: Borderless `<` (Left) and `•••` (Right)
        // =========================================================================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "返回",
                    tint = topBarIconTint,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { showOverflowMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "更多选项",
                        tint = topBarIconTint,
                        modifier = Modifier.size(25.dp)
                    )
                }
                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("修改显示名（不动原文件）") },
                        onClick = {
                            showOverflowMenu = false
                            showRenameDisplayDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("手动搜索与匹配剧集 / 海报") },
                        onClick = {
                            showOverflowMenu = false
                            showMatchDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isSeries) "归类为「电影」" else "归类为「电视剧」") },
                        onClick = {
                            showOverflowMenu = false
                            onToggleMediaType()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isItemWatched) "标记为「未看」" else "标记为「已看完」") },
                        onClick = {
                            showOverflowMenu = false
                            onToggleWatched(!isItemWatched)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("设置跳过片头 (${item.skipIntroSec}s)") },
                        onClick = {
                            showOverflowMenu = false
                            showSkipIntroDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (item.isFavorite) "取消收藏" else "加入收藏") },
                        onClick = {
                            showOverflowMenu = false
                            onToggleFavorite(!item.isFavorite)
                        }
                    )
                }
            }
        }
    }

    // Quick Manage Sheet triggered by middle `☰+` button
    if (showQuickManageSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQuickManageSheet = false },
            containerColor = ext.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    color = ext.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "海报匹配与播放偏好设置",
                    color = ext.textSecondary,
                    fontSize = 12.5.sp
                )
                Spacer(Modifier.height(6.dp))

                QuickManageSheetRow(
                    icon = Icons.Rounded.Edit,
                    title = "修改显示名（原始文件不动）",
                    subtitle = "自定义本片显示名称与年份，并可一键按新片名重新匹配海报",
                    onClick = {
                        showQuickManageSheet = false
                        showRenameDisplayDialog = true
                    }
                )
                QuickManageSheetRow(
                    icon = Icons.Rounded.ImageSearch,
                    title = "手动搜索与匹配剧集 / 海报",
                    subtitle = "检索片名或指定具体某季某集，解决识别错片或季集错位",
                    onClick = {
                        showQuickManageSheet = false
                        showMatchDialog = true
                    }
                )
                QuickManageSheetRow(
                    icon = Icons.Rounded.SwapHoriz,
                    title = "修改分类（当前：${resolvedCategory.label}）",
                    subtitle = "手动切换至「电影 / 电视剧 / 动漫 / 其他」分类",
                    onClick = {
                        showQuickManageSheet = false
                        if (onSelectMediaType != null) {
                            showCategoryPickerDialog = true
                        } else {
                            onToggleMediaType()
                        }
                    }
                )
                QuickManageSheetRow(
                    icon = Icons.Rounded.Timer,
                    title = "设置自动跳过片头 (${item.skipIntroSec} 秒)",
                    subtitle = "播放本剧集时自动跳过指定片头秒数",
                    onClick = {
                        showQuickManageSheet = false
                        showSkipIntroDialog = true
                    }
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // All Episodes Vertical Sheet triggered by `查看全部 >`
    if (showAllEpisodesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAllEpisodesSheet = false },
            containerColor = ext.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.82f)
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (!isSeries) "全部文件 (${visibleFiles.size})"
                        else if (selectedSeason == 0) "特典 (${visibleFiles.size})"
                        else "第${selectedSeason}季 · 共 ${visibleFiles.size} 集",
                        color = ext.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showAllEpisodesSheet = false }) {
                        Text("收起")
                    }
                }
                HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    itemsIndexed(visibleFiles, key = { _, f -> f.id }) { idx, file ->
                        val prog = progressMap[file.id]
                        val inProgress = prog != null && prog.positionMs > 2000L && !prog.isWatched
                        val epTitle = formatVidHubEpisodeCardTitle(file, isSeries, idx)
                        val totalMin = ((prog?.durationMs?.takeIf { it > 0L } ?: file.durationMs) / 60_000L).toInt()
                        val metaLine = when {
                            inProgress -> "看到 ${formatDuration(prog!!.positionMs)}"
                            prog?.isWatched == true -> "已看完"
                            totalMin > 0 -> "$totalMin 分钟"
                            file.fileSize > 0L -> formatFileSize(file.fileSize)
                            else -> file.fileName
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showAllEpisodesSheet = false
                                    onPlayFile(file.id, item.id, null)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(124.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                            ) {
                                CinemaArtwork(
                                    imageUrl = sanitizeStillUrl(file.stillUrl) ?: item.backdropUrl,
                                    title = epTitle,
                                    fallbackFile = file,
                                    fallbackImageUrl = item.posterUrl,
                                    fallbackAlignment = Alignment.TopCenter,
                                    isSeries = isSeries,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = epTitle,
                                    color = ext.textPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = metaLine,
                                    color = if (inProgress) ext.iconAccent else ext.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "播放",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        HorizontalDivider(thickness = 0.6.dp, color = ext.hairline)
                    }
                }
            }
        }
    }

    if (showCategoryPickerDialog && onSelectMediaType != null) {
        val types = MediaType.entries
        LumoRadioPickerDialog(
            title = "选择所属分类",
            options = types.map { it.label },
            selectedIndex = types.indexOf(resolvedCategory).coerceAtLeast(0),
            onSelect = { idx ->
                onSelectMediaType(types[idx])
                showCategoryPickerDialog = false
            },
            onDismiss = { showCategoryPickerDialog = false }
        )
    }

    if (showMatchDialog) {
        ManualMatchAndEpisodeSheet(
            initialQuery = item.title,
            itemFiles = cleanFiles,
            hasTmdbKey = hasTmdbKey,
            onDismiss = { showMatchDialog = false },
            onSearch = onSearchTmdb,
            onFetchSeasons = onFetchCandidateSeasons,
            onFetchSeasonEpisodes = onFetchCandidateSeasonEpisodes,
            onApply = onApplyManualMatchWithEpisodes
        )
    }

    if (showRenameDisplayDialog) {
        RenameDisplayOnlyDialog(
            currentTitle = item.title,
            currentYear = item.year,
            currentType = resolvedCategory,
            rawFileName = primaryPlayFile?.fileName,
            onDismiss = { showRenameDisplayDialog = false },
            onConfirm = { newTitle, newYear, newType, alsoRematch ->
                onRenameDisplayOnly(newTitle, newYear, newType, alsoRematch)
            }
        )
    }

    editingFileEpisode?.let { targetFile ->
        EditFileEpisodeDialog(
            file = targetFile,
            onDismiss = { editingFileEpisode = null },
            onSave = { customTitle, seasonNum, epNum ->
                onUpdateFileDisplayAndEpisode(targetFile.id, customTitle, seasonNum, epNum)
            }
        )
    }

    if (showSkipIntroDialog) {
        SkipIntroDialog(
            currentSec = item.skipIntroSec,
            onDismiss = { showSkipIntroDialog = false },
            onSave = { sec ->
                onUpdateSkipIntro(sec)
                showSkipIntroDialog = false
            }
        )
    }

    inspectingFile?.let { targetFile ->
        VideoTechParamsBottomSheet(
            file = targetFile,
            sourceName = sourceNameMap[targetFile.sourceId],
            onDismiss = { inspectingFile = null },
            onEditEpisode = {
                inspectingFile = null
                editingFileEpisode = targetFile
            },
            onPlay = {
                inspectingFile = null
                selectedFileId = targetFile.id
                onPlayFile(targetFile.id, item.id, null)
            }
        )
    }
}

private fun movieVersionQualityScore(file: MediaFileEntity): Int {
    val specs = MediaFilenameParser.extractTechSpecs(file.fileName)
    var score = 0
    score += when (specs.resolution?.uppercase()) {
        "8K" -> 500
        "4K", "2160P" -> 400
        "2K", "1440P" -> 300
        "1080P" -> 200
        "720P" -> 100
        else -> 0
    }
    score += when (specs.hdr?.uppercase()) {
        "DV" -> 80
        "HDR10+" -> 70
        "HDR10" -> 60
        "HDR" -> 50
        else -> 0
    }
    score += when (specs.audio?.uppercase()) {
        "ATMOS" -> 40
        "TRUEHD" -> 35
        "DTS-HD" -> 30
        "FLAC" -> 25
        "DTS" -> 20
        "EAC3" -> 15
        else -> 0
    }
    if (file.fileName.endsWith(".mkv", ignoreCase = true)) score += 5
    return score
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun VideoTechParamsBottomSheet(
    file: MediaFileEntity,
    sourceName: String?,
    onDismiss: () -> Unit,
    onEditEpisode: () -> Unit = {},
    onPlay: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    var params by remember(file.id) { mutableStateOf<DetailedVideoParams?>(null) }

    LaunchedEffect(file.id) {
        params = VideoTechInspector.inspect(context, file, sourceName)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ext.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "视频详细参数",
                    color = ext.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onEditEpisode) {
                    Text("改显示名/集数", color = ext.textSecondary, fontWeight = FontWeight.Medium)
                }
                TextButton(onClick = onPlay) {
                    Text("播放此文件", color = ext.iconAccent, fontWeight = FontWeight.SemiBold)
                }
            }

            val detail = params
            if (detail == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ext.accent)
                    Spacer(Modifier.width(10.dp))
                    Text("正在解析媒体轨参数…", color = ext.textSecondary, fontSize = 13.5.sp)
                }
            } else {
                // 1. Overview
                TechParamGroupCard(title = "文件概况") {
                    TechParamRow("文件名", detail.fileName)
                    TechParamRow("封装容器", detail.containerFormat)
                    TechParamRow("文件大小", if (detail.fileSizeBytes > 0L) formatFileSize(detail.fileSizeBytes) else "未知")
                    TechParamRow("影片时长", if (detail.durationMs > 0L) formatDuration(detail.durationMs) else "起播后获取")
                    detail.overallBitrate?.let { TechParamRow("平均总码率", it) }
                    TechParamRow("来源 / 目录", "${detail.sourceSummary} · ${detail.parentFolder}")
                }

                // 2. Video Streams
                if (detail.videoStreams.isNotEmpty()) {
                    TechParamGroupCard(title = "视频流（${detail.videoStreams.size} 轨）") {
                        detail.videoStreams.forEachIndexed { i, v ->
                            val prefix = if (detail.videoStreams.size > 1) "#${i + 1} " else ""
                            TechParamRow("${prefix}视频编码", v.codec)
                            v.resolution?.let { TechParamRow("${prefix}分辨率", it) }
                            v.frameRate?.let { TechParamRow("${prefix}帧率", it) }
                            v.colorRange?.let { TechParamRow("${prefix}色彩 / 动态范围", it) }
                            v.bitrate?.let { TechParamRow("${prefix}视频码率", it) }
                        }
                    }
                }

                // 3. Audio Streams
                if (detail.audioStreams.isNotEmpty()) {
                    TechParamGroupCard(title = "音频流（${detail.audioStreams.size} 轨）") {
                        detail.audioStreams.forEachIndexed { i, a ->
                            val summary = listOfNotNull(
                                a.codec,
                                a.channels,
                                a.sampleRate,
                                a.bitrate,
                                a.language?.uppercase()
                            ).joinToString(" · ")
                            TechParamRow("音轨 ${i + 1}", summary)
                        }
                    }
                }

                // 4. Subtitle Streams
                if (detail.subtitleStreams.isNotEmpty()) {
                    TechParamGroupCard(title = "字幕流（${detail.subtitleStreams.size} 轨）") {
                        detail.subtitleStreams.forEachIndexed { i, s ->
                            val kind = if (s.isExternal) "外挂" else "内封"
                            val label = listOfNotNull(s.format, s.language).joinToString(" · ")
                            TechParamRow("$kind ${i + 1}", label)
                        }
                    }
                }

                if (detail.editionTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        detail.editionTags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ext.tintedBg
                            ) {
                                Text(
                                    text = tag,
                                    color = ext.iconAccent,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = detail.probeNote,
                    color = ext.textSecondary,
                    fontSize = 11.5.sp
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun TechParamGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            color = ext.textSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ext.pillTrack,
            border = BorderStroke(0.7.dp, ext.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun TechParamRow(label: String, value: String) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = ext.textSecondary,
            fontSize = 12.5.sp,
            modifier = Modifier.width(88.dp)
        )
        Text(
            text = value,
            color = ext.textPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Default,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun VidHubMetadataPipeRow(
    rating: Float?,
    dateLabel: String?,
    region: String?,
    genresCompact: String,
    specBadge: String?,
    fgPrimary: Color,
    fgSecondary: Color,
    isLightAmbient: Boolean
) {
    val segments = remember(dateLabel, region, genresCompact) {
        listOfNotNull(
            dateLabel?.takeIf { it.isNotBlank() },
            region?.takeIf { it.isNotBlank() },
            genresCompact.takeIf { it.isNotBlank() }
        )
    }
    val hasRating = rating != null && rating > 0f
    val pipeColor = fgSecondary.copy(alpha = 0.48f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (hasRating) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = if (isLightAmbient) Color(0xFFE69600) else Color(0xFFFFC107),
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = "%.1f".format(rating),
                color = fgPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        if (segments.isNotEmpty()) {
            if (hasRating) {
                Text(text = "  |  ", color = pipeColor, fontSize = 11.5.sp, maxLines = 1)
            }
            Text(
                text = segments.joinToString("  |  "),
                color = fgPrimary.copy(alpha = 0.90f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        if (!specBadge.isNullOrBlank()) {
            if (hasRating || segments.isNotEmpty()) {
                Text(text = "  |  ", color = pipeColor, fontSize = 11.5.sp, maxLines = 1)
            }
            Box(
                modifier = Modifier
                    .border(0.9.dp, fgSecondary.copy(alpha = 0.72f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 4.5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = specBadge,
                    color = fgPrimary.copy(alpha = 0.92f),
                    fontSize = 9.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VidHubBareActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSizeDp: Int = 24,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSizeDp.dp)
        )
    }
}

@Composable
private fun VidHubEpisodeCompactCard(
    file: MediaFileEntity,
    index: Int,
    title: String,
    progress: PlaybackProgressEntity?,
    isCurrentActive: Boolean,
    fgPrimary: Color,
    fgSecondary: Color,
    subtleSurface: Color,
    subtleBorder: Color,
    onClick: () -> Unit
) {
    val epNum = file.episodeNumber ?: (index + 1)
    val inProgress = progress != null && progress.positionMs > 2000L && !progress.isWatched
    val progressFrac = if (inProgress && progress!!.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.06f, 1f)
    } else 0f
    val totalMin = ((progress?.durationMs?.takeIf { it > 0L } ?: file.durationMs) / 60_000L).toInt()
    val metaLabel = when {
        inProgress -> "看到 ${formatDuration(progress!!.positionMs)}"
        progress?.isWatched == true -> "已看完"
        totalMin > 0 -> "${totalMin} 分钟"
        file.fileSize > 0L -> formatFileSize(file.fileSize)
        else -> "点击播放"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrentActive) fgPrimary.copy(alpha = 0.16f) else subtleSurface,
        border = BorderStroke(
            width = if (isCurrentActive) 1.3.dp else 0.7.dp,
            color = if (isCurrentActive) fgPrimary.copy(alpha = 0.78f) else subtleBorder.copy(alpha = 0.42f)
        ),
        modifier = Modifier
            .width(148.dp)
            .height(84.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if ((file.seasonNumber ?: 1) == 0) "SP" else "%02d".format(epNum),
                        color = fgPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (progress?.isWatched == true) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已看完",
                            tint = fgPrimary.copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp)
                        )
                    } else if (isCurrentActive) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "继续播放",
                            tint = fgPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = title,
                        color = fgPrimary.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = metaLabel,
                        color = fgSecondary.copy(alpha = 0.80f),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (progressFrac > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(fgPrimary.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFrac)
                            .fillMaxHeight()
                            .background(Color(0xFF7B61FF))
                    )
                }
            }
        }
    }
}

@Composable
private fun VidHubEpisodeLandscapeCard(
    file: MediaFileEntity,
    backdropFallback: String?,
    posterFallback: String?,
    title: String,
    progress: PlaybackProgressEntity?,
    isCurrentActive: Boolean,
    fgPrimary: Color,
    fgSecondary: Color,
    subtleBorder: Color,
    cardWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val inProgress = progress != null && progress.positionMs > 2000L && !progress.isWatched
    val progressFrac = if (inProgress && progress!!.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.04f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    width = if (isCurrentActive) 1.4.dp else 0.6.dp,
                    color = if (isCurrentActive) fgPrimary.copy(alpha = 0.85f) else subtleBorder.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            CinemaArtwork(
                imageUrl = sanitizeStillUrl(file.stillUrl) ?: backdropFallback,
                title = title,
                fallbackFile = file,
                fallbackImageUrl = posterFallback,
                fallbackAlignment = Alignment.TopCenter,
                isSeries = true,
                modifier = Modifier.fillMaxSize()
            )

            if (progress?.isWatched == true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.58f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已看完",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            if (progressFrac > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFrac)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            text = title,
            color = fgPrimary,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (inProgress) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = "看到 ${formatDuration(progress!!.positionMs)}",
                color = fgSecondary,
                fontSize = 11.5.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VidHubCastPortraitCard(
    member: CastMember,
    fgPrimary: Color,
    fgSecondary: Color,
    subtleSurface: Color,
    subtleBorder: Color
) {
    Column(
        modifier = Modifier.width(78.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(78.dp)
                .height(94.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(subtleSurface)
                .border(0.6.dp, subtleBorder.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            val initial = member.name.trim().firstOrNull()?.toString().orEmpty()
            Text(
                text = initial,
                color = fgPrimary.copy(alpha = 0.52f),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            if (!member.profileUrl.isNullOrBlank()) {
                AsyncImage(
                    model = member.profileUrl,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = member.name,
            color = fgPrimary,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        if (member.character.isNotBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = member.character,
                color = fgSecondary,
                fontSize = 10.5.sp,
                lineHeight = 13.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun QuickManageSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = ext.pillTrack,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ext.iconAccent,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = ext.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Text(text = subtitle, color = ext.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

private fun formatVidHubEpisodeCardTitle(
    file: MediaFileEntity,
    isSeries: Boolean,
    index: Int
): String {
    if (!isSeries) return file.fileName.substringBeforeLast('.')
    val epNum = file.episodeNumber ?: (index + 1)
    val raw = file.episodeTitle?.trim().orEmpty()
    val plainDefault = "第 $epNum 集"
    val compactDefault = "第${epNum}集"
    return when {
        raw.isEmpty() || raw == plainDefault || raw == compactDefault -> compactDefault
        (file.seasonNumber ?: 1) == 0 -> raw
        raw.startsWith("第") && raw.endsWith("集") && raw.length <= 8 -> raw.replace(" ", "")
        else -> "${epNum}. $raw"
    }
}

internal fun upgradeToHdPosterUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return url
        .replace("/s_ratio_poster/", "/l_ratio_poster/")
        .replace("/m_ratio_poster/", "/l_ratio_poster/")
        .replace("/w342/", "/w780/")
        .replace("/w500/", "/w780/")
}

/**
 * Samples poster pixels to synthesize VidHub's atmospheric canvas palette:
 * - Obsidian black for noir/high-contrast dark posters (`纸牌屋`)
 * - Soft celadon/pastel mist with dark charcoal text for airy light posters (`声之形`)
 * - Rich editorial muted hue for colorful anime/cinema posters (`紫罗兰永恒花园`, `租借女友`)
 */
internal fun extractVidHubAmbientPalette(bitmap: Bitmap): AmbientPaletteResult {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 2 || h <= 2) {
        return AmbientPaletteResult(Color(0xFF1A1E29), isLightTop = false)
    }

    // 1. Sample top band (status bar & `<` / `•••` region)
    var topLumSum = 0f
    var topSamples = 0
    val topMaxY = (h * 0.14f).toInt().coerceAtLeast(1)
    val topStepX = (w / 14).coerceAtLeast(1)
    val topStepY = (topMaxY / 4).coerceAtLeast(1)
    var ty = 0
    while (ty < topMaxY) {
        var tx = 0
        while (tx < w) {
            val px = bitmap.getPixel(tx, ty)
            val r = AndroidColor.red(px) / 255f
            val g = AndroidColor.green(px) / 255f
            val b = AndroidColor.blue(px) / 255f
            topLumSum += (0.2126f * r + 0.7152f * g + 0.0722f * b)
            topSamples++
            tx += topStepX
        }
        ty += topStepY
    }
    val avgTopLum = if (topSamples > 0) topLumSum / topSamples else 0f
    val isLightTop = avgTopLum > 0.66f

    // 2. Sample lower-middle to bottom region (`y` in 0.32..0.95) where poster melts into canvas
    val startY = (h * 0.32f).toInt().coerceIn(0, h - 1)
    val endY = (h * 0.96f).toInt().coerceIn(startY + 1, h)
    val stepX = (w / 22).coerceAtLeast(1)
    val stepY = ((endY - startY) / 22).coerceAtLeast(1)

    var rWeighted = 0.0
    var gWeighted = 0.0
    var bWeighted = 0.0
    var weightTotal = 0.0
    var nearBlackCount = 0
    var softLightCount = 0
    var totalCount = 0
    val hsv = FloatArray(3)

    var y = startY
    while (y < endY) {
        val yNorm = y.toFloat() / h.toFloat()
        val rowWeight = if (yNorm >= 0.62f) 2.2 else 1.0
        var x = (w * 0.05f).toInt()
        val maxX = (w * 0.95f).toInt().coerceAtLeast(x + 1)
        while (x < maxX) {
            val px = bitmap.getPixel(x, y)
            if (AndroidColor.alpha(px) >= 180) {
                AndroidColor.colorToHSV(px, hsv)
                val sat = hsv[1]
                val v = hsv[2]
                totalCount++
                if (v < 0.14f) nearBlackCount++
                if (v > 0.66f && sat < 0.30f) softLightCount++

                val chromaBoost = 1.0 + (sat * 0.65)
                val wgt = rowWeight * chromaBoost
                rWeighted += AndroidColor.red(px) * wgt
                gWeighted += AndroidColor.green(px) * wgt
                bWeighted += AndroidColor.blue(px) * wgt
                weightTotal += wgt
            }
            x += stepX
        }
        y += stepY
    }

    if (totalCount == 0 || weightTotal <= 0.0) {
        return AmbientPaletteResult(Color(0xFF1A1E29), isLightTop)
    }

    val nearBlackRatio = nearBlackCount.toFloat() / totalCount.toFloat()
    val softLightRatio = softLightCount.toFloat() / totalCount.toFloat()

    val avgR = (rWeighted / weightTotal).toInt().coerceIn(0, 255)
    val avgG = (gWeighted / weightTotal).toInt().coerceIn(0, 255)
    val avgB = (bWeighted / weightTotal).toInt().coerceIn(0, 255)
    AndroidColor.RGBToHSV(avgR, avgG, avgB, hsv)

    val finalColor = when {
        // Pure noir / pitch-black key art (e.g. House of Cards)
        nearBlackRatio >= 0.50f || hsv[2] < 0.13f -> {
            hsv[1] = (hsv[1] * 0.35f).coerceAtMost(0.18f)
            hsv[2] = hsv[2].coerceIn(0.03f, 0.08f)
            Color(AndroidColor.HSVToColor(hsv))
        }
        // Bright airy watercolor / pastel mist key art (e.g. A Silent Voice `声之形`)
        softLightRatio >= 0.48f && hsv[2] >= 0.62f -> {
            hsv[1] = (hsv[1] * 0.48f).coerceIn(0.04f, 0.16f)
            hsv[2] = hsv[2].coerceIn(0.71f, 0.78f)
            Color(AndroidColor.HSVToColor(hsv))
        }
        // Rich chromatic key art (e.g. Violet Evergarden warm taupe / Rent-a-Girlfriend slate indigo)
        else -> {
            hsv[1] = (hsv[1] * 0.82f).coerceIn(0.16f, 0.44f)
            hsv[2] = hsv[2].coerceIn(0.34f, 0.58f)
            Color(AndroidColor.HSVToColor(hsv))
        }
    }

    return AmbientPaletteResult(ambientColor = finalColor, isLightTop = isLightTop)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManualMatchAndEpisodeSheet(
    initialQuery: String,
    itemFiles: List<MediaFileEntity>,
    hasTmdbKey: Boolean,
    onDismiss: () -> Unit,
    onSearch: suspend (String) -> List<TmdbCandidate>,
    onFetchSeasons: suspend (tmdbId: Int, mediaType: MediaType) -> List<TmdbSeasonSummary>,
    onFetchSeasonEpisodes: suspend (tmdbId: Int, seasonNumber: Int) -> List<TmdbEpisodeInfo>,
    onApply: suspend (tmdbId: Int, mediaType: MediaType, queryHint: String, fileEpisodeBindings: Map<String, Pair<Int, Int>>) -> Result<MediaItemEntity>
) {
    val ext = LocalCineVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var query by remember { mutableStateOf(initialQuery) }
    var directTmdbId by remember { mutableStateOf("") }
    var directType by remember { mutableStateOf(MediaType.MOVIE) }
    var searching by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<TmdbCandidate>>(emptyList()) }

    // Step 2 state: user picked a TV / Anime candidate and wants to select exact season & episode(s)
    var selectedSeriesCandidate by remember { mutableStateOf<TmdbCandidate?>(null) }
    var seasons by remember { mutableStateOf<List<TmdbSeasonSummary>>(emptyList()) }
    var activeSeason by remember { mutableIntStateOf(itemFiles.firstOrNull()?.seasonNumber?.takeIf { it >= 0 } ?: 1) }
    var seasonEpisodes by remember { mutableStateOf<List<TmdbEpisodeInfo>>(emptyList()) }
    var loadingEpisodes by remember { mutableStateOf(false) }
    var batchStartEp by remember { mutableIntStateOf(1) }
    var activeBindingFileId by remember { mutableStateOf<String?>(itemFiles.firstOrNull()?.id) }
    var fileBindings by remember(itemFiles) {
        mutableStateOf(
            itemFiles.mapIndexed { idx, f ->
                f.id to ((f.seasonNumber ?: 1) to (f.episodeNumber ?: (idx + 1)))
            }.toMap()
        )
    }

    LaunchedEffect(selectedSeriesCandidate) {
        val cand = selectedSeriesCandidate ?: return@LaunchedEffect
        loadingEpisodes = true
        val fetchedSeasons = onFetchSeasons(cand.tmdbId, cand.mediaType)
        seasons = fetchedSeasons
        val initialS = fetchedSeasons.firstOrNull { it.seasonNumber == activeSeason }?.seasonNumber
            ?: fetchedSeasons.firstOrNull { it.seasonNumber > 0 }?.seasonNumber
            ?: 1
        activeSeason = initialS
        seasonEpisodes = onFetchSeasonEpisodes(cand.tmdbId, initialS)
        loadingEpisodes = false
    }

    LaunchedEffect(selectedSeriesCandidate, activeSeason) {
        val cand = selectedSeriesCandidate ?: return@LaunchedEffect
        loadingEpisodes = true
        seasonEpisodes = onFetchSeasonEpisodes(cand.tmdbId, activeSeason)
        loadingEpisodes = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ext.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val activeSeries = selectedSeriesCandidate
            if (activeSeries == null) {
                // =================================================================
                // STEP 1: Search Movies / Series / Anime (or Bind by TMDB ID)
                // =================================================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "手动搜索与匹配",
                            color = ext.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (hasTmdbKey) "支持搜片名、选具体剧集（季/集）或按 TMDB ID 绑定，原始文件不动"
                            else "输入中/英文片名检索，支持自由选择具体剧集（季/集），原始文件不动",
                            color = ext.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("关闭", color = ext.textSecondary)
                    }
                }

                itemFiles.firstOrNull()?.fileName?.takeIf { it.isNotBlank() }?.let { raw ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.pillTrack,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (itemFiles.size > 1) "原文件：$raw 等 ${itemFiles.size} 个文件" else "原文件：$raw",
                            color = ext.textSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("输入片名搜索（如：罗小黑战记）") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = !searching && query.isNotBlank(),
                        onClick = {
                            scope.launch {
                                searching = true
                                status = null
                                candidates = onSearch(query)
                                if (candidates.isEmpty()) status = "未找到匹配结果，可精简关键词再试"
                                searching = false
                            }
                        }
                    ) { Text(if (searching) "…" else "搜索") }
                }

                status?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 18.dp)
                ) {
                    if (candidates.isNotEmpty()) {
                        items(candidates.take(10), key = { "${it.tmdbId}|${it.mediaType.name}|${it.title}" }) { c ->
                            val isEpisodicCandidate = c.mediaType == MediaType.SERIES || c.mediaType == MediaType.ANIME
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.card,
                                border = BorderStroke(0.8.dp, ext.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !applying) {
                                        if (isEpisodicCandidate) {
                                            selectedSeriesCandidate = c
                                        } else {
                                            scope.launch {
                                                applying = true
                                                status = null
                                                val res = onApply(c.tmdbId, c.mediaType, query, emptyMap())
                                                applying = false
                                                res.onSuccess {
                                                    android.widget.Toast.makeText(context, "已匹配为「${it.title}」", android.widget.Toast.LENGTH_SHORT).show()
                                                    onDismiss()
                                                }.onFailure { status = "更新失败: ${it.message}" }
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(42.dp)
                                            .height(60.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                    ) {
                                        CinemaArtwork(
                                            imageUrl = c.posterUrl,
                                            title = c.title,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = "${c.title} (${c.year ?: "未知年份"})",
                                            color = ext.textPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                c.mediaType.label,
                                                c.rating?.takeIf { it > 0f }?.let { "★ ${"%.1f".format(it)}" }
                                            ).joinToString(" · "),
                                            color = ext.textSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (isEpisodicCandidate) {
                                        Surface(
                                            shape = CircleShape,
                                            color = ext.tintedBg
                                        ) {
                                            Text(
                                                text = "选季/集 ›",
                                                color = ext.iconAccent,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "选择",
                                            color = ext.iconAccent,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (hasTmdbKey) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = ext.hairline)
                            Spacer(Modifier.height(8.dp))
                            Text("或直接输入 TMDB ID 精准绑定", color = ext.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = directTmdbId,
                                onValueChange = { directTmdbId = it.filter(Char::isDigit) },
                                label = { Text("TMDB ID（纯数字）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(MediaType.MOVIE, MediaType.SERIES, MediaType.ANIME).forEach { mt ->
                                    FilterChip(
                                        selected = directType == mt,
                                        onClick = { directType = mt },
                                        label = { Text(mt.label) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = directTmdbId.toIntOrNull() != null && !applying,
                                    onClick = {
                                        val id = directTmdbId.toIntOrNull() ?: return@OutlinedButton
                                        if (directType == MediaType.SERIES || directType == MediaType.ANIME) {
                                            selectedSeriesCandidate = TmdbCandidate(
                                                tmdbId = id,
                                                mediaType = directType,
                                                title = query.ifBlank { "TMDB #$id" },
                                                originalTitle = null,
                                                year = null,
                                                rating = null,
                                                overview = null,
                                                posterUrl = null,
                                                backdropUrl = null
                                            )
                                        } else {
                                            scope.launch {
                                                applying = true
                                                val res = onApply(id, directType, query, emptyMap())
                                                applying = false
                                                res.onSuccess { onDismiss() }
                                                    .onFailure { status = "直查失败: ${it.message}" }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (directType == MediaType.MOVIE) "按 TMDB ID 绑定电影" else "按 TMDB ID 进入选季/集 ›")
                                }
                            }
                        }
                    }
                }
            } else {
                // =================================================================
                // STEP 2: Choose Specific Season & Episode(s) for Series / Anime
                // =================================================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { selectedSeriesCandidate = null },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("‹ 重搜", color = ext.iconAccent, fontWeight = FontWeight.SemiBold)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeSeries.title,
                            color = ext.textPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "为本地/网盘文件指定具体所属的季与集（不动原文件）",
                            color = ext.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    TextButton(
                        enabled = !applying,
                        onClick = {
                            scope.launch {
                                applying = true
                                status = null
                                val res = onApply(activeSeries.tmdbId, activeSeries.mediaType, query, emptyMap())
                                applying = false
                                res.onSuccess {
                                    android.widget.Toast.makeText(context, "已匹配剧集「${it.title}」", android.widget.Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }.onFailure { status = "匹配失败: ${it.message}" }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("仅匹配整部剧", color = ext.textSecondary, fontSize = 12.5.sp)
                    }
                }

                // Season Selector Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(seasons, key = { it.seasonNumber }) { s ->
                        val selected = activeSeason == s.seasonNumber
                        val label = if (s.episodeCount > 0) "${s.name} (${s.episodeCount}集)" else s.name
                        FilterChip(
                            selected = selected,
                            onClick = { activeSeason = s.seasonNumber },
                            label = { Text(label, fontSize = 12.5.sp) }
                        )
                    }
                }

                // Multi-file quick batch remap bar
                if (itemFiles.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.card,
                        border = BorderStroke(0.7.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("批量顺排起始集：", color = ext.textSecondary, fontSize = 12.sp)
                            Surface(
                                onClick = { batchStartEp = (batchStartEp - 1).coerceAtLeast(1) },
                                shape = CircleShape,
                                color = ext.pillTrack,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Remove, contentDescription = null, tint = ext.textPrimary, modifier = Modifier.size(15.dp))
                                }
                            }
                            Text("第 $batchStartEp 集", color = ext.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Surface(
                                onClick = { batchStartEp = (batchStartEp + 1).coerceAtMost(999) },
                                shape = CircleShape,
                                color = ext.pillTrack,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = ext.textPrimary, modifier = Modifier.size(15.dp))
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(
                                onClick = {
                                    fileBindings = itemFiles.mapIndexed { idx, f ->
                                        f.id to (activeSeason to (batchStartEp + idx))
                                    }.toMap()
                                },
                                shape = CircleShape,
                                color = ext.tintedBg
                            ) {
                                Text(
                                    text = "全部设为第${activeSeason}季",
                                    color = ext.iconAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Active file selector (when multiple files exist)
                val currentFile = itemFiles.firstOrNull { it.id == activeBindingFileId } ?: itemFiles.firstOrNull()
                val currentBinding = currentFile?.let { fileBindings[it.id] } ?: (activeSeason to 1)

                if (itemFiles.size > 1) {
                    Text(
                        text = "点击下方文件可单独指定其对应集数（共 ${itemFiles.size} 个文件）：",
                        color = ext.textSecondary,
                        fontSize = 12.sp
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(itemFiles, key = { _, f -> f.id }) { idx, f ->
                            val isAct = f.id == currentFile?.id
                            val (bs, be) = fileBindings[f.id] ?: (activeSeason to (idx + 1))
                            Surface(
                                onClick = {
                                    activeBindingFileId = f.id
                                    activeSeason = bs
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isAct) ext.tintedBg else ext.card,
                                border = BorderStroke(
                                    width = if (isAct) 1.2.dp else 0.7.dp,
                                    color = if (isAct) ext.iconAccent else ext.cardBorder
                                )
                            ) {
                                Column(
                                    modifier = Modifier.widthIn(max = 180.dp).padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "S${bs.toString().padStart(2, '0')}E${be.toString().padStart(2, '0')}",
                                        color = if (isAct) ext.iconAccent else ext.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = f.fileName,
                                        color = ext.textSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Manual exact Season / Episode Stepper for current file
                if (currentFile != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.card,
                        border = BorderStroke(0.7.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "当前文件：${currentFile.fileName}",
                                color = ext.textSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("已绑定：", color = ext.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Surface(
                                    onClick = {
                                        val nextEp = (currentBinding.second - 1).coerceAtLeast(1)
                                        fileBindings = fileBindings + (currentFile.id to (activeSeason to nextEp))
                                    },
                                    shape = CircleShape,
                                    color = ext.pillTrack,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Remove, contentDescription = null, tint = ext.textPrimary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Text(
                                    text = if (activeSeason == 0) "特典 第 ${currentBinding.second} 集" else "第 $activeSeason 季 · 第 ${currentBinding.second} 集",
                                    color = ext.iconAccent,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    onClick = {
                                        val nextEp = (currentBinding.second + 1).coerceAtMost(999)
                                        fileBindings = fileBindings + (currentFile.id to (activeSeason to nextEp))
                                    },
                                    shape = CircleShape,
                                    color = ext.pillTrack,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, tint = ext.textPrimary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Real TMDB Season Episode Picker List (when available)
                if (loadingEpisodes) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ext.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("正在加载第 $activeSeason 季分集列表…", color = ext.textSecondary, fontSize = 12.5.sp)
                    }
                } else if (seasonEpisodes.isNotEmpty() && currentFile != null) {
                    Text(
                        text = "点选具体剧集直接绑定给「${currentFile.fileName}」：",
                        color = ext.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(seasonEpisodes, key = { it.episodeNumber }) { ep ->
                            val isChosen = currentBinding.first == activeSeason && currentBinding.second == ep.episodeNumber
                            Surface(
                                onClick = {
                                    fileBindings = fileBindings + (currentFile.id to (activeSeason to ep.episodeNumber))
                                },
                                shape = RoundedCornerShape(11.dp),
                                color = if (isChosen) ext.tintedBg else ext.card,
                                border = BorderStroke(
                                    width = if (isChosen) 1.2.dp else 0.7.dp,
                                    color = if (isChosen) ext.iconAccent else ext.cardBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(72.dp)
                                            .height(42.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ext.pillTrack),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!ep.stillUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = ep.stillUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = "E${ep.episodeNumber.toString().padStart(2, '0')}",
                                                color = ext.textSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "第 ${ep.episodeNumber} 集" + (ep.title?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                            color = if (isChosen) ext.iconAccent else ext.textPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        ep.overview?.takeIf { it.isNotBlank() }?.let { ov ->
                                            Text(
                                                text = ov,
                                                color = ext.textSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (isChosen) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "已选",
                                            tint = ext.iconAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                status?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Button(
                    enabled = !applying,
                    onClick = {
                        scope.launch {
                            applying = true
                            status = null
                            val res = onApply(
                                activeSeries.tmdbId,
                                activeSeries.mediaType,
                                query,
                                fileBindings
                            )
                            applying = false
                            res.onSuccess {
                                android.widget.Toast.makeText(context, "已匹配「${it.title}」并更新剧集绑定", android.widget.Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }.onFailure { status = "保存失败: ${it.message}" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (applying) "正在保存并拉取剧集信息…" else "确认匹配并保存剧集绑定",
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenameDisplayOnlyDialog(
    currentTitle: String,
    currentYear: Int?,
    currentType: MediaType,
    rawFileName: String?,
    onDismiss: () -> Unit,
    onConfirm: suspend (newTitle: String, newYear: Int?, newType: MediaType?, alsoRematch: Boolean) -> Result<MediaItemEntity>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var titleText by remember { mutableStateOf(currentTitle) }
    var yearText by remember { mutableStateOf(currentYear?.toString().orEmpty()) }
    var selectedType by remember { mutableStateOf(currentType) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("修改显示名（原始文件不动）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "仅修改 Lumo 片库里的显示名称与分类，绝不会修改网盘或本地硬盘里的原始文件名。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!rawFileName.isNullOrBlank()) {
                    Text(
                        text = "原文件：$rawFileName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text("显示片名（如：罗小黑战记）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = yearText,
                    onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
                    label = { Text("年份（可选，如：2019）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(MediaType.MOVIE, MediaType.SERIES, MediaType.ANIME, MediaType.OTHER).forEach { mt ->
                        FilterChip(
                            selected = selectedType == mt,
                            onClick = { selectedType = mt },
                            label = { Text(mt.label) }
                        )
                    }
                }
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    enabled = !saving && titleText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            saving = true
                            errorMsg = null
                            val res = onConfirm(titleText, yearText.toIntOrNull(), selectedType, false)
                            saving = false
                            res.onSuccess {
                                android.widget.Toast.makeText(context, "已改名为「${it.title}」（原文件未改动）", android.widget.Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }.onFailure { errorMsg = it.message }
                        }
                    }
                ) { Text("仅改名") }
                Button(
                    enabled = !saving && titleText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            saving = true
                            errorMsg = null
                            val res = onConfirm(titleText, yearText.toIntOrNull(), selectedType, true)
                            saving = false
                            res.onSuccess {
                                val tip = if (!it.posterUrl.isNullOrBlank()) {
                                    "已改名为「${it.title}」并匹配到海报"
                                } else {
                                    "已改名为「${it.title}」（暂未搜到海报，可点击手动搜索）"
                                }
                                android.widget.Toast.makeText(context, tip, android.widget.Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }.onFailure { errorMsg = it.message }
                        }
                    }
                ) { Text(if (saving) "匹配中…" else "改名并匹配海报") }
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun EditFileEpisodeDialog(
    file: MediaFileEntity,
    onDismiss: () -> Unit,
    onSave: suspend (customDisplayTitle: String?, seasonNumber: Int?, episodeNumber: Int?) -> Result<MediaFileEntity>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var displayTitle by remember { mutableStateOf(file.episodeTitle.orEmpty()) }
    var seasonText by remember { mutableStateOf(file.seasonNumber?.toString().orEmpty()) }
    var episodeText by remember { mutableStateOf(file.episodeNumber?.toString().orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("修改单集显示名与季/集号") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "原文件：${file.fileName}（原始文件不会被修改）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = displayTitle,
                    onValueChange = { displayTitle = it },
                    label = { Text("本集显示名（留空则自动拉取或显示集数）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = seasonText,
                        onValueChange = { seasonText = it.filter(Char::isDigit).take(3) },
                        label = { Text("第几季 (0=特典)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = episodeText,
                        onValueChange = { episodeText = it.filter(Char::isDigit).take(4) },
                        label = { Text("第几集") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    scope.launch {
                        saving = true
                        errorMsg = null
                        val res = onSave(
                            displayTitle.trim().takeIf { it.isNotEmpty() },
                            seasonText.toIntOrNull(),
                            episodeText.toIntOrNull()
                        )
                        saving = false
                        res.onSuccess {
                            android.widget.Toast.makeText(context, "已保存单集显示名与季/集映射", android.widget.Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.onFailure { errorMsg = it.message }
                    }
                }
            ) { Text(if (saving) "保存中…" else "保存") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun SkipIntroDialog(
    currentSec: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var secText by remember { mutableStateOf(currentSec.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置片头跳过时长（秒）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("设置为 0 表示不自动跳过；常见剧集片头为 85~100 秒。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = secText,
                    onValueChange = { secText = it.filter(Char::isDigit) },
                    label = { Text("片头秒数") },
                    singleLine = true
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(secText.toIntOrNull() ?: 0) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
