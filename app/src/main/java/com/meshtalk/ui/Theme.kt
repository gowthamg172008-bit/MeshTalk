package com.meshtalk.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Navy = Color(0xFF0A1426)
private val Panel = Color(0xFF14233A)
private val Blue = Color(0xFF4D9CFF)
private val Text = Color(0xFFEAF1FF)

@Composable
fun MeshTalkTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Blue,
        onPrimary = Color.White,
        secondary = Color(0xFF77C8FF),
        background = Navy,
        surface = Panel,
        onSurface = Text,
        onBackground = Text,
        error = Color(0xFFFF7B82)
    )
    MaterialTheme(colorScheme = colors, content = content)
}
