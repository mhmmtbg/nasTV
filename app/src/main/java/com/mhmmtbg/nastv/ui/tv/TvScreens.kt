package com.mhmmtbg.nastv.ui.tv

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.Episode
import com.mhmmtbg.nastv.ui.Artwork
import com.mhmmtbg.nastv.ui.ChipRow
import com.mhmmtbg.nastv.ui.FoldersScreen
import com.mhmmtbg.nastv.ui.Glyph
import com.mhmmtbg.nastv.ui.HiddenScreen
import com.mhmmtbg.nastv.ui.Ico
import com.mhmmtbg.nastv.ui.PlayerScreen
import com.mhmmtbg.nastv.ui.ProgressBar
import com.mhmmtbg.nastv.ui.R12
import com.mhmmtbg.nastv.ui.R16
import com.mhmmtbg.nastv.ui.RematchSheet
import com.mhmmtbg.nastv.ui.SearchField
import com.mhmmtbg.nastv.ui.Segmented
import com.mhmmtbg.nastv.ui.SettingsScreen
import com.mhmmtbg.nastv.ui.SetupScreen
import com.mhmmtbg.nastv.ui.Spinner
import com.mhmmtbg.nastv.ui.SubtitleSearchSheet
import com.mhmmtbg.nastv.ui.Txt
import com.mhmmtbg.nastv.ui.Type
import com.mhmmtbg.nastv.ui.WatchedDot
import com.mhmmtbg.nastv.ui.fmtRating
import com.mhmmtbg.nastv.ui.fmtRemaining
import com.mhmmtbg.nastv.ui.fmtRuntime
import com.mhmmtbg.nastv.ui.fmtTime
import com.mhmmtbg.nastv.ui.formatDate
import com.mhmmtbg.nastv.ui.normalizeForSearch
import com.mhmmtbg.nastv.ui.pal
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

private val TABS = listOf(
    "home" to "Ana Sayfa",
    "movies" to "Filmler",
    "shows" to "Diziler",
    "personal" to "Kişisel",
    "search" to "Ara",
    "settings" to "Ayarlar",
)

/** Odak verilebilir ilk öğeye kısa bir gecikmeyle odaklan. */
@Composable
private fun AutoFocus(fr: FocusRequester, key: Any = Unit) {
    LaunchedEffect(key) {
        delay(120)
        runCatching { fr.requestFocus() }
    }
}

@Composable
fun TvRoot() {
    val p = pal
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?')
    val showBar = TABS.any { it.first == route }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        if (showBar) TvTopBar(nav, route)
        Box(Modifier.weight(1f)) {
            NavHost(nav, startDestination = "home") {
                composable("home") { TvHome(nav) }
                composable(
                    "movies?genre={genre}",
                    arguments = listOf(navArgument("genre") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { TvLibrary(nav, movies = true, initialGenre = it.arguments?.getString("genre")) }
                composable(
                    "shows?genre={genre}",
                    arguments = listOf(navArgument("genre") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { TvLibrary(nav, movies = false, initialGenre = it.arguments?.getString("genre")) }
                composable("search") { TvSearch(nav) }
                composable("personal") { com.mhmmtbg.nastv.ui.PersonalScreen(nav) }
                composable("personalFolders") { TvNarrow { com.mhmmtbg.nastv.ui.PersonalFoldersScreen(nav) } }
                composable("viewer/{kind}/{id}") {
                    com.mhmmtbg.nastv.ui.MediaViewer(nav, it.arguments?.getString("kind") ?: "p", it.arguments?.getString("id") ?: "")
                }
                composable("settings") { TvNarrow { SettingsScreen(nav) } }
                composable("setup") { TvNarrow { SetupScreen(nav) } }
                composable("folders") { TvNarrow { FoldersScreen(nav) } }
                composable("hidden") { TvNarrow { HiddenScreen(nav) } }
                composable("movie/{id}") { TvMovieDetail(nav, it.arguments?.getString("id") ?: "") }
                composable("show/{id}") { TvShowDetail(nav, it.arguments?.getString("id") ?: "") }
                composable("player/{id}") {
                    PlayerScreen(it.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
                }
            }
        }
    }
}

/** Telefon için yazılmış liste ekranlarını TV'de okunaklı genişlikte ortalar. */
@Composable
private fun TvNarrow(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(pal.bg), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth(0.62f)) { content() }
    }
}

@Composable
private fun TvTopBar(nav: NavHostController, current: String?) {
    val p = pal
    val scan by Services.repo.scanState.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(start = TvPad, end = TvPad, top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvLogo()
        Spacer(Modifier.width(40.dp))
        TABS.forEach { (r, label) ->
            var f by remember { mutableStateOf(false) }
            val sel = current == r
            val src = remember { MutableInteractionSource() }
            Box(
                Modifier.padding(end = 8.dp)
                    .onFocusChanged { f = it.isFocused }
                    .clickable(interactionSource = src, indication = null) {
                        if (!sel) nav.navigate(r) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    .clip(CircleShape)
                    .background(if (f) p.label else if (sel) p.fill else androidx.compose.ui.graphics.Color.Transparent)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Txt(label, Type.headline, if (f) p.bg else if (sel) p.label else p.label2, maxLines = 1)
            }
        }
        Spacer(Modifier.weight(1f))
        if (scan.running) {
            Spinner(size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Txt(scan.message, Type.footnote, p.label2, maxLines = 1)
        }
    }
}

private data class Hero(
    val title: String,
    val meta: String,
    val overview: String?,
    val image: String?,
    val tags: List<String>,
)

@Composable
fun TvHome(nav: NavHostController) {
    val p = pal
    val repo = Services.repo
    val lib by repo.shown.collectAsState()
    val progress by repo.progress.collectAsState()
    val settings by Services.settings.flow.collectAsState()
    val first = remember { FocusRequester() }

    val cont = remember(lib, progress) { repo.continueWatching(lib, progress) }
    val recentMovies = remember(lib) { lib.movies.sortedByDescending { it.addedAt }.take(25) }
    val recentEps = remember(lib) {
        lib.shows.flatMap { s -> s.episodes.map { s to it } }.sortedByDescending { it.second.addedAt }.take(25)
    }
    val shows = remember(lib) { lib.shows.sortedByDescending { it.addedAt }.take(25) }
    val top = remember(lib) { lib.movies.filter { (it.rating ?: 0.0) >= 7.0 }.sortedByDescending { it.rating }.take(25) }
    val genres = remember(lib) {
        lib.movies.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(5)
    }
    var hero by remember { mutableStateOf<Hero?>(null) }

    if (!settings.configured) {
        Column(Modifier.fillMaxSize().padding(TvPad), verticalArrangement = Arrangement.Center) {
            Txt("Hoş geldin", TvType.hero)
            Spacer(Modifier.height(10.dp))
            Txt(
                "Ağındaki NAS'ı bulup film ve dizilerini getireceğim. Telefonda kurduysan aynı NAS'ı seçmen yeterli; kütüphane, izleme durumu ve ayarlar oradan gelir.",
                Type.body, p.label2, modifier = Modifier.fillMaxWidth(0.6f),
            )
            Spacer(Modifier.height(24.dp))
            TvButton("NAS'ı bağla", Modifier.focusRequester(first), icon = Ico.Wifi, primary = true) { nav.navigate("setup") }
        }
        AutoFocus(first)
        return
    }

    Column(Modifier.fillMaxSize()) {
        // Odaklanan öğenin büyük önizlemesi
        val h = hero
        Row(
            Modifier.fillMaxWidth().height(236.dp).padding(start = TvPad, end = TvPad, top = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(0.46f).padding(top = 12.dp, end = 32.dp)) {
                if (h != null) {
                    Txt(h.title, TvType.hero, maxLines = 2)
                    Spacer(Modifier.height(8.dp))
                    Txt(h.meta, Type.subhead, p.label2, maxLines = 1)
                    if (h.tags.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { h.tags.take(4).forEach { TvTag(it) } }
                    }
                    Spacer(Modifier.height(10.dp))
                    h.overview?.let { Txt(it, Type.callout, p.label2, maxLines = 3) }
                } else if (lib.movies.isEmpty() && lib.shows.isEmpty()) {
                    Txt("Kütüphane hazırlanıyor", TvType.hero)
                    Spacer(Modifier.height(8.dp))
                    Txt("NAS taranıyor; ilk taramada bilgilerin indirilmesi biraz sürebilir.", Type.body, p.label2)
                }
            }
            Box(Modifier.weight(0.54f).aspectRatio(16f / 9f)) {
                if (h != null) Artwork(h.image, h.title, Modifier.fillMaxSize(), R16)
            }
        }

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            var firstUsed = false
            fun firstMod(): Modifier = if (!firstUsed) { firstUsed = true; Modifier.focusRequester(first) } else Modifier

            if (cont.isNotEmpty()) {
                val m0 = firstMod()
                item {
                    TvShelf("Kaldığın yerden") {
                        itemsIndexed(cont, key = { _, it -> it.first.id }) { i, (pl, pr) ->
                            val img = pl.episode?.still ?: pl.movie?.backdrop ?: pl.show?.backdrop
                            TvWide(
                                pl.title, (pl.episode?.let { "${it.code} · " } ?: "") + fmtRemaining(pr.duration - pr.position),
                                img, pr.fraction, modifier = if (i == 0) m0 else Modifier,
                                onFocus = {
                                    hero = Hero(
                                        pl.title, pl.subtitle ?: "", pl.episode?.overview ?: pl.movie?.overview ?: pl.show?.overview,
                                        pl.movie?.backdrop ?: pl.show?.backdrop ?: img, pl.movie?.tags ?: pl.episode?.tags ?: emptyList(),
                                    )
                                },
                            ) { nav.navigate("player/${pl.id}") }
                        }
                    }
                }
            }
            if (recentMovies.isNotEmpty()) {
                val m0 = firstMod()
                item {
                    TvShelf("Yeni eklenen filmler") {
                        itemsIndexed(recentMovies, key = { _, it -> it.id }) { i, m ->
                            val pr = progress[m.id]
                            TvPoster(
                                m.displayTitle, m.displayYear?.toString(), m.poster,
                                pr?.takeIf { it.inProgress }?.fraction, pr?.watched == true,
                                modifier = if (i == 0) m0 else Modifier,
                                onFocus = {
                                    hero = Hero(
                                        m.displayTitle,
                                        listOfNotNull(m.displayYear?.toString(), fmtRuntime(m.runtime), fmtRating(m.rating)?.let { "IMDb $it" }, m.genres.take(2).joinToString(", ").ifBlank { null }).joinToString("  ·  "),
                                        m.overview, m.backdrop, m.tags.filter { it != "1080p" },
                                    )
                                },
                            ) { nav.navigate("movie/${m.id}") }
                        }
                    }
                }
            }
            if (recentEps.isNotEmpty()) {
                val m0 = firstMod()
                item {
                    TvShelf("Yeni bölümler") {
                        itemsIndexed(recentEps, key = { _, it -> it.second.id }) { i, (s, e) ->
                            TvWide(
                                s.displayTitle, "${e.code} · ${e.displayTitle}", e.still ?: s.backdrop,
                                progress[e.id]?.takeIf { it.inProgress }?.fraction,
                                modifier = if (i == 0) m0 else Modifier,
                                onFocus = {
                                    hero = Hero(s.displayTitle, "${e.code} · ${e.displayTitle}", e.overview ?: s.overview, s.backdrop ?: e.still, e.tags)
                                },
                            ) { nav.navigate("show/${s.id}") }
                        }
                    }
                }
            }
            if (shows.isNotEmpty()) item {
                TvShelf("Diziler") {
                    items(shows, key = { it.id }) { s ->
                        TvPoster(
                            s.displayTitle, "${s.episodes.size} bölüm", s.poster, null, false,
                            onFocus = {
                                hero = Hero(
                                    s.displayTitle,
                                    listOfNotNull(s.displayYear?.toString(), "${s.episodes.map { it.season }.distinct().size} sezon", fmtRating(s.rating)?.let { "IMDb $it" }).joinToString("  ·  "),
                                    s.overview, s.backdrop, emptyList(),
                                )
                            },
                        ) { nav.navigate("show/${s.id}") }
                    }
                }
            }
            if (top.isNotEmpty()) item {
                TvShelf("Yüksek puanlılar") {
                    items(top, key = { it.id }) { m ->
                        TvPoster(
                            m.displayTitle, fmtRating(m.rating)?.let { "IMDb $it" }, m.poster, null, progress[m.id]?.watched == true,
                            onFocus = { hero = Hero(m.displayTitle, listOfNotNull(m.displayYear?.toString(), fmtRuntime(m.runtime)).joinToString("  ·  "), m.overview, m.backdrop, m.tags.filter { it != "1080p" }) },
                        ) { nav.navigate("movie/${m.id}") }
                    }
                }
            }
            genres.forEach { g ->
                val list = lib.movies.filter { g in it.genres }.sortedByDescending { it.rating ?: 0.0 }.take(25)
                if (list.size >= 3) item {
                    TvShelf(g) {
                        items(list, key = { it.id }) { m ->
                            TvPoster(
                                m.displayTitle, m.displayYear?.toString(), m.poster, null, progress[m.id]?.watched == true,
                                onFocus = { hero = Hero(m.displayTitle, listOfNotNull(m.displayYear?.toString(), fmtRuntime(m.runtime), g).joinToString("  ·  "), m.overview, m.backdrop, m.tags.filter { it != "1080p" }) },
                            ) { nav.navigate("movie/${m.id}") }
                        }
                    }
                }
            }
        }
    }
    AutoFocus(first, lib.movies.size + lib.shows.size > 0)
}

@Composable
fun TvLibrary(nav: NavHostController, movies: Boolean, initialGenre: String?) {
    val p = pal
    val repo = Services.repo
    val lib by repo.shown.collectAsState()
    val progress by repo.progress.collectAsState()
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var genre by rememberSaveable(initialGenre) { mutableStateOf(initialGenre) }
    val first = remember { FocusRequester() }

    data class E(val id: String, val route: String, val title: String, val year: Int?, val poster: String?, val rating: Double?, val added: Long, val genres: List<String>, val sub: String?, val prog: Float?, val watched: Boolean)

    val all = remember(lib, progress, movies) {
        if (movies) lib.movies.map { m ->
            val pr = progress[m.id]
            E(m.id, "movie/${m.id}", m.displayTitle, m.displayYear, m.poster, m.rating, m.addedAt, m.genres, m.displayYear?.toString(), pr?.takeIf { it.inProgress }?.fraction, pr?.watched == true)
        } else lib.shows.map { s ->
            val seen = s.episodes.count { progress[it.id]?.watched == true }
            E(s.id, "show/${s.id}", s.displayTitle, s.displayYear, s.poster, s.rating, s.addedAt, s.genres, "${s.episodes.size} bölüm", null, s.episodes.isNotEmpty() && seen == s.episodes.size)
        }
    }
    val genres = remember(all) { all.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }
    val list = remember(all, sort, genre) {
        val g = genre
        val l = if (g != null) all.filter { g in it.genres } else all
        when (sort) {
            1 -> l.sortedWith { a, b -> collator.compare(a.title, b.title) }
            2 -> l.sortedByDescending { it.year ?: 0 }
            3 -> l.sortedByDescending { it.rating ?: 0.0 }
            else -> l.sortedByDescending { it.added }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = TvPad, end = TvPad, top = 8.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(if (movies) "Filmler" else "Diziler", TvType.hero, modifier = Modifier.weight(1f))
                    Segmented(listOf("Yeni", "A–Z", "Yıl", "Puan"), sort, Modifier.width(380.dp)) { sort = it }
                }
                if (genres.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    val opts = listOf("Tümü") + genres
                    val sel = genre?.let { opts.indexOf(it) }?.takeIf { it > 0 } ?: 0
                    Box(Modifier.padding(start = 0.dp)) {
                        ChipRow(opts, sel) { i -> genre = if (i == 0) null else opts[i] }
                    }
                }
            }
        }
        itemsGrid(list.size) { i ->
            val e = list[i]
            TvPoster(
                e.title, e.sub, e.poster, e.prog, e.watched,
                width = 150.dp, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
            ) { nav.navigate(e.route) }
        }
    }
    AutoFocus(first, list.isNotEmpty())
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.itemsGrid(count: Int, content: @Composable (Int) -> Unit) {
    items(count) { i -> content(i) }
}

@Composable
fun TvSearch(nav: NavHostController) {
    val lib by Services.repo.shown.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val results = remember(lib, q) {
        val n = normalizeForSearch(q.trim())
        if (n.length < 2) emptyList<Triple<String, String, Pair<String?, String?>>>()
        else {
            lib.shows.filter { s -> listOfNotNull(s.title, s.originalTitle, s.parsedTitle).any { normalizeForSearch(it).contains(n) } || s.cast.any { normalizeForSearch(it.name).contains(n) } }
                .map { Triple("show/${it.id}", it.displayTitle, it.poster to "Dizi") } +
                lib.movies.filter { m -> listOfNotNull(m.title, m.originalTitle, m.parsedTitle, m.director).any { normalizeForSearch(it).contains(n) } || m.cast.any { normalizeForSearch(it.name).contains(n) } }
                    .map { Triple("movie/${it.id}", it.displayTitle, it.poster to (it.displayYear?.toString() ?: "Film")) }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = TvPad, end = TvPad, top = 8.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Txt("Ara", TvType.hero)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(0.6f)) {
                    SearchField(q, { q = it }, "Film, dizi ya da oyuncu", Modifier.focusRequester(field))
                }
            }
        }
        items(results, key = { it.first }) { r ->
            TvPoster(r.second, r.third.second, r.third.first, null, false) { nav.navigate(r.first) }
        }
    }
    AutoFocus(field)
}

// ---------------- Ayrıntı ekranları ----------------

@Composable
private fun TvDetailTop(
    title: String,
    original: String?,
    meta: String,
    tags: List<String>,
    overview: String?,
    image: String?,
    buttons: @Composable () -> Unit,
) {
    val p = pal
    Row(Modifier.fillMaxWidth().padding(start = TvPad, end = TvPad, top = 32.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(0.5f).padding(end = 36.dp)) {
            Txt(title, TvType.hero, maxLines = 2)
            if (original != null && !original.equals(title, true)) Txt(original, Type.subhead, p.label2, maxLines = 1)
            Spacer(Modifier.height(10.dp))
            Txt(meta, Type.subhead, p.label2, maxLines = 1)
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { tags.forEach { TvTag(it) } }
            }
            Spacer(Modifier.height(14.dp))
            overview?.let { Txt(it, Type.callout, p.label, maxLines = 6) }
            Spacer(Modifier.height(22.dp))
            buttons()
        }
        Box(Modifier.weight(0.5f).aspectRatio(16f / 9f)) { Artwork(image, title, Modifier.fillMaxSize(), R16) }
    }
}

@Composable
fun TvMovieDetail(nav: NavHostController, id: String) {
    val p = pal
    val repo = Services.repo
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib by repo.library.collectAsState()
    val progress by repo.progress.collectAsState()
    var showSubs by remember { mutableStateOf(false) }
    var showMatch by remember { mutableStateOf(false) }
    val play = remember { FocusRequester() }
    val m = lib.movies.firstOrNull { it.id == id } ?: return
    val pr = progress[id]
    val resumable = pr?.inProgress == true
    val hasTr = m.localSubs.isNotEmpty() || m.subs.any { it.lang == "tr" }
    LaunchedEffect(m.id) { repo.findPlayable(m.id)?.let { Services.subs.prefetch(it) } }

    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState())) {
        TvDetailTop(
            m.displayTitle, m.originalTitle,
            listOfNotNull(m.displayYear?.toString(), fmtRuntime(m.runtime), fmtRating(m.rating)?.let { "IMDb $it" }, m.genres.take(3).joinToString(", ").ifBlank { null }).joinToString("  ·  "),
            m.tags.filter { it != "1080p" }, m.overview, m.backdrop ?: m.poster,
        ) {
            if (resumable) {
                ProgressBar(pr!!.fraction, Modifier.width(320.dp), height = 4.dp)
                Spacer(Modifier.height(6.dp))
                Txt(fmtRemaining(pr.duration - pr.position), Type.caption, p.label2)
                Spacer(Modifier.height(14.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    if (resumable) "Devam et · ${fmtTime(pr!!.position)}" else "Oynat",
                    Modifier.focusRequester(play), icon = Ico.Play, primary = true,
                ) { nav.navigate("player/${m.id}") }
                if (resumable) TvButton("Baştan", icon = Ico.Refresh) { repo.clearProgress(m.id); nav.navigate("player/${m.id}") }
                TvButton(if (hasTr) "Altyazı ✓" else "Altyazı", icon = Ico.Captions) { showSubs = true }
                TvButton(if (pr?.watched == true) "İzlendi" else "İzlemedim", icon = Ico.CircleCheck) { repo.setWatched(m.id, pr?.watched != true) }
                TvButton("Eşleştir", icon = Ico.Pencil) { showMatch = true }
            }
        }
        if (m.cast.isNotEmpty() || m.director != null) {
            Spacer(Modifier.height(30.dp))
            Txt("Oyuncular ve ekip", TvType.shelf, modifier = Modifier.padding(start = TvPad))
            LazyRow(contentPadding = PaddingValues(horizontal = TvPad, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                m.director?.let { d -> item { TvPersonCard(d, "Yönetmen", null) } }
                items(m.cast) { c -> TvPersonCard(c.name, c.character, c.profile) }
            }
        }
        val info = listOfNotNull(
            m.writers.takeIf { it.isNotEmpty() }?.let { "Senaryo" to it.joinToString(", ") },
            m.released?.let { "Vizyon" to formatDate(it) },
            m.country?.let { "Ülke" to it },
            m.awards?.let { "Ödüller" to it },
            "Dosya" to m.fileName,
        )
        Column(Modifier.padding(horizontal = TvPad, vertical = 20.dp)) {
            info.forEach { (k, v) ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Txt(k, Type.subhead, p.label3, modifier = Modifier.width(120.dp))
                    Txt(v, Type.subhead, p.label2, maxLines = 2)
                }
            }
        }
    }
    AutoFocus(play)

    if (showSubs) repo.findPlayable(m.id)?.let { pl ->
        SubtitleSearchSheet(pl, onDismiss = { showSubs = false }) {
            Toast.makeText(context, "Türkçe altyazı kaydedildi", Toast.LENGTH_SHORT).show()
        }
    }
    if (showMatch) RematchSheet("movie", m.parsedTitle, onDismiss = { showMatch = false }) { imdb ->
        scope.launch { runCatching { repo.rematchMovie(m.id, imdb) } }
    }
}

@Composable
fun TvShowDetail(nav: NavHostController, id: String) {
    val p = pal
    val repo = Services.repo
    val scope = rememberCoroutineScope()
    val lib by repo.library.collectAsState()
    val progress by repo.progress.collectAsState()
    var showMatch by remember { mutableStateOf(false) }
    val play = remember { FocusRequester() }
    val s = lib.shows.firstOrNull { it.id == id } ?: return
    val seasons = remember(s) { s.episodes.map { it.season }.distinct().sorted() }
    val upNext = remember(s, progress) { repo.upNext(s, progress) }
    var selSeason by rememberSaveable(id) { mutableStateOf(upNext?.season ?: seasons.firstOrNull() ?: 1) }
    val eps = remember(s, selSeason) { s.episodes.filter { it.season == selSeason }.sortedBy { it.episode } }
    val seen = s.episodes.count { progress[it.id]?.watched == true }
    LaunchedEffect(upNext?.id) { upNext?.let { e -> repo.findPlayable(e.id)?.let { Services.subs.prefetch(it) } } }

    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState())) {
        TvDetailTop(
            s.displayTitle, s.originalTitle,
            listOfNotNull(
                s.displayYear?.toString(), "${seasons.size} sezon", fmtRating(s.rating)?.let { "IMDb $it" },
                if (seen > 0) "$seen/${s.episodes.size} izlendi" else null,
            ).joinToString("  ·  "),
            emptyList(), s.overview, s.backdrop ?: s.poster,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (upNext != null) {
                    val upPr = progress[upNext.id]
                    TvButton(
                        (if (upPr?.inProgress == true) "Devam et · " else "Oynat · ") + upNext.code,
                        Modifier.focusRequester(play), icon = Ico.Play, primary = true,
                    ) { nav.navigate("player/${upNext.id}") }
                }
                TvButton("Eşleştir", icon = Ico.Pencil) { showMatch = true }
            }
        }
        Spacer(Modifier.height(28.dp))
        ChipRowTv(seasons.map { if (it == 0) "Özel" else "Sezon $it" }, seasons.indexOf(selSeason).coerceAtLeast(0)) { selSeason = seasons[it] }
        LazyRow(contentPadding = PaddingValues(horizontal = TvPad, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            items(eps, key = { it.id }) { e -> TvEpisodeCard(e, progress[e.id]?.takeIf { it.inProgress }?.fraction, progress[e.id]?.watched == true) { nav.navigate("player/${e.id}") } }
        }
        if (s.cast.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Txt("Oyuncular", TvType.shelf, modifier = Modifier.padding(start = TvPad))
            LazyRow(contentPadding = PaddingValues(horizontal = TvPad, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                items(s.cast) { c -> TvPersonCard(c.name, c.character, c.profile) }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
    AutoFocus(play)

    if (showMatch) RematchSheet("series", s.parsedTitle, onDismiss = { showMatch = false }) { imdb ->
        scope.launch { runCatching { repo.rematchShow(s.id, imdb) } }
    }
}

@Composable
private fun ChipRowTv(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.padding(start = TvPad - 20.dp)) { ChipRow(options, selected, onSelect) }
}

@Composable
private fun TvEpisodeCard(e: Episode, fraction: Float?, watched: Boolean, onClick: () -> Unit) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    Column(Modifier.width(300.dp)) {
        TvFocusCard(Modifier.fillMaxWidth().aspectRatio(16f / 9f), onFocusChange = { f = it }, onClick = onClick) {
            Artwork(e.still, e.code, Modifier.fillMaxSize(), R12)
            if (watched) WatchedDot(Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (fraction != null) ProgressBar(fraction, Modifier.align(Alignment.BottomCenter).padding(12.dp), height = 4.dp)
        }
        Spacer(Modifier.height(10.dp))
        Txt("${e.episode}. ${e.displayTitle}", Type.headline, if (f) p.label else p.label2, maxLines = 1)
        val meta = listOfNotNull(fmtRuntime(e.runtime), e.airDate?.let { formatDate(it) }).joinToString(" · ")
        if (meta.isNotBlank()) Txt(meta, Type.caption, p.label3, maxLines = 1)
        e.overview?.let { Txt(it, Type.footnote, p.label2, maxLines = if (f) 4 else 2) }
    }
}
