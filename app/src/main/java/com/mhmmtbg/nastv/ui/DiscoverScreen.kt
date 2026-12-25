package com.mhmmtbg.nastv.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.CastMember
import com.mhmmtbg.nastv.data.WatchEntry
import com.mhmmtbg.nastv.net.MetaHit
import com.mhmmtbg.nastv.net.WatchOffer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** Keşfet ayrıntısı için film ya da dizinin ortak görünümü. */
data class DItem(
    val imdb: String,
    val isShow: Boolean,
    val title: String,
    val original: String?,
    val year: Int?,
    val runtime: Int?,
    val genres: List<String>,
    val overview: String?,
    val poster: String?,
    val backdrop: String?,
    val logo: String?,
    val rating: Double?,
    val ratings: Map<String, String>,
    val cast: List<CastMember>,
    val director: String?,
    val trailer: String?,
    val extra: String?,
) {
    fun entry() = WatchEntry(imdb, if (isShow) "series" else "movie", title, year, poster)
    val ratingsOrImdb: Map<String, String>
        get() = ratings.ifEmpty { rating?.let { mapOf("imdb" to (fmtRating(it) ?: "")) } ?: emptyMap() }
}

sealed class DState {
    object Loading : DState()
    object Failed : DState()
    /** [complete] = puanlar, Türkçe özet ve oyuncu fotoğrafları da geldi */
    data class Ready(val item: DItem, val complete: Boolean) : DState()
}

private fun com.mhmmtbg.nastv.data.Show.toD(imdb: String) = DItem(
    imdb, true, displayTitle, originalTitle, displayYear, null, genres, overview, poster, backdrop,
    logo, rating, ratings, cast, null, trailer, status,
)

private fun com.mhmmtbg.nastv.data.Movie.toD(imdb: String) = DItem(
    imdb, false, displayTitle, originalTitle, displayYear, runtime, genres, overview, poster, backdrop,
    logo, rating, ratings, cast, director, trailer, null,
)

private fun MetaHit.toD() = DItem(
    imdbId, type == "series", title, null, year, null, emptyList(), null, poster, null,
    null, null, emptyMap(), emptyList(), null, null, null,
)

/**
 * Üç aşamada yüklenir, ekran hiç boş kalmaz: tıklanan kaydın adı/afişi hemen, Cinemeta bilgileri ~1 sn içinde,
 * puanlar/Türkçe özet/oyuncu fotoğrafları ardından.
 */
@Composable
fun rememberDItem(isShow: Boolean, imdb: String): DState {
    val repo = Services.repo
    val st by produceState<DState>(
        repo.hits[imdb]?.let { DState.Ready(it.toD(), false) } ?: DState.Loading, imdb, isShow,
    ) {
        val quick = runCatching { if (isShow) repo.discoverQuickShow(imdb)?.toD(imdb) else repo.discoverQuickMovie(imdb)?.toD(imdb) }.getOrNull()
        if (quick != null) value = DState.Ready(quick, false)
        val full = runCatching { if (isShow) repo.discoverShow(imdb).toD(imdb) else repo.discoverMovie(imdb).toD(imdb) }.getOrNull()
        value = when {
            full != null -> DState.Ready(full, true)
            quick != null -> DState.Ready(quick, true)
            value is DState.Ready -> DState.Ready((value as DState.Ready).item, true)
            else -> DState.Failed
        }
    }
    return st
}

/** null = yükleniyor */
@Composable
fun rememberOffers(item: DItem?): List<WatchOffer>? {
    // Ad netleşince (Cinemeta'dan) bir kez sorgulanır
    val key = item?.let { it.imdb + "|" + (it.original ?: it.title) }
    val st by produceState<List<WatchOffer>?>(null, key) {
        val i = item ?: return@produceState
        if (i.title.startsWith("tt")) return@produceState
        value = Services.repo.whereToWatch(i.imdb, i.original ?: i.title, i.year, i.isShow)
    }
    return st
}

/** Platform bağlantısını aç: yüklüyse o uygulama, değilse tarayıcı. */
fun openOffer(context: Context, o: WatchOffer) {
    val url = o.url
    val ok = url != null && runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!ok) Toast.makeText(context, "Bu cihazda açılamadı; ${o.provider} uygulamasında adıyla arayabilirsin", Toast.LENGTH_LONG).show()
}

fun openTrailer(context: Context, id: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(context, "Fragman açılamadı", Toast.LENGTH_SHORT).show() }
}

fun discoverRoute(h: MetaHit): String =
    Services.repo.also { it.hits[h.imdbId] = h }.localRouteFor(h.imdbId) ?: (if (h.type == "series") "dshow/${h.imdbId}" else "dmovie/${h.imdbId}")

fun discoverRoute(e: WatchEntry): String =
    Services.repo.also { it.hits[e.imdb] = MetaHit(e.imdb, e.title, e.year, e.poster, e.type) }.localRouteFor(e.imdb) ?: (if (e.type == "series") "dshow/${e.imdb}" else "dmovie/${e.imdb}")

/** Film ve dizi araması (internetteki tüm kayıtlar), yazmayı bitirince başlar. */
@Composable
fun rememberOnlineSearch(q: String): Pair<Boolean, List<MetaHit>> {
    var loading by remember { mutableStateOf(false) }
    val res by produceState(emptyList<MetaHit>(), q) {
        val t = q.trim()
        if (t.length < 2) { value = emptyList(); return@produceState }
        delay(450)
        loading = true
        value = runCatching {
            coroutineScope {
                val mv = async { Services.repo.searchMeta("movie", t) }
                val sr = async { Services.repo.searchMeta("series", t) }
                val a = mv.await(); val b = sr.await()
                // Filmler ve diziler karışık, sıralamayı koruyarak
                val out = ArrayList<MetaHit>()
                val n = maxOf(a.size, b.size)
                for (i in 0 until n) { a.getOrNull(i)?.let { out += it }; b.getOrNull(i)?.let { out += it } }
                out.distinctBy { it.imdbId }.take(40)
            }
        }.getOrDefault(emptyList())
        loading = false
    }
    return loading to res
}

private data class Row3(val title: String, val type: String, val catalog: String)

private val DISCOVER_ROWS = listOf(
    Row3("Popüler filmler", "movie", "top"),
    Row3("Popüler diziler", "series", "top"),
    Row3("Öne çıkan filmler", "movie", "imdbRating"),
    Row3("Öne çıkan diziler", "series", "imdbRating"),
)

@Composable
fun rememberCatalog(type: String, catalog: String): List<MetaHit> = rememberCatalogOrNull(type, catalog) ?: emptyList()

/** Yüklenene dek null; bellekte varsa ilk karede hazır. */
@Composable
fun rememberCatalogOrNull(type: String, catalog: String): List<MetaHit>? {
    val st by produceState(Services.repo.cachedCatalog(type, catalog), type, catalog) {
        if (value == null) value = runCatching { Services.repo.catalog(type, catalog) }.getOrDefault(emptyList())
    }
    return st
}

// ------------------------------------------------------------ Telefon / tablet

@Composable
fun DiscoverScreen(nav: NavHostController, initialQuery: String = "") {
    val p = pal
    val repo = Services.repo
    val items by repo.items.collectAsState()
    val lib by repo.shown.collectAsState()
    val watch = remember(items) { repo.watchlistOf(items) }
    val localIds = remember(lib) { (lib.movies.mapNotNull { it.imdbId } + lib.shows.mapNotNull { it.imdbId }).toHashSet() }
    val tile = if (LocalWide.current) 138.dp else 114.dp
    var q by rememberSaveable { mutableStateOf(initialQuery) }
    val (loading, results) = rememberOnlineSearch(q)

    if (q.trim().length >= 2) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (LocalWide.current) 138.dp else 106.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize().background(p.bg),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { DiscoverHeader(q) { q = it } }
            if (loading && results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { Spinner() }
            } else if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState("Sonuç yok", "\"${q.trim()}\" için film ya da dizi bulunamadı.", Ico.Search)
            }
            items(results, key = { it.imdbId }) { h ->
                val local = h.imdbId in localIds
                PosterTile(
                    h.title,
                    listOfNotNull(if (h.type == "series") "Dizi" else "Film", h.year?.toString(), if (local) "Kütüphanende" else null).joinToString(" · "),
                    h.poster, null, local,
                ) { nav.navigate(discoverRoute(h)) }
            }
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize().background(p.bg),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { Box(Modifier.padding(horizontal = 20.dp)) { DiscoverHeader(q) { q = it } } }
        if (watch.isNotEmpty()) item {
            Shelf("İzleyeceklerim") {
                items(watch, key = { it.imdb }) { e ->
                    val local = e.imdb in localIds
                    PosterTile(e.title, if (local) "Kütüphanende" else e.year?.toString(), e.poster, null, local, width = tile) {
                        nav.navigate(discoverRoute(e))
                    }
                }
            }
        }
        DISCOVER_ROWS.forEach { r ->
            item(key = r.title) {
                val list = rememberCatalog(r.type, r.catalog)
                if (list.isNotEmpty()) Shelf(r.title) {
                    items(list, key = { it.imdbId }) { h ->
                        val local = h.imdbId in localIds
                        PosterTile(h.title, if (local) "Kütüphanende" else h.year?.toString(), h.poster, null, local, width = tile) {
                            nav.navigate(discoverRoute(h))
                        }
                    }
                }
            }
        }
        item {
            Txt(
                "Afiş ve bilgiler Cinemeta, IMDb ve Wikidata'dan; nerede izlenebildiği JustWatch'tan.",
                Type.caption, p.label3, modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun DiscoverHeader(q: String, onQ: (String) -> Unit) {
    Column {
        Box(Modifier.layoutBleed(20.dp)) { LargeTitle("Keşfet", "Tüm filmler ve diziler") }
        Spacer(Modifier.height(6.dp))
        SearchField(q, onQ, "Film ya da dizi adı")
    }
}

/** Kütüphanede olmayan film/dizi: bilgiler, nerede izlenir, listeye ekle. */
@Composable
fun DiscoverDetailScreen(nav: NavHostController, imdb: String, isShow: Boolean) {
    val p = pal
    val repo = Services.repo
    val context = LocalContext.current
    val items by repo.items.collectAsState()
    val lib by repo.shown.collectAsState()
    val local = remember(lib, imdb) { repo.localRouteFor(imdb, lib) }
    val st = rememberDItem(isShow, imdb)
    val item = (st as? DState.Ready)?.item
    val offers = rememberOffers(item)
    val inList = items["w:$imdb"]?.watch?.removed == false

    LazyColumn(
        Modifier.fillMaxSize().background(p.bg),
        contentPadding = PaddingValues(
            start = sideGutter(1200.dp), end = sideGutter(1200.dp),
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        when (st) {
            DState.Loading -> {
                item { Box(Modifier.fillMaxWidth().height(110.dp)) { TopBackButton { nav.popBackStack() } } }
                item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { Spinner() } }
            }
            DState.Failed -> {
                item { Box(Modifier.fillMaxWidth().height(110.dp)) { TopBackButton { nav.popBackStack() } } }
                item { EmptyState("Bilgiler alınamadı", "İnternet bağlantını kontrol edip yeniden dene.", Ico.Info) }
            }
            is DState.Ready -> {
                val d = st.item
                item {
                    DetailHead(
                        d.backdrop ?: d.poster, d.title, d.logo, { nav.popBackStack() }, d.overview,
                        info = {
                            TitleBlock(
                                d.title, d.original, d.year, fmtRuntime(d.runtime), d.rating, d.extra?.let { if (d.isShow) TrText.status(it) else null },
                                ratings = d.ratingsOrImdb, logo = d.logo,
                            )
                        },
                    ) {
                        Column(Modifier.padding(horizontal = 20.dp)) {
                            if (local != null) {
                                Pill("Kütüphanende · Aç", icon = Ico.Play, modifier = Modifier.fillMaxWidth()) { nav.navigate(local) }
                                Spacer(Modifier.height(12.dp))
                            }
                            ActionRow {
                                ActionTile(if (inList) Ico.CircleCheck else Ico.Plus, if (inList) "Listemde" else "İzleyeceğim", active = inList, modifier = Modifier.weight(1f)) {
                                    repo.setWatchlist(d.entry(), !inList)
                                }
                                d.trailer?.let { t -> ActionTile(Ico.Film, "Fragman", modifier = Modifier.weight(1f)) { openTrailer(context, t) } }
                            }
                        }
                    }
                }
                item { WhereToWatchGroup(offers, local != null) { openOffer(context, it) } }
                item { GenreChips(d.genres) { } }
                item { CastShelf(d.cast, d.director) }
            }
        }
    }
}

@Composable
fun WhereToWatchGroup(offers: List<WatchOffer>?, inLibrary: Boolean, onOpen: (WatchOffer) -> Unit) {
    val p = pal
    Column(Modifier.padding(horizontal = 20.dp)) {
        Txt("Nerede izlenir", Type.headline)
        Spacer(Modifier.height(8.dp))
        when {
            offers == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Spinner(size = 16.dp); Spacer(Modifier.width(8.dp)); Txt("Platformlar aranıyor…", Type.footnote, p.label2)
            }
            offers.isEmpty() -> Txt(
                if (inLibrary) "Türkiye'deki platformlarda bulunamadı; kütüphanende var." else "Türkiye'deki platformlarda şu an bulunamadı.",
                Type.footnote, p.label2,
            )
            else -> Column(Modifier.widthIn(max = 560.dp).clip(R12).background(p.group)) {
                offers.forEachIndexed { i, o ->
                    if (i > 0) RowDivider()
                    ListRow(
                        o.provider,
                        subtitle = (o.kinds + listOfNotNull(o.quality)).joinToString(" · "),
                        icon = Ico.Play,
                        onClick = { onOpen(o) },
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Txt("Kaynak: JustWatch", Type.caption2, p.label3)
    }
}
