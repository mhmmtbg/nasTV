package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import java.text.Collator
import java.util.Locale

data class GridEntry(
    val id: String,
    val route: String,
    val title: String,
    val searchKeys: List<String>,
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
fun LibraryScreen(nav: NavHostController, movies: Boolean, initialGenre: String?) {
    val p = pal
    val repo = Services.repo
    val lib by repo.shown.collectAsState()
    val progress by repo.progress.collectAsState()
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var genre by rememberSaveable(initialGenre) { mutableStateOf(initialGenre) }
    var query by rememberSaveable { mutableStateOf("") }
    val wide = LocalWide.current

    val all: List<GridEntry> = remember(lib, progress, movies) {
        if (movies) lib.movies.map { m ->
            val pr = progress[m.id]
            GridEntry(
                m.id, "movie/${m.id}", m.displayTitle, listOfNotNull(m.title, m.originalTitle, m.parsedTitle),
                m.displayYear, m.poster, m.rating, m.addedAt, m.genres, m.displayYear?.toString(),
                pr?.takeIf { it.inProgress }?.fraction, pr?.watched == true,
            )
        } else lib.shows.map { s ->
            val total = s.episodes.size
            val seen = s.episodes.count { progress[it.id]?.watched == true }
            GridEntry(
                s.id, "show/${s.id}", s.displayTitle, listOfNotNull(s.title, s.originalTitle, s.parsedTitle),
                s.displayYear, s.poster, s.rating, s.addedAt, s.genres,
                if (seen in 1 until total) "$seen/$total izlendi" else "$total bölüm",
                null, total > 0 && seen == total,
            )
        }
    }
    val genres = remember(all) {
        all.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }
    val list = remember(all, sort, genre, query) {
        var l = all
        val g = genre
        if (g != null) l = l.filter { g in it.genres }
        val q = normalizeForSearch(query.trim())
        if (q.isNotEmpty()) l = l.filter { e -> e.searchKeys.any { normalizeForSearch(it).contains(q) } }
        when (sort) {
            1 -> l.sortedWith { a, b -> collator.compare(a.title, b.title) }
            2 -> l.sortedByDescending { it.year ?: 0 }
            3 -> l.sortedByDescending { it.rating ?: 0.0 }
            else -> l.sortedByDescending { it.addedAt }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (wide) 138.dp else 106.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize().background(p.bg),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                androidx.compose.foundation.layout.Box(Modifier.layoutBleed(20.dp)) {
                    LargeTitle(if (movies) "Filmler" else "Diziler", "${all.size} ${if (movies) "film" else "dizi"}")
                }
                Spacer(Modifier.height(6.dp))
                val hint = if (movies) "Filmlerde ara" else "Dizilerde ara"
                val sorts = listOf("Yeni", "A–Z", "Yıl", "Puan")
                if (wide) androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SearchField(query, { query = it }, hint, Modifier.weight(1f))
                    Segmented(sorts, sort, Modifier.weight(1f)) { sort = it }
                } else {
                    SearchField(query, { query = it }, hint)
                    Spacer(Modifier.height(12.dp))
                    Segmented(sorts, sort, Modifier.fillMaxWidth()) { sort = it }
                }
            }
        }
        if (genres.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val opts = listOf("Tümü") + genres
                val sel = genre?.let { opts.indexOf(it) }?.takeIf { it > 0 } ?: 0
                androidx.compose.foundation.layout.Box(Modifier.layoutBleed(20.dp)) {
                    ChipRow(opts, sel) { i -> genre = if (i == 0) null else opts[i] }
                }
            }
        }
        if (list.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    if (all.isEmpty()) "Henüz içerik yok" else "Sonuç yok",
                    if (all.isEmpty()) "Ana sayfadan kütüphaneni tara." else "Aramayı ya da filtreyi değiştir.",
                    if (movies) Ico.Film else Ico.Tv,
                )
            }
        }
        items(list, key = { it.id }) { e ->
            PosterTile(e.title, e.sub, e.poster, e.progress, e.watched) { nav.navigate(e.route) }
        }
    }
}

