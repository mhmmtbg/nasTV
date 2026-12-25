package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kontrollerin gösterdiği durum; konum ayrı okunur ki her saniye her şey yeniden çizilmesin. */
data class PlayerUi(
    val title: String, val subtitle: String?, val badges: List<String>, val episode: Boolean,
    val playing: Boolean, val zoom: Boolean, val hasExternalSub: Boolean,
)

class PlayerActions(
    val seekBy: (Long) -> Unit, val seekTo: (Long) -> Unit, val toggle: () -> Unit, val touch: () -> Unit,
    val tracks: () -> Unit, val sync: () -> Unit, val settings: () -> Unit, val zoom: () -> Unit,
    val prev: (() -> Unit)?, val next: (() -> Unit)?, val back: () -> Unit,
)

private val Soft = Color(0xFFD5D0C6)

@Composable
private fun BoxScope.Shades(top: Int, bottom: Int) {
    Box(Modifier.fillMaxWidth().height(top.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))))
    Box(Modifier.fillMaxWidth().height(bottom.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))))
}

@Composable
private fun TitleLines(st: PlayerUi, big: Boolean) {
    Txt(st.title, if (big) Type.title2 else Type.title3.copy(fontFamily = Serif), Color.White, maxLines = 1)
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        st.subtitle?.let {
            Txt(it, Type.footnote, Soft, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(10.dp))
        }
        st.badges.take(if (big) 5 else 3).forEach { b ->
            Box(Modifier.padding(end = 6.dp).clip(R6).background(Color(0x33FFFFFF)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Txt(b, Type.caption2, Color.White, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EndTime(position: () -> Long, duration: () -> Long) {
    val d = duration(); if (d <= 0) return
    val step = position() / 30_000
    val end = remember(step, d) {
        SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(System.currentTimeMillis() + (d - position()).coerceAtLeast(0)))
    }
    Txt("Bitiş $end", Type.caption, Soft)
}

@Composable
fun BoxScope.TvControls(st: PlayerUi, a: PlayerActions, position: () -> Long, duration: () -> Long, playFocus: FocusRequester, onScrub: (Long?) -> Unit) {
    Shades(170, 260)
    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 44.dp, vertical = 26.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) { TitleLines(st, true) }
        Column(horizontalAlignment = Alignment.End) {
            com.mhmmtbg.nastv.ui.tv.TvClock()
            EndTime(position, duration)
        }
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 44.dp, end = 44.dp, bottom = 16.dp)) {
        TvSeekRow(a, position, duration, onScrub)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                PlayerIconButton(Ico.Rewind, "10 sn geri") { a.seekBy(-10_000) }
                PlayerIconButton(Ico.Forward, "10 sn ileri") { a.seekBy(10_000) }
            }
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                if (st.episode) PlayerIconButton(Ico.Previous, "Önceki bölüm", enabled = a.prev != null) { a.prev?.invoke() }
                PlayerIconButton(
                    if (st.playing) Ico.Pause else Ico.Play, if (st.playing) "Duraklat" else "Oynat",
                    Modifier.focusRequester(playFocus), big = true, onClick = a.toggle,
                )
                if (st.episode) PlayerIconButton(Ico.Next, "Sonraki bölüm", enabled = a.next != null) { a.next?.invoke() }
            }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                PlayerIconButton(Ico.Captions, "Altyazı ve ses", active = st.hasExternalSub, onClick = a.tracks)
                if (st.hasExternalSub) PlayerIconButton(Ico.Clock, "Zamanlama", onClick = a.sync)
                PlayerIconButton(if (st.zoom) Ico.Shrink else Ico.Expand, if (st.zoom) "Tüm görüntü" else "Doldur", onClick = a.zoom)
                PlayerIconButton(Ico.Gear, "Ayarlar", onClick = a.settings)
            }
        }
    }
}

@Composable
private fun TvSeekRow(a: PlayerActions, position: () -> Long, duration: () -> Long, onScrub: (Long?) -> Unit) {
    var scrub by remember { mutableStateOf<Long?>(null) }
    val pos = position(); val dur = duration()
    TvScrubber(position = pos, duration = dur, onSeek = a.seekTo, onActivity = a.touch, onScrub = { scrub = it; onScrub(it) })
    Row {
        Txt(fmtTime(scrub ?: pos), Type.footnote, Color.White)
        Spacer(Modifier.weight(1f))
        Txt("−" + fmtTime((dur - (scrub ?: pos)).coerceAtLeast(0)), Type.footnote, Color.White)
    }
}

@Composable
fun BoxScope.TouchControls(st: PlayerUi, a: PlayerActions, position: () -> Long, duration: () -> Long, dragging: (Float?) -> Unit) {
    val glass = Color(0x33FFFFFF)
    Box(Modifier.fillMaxSize().background(Color(0x40000000)))
    Shades(130, 150)
    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Ico.Back, tint = Color.White, bg = glass, label = "Geri", onClick = a.back)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { TitleLines(st, false) }
        Spacer(Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (st.hasExternalSub) RoundIconButton(Ico.Clock, tint = Color.White, bg = glass, label = "Altyazı zamanlaması", onClick = a.sync)
            RoundIconButton(Ico.Captions, tint = if (st.hasExternalSub) DarkPalette.accent else Color.White, bg = glass, label = "Altyazı ve ses", onClick = a.tracks)
            RoundIconButton(if (st.zoom) Ico.Shrink else Ico.Expand, tint = Color.White, bg = glass, label = "Görüntüyü sığdır", onClick = a.zoom)
            RoundIconButton(Ico.Gear, tint = Color.White, bg = glass, label = "Oynatma ayarları", onClick = a.settings)
        }
    }
    Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
        if (st.episode) RoundIconButton(Ico.Previous, tint = if (a.prev != null) Color.White else Color(0x55FFFFFF), bg = Color.Transparent, size = 48.dp, label = "Önceki bölüm") { a.prev?.invoke() }
        RoundIconButton(Ico.Rewind, tint = Color.White, bg = glass, size = 56.dp, label = "10 saniye geri") { a.seekBy(-10_000) }
        RoundIconButton(if (st.playing) Ico.Pause else Ico.Play, tint = Color.Black, bg = Color.White, size = 74.dp, label = if (st.playing) "Duraklat" else "Oynat", onClick = a.toggle)
        RoundIconButton(Ico.Forward, tint = Color.White, bg = glass, size = 56.dp, label = "10 saniye ileri") { a.seekBy(10_000) }
        if (st.episode) RoundIconButton(Ico.Next, tint = if (a.next != null) Color.White else Color(0x55FFFFFF), bg = Color.Transparent, size = 48.dp, label = "Sonraki bölüm") { a.next?.invoke() }
    }
    TouchSeekRow(a, position, duration, dragging, Modifier.align(Alignment.BottomCenter))
}

@Composable
private fun TouchSeekRow(a: PlayerActions, position: () -> Long, duration: () -> Long, dragging: (Float?) -> Unit, modifier: Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val pos = position(); val dur = duration()
    Row(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(fmtTime(pos), Type.footnote, Color.White)
        Slider(
            value = (drag ?: if (dur > 0) pos.toFloat() / dur else 0f).coerceIn(0f, 1f),
            onValueChange = { drag = it; dragging(it) },
            onValueChangeFinished = { drag?.let { a.seekTo((it * dur).toLong()) }; drag = null; dragging(null) },
            // Material'ın çubuk biçimli tutamağı yerine sade yuvarlak
            thumb = { Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(if (drag != null) 20.dp else 14.dp).clip(CircleShape).background(Color.White)) } },
            track = { s ->
                val f = s.value.coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
                    Box(Modifier.fillMaxWidth(f).height(4.dp).background(Color.White))
                }
            },
            colors = SliderDefaults.colors(),
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
        )
        Txt("−" + fmtTime((dur - pos).coerceAtLeast(0)), Type.footnote, Color.White)
    }
}

/** Oynatma sürdürülemediğinde: ne oldu, ne yapılabilir. */
@Composable
fun BoxScope.PlayerErrorBox(text: String, onRetry: () -> Unit, onBack: () -> Unit) {
    val tv = LocalIsTv.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (tv) { kotlinx.coroutines.delay(150); runCatching { fr.requestFocus() } } }
    CompositionLocalProvider(LocalPalette provides DarkPalette) {
        Column(
            Modifier.align(Alignment.Center).width(400.dp).clip(R16).background(PanelBg).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Glyph(Ico.Info, DarkPalette.accent, 32.dp)
            Spacer(Modifier.height(12.dp))
            Txt("Oynatılamıyor", Type.title3)
            Spacer(Modifier.height(6.dp))
            Txt(text, Type.subhead, DarkPalette.label2, align = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChipButton("Yeniden dene", Modifier.focusRequester(fr), onRetry)
                ChipButton("Geri", onClick = onBack)
            }
        }
    }
}
