package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import java.text.Normalizer
import java.util.Locale

private val TR = Locale.forLanguageTag("tr")

private val COMBINING = Regex("\\p{Mn}+")

fun normalizeForSearch(s: String): String {
    val lower = s.lowercase(TR)
        .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u').replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
    return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(COMBINING, "")
}

@Composable
fun SearchScreen(nav: NavHostController) {
    val p = pal
    val lib by Services.repo.shown.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }

    val results = remember(lib, q) {
        val n = normalizeForSearch(q.trim())
        if (n.length < 2) emptyList<GridEntry>()
        else {
            val shows = lib.shows.filter { s ->
                listOfNotNull(s.title, s.originalTitle, s.parsedTitle).any { normalizeForSearch(it).contains(n) } ||
                    s.cast.any { normalizeForSearch(it.name).contains(n) }
            }.map {
                GridEntry(it.id, "show/${it.id}", it.displayTitle, emptyList(), it.displayYear, it.poster, it.rating, it.addedAt, it.genres, "Dizi", null, false)
            }
            val movies = lib.movies.filter { m ->
                listOfNotNull(m.title, m.originalTitle, m.parsedTitle, m.director).any { normalizeForSearch(it).contains(n) } ||
                    m.cast.any { normalizeForSearch(it.name).contains(n) }
            }.map {
                GridEntry(it.id, "movie/${it.id}", it.displayTitle, emptyList(), it.displayYear, it.poster, it.rating, it.addedAt, it.genres, listOfNotNull("Film", it.displayYear?.toString()).joinToString(" · "), null, false)
            }
            shows + movies
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (LocalWide.current) 138.dp else 106.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize().background(p.bg),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Box(Modifier.layoutBleed(20.dp)) { LargeTitle("Ara") }
                Spacer(Modifier.height(6.dp))
                SearchField(q, { q = it }, "Film, dizi ya da oyuncu")
            }
        }
        if (q.trim().length < 2) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState("Ne izlemek istersin?", "Başlık, oyuncu ya da yönetmen adı yazabilirsin.", Ico.Search)
            }
        } else if (results.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState("Sonuç yok", "\"${q.trim()}\" kütüphanende bulunamadı.", Ico.Search)
            }
        }
        items(results, key = { it.id }) { e ->
            PosterTile(e.title, e.sub, e.poster, null, false) { nav.navigate(e.route) }
        }
        if (q.trim().length >= 2) item(span = { GridItemSpan(maxLineSpan) }) {
            ListRow(
                "\"${q.trim()}\" için tüm filmlerde ve dizilerde ara",
                icon = Ico.Sparkle, chevron = true,
                onClick = { nav.navigate("discover?q=" + android.net.Uri.encode(q.trim())) },
            )
        }
    }
}
