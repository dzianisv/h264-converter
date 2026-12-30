package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * v0.4.0 Premiere theme (owner approved the v2 wireframes
 * 2026-12-29): the real Adobe Premiere Pro control language —
 * charcoal panels (#232323 on #1E1E1E), 1px #3A3A3A panel
 * borders, and the Adobe blue #2680EB as the single accent
 * (primary actions, selection, progress, tab indicator). This
 * supersedes the v0.3.0 grayscale-only scheme (Dec 24 rule);
 * the dark surfaces and the error rule are unchanged.
 *
 * Error is a text color only (#FFB4AB, the M3 dark error);
 * errorContainer is pinned to the plain surface gray so no
 * component can render the old pink fill (v0.2.12 native rule).
 *
 * Shapes are nearly square (2dp), like Premiere's flat panels —
 * a stock M3 Shapes override, components stay default Material 3
 * (app-builder §7).
 */
private val PremiereColorScheme = darkColorScheme(
    primary = PremiereColors.Blue,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1A4E8A),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFBDBDBD),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF2D2D2D),
    onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = Color(0xFFBDBDBD),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF2D2D2D),
    onTertiaryContainer = Color(0xFFF2F2F2),
    background = Color(0xFF1E1E1E),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF232323),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2D2D2D),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color(0xFF101010),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF232323),
    surfaceContainerHigh = Color(0xFF2D2D2D),
    surfaceContainerHighest = Color(0xFF333333),
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF2A2A2A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF000000),
    errorContainer = Color(0xFF232323),
    onErrorContainer = Color(0xFFFFB4AB),
)

private val PremiereShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp)
)

@Composable
fun ReVidTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    // darkTheme / dynamicColor are accepted for call-site
    // compatibility only: the Premiere scheme is always dark,
    // whatever the system setting.
    MaterialTheme(
        colorScheme = PremiereColorScheme,
        typography = Typography,
        shapes = PremiereShapes,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    ReVidTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, content = content)
}
