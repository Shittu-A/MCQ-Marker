package com.mcqmarker.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Apple-style system palette (iOS system colours on grouped backgrounds), in light and dark,
 * following the device setting. Fixed colours rather than dynamic colour: the red/green marking
 * overlay has to read the same on every device.
 */

private val LightColors = lightColorScheme(
    primary = Color(0xFF007AFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF00306B),
    inversePrimary = Color(0xFF0A84FF),
    secondary = Color(0xFF248A3D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9F5E1),
    onSecondaryContainer = Color(0xFF0B3D1A),
    tertiary = Color(0xFFC93400),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE9D1),
    onTertiaryContainer = Color(0xFF4A2B00),
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF2F2F7),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF6C6C70),
    surfaceTint = Color.Transparent,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE5E5EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color.White,
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFFF3B30),
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E3),
    onErrorContainer = Color(0xFF5C0A05),
    scrim = Color.Black
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A3A73),
    onPrimaryContainer = Color(0xFFDCEBFF),
    inversePrimary = Color(0xFF007AFF),
    secondary = Color(0xFF30D158),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF0F3D1E),
    onSecondaryContainer = Color(0xFFC9F5D5),
    tertiary = Color(0xFFFF9F0A),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF4A2E00),
    onTertiaryContainer = Color(0xFFFFE2B8),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF98989F),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFF2C2C2E),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color(0xFF0E0E0F),
    surfaceContainerLow = Color(0xFF1C1C1E),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF1C1C1E),
    inverseSurface = Color(0xFFF2F2F7),
    inverseOnSurface = Color.Black,
    outline = Color(0xFF545458),
    outlineVariant = Color(0xFF38383A),
    error = Color(0xFFFF453A),
    onError = Color.White,
    errorContainer = Color(0xFF5C1410),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color.Black
)

/** iOS text styles mapped onto the M3 slots (Large Title, Title 1-3, Headline, Body, ...). */
private fun style(size: Int, weight: FontWeight, line: Int, tracking: Double = 0.0) =
    TextStyle(fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.sp)

private val AppTypography = Typography(
    displayLarge = style(48, FontWeight.Bold, 54, -0.8),
    displayMedium = style(40, FontWeight.Bold, 46, -0.6),
    displaySmall = style(34, FontWeight.Bold, 41, -0.4),
    headlineLarge = style(30, FontWeight.Bold, 36, -0.4),
    headlineMedium = style(28, FontWeight.Bold, 34, -0.4),
    headlineSmall = style(22, FontWeight.Bold, 28, -0.3),
    titleLarge = style(20, FontWeight.SemiBold, 25, -0.2),
    titleMedium = style(17, FontWeight.SemiBold, 22, -0.2),
    titleSmall = style(15, FontWeight.SemiBold, 20, -0.1),
    bodyLarge = style(17, FontWeight.Normal, 22, -0.2),
    bodyMedium = style(15, FontWeight.Normal, 20, -0.1),
    bodySmall = style(13, FontWeight.Normal, 18),
    labelLarge = style(15, FontWeight.SemiBold, 20, -0.1),
    labelMedium = style(13, FontWeight.Medium, 18),
    labelSmall = style(11, FontWeight.Medium, 13, 0.1)
)

/** Generous, soft corners in the iOS family. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MCQMarkerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
