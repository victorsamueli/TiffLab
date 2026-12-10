package com.tifflab.viewer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TiffLabDarkScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF06202E),
    primaryContainer = Color(0xFF0E4A67),
    onPrimaryContainer = Color(0xFFD6F1FF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF1E293B),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF2B1700),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF131922),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1C2430),
    onSurfaceVariant = Color(0xFF9BA7B4),
    outline = Color(0xFF303A48),
    error = Color(0xFFFF453A),
    onError = Color(0xFFFFFFFF)
)

@Composable
fun TiffLabTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TiffLabDarkScheme,
        typography = Typography,
        content = content
    )
}
