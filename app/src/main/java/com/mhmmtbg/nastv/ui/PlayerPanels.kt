package com.mhmmtbg.nastv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Oynatıcı panellerinin zemin rengi: görüntü arkadan görünsün diye yarı saydam. */
val PanelBg = Color(0xC7141210)

/**
 * Oynatıcının sağ kenarında açılan yarı saydam panel. Video arkada oynamaya devam eder,
 * böylece altyazı zamanlaması gibi ayarların etkisi anında görülür.
 */
@Composable
fun SidePanel(
    title: String,
    onDismiss: () -> Unit,
    width: Dp = 380.dp,
    fullHeight: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val fr = remember { FocusRequester() }
    val tv = LocalIsTv.current
    LaunchedEffect(Unit) {
        if (tv) { delay(80); runCatching { fr.requestFocus() } }
    }
    CompositionLocalProvider(LocalPalette provides DarkPalette, LocalTranslucentSheets provides true) {
        val p = pal
        Box(Modifier.fillMaxSize()) {
            // Panel dışına dokununca kapanır
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
            Column(
                Modifier.align(if (fullHeight) Alignment.CenterEnd else Alignment.TopEnd)
                    .then(if (fullHeight) Modifier.fillMaxHeight() else Modifier)
                    .padding(12.dp)
                    .widthIn(max = width).fillMaxWidth()
                    .clip(R16).background(PanelBg)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .focusRequester(fr).focusGroup()
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(title, Type.headline, p.label, modifier = Modifier.weight(1f), maxLines = 1)
                    if (!tv) RoundIconButton(Ico.Close, size = 28.dp, tint = p.label2, bg = Color(0x22FFFFFF), onClick = onDismiss)
                }
                content()
            }
        }
    }
}

/** Oynatıcı simge düğmesi; adı yalnızca odakta (TV) altında görünür. */
@Composable
fun PlayerIconButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    big: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    var f by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    val size = if (big) 54.dp else 44.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp)) {
        Box(
            modifier.size(size)
                .onFocusChanged { f = it.isFocused }
                .clip(CircleShape)
                .background(if (f) Color.White else if (big) Color(0x33FFFFFF) else Color.Transparent)
                .clickable(interactionSource = src, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(icon, if (f) Color.Black else if (!enabled) Color(0x55FFFFFF) else if (active) DarkPalette.accent else Color.White, if (big) 26.dp else 22.dp)
        }
        Spacer(Modifier.height(5.dp))
        Txt(label, Type.caption2, if (f) Color.White else Color.Transparent, maxLines = 1, align = TextAlign.Center)
    }
}

/**
 * TV için sürüklenebilir ilerleme çubuğu: odaktayken sol/sağ ile ileri-geri gidilir (basılı tuttukça hızlanır),
 * Tamam ile ya da kısa bir bekleme sonrası o noktaya atlanır.
 */
@Composable
fun TvScrubber(
    position: Long,
    duration: Long,
    onSeek: (Long) -> Unit,
    onActivity: () -> Unit,
    onScrub: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val report by rememberUpdatedState(onScrub)
    LaunchedEffect(scrub) {
        report(scrub)
        val s = scrub ?: return@LaunchedEffect
        delay(1_400)
        seek(s); scrub = null
    }
    val shown = scrub ?: position
    val frac = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val played = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier.fillMaxWidth().height(40.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) scrub?.let { s -> seek(s); scrub = null }
            }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || duration <= 0) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        val rep = e.nativeKeyEvent.repeatCount
                        val step = when {
                            rep > 24 -> 180_000L
                            rep > 10 -> 60_000L
                            rep > 3 -> 30_000L
                            else -> 10_000L
                        }
                        val base = scrub ?: position
                        scrub = (base + if (e.key == Key.DirectionRight) step else -step).coerceIn(0L, duration)
                        onActivity()
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        val s = scrub
                        if (s != null) { seek(s); scrub = null; onActivity(); true } else false
                    }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val h = if (focused) 6.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color(0x40FFFFFF)))
        if (scrub != null) Box(Modifier.fillMaxWidth(played).height(h).clip(CircleShape).background(Color(0x80FFFFFF)))
        Box(Modifier.fillMaxWidth(frac).height(h).clip(CircleShape).background(if (focused) DarkPalette.accent else Color.White))
        if (focused) {
            val thumb = 16.dp
            Box(
                Modifier.offset(x = (maxWidth * frac - thumb / 2).coerceAtLeast(0.dp))
                    .size(thumb).clip(CircleShape).background(Color.White),
            )
        }
        scrub?.let { s ->
            val labelW = 92.dp
            Box(
                Modifier.offset(x = (maxWidth * frac - labelW / 2).coerceIn(0.dp, maxWidth - labelW), y = (-26).dp)
                    .width(labelW).clip(RoundedCornerShape(6.dp)).background(Color(0xE6000000)).padding(vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) { Txt(fmtTime(s), Type.footnote, Color.White, maxLines = 1) }
        }
    }
}

/** Teknik bilgiler kutusu (yarı saydam). */
@Composable
fun StatsBox(lines: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(
        modifier.widthIn(max = 460.dp).clip(R12).background(Color(0xB3000000)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Txt("Teknik bilgiler", Type.caption, Color(0xFFD97757))
        lines.forEach { (k, v) ->
            Row {
                Txt(k, Type.caption, Color(0xFFB8B2A7), modifier = Modifier.width(118.dp), maxLines = 1)
                Txt(v, Type.caption, Color.White, maxLines = 2)
            }
        }
    }
}

/** Oynatma ayarları paneli: görüntü modu, teknik bilgiler, altyazı boyutu, görüntü sığdırma. */
@Composable
fun PlayerSettingsPanel(
    matchFrameRate: Boolean,
    onMatchFrameRate: (Boolean) -> Unit,
    canMatch: Boolean,
    showStats: Boolean,
    onShowStats: (Boolean) -> Unit,
    subScale: Float,
    onSubScale: (Float) -> Unit,
    zoom: Boolean,
    onZoom: (Boolean) -> Unit,
    speed: Float,
    onSpeed: (Float) -> Unit,
    sleepLabel: String?,
    onSleep: (Int) -> Unit,
    autoNext: Boolean,
    onAutoNext: (Boolean) -> Unit,
    showAutoNext: Boolean,
    onDismiss: () -> Unit,
) {
    SidePanel("Oynatma ayarları", onDismiss, width = 380.dp) {
        val p = pal
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (canMatch) {
                ListRow(
                    "Yenileme hızını filme uydur",
                    subtitle = "Ekranı filmin kare hızına (ör. 23,976 Hz) geçirir. TV kutularında (Shield vb.) işe yarar; TV'nin kendi uygulamasında gerekmez",
                    trailing = { IosSwitch(matchFrameRate, onMatchFrameRate) },
                    onClick = { onMatchFrameRate(!matchFrameRate) },
                )
            }
            ListRow(
                "Teknik bilgileri göster",
                subtitle = "Çözücü, ses çıkışı, bit hızı, ekran modu",
                trailing = { IosSwitch(showStats, onShowStats) },
                onClick = { onShowStats(!showStats) },
            )
            Spacer(Modifier.height(10.dp))
            Txt("Altyazı boyutu", Type.footnote, p.label2, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp))
            val scales = listOf(0.85f, 1f, 1.2f, 1.4f)
            val si = scales.indexOfFirst { kotlin.math.abs(it - subScale) < 0.03f }.coerceAtLeast(1)
            Segmented(listOf("Küçük", "Normal", "Büyük", "Çok büyük"), si, Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                onSubScale(scales[it])
            }
            Spacer(Modifier.height(14.dp))
            Txt("Oynatma hızı", Type.footnote, p.label2, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp))
            val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
            Segmented(listOf("0,75×", "1×", "1,25×", "1,5×", "2×"), speeds.indexOfFirst { kotlin.math.abs(it - speed) < 0.01f }.coerceAtLeast(1),
                Modifier.padding(horizontal = 16.dp).fillMaxWidth()) { onSpeed(speeds[it]) }
            Spacer(Modifier.height(14.dp))
            Txt("Uyku zamanlayıcısı" + (sleepLabel?.let { " · $it" } ?: ""), Type.footnote, p.label2, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp))
            val sleeps = listOf(0, 30, 60, 90, -1)
            var sleepSel by remember { mutableStateOf(if (sleepLabel == null) 0 else -2) }
            Segmented(listOf("Kapalı", "30 dk", "60 dk", "90 dk", "Bitince"), sleeps.indexOf(sleepSel).coerceAtLeast(0),
                Modifier.padding(horizontal = 16.dp).fillMaxWidth()) { sleepSel = sleeps[it]; onSleep(sleeps[it]) }
            if (showAutoNext) {
                Spacer(Modifier.height(8.dp))
                ListRow(
                    "Sonraki bölümü otomatik oynat",
                    subtitle = "Bölüm bitince kısa bir geri sayımla başlar",
                    trailing = { IosSwitch(autoNext, onAutoNext) },
                    onClick = { onAutoNext(!autoNext) },
                )
            }
            Spacer(Modifier.height(14.dp))
            Txt("Görüntü", Type.footnote, p.label2, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp))
            Segmented(listOf("Tüm görüntü", "Ekranı doldur"), if (zoom) 1 else 0, Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                onZoom(it == 1)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}


/** Bölümün sonuna doğru sağ altta çıkan "Sıradaki" kartı. */
@Composable
fun UpNextCard(
    next: com.mhmmtbg.nastv.data.Episode,
    show: com.mhmmtbg.nastv.data.Show?,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tv = LocalIsTv.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (tv) { delay(80); runCatching { fr.requestFocus() } } }
    CompositionLocalProvider(LocalPalette provides DarkPalette) {
        Row(
            modifier.width(420.dp).clip(R16).background(PanelBg).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(130.dp).height(73.dp).clip(R12).background(Color(0x33FFFFFF))) {
                (next.still ?: show?.backdrop)?.let {
                    coil.compose.AsyncImage(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Txt("Sıradaki · ${next.code}", Type.caption, Color(0xFFD5D0C6), maxLines = 1)
                Txt(next.displayTitle, Type.subhead, Color.White, maxLines = 1)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("Şimdi izle", primary = true, modifier = Modifier.focusRequester(fr), onClick = onPlay)
                    SmallButton("Kapat", onClick = onDismiss)
                }
            }
        }
    }
}

/** Bölüm bitince: sıradaki bölüm, geri sayım ve düğmeler. */
@Composable
fun PostPlayOverlay(
    next: com.mhmmtbg.nastv.data.Episode,
    show: com.mhmmtbg.nastv.data.Show?,
    countdown: Int?,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val tv = LocalIsTv.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (tv) { delay(80); runCatching { fr.requestFocus() } } }
    CompositionLocalProvider(LocalPalette provides DarkPalette) {
        Box(Modifier.fillMaxSize().background(Color(0xE6000000)).pointerInput(Unit) { detectTapGestures { } }) {
            Row(Modifier.align(Alignment.Center).fillMaxWidth(0.8f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).aspectRatio16x9().clip(R16).background(Color(0x22FFFFFF))) {
                    (next.still ?: show?.backdrop)?.let {
                        coil.compose.AsyncImage(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Txt(if (countdown != null) "Sıradaki bölüm $countdown sn içinde" else "Sıradaki bölüm", Type.footnote, Color(0xFFD5D0C6))
                    Spacer(Modifier.height(6.dp))
                    show?.let { Txt(it.displayTitle, Type.subhead, Color(0xFFD5D0C6), maxLines = 1) }
                    Txt("${next.code} · ${next.displayTitle}", Type.title2, Color.White, maxLines = 2)
                    next.overview?.let {
                        Spacer(Modifier.height(8.dp))
                        Txt(it, Type.footnote, Color(0xFFD5D0C6), maxLines = 4)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SmallButton("Oynat", primary = true, modifier = Modifier.focusRequester(fr), onClick = onPlay)
                        if (countdown != null) SmallButton("Bekle", onClick = onCancel)
                        SmallButton("Çık", onClick = onBack)
                    }
                }
            }
        }
    }
}

private fun Modifier.aspectRatio16x9() = this.then(Modifier.aspectRatio(16f / 9f))

@Composable
private fun SmallButton(text: String, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    val bg = when {
        f -> Color.White
        primary -> DarkPalette.accent
        else -> Color(0x33FFFFFF)
    }
    Box(
        modifier.onFocusChanged { f = it.isFocused }
            .clip(RoundedCornerShape(50)).background(bg)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) { Txt(text, Type.subhead, if (f) Color.Black else Color.White, maxLines = 1) }
}


/** Oynatıcı üzerindeki küçük düğme (dokunmatikte dokunulur, TV'de odaklanır). */
@Composable
fun ChipButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    Box(
        modifier.onFocusChanged { f = it.isFocused }
            .clip(RoundedCornerShape(10.dp)).background(if (f) Color.White else Color(0x33FFFFFF))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Txt(text, Type.footnote, if (f) Color.Black else Color.White) }
}
