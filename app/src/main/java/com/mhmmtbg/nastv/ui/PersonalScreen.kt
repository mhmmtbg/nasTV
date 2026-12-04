package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.PersonalItem
import com.mhmmtbg.nastv.ui.tv.TvButton
import com.mhmmtbg.nastv.ui.tv.TvFocusCard
import com.mhmmtbg.nastv.ui.tv.TvPad
import com.mhmmtbg.nastv.ui.tv.TvType
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar

private val MONTHS = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

fun monthLabel(ms: Long): String {
    if (ms <= 0) return "Tarihsiz"
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return "${MONTHS[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)}"
}

fun fullDateLabel(ms: Long): String {
    if (ms <= 0) return ""
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return String.format(
        java.util.Locale.ROOT, "%d %s %d · %02d:%02d",
        c.get(Calendar.DAY_OF_MONTH), MONTHS[c.get(Calendar.MONTH)], c.get(Calendar.YEAR),
        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE),
    )
}

fun fmtDuration(ms: Long?): String? = ms?.takeIf { it > 0 }?.let { fmtTime(it) }

/** Küçük resim: önce cihazdaki önbellek, yoksa NAS'tan ya da üreterek. */
@Composable
fun PersonalThumb(item: PersonalItem, modifier: Modifier = Modifier, showBadge: Boolean = true) {
    val p = pal
    val file by produceState(initialValue = Services.media.cachedThumb(item), item.id, item.thumbKey) {
        if (value == null) value = Services.media.thumb(item)
    }
    Box(modifier.background(p.fill)) {
        val f: File? = file
        if (f != null) {
            AsyncImage(f, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (item.video) {
            Glyph(Ico.Video, p.label3, 22.dp, Modifier.align(Alignment.Center))
        }
        if (showBadge && item.video) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color(0x99000000)).padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(Ico.Play, Color.White, 9.dp)
                fmtDuration(item.durationMs)?.let {
                    Spacer(Modifier.width(3.dp))
                    Txt(it, Type.caption2, Color.White, maxLines = 1)
                }
            }
        }
    }
}

/** İki parmakla sıkıştır/aç ile ızgara sütun sayısını değiştirir; tek parmakla kaydırmayı bozmaz. */
private fun Modifier.pinchColumns(onChange: (Int) -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var zoom = 1f
        do {
            val ev = awaitPointerEvent()
            if (ev.changes.count { it.pressed } >= 2) {
                zoom *= ev.calculateZoom()
                if (zoom > 1.3f) { onChange(-1); zoom = 1f }
                else if (zoom < 0.77f) { onChange(1); zoom = 1f }
                ev.changes.forEach { it.consume() }
            }
        } while (ev.changes.any { it.pressed })
    }
}

@Composable
fun PersonalScreen(nav: NavHostController) {
    val p = pal
    val tv = LocalIsTv.current
    val wide = LocalWide.current
    val repo = Services.repo
    val lib by repo.library.collectAsState()
    val s by Services.settings.flow.collectAsState()
    val scan by repo.scanState.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    val videos = remember(lib.personal) { lib.personal.filter { it.video }.sortedByDescending { it.date } }
    val photos = remember(lib.personal) { lib.personal.filter { !it.video }.sortedByDescending { it.date } }
    val list = if (tab == 0) videos else photos
    val groups = remember(list) { list.groupBy { monthLabel(it.date) }.toList() }

    val range = when {
        tv -> 4..9
        wide -> 3..10
        else -> 2..6
    }
    val default = if (tv) 6 else if (wide) 5 else 3
    var cols by remember(tv, wide) { mutableIntStateOf((if (s.gridCols > 0) s.gridCols else default).coerceIn(range)) }
    fun setCols(c: Int) {
        val n = c.coerceIn(range)
        if (n != cols) {
            cols = n
            Services.settings.update { it.copy(gridCols = n) }
        }
    }
    val gap = if (tv) 14.dp else 2.dp
    val side = if (tv) TvPad else if (wide) 20.dp else 0.dp
    val first = remember { FocusRequester() }

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        contentPadding = PaddingValues(start = side, end = side, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        modifier = Modifier.fillMaxSize().background(p.bg).then(if (tv) Modifier else Modifier.pinchColumns { setCols(cols + it) }),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = if (tv || wide) 0.dp else 16.dp)) {
                if (tv) {
                    Spacer(Modifier.height(8.dp))
                    Txt("Kişisel", TvType.hero)
                } else {
                    Box(Modifier.layoutBleed(if (wide) 20.dp else 16.dp)) {
                        LargeTitle("Kişisel", "${videos.size} video · ${photos.size} fotoğraf") {
                            RoundIconButton(Ico.Folder, onClick = { nav.navigate("personalFolders") })
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Segmented(
                        listOf("Videolar · ${videos.size}", "Fotoğraflar · ${photos.size}"), tab,
                        Modifier.weight(1f),
                    ) { tab = it }
                    Spacer(Modifier.width(12.dp))
                    if (tv) {
                        TvButton("Küçült", icon = Ico.Minus) { setCols(cols + 1) }
                        Spacer(Modifier.width(10.dp))
                        TvButton("Büyüt", icon = Ico.Plus) { setCols(cols - 1) }
                        Spacer(Modifier.width(10.dp))
                        TvButton("Klasörler", icon = Ico.Folder) { nav.navigate("personalFolders") }
                    } else {
                        RoundIconButton(Ico.Minus, onClick = { setCols(cols + 1) })
                        Spacer(Modifier.width(8.dp))
                        RoundIconButton(Ico.Plus, onClick = { setCols(cols - 1) })
                    }
                }
                if (scan.running) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spinner(size = 14.dp)
                        Spacer(Modifier.width(8.dp))
                        Txt(scan.message, Type.footnote, p.label2, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        if (list.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (s.personalRoots.isEmpty()) {
                    EmptyState(
                        "Kişisel klasörünü seç",
                        "Fotoğraf ve videolarının bulunduğu NAS klasörlerini ekle. Film klasöründeki telefon/kamera videoları da burada görünür.",
                        Ico.Photo, "Klasör ekle",
                    ) { nav.navigate("personalFolders") }
                } else {
                    EmptyState(
                        if (tab == 0) "Video yok" else "Fotoğraf yok",
                        if (scan.running) "Klasörler taranıyor…" else "Seçtiğin klasörlerde bulunamadı. Yeni eklediysen Ayarlar'dan taramayı başlat.",
                        if (tab == 0) Ico.Video else Ico.Photo,
                    )
                }
            }
        }

        var index = 0
        groups.forEach { (month, items) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h-$tab-$month") {
                Txt(
                    month, if (tv) TvType.shelf else Type.headline,
                    modifier = Modifier.padding(start = if (tv || wide) 0.dp else 16.dp, top = 14.dp, bottom = 6.dp),
                )
            }
            val startIdx = index
            items(items, key = { it.id }) { item ->
                val kind = if (item.video) "v" else "p"
                if (tv) {
                    val isFirst = items.firstOrNull() == item && startIdx == 0
                    TvFocusCard(
                        Modifier.aspectRatio(1f).then(if (isFirst) Modifier.focusRequester(first) else Modifier),
                        onClick = { nav.navigate("viewer/$kind/${item.id}") },
                    ) {
                        PersonalThumb(item, Modifier.fillMaxSize().clip(R12))
                    }
                } else {
                    PersonalThumb(
                        item,
                        Modifier.aspectRatio(1f).clip(RoundedCornerShape(if (cols >= 5) 2.dp else 4.dp))
                            .tap { nav.navigate("viewer/$kind/${item.id}") },
                        showBadge = cols <= 6,
                    )
                }
            }
            index += items.size
        }
    }
    // Küçük resimleri arka planda sırayla hazırla; aşağı kaydırınca beklemeden görünsünler
    LaunchedEffect(Unit) { Services.media.refreshIndex() }
    LaunchedEffect(tab, list.size) {
        delay(600)
        Services.media.prefetch(list)
    }
    if (tv) {
        LaunchedEffect(tab, list.isNotEmpty()) {
            delay(150)
            runCatching { first.requestFocus() }
        }
    }
}
