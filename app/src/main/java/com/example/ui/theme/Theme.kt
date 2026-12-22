package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = WdAccentBlue,
    onPrimary = WdDarkText,
    primaryContainer = WdAccentBlueDark,
    background = WdDarkBg,
    surface = WdDarkSurface,
    surfaceVariant = WdDarkSurfaceElevated,
    onBackground = WdDarkText,
    onSurface = WdDarkText,
    outline = WdDarkBorder
)

private val LightColorScheme = lightColorScheme(
    primary = WdAccentBlue,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = WdLightSurfaceElevated,
    background = WdLightBg,
    surface = WdLightSurface,
    surfaceVariant = WdLightSurfaceElevated,
    onBackground = WdLightText,
    onSurface = WdLightText,
    outline = WdLightBorder
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
