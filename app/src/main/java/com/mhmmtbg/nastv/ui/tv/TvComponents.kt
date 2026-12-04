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

/** Tam ekran arka plan görseli; sol ve alt kenarı zemine doğru yumuşakça kaybolur. */
@Composable
fun TvBackdrop(url: String?, modifier: Modifier = Modifier, widthFraction: Float = 0.74f) {
    val bg = pal.bg
    Box(modifier.fillMaxSize()) {
        androidx.compose.animation.Crossfade(url, label = "backdrop", modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(widthFraction).aspectRatio(16f / 9f)) { u ->
            if (u != null) coil.compose.AsyncImage(
                u, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.align(Alignment.TopEnd).fillMaxWidth(widthFraction).aspectRatio(16f / 9f).background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    0f to bg, 0.35f to bg.copy(alpha = 0.72f), 0.7f to bg.copy(alpha = 0.12f), 1f to Color.Transparent,
                ),
            ),
        )
        Box(
            Modifier.align(Alignment.TopEnd).fillMaxWidth(widthFraction).aspectRatio(16f / 9f).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent, 0.55f to bg.copy(alpha = 0.35f), 1f to bg,
                ),
            ),
        )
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
                .clickable(interactionSource = src, indication = null, onClick = onClick)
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
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var f by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (f) 1.07f else 1f, label = "scale")
    val src = remember { MutableInteractionSource() }
    val accent = pal.accent
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChange { f = it; onFocusChange(it) }
            .clickable(interactionSource = src, indication = null, onClick = onClick)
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
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalScroll) {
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
