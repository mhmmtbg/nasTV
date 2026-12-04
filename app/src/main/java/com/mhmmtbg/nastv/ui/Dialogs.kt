package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.data.SubFile
import com.mhmmtbg.nastv.net.MetaHit
import com.mhmmtbg.nastv.subs.SubSearchOutcome
import kotlinx.coroutines.launch

/** Açık kaynaklarda Türkçe altyazı arar; seçileni indirip kaydeder. */
@Composable
fun SubtitleSearchSheet(playable: Playable, onDismiss: () -> Unit, onLoaded: (SubFile) -> Unit) {
    val p = pal
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var outcome by remember { mutableStateOf<SubSearchOutcome?>(null) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(playable.id) {
        try {
            Services.subs.searchFlow(playable).collect {
                outcome = it
                loading = !it.done
            }
        } catch (e: Exception) {
            outcome = SubSearchOutcome(outcome?.results ?: emptyList(), listOf(e.message ?: "Hata"))
        }
        loading = false
    }

    Sheet("Türkçe altyazı", onDismiss) {
        Txt(
            playable.title + (playable.episode?.let { " · ${it.code}" } ?: ""),
            Type.footnote, p.label2, modifier = Modifier.padding(horizontal = 20.dp), maxLines = 1,
        )
        Spacer(Modifier.height8())
        when {
            loading && (outcome?.results?.isEmpty() != false) -> Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner()
                Spacer(Modifier.width(12.dp))
                Txt("OpenSubtitles ve Podnapisi'de aranıyor…", Type.callout, p.label2)
            }
            else -> {
                val o = outcome
                error?.let { Txt(it, Type.footnote, p.danger, modifier = Modifier.padding(horizontal = 20.dp)) }
                if (loading) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Spinner(size = 14.dp)
                        Spacer(Modifier.width(8.dp))
                        Txt("Diğer kaynaklar aranıyor…", Type.footnote, p.label2)
                    }
                }
                if (o == null || o.results.isEmpty()) {
                    Txt(
                        "Türkçe altyazı bulunamadı." + (o?.errors?.takeIf { it.isNotEmpty() }?.joinToString("\n", "\n") ?: ""),
                        Type.callout, p.label2, modifier = Modifier.padding(20.dp),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(o.results, key = { _, r -> r.key }) { i, r ->
                            if (i > 0) RowDivider(20.dp)
                            ListRow(
                                title = r.release,
                                subtitle = listOfNotNull(r.provider, if (r.hashMatch) "dosyayla birebir" else null)
                                    .joinToString(" · "),
                                icon = Ico.Captions,
                                onClick = {
                                    if (downloading == null) {
                                        downloading = r.key
                                        error = null
                                        scope.launch {
                                            val res = runCatching { Services.subs.downloadAndApply(playable, r) }
                                            downloading = null
                                            res.onSuccess { onLoaded(it); onDismiss() }
                                                .onFailure { error = "İndirilemedi: ${it.message}" }
                                        }
                                    }
                                },
                                trailing = { if (downloading == r.key) Spinner(size = 18.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Yanlış eşleşen içerik için elle arama. */
@Composable
fun RematchSheet(type: String, initial: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val p = pal
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<MetaHit>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun doSearch() {
        loading = true; error = null
        scope.launch {
            runCatching { Services.repo.searchMeta(type, query) }
                .onSuccess { results = it; if (it.isEmpty()) error = "Sonuç yok" }
                .onFailure { error = it.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) { doSearch() }

    Sheet("Doğru eşleşmeyi seç", onDismiss) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(query, { query = it }, "Başlık", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Pill("Ara", primary = false) { doSearch() }
        }
        if (loading) Row(Modifier.padding(20.dp)) { Spinner() }
        error?.let { Txt(it, Type.footnote, p.label2, modifier = Modifier.padding(20.dp)) }
        LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
            itemsIndexed(results, key = { _, h -> h.imdbId }) { i, h ->
                if (i > 0) RowDivider(76.dp)
                Row(
                    Modifier.fillMaxWidth().tap { onPick(h.imdbId); onDismiss() }.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(46.dp).aspectRatio(2f / 3f)) {
                        Artwork(h.poster, "", Modifier.fillMaxWidth().aspectRatio(2f / 3f), R6)
                    }
                    Column(Modifier.weight(1f)) {
                        Txt(h.title, Type.body, maxLines = 2)
                        Txt(listOfNotNull(h.year?.toString(), h.imdbId).joinToString(" · "), Type.caption, p.label2)
                    }
                }
            }
        }
    }
}

private fun Modifier.height8(): Modifier = this.then(Modifier.padding(top = 8.dp))
