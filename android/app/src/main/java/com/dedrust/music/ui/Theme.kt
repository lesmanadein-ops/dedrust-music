package com.dedrust.music.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val OledBlack = Color(0xFF000000)
val CardDark = Color(0xFF121212)
val CardElevated = Color(0xFF1A1A1A)
val AccentGreen = Color(0xFF1DB954)
val TextPrimary = Color(0xFFFFFFFF)
val TextMuted = Color(0xFFB3B3B3)

private val DedRustColors = darkColorScheme(
    primary = AccentGreen,
    onPrimary = OledBlack,
    background = OledBlack,
    onBackground = TextPrimary,
    surface = CardDark,
    onSurface = TextPrimary,
    surfaceVariant = CardElevated,
    onSurfaceVariant = TextMuted
)

@Composable
fun DedRustTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DedRustColors,
        content = content
    )
}
