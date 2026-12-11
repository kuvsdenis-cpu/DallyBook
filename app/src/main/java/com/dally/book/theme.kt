package com.dally.book

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Orange = Color(0xFFFF9800)
val DarkBackground = Color(0xFF121212)
val DarkSurface = Color(0xFF1E1E1E)
val LightBackground = Color(0xFFFFFBF5)
val LightSurface = Color(0xFFFFFFFF)

private val LightColors = lightColorScheme(
    primary = Orange,
    onPrimary = Color.White,
    background = LightBackground,
    surface = LightSurface,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F)
)

private val DarkColors = darkColorScheme(
    primary = Orange,
    onPrimary = Color.Black,
    background = DarkBackground,
    surface = DarkSurface,
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun appColors(dark: Boolean) = if (dark) DarkColors else LightColors