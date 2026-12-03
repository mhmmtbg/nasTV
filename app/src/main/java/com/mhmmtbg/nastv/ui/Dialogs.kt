package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.data.SubFile
import com.mhmmtbg.nastv.data.tmdbImg
import com.mhmmtbg.nastv.net.TmdbHit
import com.mhmmtbg.nastv.subs.SubSearchOutcome
import kotlinx.coroutines.launch

/** Kaynaklarda Türkçe altyazı arar, seçileni indirip kütüphaneye işler. */
@Composable
fun SubtitleSearchDialog(playable: Playable, onDismiss: () -> Unit, onLoaded: (SubFile) -> Unit) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var outcome by remember { mutableStateOf<SubSearchOutcome?>(null) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(playable.id) {
        outcome = runCatching { Services.subs.search(playable) }
            .getOrElse { SubSearchOutcome(emptyList(), listOf(it.message ?: "Hata")) }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        title = { Text("Türkçe altyazı ara") },
        text = {
            Column {
                Text(
                    playable.title + (playable.episode?.let { " · ${it.code}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
                Spacer(Modifier.padding(4.dp))
                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Aranıyor…")
                    }
                    else -> {
                        val o = outcome
                        error?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodySmall) }
                        o?.errors?.forEach { Text(it, color = Color(0xFFFFB74D), style = MaterialTheme.typography.labelSmall) }
                        if (o == null || o.results.isEmpty()) {
                            Text("Sonuç bulunamadı.", modifier = Modifier.padding(top = 8.dp))
                        } else {
                            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                                items(o.results, key = { it.key }) { r ->
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clickable(enabled = downloading == null) {
                                                downloading = r.key
                                                error = null
                                                scope.launch {
                                                    val res = runCatching { Services.subs.downloadAndApply(playable, r) }
                                                    downloading = null
                                                    res.onSuccess { onLoaded(it); onDismiss() }
                                                        .onFailure { error = "İndirilemedi: ${it.message}" }
                                                }
                                            }
                                            .padding(vertical = 10.dp),
                                    ) {
                                        Text(r.release, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        val tags = buildList {
                                            add(r.provider)
                                            if (r.hashMatch) add("dosyayla birebir")
                                            if (r.downloads > 0) add("${r.downloads} indirme")
                                        }
                                        Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Muted)
                                        if (downloading == r.key) {
                                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = Accent)
                                        }
                                    }
                                    HorizontalDivider(color = Surface2)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/** TMDB'de elle arama yapıp doğru eşleşmeyi seçtirir. */
@Composable
fun RematchDialog(type: String, initial: String, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<TmdbHit>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun doSearch() {
        loading = true; error = null
        scope.launch {
            runCatching { Services.repo.searchTmdb(type, query) }
                .onSuccess { results = it }
                .onFailure { error = it.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (Services.tmdb.hasKey()) doSearch() else error = "Önce Ayarlar'a TMDB API anahtarını gir" }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        title = { Text("Eşleşmeyi düzelt") },
        text = {
            Column {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text("Başlık") },
                    trailingIcon = { IconButton(onClick = { doSearch() }) { Icon(Icons.Filled.Search, "Ara") } },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Accent)
                error?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodySmall) }
                LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(results, key = { it.id }) { h ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(h.id); onDismiss() }.padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(44.dp).aspectRatio(2f / 3f)) {
                                ImageBox(tmdbImg(h.poster, "w92"), "", Modifier.matchParentSizeCompat())
                            }
                            Column(Modifier.weight(1f)) {
                                Text(h.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                Text(h.year ?: "", style = MaterialTheme.typography.labelSmall, color = Muted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().aspectRatio(2f / 3f))
