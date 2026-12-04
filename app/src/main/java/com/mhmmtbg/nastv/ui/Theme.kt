package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Sıcak, kâğıt tonlu palet; tek vurgu rengi kil turuncusu. Gölge/parıltı/bulanıklık yok. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val group: Color,
    val fill: Color,
    val fill2: Color,
    val separator: Color,
    val label: Color,
    val label2: Color,
    val label3: Color,
    val accent: Color,
    val onAccent: Color,
    val danger: Color,
    val success: Color,
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF1B1A18),
    group = Color(0xFF252421),
    fill = Color(0xFF2E2D29),
    fill2 = Color(0xFF383732),
    separator = Color(0xFF3B3A35),
    label = Color(0xFFF3F1EA),
    label2 = Color(0xFFA9A69C),
    label3 = Color(0xFF75726A),
    accent = Color(0xFFDB7A58),
    onAccent = Color(0xFF1B1A18),
    danger = Color(0xFFE5826F),
    success = Color(0xFF8DBF8B),
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF5F3EC),
    group = Color(0xFFFFFFFF),
    fill = Color(0xFFEAE7DE),
    fill2 = Color(0xFFDEDACF),
    separator = Color(0xFFE2DED4),
    label = Color(0xFF1F1E1B),
    label2 = Color(0xFF6D6A62),
    label3 = Color(0xFF9D9A90),
    accent = Color(0xFFC35E3D),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFC0442F),
    success = Color(0xFF4F8A4C),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

val Serif: FontFamily = FontFamily.Serif

/** Apple yazı ölçeğine yakın tip sistemi; büyük başlıklar serif. */
object Type {
    val largeTitle = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.01).em)
    val title1 = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 33.sp)
    val title2 = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp)
    val title3 = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp)
    val headline = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)
    val body = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp)
    val callout = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp)
    val subhead = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp)
    val footnote = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp)
    val caption = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val caption2 = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 13.sp)
}

@Composable
fun NasTvTheme(forceDark: Boolean = false, content: @Composable () -> Unit) {
    val p = if (forceDark || isSystemInDarkTheme()) DarkPalette else LightPalette
    val scheme = if (p.dark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.label,
        surface = p.bg, onSurface = p.label, surfaceVariant = p.fill, onSurfaceVariant = p.label2,
        surfaceTint = Color.Transparent, outline = p.separator, outlineVariant = p.separator,
        surfaceContainer = p.group, surfaceContainerHigh = p.group, surfaceContainerHighest = p.fill,
        surfaceContainerLow = p.group, surfaceContainerLowest = p.bg,
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.label,
        surface = p.bg, onSurface = p.label, surfaceVariant = p.fill, onSurfaceVariant = p.label2,
        surfaceTint = Color.Transparent, outline = p.separator, outlineVariant = p.separator,
        surfaceContainer = p.group, surfaceContainerHigh = p.group, surfaceContainerHighest = p.fill,
        surfaceContainerLow = p.group, surfaceContainerLowest = p.bg,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

val pal: Palette
    @Composable get() = LocalPalette.current
