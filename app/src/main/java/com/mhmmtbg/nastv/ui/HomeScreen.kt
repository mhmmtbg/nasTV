package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.tmdbImg
import com.mhmmtbg.nastv.library.ScanState

@Composable
fun ScanBanner(scan: ScanState) {
    if (!scan.running && scan.error == null && scan.message.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .background(Surface1, CardShape).padding(12.dp),
    ) {
        val text = scan.error ?: scan.message
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (scan.error != null) Color(0xFFFF8A80) else Muted)
        if (scan.running) {
            if (scan.total > 0) {
                LinearProgressIndicator(
                    progress = { scan.done.toFloat() / scan.total },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Accent, trackColor = Surface2, gapSize = 0.dp, drawStopIndicator = {},
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Accent, trackColor = Surface2,
                )
            }
        }
    }
}

@Composable
fun HomeScreen(nav: NavController) {
    val repo = Services.repo
    val lib by repo.library.collectAsState()
    val progress by repo.progress.collectAsState()
    val scan by repo.scanState.collectAsState()
    val settings by Services.settings.flow.collectAsState()

    val cont = remember(lib, progress) { repo.continueWatching(lib, progress) }
    val recentMovies = remember(lib) { lib.movies.sortedByDescending { it.addedAt }.take(20) }
    val recentEpisodes = remember(lib) {
        lib.shows.flatMap { s -> s.episodes.map { s to it } }
            .sortedByDescending { it.second.addedAt }.take(20)
    }
    val topMovies = remember(lib) { lib.movies.filter { it.rating != null }.sortedByDescending { it.rating }.take(20) }
    val shows = remember(lib) { lib.shows.sortedByDescending { it.addedAt }.take(20) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("nasTV", color = Accent, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
                actions = {
                    IconButton(onClick = { nav.navigate("search") }) { Icon(Icons.Filled.Search, "Ara") }
                    IconButton(onClick = { repo.startScan(false) }, enabled = !scan.running && settings.configured) {
                        Icon(Icons.Filled.Refresh, "Yeniden tara")
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item { ScanBanner(scan) }

            if (!settings.configured) {
                item {
                    EmptyState(
                        "NAS bağlantısı ayarlanmadı",
                        "Ayarlar'dan NAS adresini (ör. smb://192.168.1.20/plex), kullanıcı adı ve şifreyi gir, sonra kütüphaneyi tara.",
                        "Ayarlara git",
                    ) { nav.navigate("settings") }
                }
            } else if (lib.movies.isEmpty() && lib.shows.isEmpty() && !scan.running) {
                item {
                    EmptyState(
                        "Kütüphane boş",
                        "NAS'taki film ve dizileri bulmak için taramayı başlat.",
                        "Şimdi tara",
                    ) { repo.startScan(false) }
                }
            }

            if (cont.isNotEmpty()) item {
                SectionRow("İzlemeye devam et") {
                    items(cont, key = { it.first.id }) { (p, pr) ->
                        val img = tmdbImg(p.episode?.still, "w500")
                            ?: tmdbImg(p.movie?.backdrop ?: p.show?.backdrop, "w780")
                        val left = fmtTime(pr.duration - pr.position)
                        LandscapeCard(
                            title = p.title,
                            subtitle = (p.episode?.let { "${it.code} · " } ?: "") + "$left kaldı",
                            imageUrl = img,
                            progress = pr.fraction,
                        ) { nav.navigate("player/${p.id}") }
                    }
                }
            }

            if (recentMovies.isNotEmpty()) item {
                SectionRow("Son eklenen filmler", onMore = { nav.navigate("movies") }) {
                    items(recentMovies, key = { it.id }) { m ->
                        val pr = progress[m.id]
                        PosterCard(
                            m.displayTitle, m.displayYear?.toString(), tmdbImg(m.poster, "w342"),
                            pr?.takeIf { it.inProgress }?.fraction, pr?.watched == true, width = 118.dp,
                        ) { nav.navigate("movie/${m.id}") }
                    }
                }
            }

            if (recentEpisodes.isNotEmpty()) item {
                SectionRow("Son eklenen bölümler", onMore = { nav.navigate("shows") }) {
                    items(recentEpisodes, key = { it.second.id }) { (s, e) ->
                        LandscapeCard(
                            title = s.displayTitle,
                            subtitle = "${e.code} · ${e.displayTitle}",
                            imageUrl = tmdbImg(e.still, "w500") ?: tmdbImg(s.backdrop, "w780"),
                            progress = progress[e.id]?.takeIf { it.inProgress }?.fraction,
                            width = 220.dp,
                        ) { nav.navigate("show/${s.id}") }
                    }
                }
            }

            if (shows.isNotEmpty()) item {
                SectionRow("Diziler", onMore = { nav.navigate("shows") }) {
                    items(shows, key = { it.id }) { s ->
                        PosterCard(
                            s.displayTitle, "${s.episodes.size} bölüm", tmdbImg(s.poster, "w342"),
                            null, false, width = 118.dp,
                        ) { nav.navigate("show/${s.id}") }
                    }
                }
            }

            if (topMovies.isNotEmpty()) item {
                SectionRow("En yüksek puanlı filmler", onMore = { nav.navigate("movies") }) {
                    items(topMovies, key = { it.id }) { m ->
                        PosterCard(
                            m.displayTitle, fmtRating(m.rating), tmdbImg(m.poster, "w342"),
                            null, progress[m.id]?.watched == true, width = 118.dp,
                        ) { nav.navigate("movie/${m.id}") }
                    }
                }
            }
        }
    }
}
