package io.github.cinevault.player.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Lumo UI v2 Design System — Dual-Theme Clean Minimalist Purple Palette
val LumoPurplePrimary = Color(0xFF6B46B8)
val LumoLavenderAccent = Color(0xFFC8B4FA)
val LumoPurpleSwitchOn = Color(0xFF6B46B8)
val LumoPurpleProgress = Color(0xFFC8B4FA)
val LumoHeroPlayBg = Color(0xFFE7DCFE)
val LumoHeroPlayIcon = Color(0xFF1A1625)

val LumoPlayerPurple = Color(0xFF7352BE)
val LumoPlayerScrubber = Color(0xFFC8B4FA)
val LumoPlayerTopBar = Color(0xFF181720)
val LumoPlayerTopSubtitle = Color(0xFFC8C4D4)
val LumoPlayerSeekCircle = Color(0xB3191822)
val CinemaAmber = Color(0xFFE69F24)

// Dark Theme (深色 · Lumo v2)
val DarkCanvas = Color(0xFF141318)
val DarkSidebar = Color(0xFF191821)
val DarkCard = Color(0xFF1E1C26)
val DarkNavSurface = Color(0xFF1B1923)
val DarkCardBorder = Color(0xFF2E2B3A)
val DarkHairline = Color(0xFF252330)
val DarkPillTrack = Color(0xFF24212F)
val DarkTintedBg = Color(0xFF2B243B)
val DarkSwitchOff = Color(0xFF3E3B4A)
val DarkTextPrimary = Color(0xFFF3F1F8)
val DarkTextSecondary = Color(0xFF8C879B)
val DarkIconAccent = Color(0xFFC8B4FA)
val DarkOnAccent = Color(0xFF1A1526)
val DarkOnlineDot = Color(0xFF75D6AB)

// Light Theme (浅色 · Lumo v2)
val LightCanvas = Color(0xFFFFFFFF)
val LightSidebar = Color(0xFFF5F3FA)
val LightCard = Color(0xFFFFFFFF)
val LightNavSurface = Color(0xFFFFFFFF)
val LightCardBorder = Color(0xFFE4E0EE)
val LightHairline = Color(0xFFECE9F3)
val LightPillTrack = Color(0xFFF3F0F9)
val LightTintedBg = Color(0xFFECE4FD)
val LightSwitchOff = Color(0xFFCFCAD9)
val LightTextPrimary = Color(0xFF1A1726)
val LightTextSecondary = Color(0xFF767185)
val LightIconAccent = Color(0xFF6B46B8)
val LightOnAccent = Color(0xFFFFFFFF)
val LightOnlineDot = Color(0xFF237958)

data class CineVaultExtendedColors(
    val isDark: Boolean,
    val canvas: Color,
    val sidebar: Color,
    val card: Color,
    val navSurface: Color,
    val cardBorder: Color,
    val pillTrack: Color,
    val tintedBg: Color,
    val hairline: Color,
    val accent: Color,
    val onAccent: Color,
    val switchOn: Color,
    val switchOff: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val iconAccent: Color,
    val onlineDot: Color,
    val progressFill: Color,
    val pillNeutral: Color = pillTrack,
    val pillGlass: Color = navSurface,
    val pillBorder: Color = cardBorder,
    val glowMint: Color = Color(0x336B46B8),
    val glowBlue: Color = Color(0x28C8B4FA)
)

val LocalCineVaultColors = staticCompositionLocalOf {
    CineVaultExtendedColors(
        isDark = false,
        canvas = LightCanvas,
        sidebar = LightSidebar,
        card = LightCard,
        navSurface = LightNavSurface,
        cardBorder = LightCardBorder,
        pillTrack = LightPillTrack,
        tintedBg = LightTintedBg,
        hairline = LightHairline,
        accent = LightIconAccent,
        onAccent = LightOnAccent,
        switchOn = LightIconAccent,
        switchOff = LightSwitchOff,
        textPrimary = LightTextPrimary,
        textSecondary = LightTextSecondary,
        iconAccent = LightIconAccent,
        onlineDot = LightOnlineDot,
        progressFill = LightIconAccent
    )
}

private val LumoLightColorScheme = lightColorScheme(
    primary = LightIconAccent,
    onPrimary = Color.White,
    primaryContainer = LightTintedBg,
    onPrimaryContainer = LightIconAccent,
    secondary = LightIconAccent,
    onSecondary = Color.White,
    secondaryContainer = LightPillTrack,
    onSecondaryContainer = LightTextPrimary,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightCard,
    onSurface = LightTextPrimary,
    surfaceVariant = LightPillTrack,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightCard,
    surfaceContainerLow = LightSidebar,
    surfaceContainer = LightCard,
    surfaceContainerHigh = LightCard,
    surfaceContainerHighest = LightPillTrack,
    outline = LightCardBorder,
    outlineVariant = LightHairline,
    error = Color(0xFFD93848)
)

private val LumoDarkColorScheme = darkColorScheme(
    primary = DarkIconAccent,
    onPrimary = DarkOnAccent,
    primaryContainer = DarkTintedBg,
    onPrimaryContainer = DarkIconAccent,
    secondary = DarkIconAccent,
    onSecondary = DarkOnAccent,
    secondaryContainer = DarkPillTrack,
    onSecondaryContainer = DarkTextPrimary,
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkCard,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkPillTrack,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkSidebar,
    surfaceContainer = DarkCard,
    surfaceContainerHigh = DarkCard,
    surfaceContainerHighest = DarkPillTrack,
    outline = DarkCardBorder,
    outlineVariant = DarkHairline,
    error = Color(0xFFFF7B89)
)

private val LumoTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun CineVaultTheme(
    themeMode: String = "SYSTEM",
    darkTheme: Boolean = when (themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    },
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) LumoDarkColorScheme else LumoLightColorScheme
    val extended = if (darkTheme) {
        CineVaultExtendedColors(
            isDark = true,
            canvas = DarkCanvas,
            sidebar = DarkSidebar,
            card = DarkCard,
            navSurface = DarkNavSurface,
            cardBorder = DarkCardBorder,
            pillTrack = DarkPillTrack,
            tintedBg = DarkTintedBg,
            hairline = DarkHairline,
            accent = DarkIconAccent,
            onAccent = DarkOnAccent,
            switchOn = DarkIconAccent,
            switchOff = DarkSwitchOff,
            textPrimary = DarkTextPrimary,
            textSecondary = DarkTextSecondary,
            iconAccent = DarkIconAccent,
            onlineDot = DarkOnlineDot,
            progressFill = DarkIconAccent
        )
    } else {
        CineVaultExtendedColors(
            isDark = false,
            canvas = LightCanvas,
            sidebar = LightSidebar,
            card = LightCard,
            navSurface = LightNavSurface,
            cardBorder = LightCardBorder,
            pillTrack = LightPillTrack,
            tintedBg = LightTintedBg,
            hairline = LightHairline,
            accent = LightIconAccent,
            onAccent = LightOnAccent,
            switchOn = LightIconAccent,
            switchOff = LightSwitchOff,
            textPrimary = LightTextPrimary,
            textSecondary = LightTextSecondary,
            iconAccent = LightIconAccent,
            onlineDot = LightOnlineDot,
            progressFill = LightIconAccent
        )
    }

    CompositionLocalProvider(LocalCineVaultColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LumoTypography,
            content = content
        )
    }
}
