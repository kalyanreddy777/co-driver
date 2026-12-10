package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SideRideLightColorScheme = lightColorScheme(
    primary = LimePrimary,
    onPrimary = TextPrimary,
    primaryContainer = LimeSoftTint,
    onPrimaryContainer = TextPrimary,
    secondary = DarkCard,
    onSecondary = CardWhite,
    secondaryContainer = SoftPillBg,
    onSecondaryContainer = TextPrimary,
    tertiary = TextSecondary,
    onTertiary = CardWhite,
    background = MainBg,
    onBackground = TextPrimary,
    surface = CardWhite,
    onSurface = TextPrimary,
    surfaceVariant = SoftPillBg,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorder,
    error = Color(0xFFB42318),
    onError = CardWhite,
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF7A271A)
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SideRideLightColorScheme,
        typography = Typography,
        content = content
    )
}
