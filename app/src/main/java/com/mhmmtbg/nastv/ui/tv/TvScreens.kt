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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.mhmmtbg.nastv.ui.MediaInfoChips
import com.mhmmtbg.nastv.ui.openTrailer
import com.mhmmtbg.nastv.ui.openOffer
import com.mhmmtbg.nastv.ui.DState
import com.mhmmtbg.nastv.ui.rememberOffers
import com.mhmmtbg.nastv.ui.rememberDItem
import com.mhmmtbg.nastv.ui.rememberCatalogOrNull
import com.mhmmtbg.nastv.ui.discoverRoute
import com.mhmmtbg.nastv.ui.rememberOnlineSearch
import com.mhmmtbg.nastv.ui.RatingsRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.focus.focusProperties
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
import com.mhmmtbg.nastv.ui.layoutBleed
import com.mhmmtbg.nastv.ui.formatDate
import com.mhmmtbg.nastv.ui.normalizeForSearch
import com.mhmmtbg.nastv.ui.pal
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

private val TABS = listOf(
    Triple("home", "Ana Sayfa", Ico.Home),
    Triple("movies", "Filmler", Ico.Film),
    Triple("shows", "Diziler", Ico.Tv),
    Triple("discover", "Keşfet", Ico.Sparkle),
    Triple("search", "Ara", Ico.Search),
    Triple("settings", "Ayarlar", Ico.Gear),
)

private val RailWidth = 72.dp
private val HomeHeroHeight = 228.dp

/** Odak verilebilir ilk öğeye kısa bir gecikmeyle odaklan. */
@Composable
private fun AutoFocus(fr: FocusRequester, key: Any = Unit) {
    val memory = LocalFocusMemory.current
    LaunchedEffect(key) {
        delay(120)
        if (memory?.returning == true) {
            // Geri dönüşte önce hatırlanan kart denenir; artık yoksa ilk öğeye düşülür
            var waited = 0
            while (!memory.landed && waited < 700) { delay(50); waited += 50 }
            if (memory.landed) return@LaunchedEffect
            memory.release()
            delay(50)
        }
        runCatching { fr.requestFocus() }
    }
}

/** Her TV ekranı: odak hafızası ve rahat kenar paylı kaydırma. */
@Composable
private fun TvPage(rail: Boolean = false, content: @Composable () -> Unit) {
    val memory = rememberFocusMemory()
    ReleaseFocusLock(memory)
    androidx.compose.runtime.CompositionLocalProvider(
        LocalFocusMemory provides memory,
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberMarginScroll(52.dp),
    ) {
        // Menü boşluğu sayfaya ait: geçiş sırasında eski sayfanın genişliği (ve sütun sayısı) değişmez
        Box(Modifier.fillMaxSize().padding(start = if (rail) RailWidth else 0.dp)) { content() }
    }
}

@Composable
fun TvRoot() {
    val p = pal
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?')
    val showBar = TABS.any { it.first == route } || route == "folders" || route == "hidden"

    Box(Modifier.fillMaxSize().background(p.bg)) {
        Box(Modifier.fillMaxSize()) {
            NavHost(
                nav, startDestination = "home",
                // Kısa, sade geçiş; kaydırma/ölçekleme animasyonu yok
                enterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(140)) },
                exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)) },
            ) {
                composable("home") { TvPage(rail = true) { TvHome(nav) } }
                composable(
                    "movies?genre={genre}",
                    arguments = listOf(navArgument("genre") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { TvPage(rail = true) { TvLibrary(nav, movies = true, initialGenre = it.arguments?.getString("genre")) } }
                composable(
                    "shows?genre={genre}",
                    arguments = listOf(navArgument("genre") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { TvPage(rail = true) { TvLibrary(nav, movies = false, initialGenre = it.arguments?.getString("genre")) } }
                composable("search") { TvPage(rail = true) { TvSearch(nav) } }
                composable("discover") { TvPage(rail = true) { TvDiscover(nav) } }
                composable("dmovie/{imdb}") { TvPage { TvDiscoverDetail(nav, it.arguments?.getString("imdb") ?: "", isShow = false) } }
                composable("dshow/{imdb}") { TvPage { TvDiscoverDetail(nav, it.arguments?.getString("imdb") ?: "", isShow = true) } }
                composable("settings") { TvNarrow { SettingsScreen(nav) } }
                composable("setup") { TvNarrow(rail = false) { SetupScreen(nav) } }
                composable("folders") { TvNarrow { FoldersScreen(nav) } }
                composable("hidden") { TvNarrow { HiddenScreen(nav) } }
                composable("movie/{id}") { TvPage { TvMovieDetail(nav, it.arguments?.getString("id") ?: "") } }
                composable("show/{id}") { TvPage { TvShowDetail(nav, it.arguments?.getString("id") ?: "") } }
                composable("player/{id}") {
                    PlayerScreen(it.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
                }
            }
        }
        if (showBar) TvRail(nav, route)
    }
}

/** Telefon için yazılmış liste ekranlarını TV'de okunaklı genişlikte ortalar. */
@Composable
private fun TvNarrow(rail: Boolean = true, content: @Composable () -> Unit) {
    val fr = remember { FocusRequester() }
    TvPage(rail) {
        Box(Modifier.fillMaxSize().background(pal.bg), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.fillMaxWidth(0.64f).focusRequester(fr).focusGroup()) { content() }
        }
        AutoFocus(fr)
    }
}

/** Plex tarzı sol simge çubuğu: odak gelince genişleyip adları gösterir. */
@Composable
private fun TvRail(nav: NavHostController, current: String?) {
    val p = pal
    val scan by Services.repo.scanState.collectAsState()
    var focusedCount by remember { mutableIntStateOf(0) }
    val open = focusedCount > 0
    val width by androidx.compose.animation.core.animateDpAsState(
        if (open) 216.dp else RailWidth, androidx.compose.animation.core.tween(140), label = "rail",
    )
    val currentTab = remember { FocusRequester() }
    Column(
        Modifier.fillMaxHeight().width(width)
            .background(if (open) p.group else p.bg)
            // Menüye hangi yükseklikten girilirse girilsin odak bulunulan sekmeye gelir
            .focusProperties { onEnter = { runCatching { currentTab.requestFocus() } } }
            .focusGroup()
            .padding(vertical = 26.dp, horizontal = 12.dp),
    ) {
        Box(Modifier.padding(start = 9.dp, bottom = 26.dp).height(24.dp), contentAlignment = Alignment.CenterStart) {
            if (open) TvLogo() else com.mhmmtbg.nastv.ui.LogoMark(28.dp)
        }
        TABS.forEach { (r, label, icon) ->
            var f by remember { mutableStateOf(false) }
            val sel = current == r
            val src = remember { MutableInteractionSource() }
            Row(
                (if (sel) Modifier.focusRequester(currentTab) else Modifier).fillMaxWidth().padding(vertical = 3.dp)
                    .onFocusChanged {
                        if (it.isFocused != f) { focusedCount += if (it.isFocused) 1 else -1 }
                        f = it.isFocused
                    }
                    .clickable(interactionSource = src, indication = null) {
                        if (!sel) nav.navigate(r) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (f) p.label else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(icon, if (f) p.bg else if (sel) p.accent else p.label2, 22.dp)
                if (open) {
                    Spacer(Modifier.width(14.dp))
                    Txt(label, Type.headline.copy(fontSize = 15.sp), if (f) p.bg else if (sel) p.label else p.label2, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (scan.running) {
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner(size = 16.dp)
                if (open) {
                    Spacer(Modifier.width(8.dp))
                    Txt(scan.message, Type.caption, p.label2, maxLines = 2)
                }
            }
        }
    }
}

private data class Hero(
    val title: String,
    val logo: String?,
    val meta: String,
    val overview: String?,
    val image: String?,
    val tags: List<String>,
    val ratings: Map<String, String> = emptyMap(),
)

private fun movieHero(m: com.mhmmtbg.nastv.data.Movie, extra: String? = null) = Hero(
    m.displayTitle, m.logo,
    listOfNotNull(m.displayYear?.toString(), fmtRuntime(m.runtime), m.genres.take(2).joinToString(", ").ifBlank { null }, extra).joinToString("  ·  "),
    m.overview, m.backdrop ?: m.poster, (m.media?.badges ?: m.tags).filter { it != "1080p" }, m.ratings.ifEmpty { m.rating?.let { mapOf("imdb" to fmtRating(it).orEmpty()) } ?: emptyMap() },
)

private fun showHero(s: com.mhmmtbg.nastv.data.Show, meta: String? = null, overview: String? = null, image: String? = null) = Hero(
    s.displayTitle, s.logo,
    meta ?: listOfNotNull(s.displayYear?.toString(), "${s.episodes.map { it.season }.distinct().size} sezon", s.genres.take(2).joinToString(", ").ifBlank { null }).joinToString("  ·  "),
    overview ?: s.overview, image ?: s.backdrop ?: s.poster, emptyList(), s.ratings.ifEmpty { s.rating?.let { mapOf("imdb" to fmtRating(it).orEmpty()) } ?: emptyMap() },
)

/**
 * Odaktaki kartın bilgisi. Kumandayla hızlı gezilirken her kart için dev görsel indirilip çizilmesin diye
 * ekrana ancak odak kısa süre durunca yansır; yalnızca bu alan yeniden çizilir, raflar değil.
 */
private class HeroHolder { var target by mutableStateOf<Hero?>(null) }

@Composable
private fun HeroArea(holder: HeroHolder, height: androidx.compose.ui.unit.Dp, lines: Int, fraction: Float, empty: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(holder.target) }
    val t = holder.target
    LaunchedEffect(t) { if (shown != null) delay(200); shown = t }
    Box(Modifier.fillMaxSize()) {
        TvBackdrop(shown?.image, widthFraction = fraction)
        Box(Modifier.fillMaxWidth().height(height).padding(start = TvPad, end = TvPad, top = 24.dp, bottom = 14.dp)) {
            TvClock(Modifier.align(Alignment.TopEnd))
            Box(Modifier.fillMaxWidth(0.52f).align(Alignment.BottomStart)) { shown?.let { HeroInfo(it, lines) } ?: empty() }
        }
    }
}

/** Başlık: varsa film logosu, yoksa metin. */
@Composable
private fun TitleArt(title: String, logo: String?, maxHeight: androidx.compose.ui.unit.Dp = 66.dp) {
    var failed by remember(logo) { mutableStateOf(logo == null) }
    if (!failed) {
        coil.compose.AsyncImage(
            logo, title, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            alignment = Alignment.BottomStart,
            onError = { failed = true },
            modifier = Modifier.height(maxHeight).widthIn(max = maxHeight * 4.2f),
        )
    } else {
        Txt(title, TvType.hero, maxLines = 2)
    }
}

@Composable
private fun HeroInfo(h: Hero, overviewLines: Int = 3) {
    val p = pal
    Column {
        TitleArt(h.title, h.logo)
        Spacer(Modifier.height(10.dp))
        Txt(h.meta, TvType.meta, p.label2, maxLines = 1)
        if (h.ratings.isNotEmpty() || h.tags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RatingsRow(if (h.tags.isEmpty()) h.ratings else h.ratings.filterKeys { it == "imdb" || it == "rt" }, Type.footnote)
                if (h.ratings.isNotEmpty() && h.tags.isNotEmpty()) Spacer(Modifier.width(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { h.tags.take(3).forEach { TvTag(it) } }
            }
        }
        h.overview?.let {
            Spacer(Modifier.height(10.dp))
            Txt(it, TvType.body, p.label2, maxLines = overviewLines)
        }
    }
}

@Composable
fun TvHome(nav: NavHostController) {
    val p = pal
    val repo = Services.repo
    val lib by repo.shown.collectAsState()
    val progress by repo.progress.collectAsState()
    val settings by Services.settings.flow.collectAsState()
    val first = remember { FocusRequester() }
    val density = androidx.compose.ui.platform.LocalDensity.current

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
    val hero = remember { HeroHolder() }
    val loaded by repo.loaded.collectAsState()
    val itemsMap by repo.items.collectAsState()
    val arrived = remember(lib, itemsMap, progress) {
        repo.watchlistOf(itemsMap).mapNotNull { e -> repo.localRouteFor(e.imdb, lib)?.let { r -> e to r } }
            .filter { (_, r) -> progress[r.substringAfter('/')]?.watched != true }
    }

    if (!settings.configured) {
        Column(Modifier.fillMaxSize().padding(TvPad), verticalArrangement = Arrangement.Center) {
            TvLogo()
            Spacer(Modifier.height(22.dp))
            Txt("Hoş geldin", TvType.hero)
            Spacer(Modifier.height(10.dp))
            Txt(
                "Ağındaki NAS'ı bulup film ve dizilerini getireceğim. Telefonda kurduysan aynı NAS'ı seçmen yeterli; kütüphane, izleme durumu ve ayarlar oradan gelir.",
                TvType.body, p.label2, modifier = Modifier.fillMaxWidth(0.6f),
            )
            Spacer(Modifier.height(24.dp))
            TvButton("NAS'ı bağla", Modifier.focusRequester(first), icon = Ico.Wifi, primary = true) { nav.navigate("setup") }
        }
        AutoFocus(first)
        return
    }

    // Odak henüz gelmeden de üst alan dolu görünsün
    if (hero.target == null) {
        hero.target = cont.firstOrNull()?.first?.let { pl -> pl.movie?.let { movieHero(it) } ?: pl.show?.let { showHero(it, pl.subtitle, pl.episode?.overview) } }
            ?: recentMovies.firstOrNull()?.let { movieHero(it) } ?: shows.firstOrNull()?.let { showHero(it) }
    }

    Box(Modifier.fillMaxSize()) {
        HeroArea(hero, HomeHeroHeight, lines = 3, fraction = 0.74f) {
            if (loaded && lib.movies.isEmpty() && lib.shows.isEmpty()) Column {
                Txt("Kütüphane hazırlanıyor", TvType.hero)
                Spacer(Modifier.height(8.dp))
                Txt("NAS taranıyor; ilk taramada bilgilerin indirilmesi biraz sürebilir.", TvType.body, p.label2)
            }
        }
        Column(Modifier.fillMaxSize().padding(top = HomeHeroHeight)) {
            val spec = remember(density) { shelfAlignSpec(with(density) { 34.dp.toPx() }) }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec) {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                            hero.target = when {
                                                pl.movie != null -> movieHero(pl.movie)
                                                pl.show != null -> showHero(pl.show, pl.subtitle, pl.episode?.overview)
                                                else -> Hero(pl.title, null, pl.subtitle ?: "", null, img, emptyList())
                                            }
                                        },
                                    ) { nav.navigate("player/${pl.id}") }
                                }
                            }
                        }
                    }
                    if (arrived.isNotEmpty()) item(key = "arrived") {
                        TvShelf("Listendekiler kütüphanede") {
                            items(arrived, key = { it.first.imdb }) { (e, route) ->
                                TvPoster(
                                    e.title, "Artık NAS'ta", e.poster, null, false,
                                    onFocus = { hero.target = Hero(e.title, null, "İzleyeceklerim listesinden · kütüphaneye eklendi", null, e.poster, emptyList()) },
                                ) { nav.navigate(route) }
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
                                        onFocus = { hero.target = movieHero(m) },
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
                                        onFocus = { hero.target = showHero(s, "${e.code} · ${e.displayTitle}", e.overview) },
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
                                    onFocus = { hero.target = showHero(s) },
                                ) { nav.navigate("show/${s.id}") }
                            }
                        }
                    }
                    if (top.isNotEmpty()) item {
                        TvShelf("Yüksek puanlılar") {
                            items(top, key = { it.id }) { m ->
                                TvPoster(
                                    m.displayTitle, fmtRating(m.rating)?.let { "IMDb $it" }, m.poster, null, progress[m.id]?.watched == true,
                                    onFocus = { hero.target = movieHero(m) },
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
                                        onFocus = { hero.target = movieHero(m) },
                                    ) { nav.navigate("movie/${m.id}") }
                                }
                            }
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
        columns = GridCells.Adaptive(124.dp),
        contentPadding = PaddingValues(start = TvPad, end = TvPad, top = 26.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(if (movies) "Filmler" else "Diziler", TvType.hero)
                    Spacer(Modifier.width(12.dp))
                    Txt("${list.size}", Type.title3, p.label3, modifier = Modifier.weight(1f))
                    Segmented(listOf("Yeni", "A–Z", "Yıl", "Puan"), sort, Modifier.width(340.dp)) { sort = it }
                }
                if (genres.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    val opts = listOf("Tümü") + genres
                    val sel = genre?.let { opts.indexOf(it) }?.takeIf { it > 0 } ?: 0
                    Box(Modifier.layoutBleed(20.dp)) {
                        ChipRow(opts, sel) { i -> genre = if (i == 0) null else opts[i] }
                    }
                }
            }
        }
        items(list.size, key = { list[it].id }) { i ->
            val e = list[i]
            TvPoster(
                e.title, e.sub, e.poster, e.prog, e.watched,
                width = 124.dp, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
            ) { nav.navigate(e.route) }
        }
    }
    AutoFocus(first, list.isNotEmpty())
}

@Composable
fun TvSearch(nav: NavHostController) {
    val lib by Services.repo.shown.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val (onlineLoading, online) = rememberOnlineSearch(q)
    val localImdb = remember(lib) { (lib.movies.mapNotNull { it.imdbId } + lib.shows.mapNotNull { it.imdbId }).toSet() }
    val extra = online.filter { it.imdbId !in localImdb }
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
        columns = GridCells.Adaptive(124.dp),
        contentPadding = PaddingValues(start = TvPad, end = TvPad, top = 26.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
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
        if (q.trim().length >= 2 && (extra.isNotEmpty() || onlineLoading)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("Kütüphane dışında", TvType.shelf)
                    if (onlineLoading) { Spacer(Modifier.width(10.dp)); Spinner(size = 16.dp) }
                }
            }
            items(extra, key = { "o:" + it.imdbId }) { h ->
                TvPoster(h.title, listOfNotNull(if (h.type == "series") "Dizi" else "Film", h.year?.toString()).joinToString(" · "), h.poster, null, false) {
                    nav.navigate(discoverRoute(h))
                }
            }
        }
    }
    AutoFocus(field)
}

// ---------------- Ayrıntı ekranları ----------------

/**
 * Plex tarzı ayrıntı düzeni: arka planda tam genişlikte görsel, solda logo/başlık, bilgiler, puanlar,
 * dosya özellikleri ve düğmeler. Odak "Oynat"a geldiğinde sayfa kaymaz (en az kaydırma).
 */
@Composable
private fun TvDetailScaffold(image: String?, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        TvBackdrop(image, widthFraction = 0.8f)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalScroll,
            LocalScrollTop provides { scope.launch { scroll.animateScrollTo(0) } },
        ) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll), content = content)
        }
    }
}

/** Ayrıntı sayfasında üstteki düğmelere dönülünce sayfayı en başa kaydırır (başlık ve özet yeniden görünür). */
private val LocalScrollTop = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

@Composable
private fun DetailHeader(
    title: String,
    logo: String?,
    original: String?,
    meta: String,
    ratings: Map<String, String>,
    overview: String?,
    chips: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
) {
    val p = pal
    val scrollTop = LocalScrollTop.current
    val memory = LocalFocusMemory.current
    Column(
        Modifier.padding(start = TvPad, end = TvPad, top = 54.dp).fillMaxWidth(0.52f)
            .onFocusChanged { if (it.hasFocus && memory?.lock == null) { memory?.last = null; scrollTop() } },
    ) {
        TitleArt(title, logo, 88.dp)
        // Logo çoğu zaman özgün dilde; altına Türkçe adı, logo yoksa özgün adı yaz
        val second = if (logo != null) title else original
        if (second != null && original != null && !original.equals(title, true)) {
            Spacer(Modifier.height(6.dp))
            Txt(second, Type.subhead, p.label2, maxLines = 1)
        }
        Spacer(Modifier.height(12.dp))
        Txt(meta, TvType.meta, p.label2, maxLines = 1)
        if (ratings.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            RatingsRow(ratings, Type.subhead)
        }
        Spacer(Modifier.height(12.dp))
        chips()
        overview?.let {
            Spacer(Modifier.height(14.dp))
            Txt(it, TvType.body, p.label, maxLines = 5)
        }
        Spacer(Modifier.height(20.dp))
        buttons()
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
    LaunchedEffect(m.id) {
        repo.findPlayable(m.id)?.let { pl ->
            launch { Services.subs.prefetch(pl) }
            launch { Services.probe.probe(pl) }
        }
    }

    TvDetailScaffold(m.backdrop ?: m.poster) {
        DetailHeader(
            m.displayTitle, m.logo, m.originalTitle,
            listOfNotNull(m.displayYear?.toString(), fmtRuntime(m.runtime), m.genres.take(3).joinToString(", ").ifBlank { null }, m.director?.let { "Yön. $it" }).joinToString("  ·  "),
            m.ratings.ifEmpty { m.rating?.let { mapOf("imdb" to fmtRating(it).orEmpty()) } ?: emptyMap() },
            m.overview,
            chips = { MediaInfoChips(m.media, m.tags, if (hasTr) "Türkçe (harici)" else null) },
        ) {
            if (resumable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressBar(pr!!.fraction, Modifier.width(220.dp), height = 3.dp)
                    Spacer(Modifier.width(10.dp))
                    Txt(fmtRemaining(pr.duration - pr.position), Type.caption, p.label2)
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvButton(
                    if (resumable) "Devam et" else "Oynat",
                    Modifier.focusRequester(play), icon = Ico.Play, primary = true,
                ) { nav.navigate("player/${m.id}") }
                Spacer(Modifier.width(6.dp))
                if (resumable) TvIconButton(Ico.Refresh, "Baştan") { repo.clearProgress(m.id); nav.navigate("player/${m.id}") }
                TvIconButton(Ico.Captions, if (hasTr) "Altyazı ✓" else "Altyazı", active = hasTr) { showSubs = true }
                TvIconButton(Ico.CircleCheck, if (pr?.watched == true) "İzlendi" else "İzledim", active = pr?.watched == true) { repo.setWatched(m.id, pr?.watched != true) }
                TvIconButton(Ico.Pencil, "Eşleştir") { showMatch = true }
            }
        }
        if (m.cast.isNotEmpty() || m.director != null) {
            Spacer(Modifier.height(26.dp))
            TvShelf("Oyuncular ve ekip", reveal = true) {
                m.director?.let { d -> item { TvPersonCard(d, "Yönetmen", null) } }
                items(m.cast) { c -> TvPersonCard(c.name, c.character, c.profile) }
            }
        }
        val similar = remember(lib.movies, m.id) { repo.similarMovies(lib.movies, m) }
        if (similar.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            TvShelf("Benzer filmler", reveal = true) {
                items(similar, key = { it.id }) { o ->
                    TvPoster(o.displayTitle, o.displayYear?.toString(), o.poster, null, progress[o.id]?.watched == true) {
                        nav.navigate("movie/${o.id}")
                    }
                }
            }
        }
        val info = listOfNotNull(
            m.writers.takeIf { it.isNotEmpty() }?.let { "Senaryo" to it.joinToString(", ") },
            m.released?.let { "Vizyon" to formatDate(it) },
            m.country?.let { "Ülke" to com.mhmmtbg.nastv.ui.TrText.country(it) },
            m.awards?.let { "Ödüller" to com.mhmmtbg.nastv.ui.TrText.awards(it) },
            m.media?.video?.let { "Görüntü" to it },
            m.media?.audio?.takeIf { it.isNotEmpty() }?.let { "Ses" to it.joinToString("\n") },
            m.media?.subs?.takeIf { it.isNotEmpty() }?.let { "Altyazı" to it.joinToString(", ") },
            "Dosya" to m.fileName,
        )
        // Bilgiler bölümü de odaklanabilir; böylece kumandayla sayfanın en altına inilebilir
        var infoFocused by remember { mutableStateOf(false) }
        Column(
            Modifier.revealOnFocus().onFocusChanged { infoFocused = it.isFocused }.focusable()
                .padding(horizontal = TvPad - 12.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (infoFocused) p.fill else Color.Transparent)
                .padding(12.dp),
        ) {
            Txt("Bilgiler", TvType.shelf)
            Spacer(Modifier.height(8.dp))
            info.forEach { (k, v) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Txt(k, Type.footnote, p.label3, modifier = Modifier.width(110.dp))
                    Txt(v, Type.footnote, p.label2, maxLines = 4, modifier = Modifier.fillMaxWidth(0.7f))
                }
            }
        }
        Spacer(Modifier.height(40.dp))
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
    LaunchedEffect(upNext?.id) {
        upNext?.let { e ->
            repo.findPlayable(e.id)?.let { pl ->
                launch { Services.subs.prefetch(pl) }
                launch { Services.probe.probe(pl) }
            }
        }
    }

    TvDetailScaffold(s.backdrop ?: s.poster) {
        DetailHeader(
            s.displayTitle, s.logo, s.originalTitle,
            listOfNotNull(
                s.displayYear?.toString(), "${seasons.size} sezon", s.genres.take(2).joinToString(", ").ifBlank { null },
                if (seen > 0) "$seen/${s.episodes.size} izlendi" else null,
            ).joinToString("  ·  "),
            s.ratings.ifEmpty { s.rating?.let { mapOf("imdb" to fmtRating(it).orEmpty()) } ?: emptyMap() },
            s.overview,
            chips = { upNext?.let { e -> MediaInfoChips(e.media, e.tags, if (e.localSubs.isNotEmpty() || e.subs.any { it.lang == "tr" }) "Türkçe (harici)" else null) } },
        ) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (upNext != null) {
                    val upPr = progress[upNext.id]
                    TvButton(
                        (if (upPr?.inProgress == true) "Devam et · " else "Oynat · ") + upNext.code,
                        Modifier.focusRequester(play), icon = Ico.Play, primary = true,
                    ) { nav.navigate("player/${upNext.id}") }
                    Spacer(Modifier.width(6.dp))
                }
                val seasonWatched = eps.isNotEmpty() && eps.all { progress[it.id]?.watched == true }
                TvIconButton(Ico.CircleCheck, if (seasonWatched) "Sezon izlendi" else "Sezonu izledim", active = seasonWatched) {
                    repo.setWatched(eps.map { it.id }, !seasonWatched)
                }
                TvIconButton(Ico.Pencil, "Eşleştir") { showMatch = true }
            }
        }
        Spacer(Modifier.height(22.dp))
        ChipRowTv(seasons.map { if (it == 0) "Özel" else "Sezon $it" }, seasons.indexOf(selSeason).coerceAtLeast(0)) { selSeason = seasons[it] }
        // Bölüm rafı sıradaki bölümden başlar
        val epState = remember(selSeason) {
            androidx.compose.foundation.lazy.LazyListState(eps.indexOfFirst { it.id == upNext?.id }.coerceAtLeast(0))
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberMarginScroll(TvPad + 40.dp)) {
            LazyRow(Modifier.revealOnFocus(), state = epState, contentPadding = PaddingValues(horizontal = TvPad, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                items(eps, key = { it.id }) { e -> TvEpisodeCard(e, progress[e.id]?.takeIf { it.inProgress }?.fraction, progress[e.id]?.watched == true) { nav.navigate("player/${e.id}") } }
            }
        }
        if (s.cast.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            TvShelf("Oyuncular", reveal = true) {
                items(s.cast) { c -> TvPersonCard(c.name, c.character, c.profile) }
            }
        }
        val similarShows = remember(lib.shows, s.id) { repo.similarShows(lib.shows, s) }
        if (similarShows.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            TvShelf("Benzer diziler", reveal = true) {
                items(similarShows, key = { it.id }) { o ->
                    TvPoster(o.displayTitle, o.displayYear?.toString(), o.poster, null, false) { nav.navigate("show/${o.id}") }
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
    if (upNext != null) AutoFocus(play)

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
    Column(Modifier.width(256.dp)) {
        TvFocusCard(Modifier.fillMaxWidth().aspectRatio(16f / 9f), onFocusChange = { f = it }, memoryKey = e.id, onClick = onClick) {
            Artwork(e.still, e.code, Modifier.fillMaxSize(), R12)
            if (watched) WatchedDot(Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (fraction != null) ProgressBar(fraction, Modifier.align(Alignment.BottomCenter).padding(12.dp), height = 4.dp)
        }
        Spacer(Modifier.height(10.dp))
        Txt("${e.episode}. ${e.displayTitle}", Type.subhead, if (f) p.label else p.label2, maxLines = 1, weight = FontWeight.Medium)
        val meta = listOfNotNull(fmtRuntime(e.runtime), e.airDate?.let { formatDate(it) }).joinToString(" · ")
        if (meta.isNotBlank()) Txt(meta, Type.caption, p.label3, maxLines = 1)
        e.overview?.let { Txt(it, Type.caption, p.label2, maxLines = if (f) 4 else 2) }
    }
}


// ---------------- Keşfet ----------------

@Composable
fun TvDiscover(nav: NavHostController) {
    val repo = Services.repo
    val p = pal
    val items by repo.items.collectAsState()
    val lib by repo.shown.collectAsState()
    val watch = remember(items) { repo.watchlistOf(items) }
    val first = remember { FocusRequester() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val hero = remember { HeroHolder() }
    val localIds = remember(lib) { (lib.movies.mapNotNull { it.imdbId } + lib.shows.mapNotNull { it.imdbId }).toHashSet() }
    val rows = listOf(
        Triple("Popüler filmler", "movie", "top"),
        Triple("Popüler diziler", "series", "top"),
        Triple("Öne çıkan filmler", "movie", "imdbRating"),
        Triple("Öne çıkan diziler", "series", "imdbRating"),
    )
    // Raflar sırayla açılır: üste sonradan raf eklenirse liste aşağı kaymış görünürdü
    val loadedRows = rows.map { (_, t, c) -> rememberCatalogOrNull(t, c) }
    val catalogs = loadedRows.takeWhile { it != null }.map { it.orEmpty() }

    fun heroOf(imdb: String, title: String, year: Int?, local: Boolean, kind: String) =
        Hero(title, null, listOfNotNull(kind, year?.toString(), if (local) "Kütüphanende" else null).joinToString("  ·  "), null, com.mhmmtbg.nastv.net.MetaClient.backdropFallback(imdb), emptyList())

    Box(Modifier.fillMaxSize()) {
        HeroArea(hero, 176.dp, lines = 2, fraction = 0.62f) {
            Column {
                Txt("Keşfet", TvType.hero)
                Spacer(Modifier.height(6.dp))
                Txt("Tüm filmler ve diziler. Bir film aramak için soldaki Ara'yı kullan.", TvType.body, p.label2)
            }
        }
        Column(Modifier.fillMaxSize().padding(top = 176.dp)) {
            val spec = remember(density) { shelfAlignSpec(with(density) { 34.dp.toPx() }) }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec) {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    var firstUsed = false
                    fun firstMod(): Modifier = if (!firstUsed) { firstUsed = true; Modifier.focusRequester(first) } else Modifier
                    if (watch.isNotEmpty()) {
                        val m0 = firstMod()
                        item(key = "watch") {
                            TvShelf("İzleyeceklerim") {
                                itemsIndexed(watch, key = { _, e -> e.imdb }) { i, e ->
                                    val local = e.imdb in localIds
                                    TvPoster(
                                        e.title, if (local) "Kütüphanende" else e.year?.toString(), e.poster, null, local,
                                        modifier = if (i == 0) m0 else Modifier,
                                        onFocus = { hero.target = heroOf(e.imdb, e.title, e.year, local, if (e.type == "series") "Dizi" else "Film") },
                                    ) { nav.navigate(discoverRoute(e)) }
                                }
                            }
                        }
                    }
                    rows.forEachIndexed { idx, (title, type, _) ->
                        val list = catalogs.getOrNull(idx).orEmpty()
                        if (list.isNotEmpty()) {
                            val m0 = firstMod()
                            item(key = title) {
                                TvShelf(title) {
                                    itemsIndexed(list, key = { _, h -> h.imdbId }) { i, h ->
                                        val local = h.imdbId in localIds
                                        TvPoster(
                                            h.title, if (local) "Kütüphanende" else h.year?.toString(), h.poster, null, local,
                                            modifier = if (i == 0) m0 else Modifier,
                                            onFocus = { hero.target = heroOf(h.imdbId, h.title, h.year, local, if (type == "series") "Dizi" else "Film") },
                                        ) { nav.navigate(discoverRoute(h)) }
                                    }
                                }
                            }
                        }
                    }
                    if (catalogs.size == rows.size) item(key = "credit") {
                        Txt(
                            "Afiş ve bilgiler Cinemeta, IMDb ve Wikidata'dan; nerede izlenebildiği JustWatch'tan.",
                            Type.caption, p.label3, modifier = Modifier.padding(horizontal = TvPad, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
    AutoFocus(first, catalogs.sumOf { it.size } + watch.size > 0)
}

@Composable
fun TvDiscoverDetail(nav: NavHostController, imdb: String, isShow: Boolean) {
    val p = pal
    val repo = Services.repo
    val context = LocalContext.current
    val items by repo.items.collectAsState()
    val lib by repo.shown.collectAsState()
    val local = remember(lib, imdb) { repo.localRouteFor(imdb, lib) }
    val st = rememberDItem(isShow, imdb)
    val d = (st as? DState.Ready)?.item
    val offers = rememberOffers(d)
    val inList = items["w:$imdb"]?.watch?.removed == false
    val firstBtn = remember { FocusRequester() }

    if (d == null) {
        Box(Modifier.fillMaxSize().background(p.bg), contentAlignment = Alignment.Center) {
            if (st is DState.Failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt("Bilgiler alınamadı", TvType.hero)
                    Spacer(Modifier.height(8.dp))
                    Txt("İnternet bağlantını kontrol edip yeniden dene.", TvType.body, p.label2)
                    Spacer(Modifier.height(18.dp))
                    TvButton("Geri", Modifier.focusRequester(firstBtn), icon = Ico.Back) { nav.popBackStack() }
                }
                AutoFocus(firstBtn)
            } else Spinner(size = 28.dp)
        }
        return
    }

    TvDetailScaffold(d.backdrop ?: d.poster) {
        DetailHeader(
            d.title, d.logo, d.original,
            listOfNotNull(
                if (d.isShow) "Dizi" else null, d.year?.toString(), fmtRuntime(d.runtime),
                d.genres.take(3).joinToString(", ").ifBlank { null }, d.director?.let { "Yön. $it" },
            ).joinToString("  ·  "),
            d.ratingsOrImdb,
            d.overview,
            chips = {},
        ) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (local != null) {
                    TvButton("Kütüphanende · Aç", Modifier.focusRequester(firstBtn), icon = Ico.Play, primary = true) { nav.navigate(local) }
                    Spacer(Modifier.width(6.dp))
                    TvIconButton(if (inList) Ico.CircleCheck else Ico.Plus, if (inList) "Listemde" else "İzleyeceğim", active = inList) {
                        repo.setWatchlist(d.entry(), !inList)
                    }
                } else {
                    TvButton(
                        if (inList) "Listemde" else "İzleyeceklerime ekle",
                        Modifier.focusRequester(firstBtn), icon = if (inList) Ico.CircleCheck else Ico.Plus, primary = !inList,
                    ) { repo.setWatchlist(d.entry(), !inList) }
                    Spacer(Modifier.width(6.dp))
                }
                d.trailer?.let { t -> TvIconButton(Ico.Film, "Fragman") { openTrailer(context, t) } }
            }
        }
        // Nerede izlenir
        Column(Modifier.revealOnFocus().padding(horizontal = TvPad, vertical = 22.dp)) {
            Txt("Nerede izlenir", TvType.shelf)
            Spacer(Modifier.height(10.dp))
            when {
                offers == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Spinner(size = 16.dp); Spacer(Modifier.width(8.dp)); Txt("Platformlar aranıyor…", Type.footnote, p.label2)
                }
                offers.isEmpty() -> Txt(
                    if (local != null) "Türkiye'deki platformlarda bulunamadı; kütüphanende var." else "Türkiye'deki platformlarda şu an bulunamadı.",
                    Type.footnote, p.label2,
                )
                else -> androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalScroll) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        items(offers, key = { it.provider }) { o -> TvOfferCard(o) { openOffer(context, o) } }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Txt("Kaynak: JustWatch", Type.caption2, p.label3)
        }
        if (d.cast.isNotEmpty() || d.director != null) {
            TvShelf("Oyuncular ve ekip", reveal = true) {
                d.director?.let { dir -> item { TvPersonCard(dir, "Yönetmen", null) } }
                items(d.cast) { c -> TvPersonCard(c.name, c.character, c.profile) }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
    AutoFocus(firstBtn)
}

@Composable
private fun TvOfferCard(o: com.mhmmtbg.nastv.net.WatchOffer, onClick: () -> Unit) {
    val p = pal
    var f by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    Column(
        Modifier.width(200.dp)
            .onFocusChanged { f = it.isFocused }
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(if (f) p.label else p.fill)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Txt(o.provider, Type.headline.copy(fontSize = 15.sp), if (f) p.bg else p.label, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Txt((o.kinds + listOfNotNull(o.quality)).joinToString(" · "), Type.caption, if (f) p.bg else p.label2, maxLines = 2)
    }
}
