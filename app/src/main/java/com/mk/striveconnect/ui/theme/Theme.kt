package com.mk.striveconnect.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class ThemeMode { DARK, LIGHT, SYSTEM }

private val Dark = darkColorScheme(
    primary = Color(0xFF22D3EE), onPrimary = Color(0xFF04222A),
    secondary = Color(0xFF9DB0D0), onSecondary = Color(0xFF0B1220),
    background = Color(0xFF0B1220), onBackground = Color(0xFFE6EDF7),
    surface = Color(0xFF131C2E), onSurface = Color(0xFFE6EDF7),
    surfaceVariant = Color(0xFF1C2640), onSurfaceVariant = Color(0xFF98A6BD),
    error = Color(0xFFF87171), outline = Color(0xFF2A3550),
)

private val Light = lightColorScheme(
    primary = Color(0xFF0E7490), onPrimary = Color.White,
    secondary = Color(0xFF475A7A), onSecondary = Color.White,
    background = Color(0xFFF4F7FB), onBackground = Color(0xFF0B1220),
    surface = Color.White, onSurface = Color(0xFF0B1220),
    surfaceVariant = Color(0xFFE3EAF5), onSurfaceVariant = Color(0xFF4A5A75),
    error = Color(0xFFB91C1C), outline = Color(0xFFC5D0E2),
)

@Composable
fun StriveTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
