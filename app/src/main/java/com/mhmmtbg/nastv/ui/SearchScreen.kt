package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.tmdbImg
import java.text.Normalizer
import java.util.Locale

private val TR = Locale.forLanguageTag("tr")

fun normalizeForSearch(s: String): String {
    val lower = s.lowercase(TR)
        .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u').replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
    return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}

@Composable
fun SearchScreen(nav: NavController) {
    val lib by Services.repo.library.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val results = remember(lib, q) {
        val n = normalizeForSearch(q.trim())
        if (n.length < 2) emptyList()
        else {
            val movies = lib.movies.filter { m ->
                listOfNotNull(m.title, m.originalTitle, m.parsedTitle).any { normalizeForSearch(it).contains(n) }
            }.map { GridEntry(it.id, "movie/${it.id}", it.displayTitle, it.displayYear, tmdbImg(it.poster, "w342"), it.rating, it.addedAt, it.genres, "Film · ${it.displayYear ?: ""}", null, false) }
            val shows = lib.shows.filter { s ->
                listOfNotNull(s.title, s.originalTitle, s.parsedTitle).any { normalizeForSearch(it).contains(n) }
            }.map { GridEntry(it.id, "show/${it.id}", it.displayTitle, it.displayYear, tmdbImg(it.poster, "w342"), it.rating, it.addedAt, it.genres, "Dizi · ${it.episodes.size} bölüm", null, false) }
            shows + movies
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                placeholder = { Text("Film veya dizi ara") },
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        if (q.trim().length >= 2 && results.isEmpty()) {
            EmptyState("Sonuç yok", "\"$q\" ile eşleşen içerik bulunamadı.", null) {}
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(results, key = { it.id }) { e ->
                PosterCard(e.title, e.sub, e.poster, null, false) { nav.navigate(e.route) }
            }
        }
    }
}
