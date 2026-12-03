package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.tmdbImg
import java.text.Collator
import java.util.Locale

data class GridEntry(
    val id: String,
    val route: String,
    val title: String,
    val year: Int?,
    val poster: String?,
    val rating: Double?,
    val addedAt: Long,
    val genres: List<String>,
    val sub: String?,
    val progress: Float?,
    val watched: Boolean,
)

@Composable
fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Accent,
    selectedLabelColor = Color.Black,
    containerColor = Surface1,
    labelColor = Muted,
)

@Composable
fun LibraryScreen(nav: NavController, movies: Boolean) {
    val repo = Services.repo
    val lib by repo.library.collectAsState()
    val progress by repo.progress.collectAsState()
    var sort by rememberSaveable { mutableStateOf("added") }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var unwatchedOnly by rememberSaveable { mutableStateOf(false) }

    val all: List<GridEntry> = remember(lib, progress, movies) {
        if (movies) lib.movies.map { m ->
            val p = progress[m.id]
            GridEntry(
                m.id, "movie/${m.id}", m.displayTitle, m.displayYear, tmdbImg(m.poster, "w342"), m.rating,
                m.addedAt, m.genres, m.displayYear?.toString(), p?.takeIf { it.inProgress }?.fraction, p?.watched == true,
            )
        } else lib.shows.map { s ->
            val total = s.episodes.size
            val seen = s.episodes.count { progress[it.id]?.watched == true }
            GridEntry(
                s.id, "show/${s.id}", s.displayTitle, s.displayYear, tmdbImg(s.poster, "w342"), s.rating,
                s.addedAt, s.genres, "$total bölüm", null, total > 0 && seen == total,
            )
        }
    }
    val genres = remember(all) { all.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }
    val list = remember(all, sort, genre, unwatchedOnly) {
        var l = all
        val g = genre
        if (g != null) l = l.filter { g in it.genres }
        if (unwatchedOnly) l = l.filter { !it.watched }
        when (sort) {
            "az" -> l.sortedWith { a, b -> collator.compare(a.title, b.title) }
            "year" -> l.sortedByDescending { it.year ?: 0 }
            "rating" -> l.sortedByDescending { it.rating ?: 0.0 }
            else -> l.sortedByDescending { it.addedAt }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(if (movies) "Filmler (${all.size})" else "Diziler (${all.size})") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
                actions = { IconButton(onClick = { nav.navigate("search") }) { Icon(Icons.Filled.Search, "Ara") } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            val sorts = listOf("added" to "Son eklenen", "az" to "A-Z", "year" to "Yıl", "rating" to "Puan")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(sorts) { (k, label) ->
                    FilterChip(selected = sort == k, onClick = { sort = k }, label = { Text(label) }, colors = chipColors(), border = null)
                }
                item {
                    FilterChip(
                        selected = unwatchedOnly, onClick = { unwatchedOnly = !unwatchedOnly },
                        label = { Text("İzlenmemiş") }, colors = chipColors(), border = null,
                    )
                }
            }
            if (genres.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(selected = genre == null, onClick = { genre = null }, label = { Text("Tüm türler") }, colors = chipColors(), border = null)
                    }
                    items(genres) { g ->
                        FilterChip(
                            selected = genre == g, onClick = { genre = if (genre == g) null else g },
                            label = { Text(g) }, colors = chipColors(), border = null,
                        )
                    }
                }
            }
            if (list.isEmpty()) {
                EmptyState(
                    if (all.isEmpty()) "Henüz içerik yok" else "Sonuç yok",
                    if (all.isEmpty()) "Ana sayfadan ya da Ayarlar'dan kütüphaneyi tara." else "Filtreleri değiştir.",
                    null,
                ) {}
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(108.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(list, key = { it.id }) { e ->
                        PosterCard(e.title, e.sub, e.poster, e.progress, e.watched) { nav.navigate(e.route) }
                    }
                }
            }
        }
    }
}
