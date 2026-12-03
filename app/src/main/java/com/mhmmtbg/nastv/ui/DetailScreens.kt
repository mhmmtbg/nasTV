package com.mhmmtbg.nastv.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.CastMember
import com.mhmmtbg.nastv.data.Episode
import com.mhmmtbg.nastv.data.Show
import com.mhmmtbg.nastv.data.tmdbImg
import kotlinx.coroutines.launch

@Composable
private fun DetailHeader(
    backdrop: String?,
    poster: String?,
    title: String,
    original: String?,
    meta: String,
    genres: List<String>,
    onBack: () -> Unit,
) {
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Surface1)) {
            if (backdrop != null) {
                AsyncImage(
                    model = backdrop, contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            IconButton(
                onClick = onBack,
                modifier = Modifier.statusBarsPadding().padding(8.dp).background(Color(0x99000000), CircleShape),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White)
            }
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            ImageBox(poster, title, Modifier.width(104.dp).aspectRatio(2f / 3f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (original != null && original != title) {
                    Text(original, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Spacer(Modifier.height(6.dp))
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = Muted)
                if (genres.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(genres.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun CastRow(cast: List<CastMember>) {
    if (cast.isEmpty()) return
    Column {
        Text(
            "Oyuncular", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(cast) { c ->
                Column(Modifier.width(80.dp)) {
                    ImageBox(tmdbImg(c.profile, "w185"), c.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                    Text(c.name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (c.character.isNotBlank()) {
                        Text(c.character, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotFound(nav: NavController) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
        EmptyState("Bulunamadı", "Bu öğe kütüphanede yok. Yeniden taramayı deneyin.", null) {}
    }
}

@Composable
fun MovieDetailScreen(nav: NavController, id: String) {
    val repo = Services.repo
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib by repo.library.collectAsState()
    val progress by repo.progress.collectAsState()
    var showSubs by remember { mutableStateOf(false) }
    var showMatch by remember { mutableStateOf(false) }

    val m = lib.movies.firstOrNull { it.id == id }
    if (m == null) {
        NotFound(nav); return
    }
    val pr = progress[id]
    val resumable = pr?.inProgress == true

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            val meta = listOfNotNull(
                m.displayYear?.toString(), fmtRuntime(m.runtime), fmtRating(m.rating),
            ).joinToString("  ·  ")
            DetailHeader(
                tmdbImg(m.backdrop, "w1280"), tmdbImg(m.poster, "w342"),
                m.displayTitle, m.originalTitle, meta, m.genres,
            ) { nav.popBackStack() }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { nav.navigate("player/${m.id}") },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (resumable) "Devam et (${fmtTime(pr!!.position)})" else "Oynat")
                }
                if (resumable) {
                    OutlinedButton(onClick = { repo.clearProgress(m.id); nav.navigate("player/${m.id}") }) {
                        Text("Baştan")
                    }
                }
                OutlinedButton(onClick = { showSubs = true }) { Text("Altyazı") }
            }
        }
        m.tagline?.let { t ->
            item {
                Text(
                    t, style = MaterialTheme.typography.bodyMedium, color = Accent,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        item {
            Text(
                m.overview ?: if (m.metaTried) "Açıklama bulunamadı." else "Bilgiler henüz indirilmedi (TMDB anahtarı gerekli).",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item { CastRow(m.cast) }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Dosya", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(m.fileName, style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(fmtSize(m.size), style = MaterialTheme.typography.bodySmall, color = Muted)
                val subsText = (m.localSubs.map { "Türkçe (indirildi)" } +
                    m.subs.map { "${it.lang.ifBlank { "?" }.uppercase()} (NAS)" }).distinct()
                if (subsText.isNotEmpty()) {
                    Text("Altyazılar: " + subsText.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { repo.setWatched(m.id, pr?.watched != true) }) {
                        Text(if (pr?.watched == true) "İzlenmedi yap" else "İzlendi işaretle")
                    }
                    TextButton(onClick = { showMatch = true }) { Text("Eşleşmeyi düzelt") }
                }
            }
        }
    }

    if (showSubs) {
        val p = repo.findPlayable(m.id)
        if (p != null) {
            SubtitleSearchDialog(p, onDismiss = { showSubs = false }) {
                Toast.makeText(context, "Türkçe altyazı kaydedildi", Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (showMatch) {
        RematchDialog("movie", m.parsedTitle, onDismiss = { showMatch = false }) { tmdbId ->
            scope.launch {
                runCatching { repo.rematchMovie(m.id, tmdbId) }
                    .onFailure { Toast.makeText(context, "Hata: ${it.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }
}

@Composable
fun ShowDetailScreen(nav: NavController, id: String) {
    val repo = Services.repo
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib by repo.library.collectAsState()
    val progress by repo.progress.collectAsState()
    var showMatch by remember { mutableStateOf(false) }
    var subsFor by remember { mutableStateOf<String?>(null) }

    val s: Show? = lib.shows.firstOrNull { it.id == id }
    if (s == null) {
        NotFound(nav); return
    }
    val seasons = remember(s) { s.episodes.map { it.season }.distinct().sorted() }
    val upNext = remember(s, progress) { repo.upNext(s, progress) }
    var selSeason by rememberSaveable(id) { mutableStateOf(upNext?.season ?: seasons.firstOrNull() ?: 1) }
    val eps = remember(s, selSeason) { s.episodes.filter { it.season == selSeason }.sortedBy { it.episode } }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val seen = s.episodes.count { progress[it.id]?.watched == true }
            val meta = listOfNotNull(
                s.displayYear?.toString(), fmtRating(s.rating),
                "${seasons.size} sezon · ${s.episodes.size} bölüm", if (seen > 0) "$seen izlendi" else null,
            ).joinToString("  ·  ")
            DetailHeader(
                tmdbImg(s.backdrop, "w1280"), tmdbImg(s.poster, "w342"),
                s.displayTitle, s.originalTitle, meta, s.genres,
            ) { nav.popBackStack() }
        }
        if (upNext != null) item {
            val pr = progress[upNext.id]
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { nav.navigate("player/${upNext.id}") },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text((if (pr?.inProgress == true) "Devam et " else "Oynat ") + upNext.code)
                }
                OutlinedButton(onClick = { showMatch = true }) { Text("Eşleşmeyi düzelt") }
            }
        }
        item {
            Text(
                s.overview ?: if (s.metaTried) "Açıklama bulunamadı." else "Bilgiler henüz indirilmedi (TMDB anahtarı gerekli).",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item { CastRow(s.cast) }
        item {
            val idx = seasons.indexOf(selSeason).coerceAtLeast(0)
            ScrollableTabRow(
                selectedTabIndex = idx,
                edgePadding = 16.dp,
                containerColor = Bg,
                contentColor = Accent,
                divider = {},
                indicator = { positions ->
                    if (idx < positions.size) {
                        TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(positions[idx]), color = Accent)
                    }
                },
            ) {
                seasons.forEach { n ->
                    Tab(
                        selected = n == selSeason,
                        onClick = { selSeason = n },
                        selectedContentColor = Accent,
                        unselectedContentColor = Muted,
                        text = { Text(if (n == 0) "Özel" else "Sezon $n") },
                    )
                }
            }
        }
        items(eps, key = { it.id }) { e ->
            EpisodeRow(
                e = e,
                fraction = progress[e.id]?.takeIf { it.inProgress }?.fraction,
                watched = progress[e.id]?.watched == true,
                onPlay = { nav.navigate("player/${e.id}") },
                onToggleWatched = { repo.setWatched(e.id, progress[e.id]?.watched != true) },
                onSubs = { subsFor = e.id },
            )
        }
    }

    subsFor?.let { eid ->
        val p = repo.findPlayable(eid)
        if (p != null) {
            SubtitleSearchDialog(p, onDismiss = { subsFor = null }) {
                Toast.makeText(context, "Türkçe altyazı kaydedildi", Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (showMatch) {
        RematchDialog("tv", s.parsedTitle, onDismiss = { showMatch = false }) { tmdbId ->
            scope.launch {
                runCatching { repo.rematchShow(s.id, tmdbId) }
                    .onFailure { Toast.makeText(context, "Hata: ${it.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    e: Episode,
    fraction: Float?,
    watched: Boolean,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit,
    onSubs: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(150.dp).aspectRatio(16f / 9f)) {
            ImageBox(tmdbImg(e.still, "w300"), "${e.code}", Modifier.fillMaxSize())
            if (fraction != null) ProgressLine(fraction, Modifier.align(Alignment.BottomCenter))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${e.episode}. ${e.displayTitle}",
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(fmtRuntime(e.runtime), e.airDate).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall, color = Muted)
            e.overview?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onSubs, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                Text(if (e.localSubs.isNotEmpty() || e.subs.any { it.lang == "tr" }) "Altyazı ✓" else "Altyazı ara", style = MaterialTheme.typography.labelSmall)
            }
        }
        IconButton(onClick = onToggleWatched) {
            if (watched) Icon(Icons.Filled.CheckCircle, "İzlendi", tint = Accent, modifier = Modifier.size(22.dp))
            else Icon(Icons.Outlined.CheckCircle, "İzlenmedi", tint = Muted, modifier = Modifier.size(22.dp))
        }
    }
}
