package com.dedrust.music.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val OledBlack = Color(0xFF000000)
val SurfaceDark = Color(0xFF121212)
val CardDark = Color(0xFF1E1E1E)
val CardElevated = Color(0xFF282828)
val TextPrimary = Color(0xFFFFFFFF)
val TextMuted = Color(0xFFA7A7A7)
val DividerSubtle = Color(0xFF222222)

data class AccentOption(val name: String, val hex: String, val color: Color)

val AccentOptions = listOf(
    AccentOption("Hijau", "#1DB954", Color(0xFF1DB954)),
    AccentOption("Oranye", "#E86C2C", Color(0xFFE86C2C)),
    AccentOption("Biru", "#2E9BFF", Color(0xFF2E9BFF)),
    AccentOption("Pink", "#FF4F8B", Color(0xFFFF4F8B)),
    AccentOption("Ungu", "#A855F7", Color(0xFFA855F7))
)

fun accentColorFromHex(hex: String): Color {
    return AccentOptions.firstOrNull { it.hex.equals(hex, ignoreCase = true) }?.color
        ?: AccentOptions.first().color
}

val ArtPalette = listOf(
    Color(0xFF1E3264) to Color(0xFF0D73EC),
    Color(0xFF8D67AB) to Color(0xFF477D95),
    Color(0xFFE8115B) to Color(0xFF7D1B3B),
    Color(0xFF148A08) to Color(0xFF1DB954),
    Color(0xFFBA5D07) to Color(0xFF7A3B00),
    Color(0xFF503750) to Color(0xFF2D46B9),
    Color(0xFF477D95) to Color(0xFF1A3A4A),
    Color(0xFF6B2D5C) to Color(0xFF331832)
)

@Composable
fun DedRustTheme(accentHex: String = "#1DB954", content: @Composable () -> Unit) {
    val accent = accentColorFromHex(accentHex)
    val colors = darkColorScheme(
        primary = accent,
        onPrimary = OledBlack,
        background = OledBlack,
        onBackground = TextPrimary,
        surface = SurfaceDark,
        onSurface = TextPrimary,
        surfaceVariant = CardDark,
        onSurfaceVariant = TextMuted
    )
    MaterialTheme(colorScheme = colors, content = content)
}
