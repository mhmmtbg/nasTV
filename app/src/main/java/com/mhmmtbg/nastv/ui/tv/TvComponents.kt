package com.mhmmtbg.nastv.ui.tv

import kotlinx.coroutines.launch
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.nastv.ui.Artwork
import com.mhmmtbg.nastv.ui.Glyph
import com.mhmmtbg.nastv.ui.Ico
import com.mhmmtbg.nastv.ui.ProgressBar
import com.mhmmtbg.nastv.ui.R12
import com.mhmmtbg.nastv.ui.Serif
import com.mhmmtbg.nastv.ui.Txt
import com.mhmmtbg.nastv.ui.Type
import com.mhmmtbg.nastv.ui.WatchedDot
import com.mhmmtbg.nastv.ui.pal

/** TV yatay kenar boşluğu. */
val TvPad = 44.dp

object TvType {
    val hero = Type.largeTitle.copy(fontSize = 30.sp, lineHeight = 36.sp)
    val shelf = Type.headline.copy(fontSize = 16.sp)
    val meta = Type.footnote
    val body = Type.subhead.copy(lineHeight = 20.sp)
}

/** En az kaydırma: odaklanan öğe zaten görünüyorsa sayfa yerinden oynamaz (TV'nin varsayılan pivot davranışı yerine). */
val MinimalScroll = object : androidx.compose.foundation.gestures.BringIntoViewSpec {}

/** Odaklanan rafı listenin üstüne hizalar; [leadPx] kadar üst boşluk (raf başlığı) bırakır. */
fun shelfAlignSpec(leadPx: Float) = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - leadPx
}

/** Odaktaki öğeyi, komşusu da görünecek kadar kenar payıyla ekrana getirir; zaten rahat görünüyorsa kaydırmaz. */
class MarginScroll(private val marginPx: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val m = if (size + 2 * marginPx > containerSize) 0f else marginPx
        val lead = offset - m
        val trail = offset + size + m - containerSize
        return when {
            lead < 0 && trail > 0 -> 0f
            lead < 0 -> lead
            trail > 0 -> trail
            else -> 0f
        }
    }
}

@Composable
fun rememberMarginScroll(margin: Dp): MarginScroll {
    val d = androidx.compose.ui.platform.LocalDensity.current
    return remember(d, margin) { MarginScroll(with(d) { margin.toPx() }) }
}

/**
 * Ekrandan ayrılırken odakta olan kartı hatırlar; geri dönünce odak aynı karta konur
 * (aksi halde her dönüşte liste başına atılırdı).
 */
class FocusMemory(initial: String? = null) {
    var last: String? = initial
    var pending: String? = initial

    /** Bu ekrana geri dönüldü mü (öyleyse ilk öğeye değil hatırlanan karta odaklanılır). */
    val returning = initial != null

    /** Hatırlanan kart ekranda bulundu mu. */
    var landed = false

    /**
     * Sayfa geçişi sürerken yalnızca bu kart odak alabilir. Yoksa sistem, kapanan ekranın odağını
     * ilk karta verir; hem hatırlanan kart hem kaydırma konumu kaybolur.
     */
    var lock by mutableStateOf(initial)
        private set
    var restoring = initial != null
        private set

    fun leaveFrom(key: String) { last = key; restoring = false; lock = key }
    fun release() { restoring = false; pending = null; lock = null }
}

/** Geçiş bitince (ya da tıklama başka sayfa açmadıysa) odak kilidini bırakır. */
@Composable
fun ReleaseFocusLock(m: FocusMemory) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.LaunchedEffect(m.lock) {
        if (m.lock == null) return@LaunchedEffect
        kotlinx.coroutines.delay(300)
        while (!owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) kotlinx.coroutines.delay(50)
        kotlinx.coroutines.delay(150)
        m.release()
    }
}

val LocalFocusMemory = androidx.compose.runtime.staticCompositionLocalOf<FocusMemory?> { null }
private val LocalShelfName = androidx.compose.runtime.staticCompositionLocalOf { "" }

@Composable
fun rememberFocusMemory(): FocusMemory = androidx.compose.runtime.saveable.rememberSaveable(
    saver = androidx.compose.runtime.saveable.Saver<FocusMemory, String>(save = { it.last ?: "" }, restore = { FocusMemory(it.ifEmpty { null }) }),
) { FocusMemory() }

@Composable
private fun Modifier.remembersFocus(key: String): Modifier {
    val m = LocalFocusMemory.current ?: return this
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (m.pending == key) {
            m.pending = null
            m.landed = true
            while (m.restoring) { if (!focused) runCatching { fr.requestFocus() }; kotlinx.coroutines.delay(40) }
        }
    }
    return this.focusRequester(fr)
        .focusProperties { canFocus = m.lock == null || m.lock == key }
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) m.last = key
        }
}

/** Ekranın sağına yaslı arka plan görseli; sol ve alt kenarı zemine karışır. */
@Composable
fun TvBackdrop(url: String?, modifier: Modifier = Modifier, widthFraction: Float = 0.74f) {
    Box(modifier.fillMaxSize()) {
        androidx.compose.animation.Crossfade(
            url, label = "backdrop", animationSpec = androidx.compose.animation.core.tween(220),
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(widthFraction).aspectRatio(16f / 9f),
        ) { u -> com.mhmmtbg.nastv.ui.FadedImage(u, com.mhmmtbg.nastv.ui.Fade.StartBottom, Modifier.fillMaxSize()) }
    }
}

/** Yuvarlak simge düğmesi; odakta açık zemin alır ve altında adı görünür. */
@Composable
fun TvIconButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, active: Boolean = false, onClick: () -> Unit) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
        Box(
            modifier.size(46.dp)
                .onFocusChange { f = it }
                .clickable(interactionSource = src, indication = null, onClickLabel = label, onClick = onClick)
                .clip(RoundedCornerShape(50))
                .background(if (f) p.label else p.fill),
            contentAlignment = Alignment.Center,
        ) { Glyph(icon, if (f) p.bg else if (active) p.accent else p.label, 20.dp) }
        Spacer(Modifier.height(6.dp))
        Txt(label, Type.caption2, if (f) p.label else Color.Transparent, maxLines = 1, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun TvClock(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(15_000); now = System.currentTimeMillis() }
    }
    val fmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    Txt(fmt.format(java.util.Date(now)), Type.headline, pal.label, modifier = modifier)
}

/**
 * Odaklanabilir kart: odakta hafifçe büyür ve vurgu renginde çerçeve alır.
 * Gölge, parıltı ya da bulanıklık yok.
 */
@Composable
fun TvFocusCard(
    modifier: Modifier = Modifier,
    shape: Shape = R12,
    onFocusChange: (Boolean) -> Unit = {},
    memoryKey: String? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var f by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (f) 1.06f else 1f, androidx.compose.animation.core.tween(120), label = "scale")
    val src = remember { MutableInteractionSource() }
    val accent = pal.accent
    val memory = LocalFocusMemory.current
    val fullKey = memoryKey?.let { LocalShelfName.current + "|" + it }
    Box(
        (if (fullKey != null) modifier.remembersFocus(fullKey) else modifier)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChange { f = it; onFocusChange(it) }
            .clickable(interactionSource = src, indication = null) { if (fullKey != null) memory?.leaveFrom(fullKey); onClick() }
            .border(if (f) 3.dp else 0.dp, if (f) accent else Color.Transparent, shape),
        content = content,
    )
}

private fun Modifier.onFocusChange(block: (Boolean) -> Unit): Modifier = this.onFocusChanged { block(it.isFocused) }

/** tvOS tarzı düğme: odakta açık zemin + koyu yazı. */
@Composable
fun TvButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    val bg = when {
        f -> p.label
        primary -> p.accent
        else -> p.fill
    }
    val fg = when {
        f -> p.bg
        primary -> p.onAccent
        else -> p.label
    }
    Row(
        modifier.onFocusChange { f = it }
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 22.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, fg, 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Txt(text, Type.headline.copy(fontSize = 15.sp), fg, maxLines = 1)
    }
}

/** Odak bu bloğun içine girince bloğun tamamını (başlık, kartlar, altındaki adlar) ekrana getirir. */
@Composable
fun Modifier.revealOnFocus(): Modifier {
    val r = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return this.bringIntoViewRequester(r).onFocusChanged {
        if (it.hasFocus) scope.launch { kotlinx.coroutines.delay(40); runCatching { r.bringIntoView() } }
    }
}

@Composable
fun TvShelf(title: String, reveal: Boolean = false, content: LazyListScope.() -> Unit) {
    Column(if (reveal) Modifier.revealOnFocus() else Modifier) {
        Txt(title, TvType.shelf, modifier = Modifier.padding(start = TvPad, bottom = 2.dp))
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberMarginScroll(TvPad + 40.dp),
            LocalShelfName provides title,
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvPad, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                content = content,
            )
        }
    }
}

@Composable
fun TvPoster(
    title: String,
    sub: String?,
    url: String?,
    progress: Float?,
    watched: Boolean,
    width: Dp = 124.dp,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        TvFocusCard(
            modifier.fillMaxWidth().aspectRatio(2f / 3f),
            onFocusChange = { f = it; if (it) onFocus() },
            memoryKey = title + (url ?: ""),
            onClick = onClick,
        ) {
            Artwork(url, title, Modifier.fillMaxSize(), R12)
            if (watched) WatchedDot(Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (progress != null && progress > 0f) {
                ProgressBar(progress, Modifier.align(Alignment.BottomCenter).padding(10.dp), height = 4.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Txt(title, Type.footnote, if (f) p.label else p.label2, maxLines = 1, weight = FontWeight.Medium)
        if (sub != null) Txt(sub, Type.caption2, p.label3, maxLines = 1)
    }
}

@Composable
fun TvWide(
    title: String,
    sub: String?,
    url: String?,
    progress: Float?,
    width: Dp = 236.dp,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        TvFocusCard(
            modifier.fillMaxWidth().aspectRatio(16f / 9f),
            onFocusChange = { f = it; if (it) onFocus() },
            memoryKey = title + (url ?: ""),
            onClick = onClick,
        ) {
            Artwork(url, title, Modifier.fillMaxSize(), R12)
            if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomCenter).padding(12.dp), height = 4.dp)
        }
        Spacer(Modifier.height(8.dp))
        Txt(title, Type.footnote, if (f) p.label else p.label2, maxLines = 1, weight = FontWeight.Medium)
        if (sub != null) Txt(sub, Type.caption2, p.label3, maxLines = 2)
    }
}

@Composable
fun TvTag(text: String) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(pal.fill).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Txt(text, Type.caption2, pal.label, maxLines = 1)
    }
}

@Composable
fun TvPersonCard(name: String, role: String?, photo: String?) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TvFocusCard(
            Modifier.width(80.dp).aspectRatio(1f),
            shape = RoundedCornerShape(50),
            onFocusChange = { f = it },
            memoryKey = name,
            onClick = {},
        ) {
            val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(50)).background(p.fill), contentAlignment = Alignment.Center) {
                Txt(initials.uppercase(), Type.title3.copy(fontFamily = Serif), p.label2)
                if (photo != null) {
                    coil.compose.AsyncImage(
                        photo, name, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(50)),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Txt(name, Type.caption, if (f) p.label else p.label2, maxLines = 2, align = androidx.compose.ui.text.style.TextAlign.Center)
        if (!role.isNullOrBlank()) Txt(role, Type.caption2, p.label3, maxLines = 1, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun TvLogo() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(Ico.Play, pal.accent, 22.dp)
        Spacer(Modifier.width(6.dp))
        Txt("nasTV", Type.title2.copy(fontSize = 24.sp), pal.label)
    }
}
