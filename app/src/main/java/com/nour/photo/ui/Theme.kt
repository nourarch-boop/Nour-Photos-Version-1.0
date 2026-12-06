package com.nour.photo.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Exact Nour Files Design Language Tokens:
 * - Nour Standard V6.0 (soft grey #F1F3F5, pure white cards, hairline #D3D8DD)
 * - Photoshop Dark Style (#262626 bg, #323232 cards, #378EF0 accent, #1E1E1E canvas)
 */
@Immutable
data class NourPhotoPalette(
    val bg: Color,
    val surface: Color,
    val inset: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val emerald: Color,
    val canvas: Color,
    val dark: Boolean
)

val NourStandardLight = NourPhotoPalette(
    bg = Color(0xFFF1F3F5),
    surface = Color(0xFFFFFFFF),
    inset = Color(0xFFE8EBEE),
    border = Color(0xFFD3D8DD),
    text = Color(0xFF2A2F35),
    muted = Color(0xFF6B727A),
    accent = Color(0xFF2A2F35),
    emerald = Color(0xFF0E9F6E),
    canvas = Color(0xFFE4E6E8),
    dark = false
)

val NourPhotoshopDark = NourPhotoPalette(
    bg = Color(0xFF262626),
    surface = Color(0xFF323232),
    inset = Color(0xFF2A2A2A),
    border = Color(0xFF4B4B4B),
    text = Color(0xFFE1E1E1),
    muted = Color(0xFFA6A6A6),
    accent = Color(0xFF378EF0),
    emerald = Color(0xFF2EE59D),
    canvas = Color(0xFF1E1E1E),
    dark = true
)

val LocalNourPhotoPalette = staticCompositionLocalOf { NourPhotoshopDark }

@Composable
fun NourPhotoTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) NourPhotoshopDark else NourStandardLight
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.accent,
            background = palette.bg,
            surface = palette.surface,
            onSurface = palette.text
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            background = palette.bg,
            surface = palette.surface,
            onSurface = palette.text
        )
    }
    CompositionLocalProvider(LocalNourPhotoPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
