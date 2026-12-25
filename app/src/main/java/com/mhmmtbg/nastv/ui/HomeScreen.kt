package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.library.ScanState
import com.mhmmtbg.nastv.openGenre
import java.util.Calendar

private data class Feature(
    val id: String,
    val route: String,
    val playId: String?,
    val title: String,
    val meta: String,
    val image: String?,
)

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Günaydın"
    in 12..17 -> "İyi günler"
    in 18..22 -> "İyi akşamlar"
    else -> "İyi geceler"
}

@Composable
fun ScanCard(scan: ScanState) {
    if (!scan.running && scan.error == null && scan.message.isEmpty()) return
    val p = pal
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).background(p.group, R12).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (scan.running) {
                Spinner(size = 16.dp)
                Spacer(Modifier.width(10.dp))
            }
            Txt(scan.error ?: scan.message, Type.subhead, if (scan.error != null) p.danger else p.label2, modifier = Modifier.weight(1f))
        }
        if (scan.running && scan.total > 0) {
            Spacer(Modifier.height(10.dp))
            ProgressBar(scan.done.toFloat() / scan.total, height = 4.dp)
        }
    }
}

@Composable
fun HomeScreen(nav: NavHostController) {
    val p = pal
    val repo = Services.repo
    val lib by repo.shown.collectAsState()
    val progress by repo.progress.collectAsState()
    val scan by repo.scanState.collectAsState()
    val settings by Services.settings.flow.collectAsState()
    val loaded by repo.loaded.collectAsState()
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(scan.running) { if (!scan.running) pulled = false }

    val cont = remember(lib, progress) { repo.continueWatching(lib, progress) }
    val itemsMap by repo.items.collectAsState()
    val arrived = remember(lib, itemsMap, progress) {
        repo.watchlistOf(itemsMap).mapNotNull { e ->
            repo.localRouteFor(e.imdb, lib)?.let { r -> e to r }
        }.filter { (e, r) ->
            // izlenmiş filmleri gösterme
            val id = r.substringAfter('/')
            progress[id]?.watched != true
        }
    }
    val posterW = if (LocalWide.current) 150.dp else 122.dp
    val recentMovies = remember(lib) { lib.movies.sortedByDescending { it.addedAt }.take(20) }
    val recentEpisodes = remember(lib) {
        lib.shows.flatMap { s -> s.episodes.map { s to it } }.sortedByDescending { it.second.addedAt }.take(20)
    }
    val shows = remember(lib) { lib.shows.sortedByDescending { it.addedAt }.take(20) }
    val topMovies = remember(lib) { lib.movies.filter { (it.rating ?: 0.0) >= 7.0 }.sortedByDescending { it.rating }.take(20) }
    val genres = remember(lib) {
        lib.movies.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(12)
    }
    val features = remember(lib) {
        val ms = lib.movies.filter { it.backdrop != null }.sortedByDescending { it.addedAt }.take(4).map { m ->
            Feature(
                m.id, "movie/${m.id}", m.id, m.displayTitle,
                listOfNotNull("Film", m.displayYear?.toString(), m.genres.firstOrNull(), fmtRuntime(m.runtime)).joinToString(" · "),
                m.backdrop,
            )
        }
        val ss = lib.shows.filter { it.backdrop != null }.sortedByDescending { it.addedAt }.take(3).map { s ->
            Feature(
                s.id, "show/${s.id}", repo.upNext(s, emptyMap())?.id, s.displayTitle,
                listOfNotNull("Dizi", s.displayYear?.toString(), s.genres.firstOrNull(), "${s.episodes.size} bölüm").joinToString(" · "),
                s.backdrop,
            )
        }
        (ms.zip(ss).flatMap { listOf(it.first, it.second) } + ms.drop(ss.size) + ss.drop(ms.size)).take(6)
    }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = pulled, modifier = Modifier.fillMaxSize().background(p.bg),
        onRefresh = { if (settings.configured) { pulled = true; repo.startScan(false) } },
    ) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item {
            Column {
                LargeTitle(
                    greeting(),
                    subtitle = if (lib.movies.isNotEmpty() || lib.shows.isNotEmpty())
                        "Kütüphanende ${lib.movies.size} film ve ${lib.shows.size} dizi var" else "nasTV",
                ) {
                    RoundIconButton(Ico.Search, size = 42.dp, label = "Ara", onClick = { nav.navigate("search") })
                    Spacer(Modifier.width(8.dp))
                }
                ScanCard(scan)
            }
        }

        if (!settings.configured) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(p.group, R16).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(p.fill), contentAlignment = Alignment.Center) {
                        Glyph(Ico.Server, p.accent, 32.dp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Txt("NAS'ını bağlayalım", Type.title2)
                    Spacer(Modifier.height(6.dp))
                    Txt(
                        "Ağındaki NAS'ı otomatik bulup film ve dizilerini getireceğim. Afişler, özetler ve Türkçe altyazılar kendiliğinden gelir; hesap açman gerekmez.",
                        Type.callout, p.label2, align = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Pill("Ağda NAS ara", icon = Ico.Wifi, modifier = Modifier.fillMaxWidth()) { nav.navigate("setup") }
                }
            }
        } else if (loaded && lib.movies.isEmpty() && lib.shows.isEmpty() && !scan.running) {
            item {
                EmptyState(
                    "Henüz bir şey yok", "Klasörü taramak için başlat.", Ico.Film, "Şimdi tara",
                ) { repo.startScan(false) }
            }
        }

        if (cont.isNotEmpty()) item {
            Shelf("Kaldığın yerden") {
                items(cont, key = { it.first.id }) { (pl, pr) ->
                    WideTile(
                        title = pl.title,
                        subtitle = (pl.episode?.let { "${it.code} · " } ?: "") + fmtRemaining(pr.duration - pr.position),
                        url = pl.episode?.still ?: pl.movie?.backdrop ?: pl.show?.backdrop,
                        progress = pr.fraction, width = if (LocalWide.current) 300.dp else 272.dp,
                    ) { nav.navigate("player/${pl.id}") }
                }
            }
        }

        if (features.isNotEmpty()) item {
            val pager = rememberPagerState { features.size }
            Column {
                val wide = LocalWide.current
                HorizontalPager(
                    state = pager,
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    pageSpacing = if (wide) 20.dp else 12.dp,
                    pageSize = if (wide) androidx.compose.foundation.pager.PageSize.Fixed(560.dp) else androidx.compose.foundation.pager.PageSize.Fill,
                ) { i ->
                    FeatureCard(features[i], { nav.navigate(features[i].route) }) { nav.navigate("player/$it") }
                }
                if (features.size > 1) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        repeat(features.size) { i ->
                            Box(
                                Modifier.padding(horizontal = 3.dp).size(if (i == pager.currentPage) 7.dp else 6.dp)
                                    .clip(CircleShape).background(if (i == pager.currentPage) p.label else p.fill2),
                            )
                        }
                    }
                }
            }
        }

        // İzleyeceklerim listesinden kütüphaneye gelenler
        if (arrived.isNotEmpty()) item {
            Shelf("Listendekiler kütüphanede", "Keşfet", { nav.navigate("discover") }) {
                items(arrived, key = { it.first.imdb }) { (e, route) ->
                    PosterTile(e.title, "Artık NAS'ta", e.poster, null, false, width = posterW) { nav.navigate(route) }
                }
            }
        }

        if (recentMovies.isNotEmpty()) item {
            Shelf("Yeni eklenen filmler", "Tümü", { nav.navigate("movies") }) {
                items(recentMovies, key = { it.id }) { m ->
                    val pr = progress[m.id]
                    PosterTile(
                        m.displayTitle, m.displayYear?.toString(), m.poster,
                        pr?.takeIf { it.inProgress }?.fraction, pr?.watched == true, width = posterW,
                    ) { nav.navigate("movie/${m.id}") }
                }
            }
        }

        if (recentEpisodes.isNotEmpty()) item {
            Shelf("Yeni bölümler", "Tümü", { nav.navigate("shows") }) {
                items(recentEpisodes, key = { it.second.id }) { (s, e) ->
                    WideTile(
                        s.displayTitle, "${e.code} · ${e.displayTitle}", e.still ?: s.backdrop,
                        progress[e.id]?.takeIf { it.inProgress }?.fraction, width = 240.dp,
                    ) { nav.navigate("show/${s.id}") }
                }
            }
        }

        if (shows.isNotEmpty()) item {
            Shelf("Diziler", "Tümü", { nav.navigate("shows") }) {
                items(shows, key = { it.id }) { s ->
                    PosterTile(s.displayTitle, "${s.episodes.size} bölüm", s.poster, null, false, width = posterW) {
                        nav.navigate("show/${s.id}")
                    }
                }
            }
        }

        if (topMovies.isNotEmpty()) item {
            Shelf("Yüksek puanlılar") {
                items(topMovies, key = { it.id }) { m ->
                    PosterTile(
                        m.displayTitle, fmtRating(m.rating)?.let { "IMDb $it" }, m.poster,
                        null, progress[m.id]?.watched == true, width = posterW,
                    ) { nav.navigate("movie/${m.id}") }
                }
            }
        }

        if (genres.isNotEmpty()) item {
            Column {
                SectionHeader("Türler")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(genres) { g ->
                        Box(
                            Modifier.width(140.dp).height(64.dp).clip(R12).background(p.group).tap { nav.openGenre(true, g) }
                                .padding(12.dp),
                            contentAlignment = Alignment.BottomStart,
                        ) { Txt(g, Type.headline.copy(fontFamily = Serif), maxLines = 1) }
                    }
                }
            }
        }
    }
    }
}

/** Öne çıkan: yazı ve düğmeler görselin kendi karartılmış alt kısmında. */
@Composable
private fun FeatureCard(f: Feature, onOpen: () -> Unit, onPlay: (String) -> Unit) {
    val wide = LocalWide.current
    Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 1.12f).clip(R16).background(DarkPalette.group).tap(onClick = onOpen)) {
        FadedImage(f.image, Fade.Bottom, Modifier.fillMaxSize(), into = DarkPalette.group, alignment = Alignment.Center)
        androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides DarkPalette) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp)) {
                Txt(f.title, Type.title1, maxLines = 2)
                Spacer(Modifier.height(3.dp))
                Txt(f.meta, Type.footnote, Color(0xFFD5D0C6), maxLines = 1)
                f.playId?.let { id ->
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pill("Oynat", icon = Ico.Play) { onPlay(id) }
                        Pill("Ayrıntılar", primary = false, onClick = onOpen)
                    }
                }
            }
        }
    }
}
