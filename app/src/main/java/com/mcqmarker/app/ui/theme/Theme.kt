package com.mcqmarker.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * A hand-picked indigo/teal scheme rather than dynamic colour: the app prints and photographs
 * answer sheets, and the red/green marking overlay has to read the same on every device.
 *
 * The app is **dark only** — it deliberately ignores the system light/dark setting so every
 * screen looks the same regardless of device. (The printed answer sheet stays white paper; only
 * the app chrome is dark.)
 */

private val IndigoDark = Color(0xFF1A237E)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB6C2FF),
    onPrimary = Color(0xFF14196B),
    primaryContainer = IndigoDark,
    onPrimaryContainer = Color(0xFFE0E4FF),
    secondary = Color(0xFF80CBC4),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF005046),
    onSecondaryContainer = Color(0xFFCDF0E9),
    tertiary = Color(0xFFFFC069),
    onTertiary = Color(0xFF432B00),
    tertiaryContainer = Color(0xFF614000),
    onTertiaryContainer = Color(0xFFFFE7C2),
    background = Color(0xFF121317),
    onBackground = Color(0xFFE4E1E9),
    surface = Color(0xFF121317),
    onSurface = Color(0xFFE4E1E9),
    surfaceVariant = Color(0xFF46464F),
    onSurfaceVariant = Color(0xFFC7C5D0),
    outline = Color(0xFF918F9A),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

/** Slightly rounder than the M3 default so cards and tiles feel like one family. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MCQMarkerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, shapes = AppShapes, content = content)
}
