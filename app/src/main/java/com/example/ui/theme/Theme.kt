package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MonotoneDarkColorScheme = darkColorScheme(
    primary = SunlightTextPrimary,
    onPrimary = Color(0xFF090A0C),
    primaryContainer = CockpitCardElevated,
    onPrimaryContainer = SunlightTextPrimary,
    secondary = SunlightTextSecondary,
    onSecondary = Color(0xFF090A0C),
    secondaryContainer = CockpitCardBg,
    onSecondaryContainer = SunlightTextSecondary,
    tertiary = SunlightTextSecondary,
    onTertiary = Color(0xFF090A0C),
    background = ObsidianBg,
    onBackground = SunlightTextPrimary,
    surface = CockpitSurface,
    onSurface = SunlightTextPrimary,
    surfaceVariant = CockpitCardBg,
    onSurfaceVariant = SunlightTextSecondary,
    outline = CockpitStroke,
    error = SunlightTextSecondary,
    onError = Color(0xFF090A0C),
    errorContainer = CockpitCardElevated,
    onErrorContainer = SunlightTextPrimary
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MonotoneDarkColorScheme,
        typography = Typography,
        content = content
    )
}
