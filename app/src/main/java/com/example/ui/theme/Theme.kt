package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * v0.3.0 "Premiere" theme: a forced dark GRAYSCALE Material 3
 * scheme for the whole app (owner, Dec 23–24: Premiere Pro
 * control language, white/black/grays only — no blue, no
 * dynamic color, no light variant). The values are the design
 * tokens from tool/design/v0.4-premiere/NOTES.md, applied as a
 * stock darkColorScheme — components stay default Material 3.
 *
 * Error is a text color only (#FFB4AB, the M3 dark error);
 * errorContainer is pinned to the plain surface gray so no
 * component can render the old pink fill (v0.2.12 native rule).
 */
private val PremiereColorScheme = darkColorScheme(
    primary = Color(0xFFF2F2F2),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFFF2F2F2),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFFBDBDBD),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF2A2A2A),
    onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = Color(0xFFBDBDBD),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF2A2A2A),
    onTertiaryContainer = Color(0xFFF2F2F2),
    background = Color(0xFF1A1A1A),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF232323),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2A2A2A),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color(0xFF101010),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF232323),
    surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF333333),
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF2A2A2A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF000000),
    errorContainer = Color(0xFF2A2A2A),
    onErrorContainer = Color(0xFFFFB4AB),
)

@Composable
fun ReVidTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    // darkTheme / dynamicColor are accepted for call-site
    // compatibility only: the Premiere scheme is always dark
    // and always grayscale, whatever the system setting.
    MaterialTheme(
        colorScheme = PremiereColorScheme,
        typography = Typography,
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
