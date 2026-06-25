package com.navdrishti.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// High-contrast palette — important for low-vision users who do glance at the screen.
private val Amber = Color(0xFFFFB300)
private val DeepBlue = Color(0xFF0D1B2A)
private val OffWhite = Color(0xFFF5F5F5)
private val DangerRed = Color(0xFFE53935)

private val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = DeepBlue,
    background = DeepBlue,
    onBackground = OffWhite,
    surface = DeepBlue,
    onSurface = OffWhite,
    error = DangerRed,
)

private val LightColors = lightColorScheme(
    primary = DeepBlue,
    onPrimary = OffWhite,
    background = OffWhite,
    onBackground = DeepBlue,
    surface = OffWhite,
    onSurface = DeepBlue,
    error = DangerRed,
)

@Composable
fun NavDrishtiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
