package io.github.cinevault.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import io.github.cinevault.player.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.model.SubtitleVisualStyle
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Lumo UI v2 Brand Logo (`// Lumo`) & Bespoke Minimalist Line Icons
// ---------------------------------------------------------------------------

@Composable
fun LumoBrandLogo(
    modifier: Modifier = Modifier,
    textSizeSp: Float = 20f,
    textColor: Color = LocalCineVaultColors.current.textPrimary
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_lumo_mark),
            contentDescription = null,
            modifier = Modifier.size((textSizeSp * 1.2f).dp)
        )
        Text(
            text = "Lumo",
            color = textColor,
            fontSize = textSizeSp.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp
        )
    }
}

enum class LumoIconType {
    HOME,
    NAS,
    SLIDERS,
    FOLDER,
    CLOUD,
    LINK,
    MOVIE_FILM,
    TV_SERIES,
    ANIME_SPARK,
    OTHER_GRID,
    PLUS,
    REFRESH,
    SUN,
    EQUALIZER,
    SORT_DESC,
    HISTORY_CLOCK,
    ASPECT_FIT,
    ASPECT_ORIGINAL,
    ASPECT_FILL
}

@Composable
fun LumoOutlineIcon(
    type: LumoIconType,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidth: Dp = 1.65.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height

        when (type) {
            LumoIconType.HOME -> {
                val house = Path().apply {
                    moveTo(w * 0.16f, h * 0.44f)
                    lineTo(w * 0.50f, h * 0.15f)
                    lineTo(w * 0.84f, h * 0.44f)
                    lineTo(w * 0.84f, h * 0.84f)
                    lineTo(w * 0.16f, h * 0.84f)
                    close()
                }
                drawPath(house, color = tint, style = stroke)
                val door = Path().apply {
                    moveTo(w * 0.41f, h * 0.84f)
                    lineTo(w * 0.41f, h * 0.58f)
                    lineTo(w * 0.59f, h * 0.58f)
                    lineTo(w * 0.59f, h * 0.84f)
                }
                drawPath(door, color = tint, style = stroke)
            }

            LumoIconType.NAS -> {
                val body = Path().apply {
                    moveTo(w * 0.25f, h * 0.24f)
                    lineTo(w * 0.75f, h * 0.24f)
                    lineTo(w * 0.87f, h * 0.62f)
                    lineTo(w * 0.87f, h * 0.78f)
                    lineTo(w * 0.13f, h * 0.78f)
                    lineTo(w * 0.13f, h * 0.62f)
                    close()
                }
                drawPath(body, color = tint, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.15f, h * 0.59f),
                    end = Offset(w * 0.85f, h * 0.59f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }

            LumoIconType.SLIDERS -> {
                val ys = listOf(h * 0.30f, h * 0.70f)
                val knobs = listOf(w * 0.36f, w * 0.66f)
                ys.forEachIndexed { i, y ->
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.14f, y),
                        end = Offset(w * 0.86f, y),
                        strokeWidth = sw,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = tint,
                        radius = w * 0.09f,
                        center = Offset(knobs[i], y),
                        style = Stroke(width = sw)
                    )
                }
            }

            LumoIconType.FOLDER -> {
                val folder = Path().apply {
                    moveTo(w * 0.14f, h * 0.24f)
                    lineTo(w * 0.41f, h * 0.24f)
                    lineTo(w * 0.50f, h * 0.35f)
                    lineTo(w * 0.86f, h * 0.35f)
                    lineTo(w * 0.86f, h * 0.78f)
                    lineTo(w * 0.14f, h * 0.78f)
                    close()
                }
                drawPath(folder, color = tint, style = stroke)
            }

            LumoIconType.CLOUD -> {
                val cloud = Path().apply {
                    moveTo(w * 0.28f, h * 0.75f)
                    cubicTo(w * 0.14f, h * 0.75f, w * 0.12f, h * 0.54f, w * 0.25f, h * 0.49f)
                    cubicTo(w * 0.27f, h * 0.30f, w * 0.46f, h * 0.22f, w * 0.60f, h * 0.32f)
                    cubicTo(w * 0.69f, h * 0.31f, w * 0.77f, h * 0.38f, w * 0.77f, h * 0.48f)
                    cubicTo(w * 0.88f, h * 0.50f, w * 0.89f, h * 0.75f, w * 0.74f, h * 0.75f)
                    close()
                }
                drawPath(cloud, color = tint, style = stroke)
            }

            LumoIconType.LINK -> {
                rotate(degrees = -45f, pivot = center) {
                    val pillH = h * 0.24f
                    val pillW = w * 0.44f
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * 0.12f, h * 0.5f - pillH / 2f),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
                        style = stroke
                    )
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * 0.44f, h * 0.5f - pillH / 2f),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
                        style = stroke
                    )
                }
            }

            LumoIconType.MOVIE_FILM -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.20f),
                    size = Size(w * 0.72f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.32f, h * 0.20f), Offset(w * 0.32f, h * 0.80f), sw)
                drawLine(tint, Offset(w * 0.68f, h * 0.20f), Offset(w * 0.68f, h * 0.80f), sw)
                drawLine(tint, Offset(w * 0.14f, h * 0.50f), Offset(w * 0.32f, h * 0.50f), sw)
                drawLine(tint, Offset(w * 0.68f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), sw)
            }

            LumoIconType.TV_SERIES -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.30f),
                    size = Size(w * 0.72f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.34f, h * 0.16f), Offset(w * 0.50f, h * 0.30f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.66f, h * 0.16f), Offset(w * 0.50f, h * 0.30f), sw, StrokeCap.Round)
            }

            LumoIconType.ANIME_SPARK -> {
                val star = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    quadraticTo(w * 0.54f, h * 0.44f, w * 0.88f, h * 0.50f)
                    quadraticTo(w * 0.54f, h * 0.56f, w * 0.50f, h * 0.88f)
                    quadraticTo(w * 0.46f, h * 0.56f, w * 0.12f, h * 0.50f)
                    quadraticTo(w * 0.46f, h * 0.44f, w * 0.50f, h * 0.12f)
                    close()
                }
                drawPath(star, color = tint, style = stroke)
                drawCircle(color = tint, radius = sw * 0.75f, center = Offset(w * 0.78f, h * 0.22f))
            }

            LumoIconType.OTHER_GRID -> {
                val boxSize = Size(w * 0.28f, h * 0.28f)
                val cr = CornerRadius(w * 0.06f, w * 0.06f)
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.16f), boxSize, cr, stroke)
                drawRoundRect(tint, Offset(w * 0.56f, h * 0.16f), boxSize, cr, stroke)
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.56f), boxSize, cr, stroke)
                drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), boxSize, cr, stroke)
            }

            LumoIconType.PLUS -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.20f), Offset(w * 0.50f, h * 0.80f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.50f), Offset(w * 0.80f, h * 0.50f), sw, StrokeCap.Round)
            }

            LumoIconType.REFRESH -> {
                drawArc(
                    color = tint,
                    startAngle = -55f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = stroke
                )
                val arrow = Path().apply {
                    moveTo(w * 0.64f, h * 0.18f)
                    lineTo(w * 0.84f, h * 0.20f)
                    lineTo(w * 0.78f, h * 0.38f)
                }
                drawPath(arrow, color = tint, style = stroke)
            }

            LumoIconType.SUN -> {
                drawCircle(color = tint, radius = w * 0.20f, center = center, style = stroke)
                for (i in 0 until 8) {
                    val rad = (i * 45.0) * PI / 180.0
                    val r1 = w * 0.31f
                    val r2 = w * 0.42f
                    drawLine(
                        color = tint,
                        start = Offset(center.x + (cos(rad) * r1).toFloat(), center.y + (sin(rad) * r1).toFloat()),
                        end = Offset(center.x + (cos(rad) * r2).toFloat(), center.y + (sin(rad) * r2).toFloat()),
                        strokeWidth = sw,
                        cap = StrokeCap.Round
                    )
                }
            }

            LumoIconType.EQUALIZER -> {
                val barW = sw * 1.15f
                drawLine(tint, Offset(w * 0.24f, h * 0.40f), Offset(w * 0.24f, h * 0.68f), barW, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.78f), barW, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.76f, h * 0.34f), Offset(w * 0.76f, h * 0.72f), barW, StrokeCap.Round)
            }

            LumoIconType.SORT_DESC -> {
                drawLine(tint, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.60f, h * 0.30f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.52f), Offset(w * 0.48f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.74f), Offset(w * 0.36f, h * 0.74f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.28f), Offset(w * 0.74f, h * 0.76f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.64f), Offset(w * 0.74f, h * 0.76f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.86f, h * 0.64f), Offset(w * 0.74f, h * 0.76f), sw, StrokeCap.Round)
            }

            LumoIconType.HISTORY_CLOCK -> {
                drawArc(
                    color = tint,
                    startAngle = -140f,
                    sweepAngle = 310f,
                    useCenter = false,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.34f), Offset(w * 0.50f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.64f, h * 0.60f), sw, StrokeCap.Round)
            }

            LumoIconType.ASPECT_FIT -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.22f),
                    size = Size(w * 0.76f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.12f, h * 0.34f), Offset(w * 0.88f, h * 0.34f), sw * 0.8f)
                drawLine(tint, Offset(w * 0.12f, h * 0.66f), Offset(w * 0.88f, h * 0.66f), sw * 0.8f)
            }

            LumoIconType.ASPECT_ORIGINAL -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.22f),
                    size = Size(w * 0.76f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.34f, h * 0.38f),
                    size = Size(w * 0.32f, h * 0.24f),
                    cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                    style = stroke
                )
            }

            LumoIconType.ASPECT_FILL -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.22f),
                    size = Size(w * 0.76f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                // Outward expand arrows inside
                drawLine(tint, Offset(w * 0.28f, h * 0.36f), Offset(w * 0.42f, h * 0.50f), sw * 0.9f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.36f), Offset(w * 0.40f, h * 0.36f), sw * 0.9f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.36f), Offset(w * 0.28f, h * 0.48f), sw * 0.9f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.72f, h * 0.64f), Offset(w * 0.58f, h * 0.50f), sw * 0.9f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.72f, h * 0.64f), Offset(w * 0.60f, h * 0.64f), sw * 0.9f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.72f, h * 0.64f), Offset(w * 0.72f, h * 0.52f), sw * 0.9f, StrokeCap.Round)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Lumo UI v2 Flat Navigation Headers, Underlined Tabs & Flat Hairline Rows
// ---------------------------------------------------------------------------

@Composable
fun LumoFlatHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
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
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            color = ext.textPrimary,
            fontSize = if (onBack != null) 20.sp else 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

data class LumoUnderlineTabSpec(
    val id: String,
    val label: String,
    val count: Int? = null
)

@Composable
fun LumoUnderlineTabs(
    tabs: List<LumoUnderlineTabSpec>,
    selectedId: String,
    onSelect: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val compactSpacing = if (tabs.size >= 4) 15.dp else 22.dp
    val labelFontSize = if (tabs.size >= 4) 14.5.sp else 15.sp
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(compactSpacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val selected = tab.id == selectedId
                    Column(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(tab.id) }
                            .padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = tab.label,
                                color = if (selected) ext.textPrimary else ext.textSecondary,
                                fontSize = labelFontSize,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (tab.count != null) {
                                Text(
                                    text = "${tab.count}",
                                    color = ext.textSecondary.copy(alpha = 0.8f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(bottom = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .width(if (selected) 26.dp else 0.dp)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(if (selected) ext.accent else Color.Transparent)
                        )
                    }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)
    }
}

@Composable
fun LumoFlatSectionTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Text(
        text = text,
        color = ext.textSecondary,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier.padding(top = 20.dp, bottom = 6.dp)
    )
}

@Composable
fun LumoFlatRow(
    title: String,
    onClick: (() -> Unit)? = null,
    leadingIcon: LumoIconType? = null,
    trailingValue: String? = null,
    showChevron: Boolean = true,
    subtitle: String? = null,
    showDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                LumoOutlineIcon(
                    type = leadingIcon,
                    tint = ext.textSecondary,
                    size = 19.dp,
                    strokeWidth = 1.6.dp
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = ext.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = ext.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!trailingValue.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = trailingValue,
                    color = ext.textSecondary,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron && onClick != null) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = ext.textSecondary.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)
        }
    }
}

@Composable
fun LumoFlatSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    showDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title,
                    color = ext.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = ext.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            LumoToggleSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.7.dp, color = ext.hairline)
        }
    }
}

/**
 * Sleek stepless continuous slider matching Lumo UI v2 minimalist styling.
 * Supports solid accent fill or custom gradient track brush (e.g. Hue / Saturation).
 */
@Composable
fun LumoContinuousSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    trackBrush: Brush? = null,
    activeColor: Color = LocalCineVaultColors.current.accent,
    inactiveColor: Color = LocalCineVaultColors.current.pillTrack,
    thumbColor: Color = Color.White,
    thumbBorderColor: Color = LocalCineVaultColors.current.cardBorder,
    trackHeight: Dp = 5.dp,
    thumbRadius: Dp = 8.5.dp
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + frac * span)
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + frac * span)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val th = trackHeight.toPx()
            val tr = thumbRadius.toPx()
            val y = (size.height - th) / 2f
            val cr = CornerRadius(th / 2f, th / 2f)

            if (trackBrush != null) {
                drawRoundRect(
                    brush = trackBrush,
                    topLeft = Offset(0f, y),
                    size = Size(size.width, th),
                    cornerRadius = cr
                )
            } else {
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, y),
                    size = Size(size.width, th),
                    cornerRadius = cr
                )
                val activeW = (size.width * fraction).coerceIn(0f, size.width)
                if (activeW > 0f) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(0f, y),
                        size = Size(activeW, th),
                        cornerRadius = cr
                    )
                }
            }

            val cx = (size.width * fraction).coerceIn(tr, (size.width - tr).coerceAtLeast(tr))
            val cy = size.height / 2f
            drawCircle(
                color = Color.Black.copy(alpha = 0.22f),
                radius = tr + 1.2.dp.toPx(),
                center = Offset(cx, cy + 0.8.dp.toPx())
            )
            drawCircle(color = thumbColor, radius = tr, center = Offset(cx, cy))
            drawCircle(
                color = thumbBorderColor,
                radius = tr,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

val LumoHueSpectrumColors = listOf(
    Color(0xFFFF3B30),
    Color(0xFFFFCC00),
    Color(0xFF34C759),
    Color(0xFF00C7BE),
    Color(0xFF007AFF),
    Color(0xFFAF52DE),
    Color(0xFFFF2D55),
    Color(0xFFFF3B30)
)

fun subtitleHsvToArgb(hue: Float, sat: Float, value: Float = 1f): Long {
    val h = ((hue % 360f) + 360f) % 360f
    val s = sat.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
    return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
}

data class SubtitleHsv(
    val hue: Float,
    val saturation: Float,
    val value: Float
)

fun subtitleArgbToHsv3(argb: Long): SubtitleHsv {
    val r = ((argb shr 16) and 0xFFL).toFloat() / 255f
    val g = ((argb shr 8) and 0xFFL).toFloat() / 255f
    val b = (argb and 0xFFL).toFloat() / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val sat = if (max <= 0.0001f) 0f else (delta / max).coerceIn(0f, 1f)
    val hue = when {
        delta <= 0.0001f -> 48f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    return SubtitleHsv(
        hue = ((hue % 360f) + 360f) % 360f,
        saturation = sat,
        value = max.coerceIn(0f, 1f)
    )
}

fun subtitleArgbToHsv(argb: Long): Pair<Float, Float> {
    val hsv = subtitleArgbToHsv3(argb)
    return hsv.hue to hsv.saturation
}

fun formatArgbHex(argb: Long): String {
    val rgb = argb and 0xFFFFFFL
    return "#%06X".format(rgb)
}

fun formatSubtitlePosLabel(bottomPaddingDp: Float): String {
    val pct = ((bottomPaddingDp / 200f) * 100f).roundToInt().coerceIn(0, 100)
    val zone = when {
        pct <= 12 -> "底部黑边"
        pct <= 34 -> "偏下"
        pct >= 88 -> "顶部黑边"
        pct >= 66 -> "偏上"
        else -> "居中"
    }
    return "$zone $pct%"
}

/**
 * 2D Color Palette (Hue X-axis × Brightness Y-axis) like video editing apps.
 */
@Composable
fun LumoColorPalette2D(
    hue: Float,
    saturation: Float,
    value: Float,
    onPickHueValue: (newHue: Float, newValue: Float) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 104.dp
) {
    val ext = LocalCineVaultColors.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var heightPx by remember { mutableFloatStateOf(1f) }
    val thumbColor = Color(subtitleHsvToArgb(hue, saturation, value))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, ext.cardBorder, RoundedCornerShape(10.dp))
            .onSizeChanged {
                widthPx = it.width.toFloat().coerceAtLeast(1f)
                heightPx = it.height.toFloat().coerceAtLeast(1f)
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fx = (offset.x / widthPx).coerceIn(0f, 1f)
                    val fy = (offset.y / heightPx).coerceIn(0f, 1f)
                    onPickHueValue(fx * 360f, (1f - fy).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val fx = (change.position.x / widthPx).coerceIn(0f, 1f)
                    val fy = (change.position.y / heightPx).coerceIn(0f, 1f)
                    onPickHueValue(fx * 360f, (1f - fy).coerceIn(0f, 1f))
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = Brush.horizontalGradient(LumoHueSpectrumColors))
            val washAlpha = ((1f - saturation.coerceIn(0f, 1f)) * 0.55f).coerceIn(0f, 0.55f)
            if (washAlpha > 0.01f) {
                drawRect(color = Color.White.copy(alpha = washAlpha))
            }
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black)
                )
            )
            val rx = ((hue.coerceIn(0f, 360f) / 360f) * size.width).coerceIn(8.dp.toPx(), (size.width - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
            val ry = ((1f - value.coerceIn(0f, 1f)) * size.height).coerceIn(8.dp.toPx(), (size.height - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
            val rad = 8.5.dp.toPx()
            drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = rad + 2.dp.toPx(), center = Offset(rx, ry))
            drawCircle(color = thumbColor, radius = rad, center = Offset(rx, ry))
            drawCircle(color = Color.White, radius = rad, center = Offset(rx, ry), style = Stroke(width = 2.dp.toPx()))
        }
    }
}

/**
 * Video-editor grade styled subtitle renderer (supports stroke outlines, pure black, white capsule, framed border).
 * Shared identically by Settings live preview AND Media3 live playback overlay.
 */
@Composable
fun LumoStyledSubtitlePill(
    text: String,
    style: SubtitleStyleConfig,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 12.dp,
    verticalPadding: Dp = 5.dp
) {
    val visual = SubtitleVisualStyle.fromString(style.visualStyle)
    val userColor = Color(style.textColorArgb)
    val alpha = style.backgroundBoxAlpha.coerceIn(0f, 1f)

    val textColor: Color
    val strokeColor: Color?
    val strokeWidthPx: Float
    val boxBgColor: Color
    val boxBorderColor: Color?
    val shadow: Shadow?

    when (visual) {
        SubtitleVisualStyle.CLASSIC -> {
            textColor = userColor
            strokeColor = null
            strokeWidthPx = 0f
            boxBgColor = Color.Black.copy(alpha = alpha)
            boxBorderColor = null
            shadow = if (alpha < 0.15f) Shadow(Color.Black.copy(alpha = 0.88f), Offset(0f, 2f), 5f) else null
        }
        SubtitleVisualStyle.BLACK_STROKE -> {
            textColor = userColor
            strokeColor = Color(0xFF0A0A0E)
            strokeWidthPx = (fontSize.value * 0.24f).coerceIn(3f, 8f)
            boxBgColor = if (alpha > 0.05f) Color.Black.copy(alpha = alpha * 0.45f) else Color.Transparent
            boxBorderColor = null
            shadow = Shadow(Color.Black.copy(alpha = 0.72f), Offset(0f, 2f), 4f)
        }
        SubtitleVisualStyle.WHITE_STROKE -> {
            textColor = Color(0xFF101014)
            strokeColor = Color.White
            strokeWidthPx = (fontSize.value * 0.26f).coerceIn(3.5f, 8.5f)
            boxBgColor = if (alpha > 0.05f) Color.Black.copy(alpha = alpha * 0.35f) else Color.Transparent
            boxBorderColor = null
            shadow = null
        }
        SubtitleVisualStyle.PURE_BLACK -> {
            textColor = Color(0xFF0B0B0E)
            strokeColor = null
            strokeWidthPx = 0f
            boxBgColor = if (alpha > 0.02f) Color.White.copy(alpha = (alpha * 0.75f).coerceIn(0f, 0.82f)) else Color.Transparent
            boxBorderColor = null
            shadow = null
        }
        SubtitleVisualStyle.WHITE_BOX -> {
            textColor = Color(0xFF111116)
            strokeColor = null
            strokeWidthPx = 0f
            boxBgColor = Color.White.copy(alpha = alpha.coerceAtLeast(0.78f))
            boxBorderColor = null
            shadow = null
        }
        SubtitleVisualStyle.BORDER_BOX -> {
            textColor = userColor
            strokeColor = Color(0xCC000000)
            strokeWidthPx = (fontSize.value * 0.14f).coerceIn(2f, 5f)
            boxBgColor = Color(0xFF14131A).copy(alpha = alpha.coerceAtLeast(0.52f))
            boxBorderColor = Color(0xFFC8B4FA)
            shadow = null
        }
    }

    val shape = RoundedCornerShape(7.dp)
    val weight = if (style.boldText || visual == SubtitleVisualStyle.BLACK_STROKE || visual == SubtitleVisualStyle.WHITE_STROKE) {
        FontWeight.Bold
    } else {
        FontWeight.Medium
    }
    val fStyle = if (style.italicText) FontStyle.Italic else FontStyle.Normal
    val lineH = (fontSize.value * 1.30f).sp

    Box(
        modifier = modifier
            .clip(shape)
            .background(boxBgColor)
            .then(
                if (boxBorderColor != null) Modifier.border(1.4.dp, boxBorderColor, shape)
                else Modifier
            )
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        contentAlignment = Alignment.Center
    ) {
        if (strokeColor != null && strokeWidthPx > 0f) {
            Text(
                text = text,
                style = TextStyle(
                    color = strokeColor,
                    fontSize = fontSize,
                    fontWeight = weight,
                    fontStyle = fStyle,
                    textAlign = TextAlign.Center,
                    lineHeight = lineH,
                    drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round, cap = StrokeCap.Round)
                )
            )
        }
        Text(
            text = text,
            style = TextStyle(
                color = textColor,
                fontSize = fontSize,
                fontWeight = weight,
                fontStyle = fStyle,
                textAlign = TextAlign.Center,
                lineHeight = lineH,
                shadow = shadow
            )
        )
    }
}

/**
 * Full-width bordered rounded-rectangle segmented control matching Lumo UI v2 Pages 7, 8, 9.
 */
@Composable
fun LumoSegmentedBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ext.pillTrack)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(8.dp))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) ext.accent else Color.Transparent,
                animationSpec = tween(140),
                label = "lumoSegBarBg"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg)
                    .clickable { onSelect(idx) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) ext.onAccent else ext.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Sleek radio option picker card matching Lumo UI v2 Page 8 bottom (`默认字幕` / `优先音轨`).
 */
@Composable
fun LumoRadioPickerDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp),
            shape = RoundedCornerShape(18.dp),
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    text = title,
                    color = ext.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                options.forEachIndexed { idx, label ->
                    val selected = idx == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) ext.tintedBg else Color.Transparent)
                            .clickable {
                                onSelect(idx)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            color = if (selected) ext.textPrimary else ext.textSecondary,
                            fontSize = 14.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(ext.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = ext.onAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .border(1.5.dp, ext.cardBorder, CircleShape)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean confirmation dialog matching Lumo UI v2 Page 10 bottom (`恢复本页默认设置`).
 */
@Composable
fun LumoConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    cancelText: String = "取消",
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val confirmBg = if (destructive) androidx.compose.material3.MaterialTheme.colorScheme.error else ext.accent
    val confirmFg = if (destructive) Color.White else ext.onAccent
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp),
            shape = RoundedCornerShape(18.dp),
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = title,
                    color = ext.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    color = ext.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        color = ext.pillTrack
                    ) {
                        Text(
                            text = cancelText,
                            color = ext.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                    Surface(
                        onClick = {
                            onConfirm()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = confirmBg
                    ) {
                        Text(
                            text = confirmText,
                            color = confirmFg,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Compatibility Primitives (used by Search, Directory Browser & Network Forms)
// ---------------------------------------------------------------------------

data class LumoNavTabSpec(
    val id: String,
    val label: String,
    val icon: LumoIconType
)

@Composable
fun LumoFloatingBottomNav(
    tabs: List<LumoNavTabSpec>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val activePillColor = if (ext.isDark) Color(0xFF7348C8) else ext.accent
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.shadow(
                elevation = 12.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = if (ext.isDark) 0.52f else 0.12f),
                spotColor = Color.Black.copy(alpha = if (ext.isDark) 0.52f else 0.12f)
            ),
            shape = CircleShape,
            color = ext.navSurface,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val selected = tab.id == selectedId
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) activePillColor else Color.Transparent,
                        animationSpec = tween(180),
                        label = "navPillBg"
                    )
                    val contentColor = if (selected) Color.White else ext.textSecondary
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillColor)
                            .clickable { onSelect(tab.id) }
                            .padding(horizontal = if (selected) 20.dp else 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        LumoOutlineIcon(type = tab.icon, tint = contentColor, size = 17.dp, strokeWidth = 1.6.dp)
                        Text(
                            text = tab.label,
                            color = contentColor,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LumoCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    content: @Composable () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = CircleShape,
        color = ext.card,
        border = BorderStroke(1.dp, ext.cardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
fun LumoBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = "返回",
            tint = ext.textPrimary,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun LumoSubpageHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    LumoFlatHeader(title = title, onBack = onBack, trailing = trailing, modifier = modifier)
}

@Composable
fun LumoPrimaryCapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    horizontalPadding: Dp = 18.dp,
    verticalPadding: Dp = 10.dp
) {
    val ext = LocalCineVaultColors.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = CircleShape,
        color = if (enabled) ext.accent else ext.pillTrack
    ) {
        Text(
            text = text,
            color = if (enabled) ext.onAccent else ext.textSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding)
        )
    }
}

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp
) {
    val ext = LocalCineVaultColors.current
    LumoCircleIconButton(onClick = onClick, modifier = modifier, size = size) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = ext.textPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentText: Boolean = false
) {
    val ext = LocalCineVaultColors.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = CircleShape,
        color = if (accentText) ext.accent else ext.card,
        border = if (accentText) null else BorderStroke(1.dp, ext.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accentText) ext.onAccent else ext.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                color = if (accentText) ext.onAccent else ext.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun FloatingTopBar(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = title,
            color = ext.textPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

@Composable
fun GroupedSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    LumoFlatSectionTitle(text = text, modifier = modifier)
}

@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalCineVaultColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = ext.card,
        border = BorderStroke(1.dp, ext.cardBorder),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun GroupedHairline(startIndent: Dp = 16.dp) {
    val ext = LocalCineVaultColors.current
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = startIndent),
        thickness = 0.7.dp,
        color = ext.hairline
    )
}

@Composable
fun LumoInlineSegmentedPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val compact = options.size >= 4
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ext.pillTrack)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(8.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) ext.accent else Color.Transparent,
                animationSpec = tween(150),
                label = "segBg"
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg)
                    .clickable { onSelect(idx) }
                    .padding(horizontal = if (compact) 9.dp else 11.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) ext.onAccent else ext.textSecondary,
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun LumoToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCineVaultColors.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) ext.switchOn else ext.switchOff,
        animationSpec = tween(170),
        label = "lumoSwitchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = tween(170),
        label = "lumoSwitchThumb"
    )
    val thumbColor = when {
        checked && ext.isDark -> Color(0xFF1A1526)
        checked && !ext.isDark -> Color.White
        !checked && ext.isDark -> Color(0xFFA09BAE)
        else -> Color.White
    }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(44.dp)
            .height(25.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(interactionSource = interactionSource, indication = null) {
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(19.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
fun LumoSegmentedSettingRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = ext.textPrimary,
            fontSize = 14.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        LumoInlineSegmentedPill(options = options, selectedIndex = selectedIndex, onSelect = onSelect)
    }
}

@Composable
fun SettingsArrowRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    trailingValue: String? = null,
    accentTrailing: Boolean = false,
    showChevron: Boolean = true,
    subtitle: String? = null
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ext.iconAccent,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = ext.textPrimary,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = ext.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingValue.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingValue,
                color = if (accentTrailing) ext.iconAccent else ext.textSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showChevron) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = ext.textSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = ext.textPrimary, fontSize = 14.5.sp)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(text = subtitle, color = ext.textSecondary, fontSize = 12.sp)
            }
        }
        LumoToggleSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun GroupedFormInputRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false
) {
    val ext = LocalCineVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = ext.textPrimary,
            fontSize = 14.5.sp,
            modifier = Modifier.width(88.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = ext.textSecondary.copy(alpha = 0.65f),
                    fontSize = 14.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = ext.textPrimary, fontSize = 14.5.sp),
                cursorBrush = SolidColor(ext.accent),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun SegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LumoSegmentedBar(options = options, selectedIndex = selectedIndex, onSelect = onSelect, modifier = modifier)
}

@Composable
fun ColorRingBadge(
    fillColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rainbow = Brush.sweepGradient(
                listOf(
                    Color(0xFFFF5E57),
                    Color(0xFFFFBE0B),
                    Color(0xFF34C759),
                    Color(0xFF32ADE6),
                    Color(0xFFAF52DE),
                    Color(0xFFFF5E57)
                )
            )
            drawCircle(brush = rainbow, style = Stroke(width = 2.8.dp.toPx()))
            drawCircle(color = fillColor, radius = size.minDimension * 0.35f)
        }
    }
}

@Composable
fun BrandGlowMark(
    modifier: Modifier = Modifier,
    size: Dp = 84.dp
) {
    val ext = LocalCineVaultColors.current
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ext.accent.copy(alpha = 0.24f), Color.Transparent),
                    center = center,
                    radius = this.size.minDimension * 0.54f
                )
            )
            val w = this.size.width
            val h = this.size.height
            drawCircle(color = ext.tintedBg, radius = this.size.minDimension * 0.32f)
            val play = Path().apply {
                moveTo(w * 0.40f, h * 0.30f)
                lineTo(w * 0.70f, h * 0.50f)
                lineTo(w * 0.40f, h * 0.70f)
                close()
            }
            drawPath(path = play, color = ext.accent)
        }
    }
}

enum class StorageVisualKind(val bg: Color, val fg: Color, val icon: ImageVector) {
    LOCAL_FOLDER(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.Folder),
    LOCAL_FILE(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.Movie),
    MEDIASTORE(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.PhoneAndroid),
    SMB(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.Storage),
    WEBDAV(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.Language),
    OPENLIST(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.CloudQueue),
    JELLYFIN(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.PlayArrow),
    EMBY(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.PlayArrow),
    FNOS(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.Dns),
    DEMO(Color(0xFFE8DFFF), Color(0xFF6B46B8), Icons.Rounded.VideoLibrary)
}

@Composable
fun StorageVisualBadge(
    kind: StorageVisualKind,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val ext = LocalCineVaultColors.current
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(ext.tintedBg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = kind.icon,
            contentDescription = null,
            tint = ext.iconAccent,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}
