package io.hflindroid.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.hflindroid.app.data.AppThemeId

@Immutable
data class HfPalette(
    val bg: Color,
    val surface: Color,
    val card: Color,
    val cardElevated: Color,
    val border: Color,
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val danger: Color,
    val warning: Color,
    val textPrimary: Color,
    val textMuted: Color
)

private val CyberNeonPalette = HfPalette(
    bg = Color(0xFF07090E),
    surface = Color(0xFF0C101A),
    card = Color(0xFF111726),
    cardElevated = Color(0xFF182135),
    border = Color(0xFF23304A),
    primary = Color(0xFF00E5FF),
    secondary = Color(0xFFFF2D78),
    accent = Color(0xFFA8FF35),
    danger = Color(0xFFFF4D6D),
    warning = Color(0xFFFFB74D),
    textPrimary = Color(0xFFF1F5F9),
    textMuted = Color(0xFF94A3B8)
)

private val StealthCarbonPalette = HfPalette(
    bg = Color(0xFF0B0C0E),
    surface = Color(0xFF121418),
    card = Color(0xFF181B21),
    cardElevated = Color(0xFF21262F),
    border = Color(0xFF2E3440),
    primary = Color(0xFFFF6B2B),
    secondary = Color(0xFF38BDF8),
    accent = Color(0xFF4ADE80),
    danger = Color(0xFFEF4444),
    warning = Color(0xFFFBBF24),
    textPrimary = Color(0xFFF8FAFC),
    textMuted = Color(0xFF9CA3AF)
)

private val RetroAmberPalette = HfPalette(
    bg = Color(0xFF0A0804),
    surface = Color(0xFF120E07),
    card = Color(0xFF19140A),
    cardElevated = Color(0xFF241C0D),
    border = Color(0xFF423114),
    primary = Color(0xFFFFB000),
    secondary = Color(0xFFFF6D00),
    accent = Color(0xFF76FF03),
    danger = Color(0xFFFF3D00),
    warning = Color(0xFFFFD54F),
    textPrimary = Color(0xFFFFEBC2),
    textMuted = Color(0xFFA68B5B)
)

private val MinimalSlatePalette = HfPalette(
    bg = Color(0xFF0D1422),
    surface = Color(0xFF121C2E),
    card = Color(0xFF18243A),
    cardElevated = Color(0xFF21314C),
    border = Color(0xFF2E4266),
    primary = Color(0xFF38BDF8),
    secondary = Color(0xFFA78BFA),
    accent = Color(0xFF34D399),
    danger = Color(0xFFFB7185),
    warning = Color(0xFFFBBF24),
    textPrimary = Color(0xFFF1F5F9),
    textMuted = Color(0xFF94A3B8)
)

val LocalHfPalette = staticCompositionLocalOf { CyberNeonPalette }

fun paletteFor(themeId: AppThemeId): HfPalette = when (themeId) {
    AppThemeId.CYBER_NEON -> CyberNeonPalette
    AppThemeId.STEALTH_CARBON -> StealthCarbonPalette
    AppThemeId.RETRO_AMBER -> RetroAmberPalette
    AppThemeId.MINIMAL_SLATE -> MinimalSlatePalette
}

private val HfTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
)

@Composable
fun HFLinDroidTheme(
    themeId: AppThemeId,
    content: @Composable () -> Unit
) {
    val p = paletteFor(themeId)
    val scheme = darkColorScheme(
        primary = p.primary,
        onPrimary = Color(0xFF041016),
        secondary = p.secondary,
        onSecondary = Color.White,
        tertiary = p.accent,
        background = p.bg,
        onBackground = p.textPrimary,
        surface = p.surface,
        onSurface = p.textPrimary,
        surfaceVariant = p.card,
        onSurfaceVariant = p.textMuted,
        outline = p.border,
        error = p.danger
    )
    CompositionLocalProvider(LocalHfPalette provides p) {
        MaterialTheme(
            colorScheme = scheme,
            typography = HfTypography,
            content = content
        )
    }
}
