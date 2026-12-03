package com.mhmmtbg.nastv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFFE5A00D)
val Bg = Color(0xFF0F1012)
val Surface1 = Color(0xFF17181B)
val Surface2 = Color(0xFF212226)
val Muted = Color(0xFFA3A4AA)

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF3A2C08),
    onPrimaryContainer = Accent,
    secondary = Accent,
    onSecondary = Color.Black,
    secondaryContainer = Surface2,
    onSecondaryContainer = Color(0xFFECECEC),
    background = Bg,
    onBackground = Color(0xFFECECEC),
    surface = Bg,
    onSurface = Color(0xFFECECEC),
    surfaceVariant = Surface2,
    onSurfaceVariant = Muted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Bg,
    surfaceContainerLow = Surface1,
    surfaceContainer = Surface1,
    surfaceContainerHigh = Surface2,
    surfaceContainerHighest = Color(0xFF2A2B30),
    outline = Color(0xFF3A3B40),
    outlineVariant = Color(0xFF2A2B30),
)

@Composable
fun NasTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
