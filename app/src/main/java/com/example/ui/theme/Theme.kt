package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun BhavnaTheme(
    orbColorTheme: OrbColorTheme = OrbColorTheme.EMERALD_PULSE,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = orbColorTheme.accent,
        onPrimary = Color(0xFF04140E),
        primaryContainer = orbColorTheme.secondaryGlow,
        onPrimaryContainer = TextPrimary,
        secondary = orbColorTheme.primaryGlow,
        onSecondary = Color(0xFF04140E),
        background = orbColorTheme.ambientBgBottom,
        onBackground = TextPrimary,
        surface = GlassSurface,
        onSurface = TextPrimary,
        surfaceVariant = Color(0xFF18221E),
        onSurfaceVariant = TextSecondary,
        outline = GlassBorder,
        error = DangerRed,
        onError = Color.Black
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
