package com.mhmmtbg.nastv.ui

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.CastMember
import com.mhmmtbg.nastv.data.Episode
import com.mhmmtbg.nastv.data.Show
import com.mhmmtbg.nastv.openGenre
import kotlinx.coroutines.launch

/** Film logosu (koyu temada) ya da başlık yazısı. */
@Composable
private fun TitleOrLogo(title: String, logo: String?, onImage: Boolean) {
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo != null && !failed && pal.dark) {
        coil.compose.AsyncImage(
            logo, title, contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.BottomStart,
            onError = { failed = true }, modifier = Modifier.height(if (onImage) 72.dp else 92.dp).widthIn(max = 300.dp),
        )
    } else Txt(title, if (LocalWide.current) Type.largeTitle else Type.title1.copy(fontSize = 30.sp, lineHeight = 35.sp), maxLines = 3)
}

/**
 * Ayrıntı sayfasının başı. Telefonda görsel üstte, başlık görselin kaybolan alt kenarında;
 * tablette görsel sağda, tüm bilgi ve düğmeler solda aynı bakışta.
 */
@Composable
internal fun DetailHead(
    image: String?, title: String, logo: String?, onBack: () -> Unit,
    overview: String?, info: @Composable () -> Unit, actions: @Composable () -> Unit,
) {
    if (LocalWide.current) {
        val gutter = sideGutter(1200.dp)
        Box(Modifier.layoutBleed(gutter).fillMaxWidth()) {
            FadedImage(
                image, Fade.StartBottom,
                Modifier.align(Alignment.TopEnd).fillMaxWidth(0.76f).aspectRatio(16f / 9f),
            )
            Column(Modifier.fillMaxWidth(0.56f).statusBarsPadding().padding(start = gutter, top = 74.dp)) {
                Column(Modifier.padding(horizontal = 20.dp)) { TitleOrLogo(title, logo, false) }
                Spacer(Modifier.height(12.dp))
                info()
                Spacer(Modifier.height(16.dp))
                Overview(overview, 5)
                Spacer(Modifier.height(20.dp))
                actions()
            }
            TopBackButton(onBack)
        }
    } else Column {
        Box(Modifier.fillMaxWidth()) {
            FadedImage(image, Fade.Bottom, Modifier.fillMaxWidth().aspectRatio(1.18f), alignment = Alignment.Center)
            if (image == null) Spacer(Modifier.height(190.dp))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp)) { TitleOrLogo(title, logo, true) }
            TopBackButton(onBack)
        }
        Spacer(Modifier.height(10.dp))
        info()
        Spacer(Modifier.height(18.dp))
        actions()
        Spacer(Modifier.height(18.dp))
        Overview(overview, 5)
    }
}

/** Sayfa kaydırılınca yazılar saat ve pil simgelerinin altına karışmasın; en üstteyken görsel tam ekran kalır. */
@Composable
internal fun StatusStrip(state: androidx.compose.foundation.lazy.LazyListState) {
    val show by remember(state) {
        androidx.compose.runtime.derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 500 }
    }
    if (show) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(pal.bg))
}

/** Birincil düğme + eşit genişlikte ikincil eylemler. */
@Composable
internal fun ActionRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun TitleBlock(
    title: String, original: String?, year: Int?, runtime: String?, rating: Double?, extra: String?, tags: List<String> = emptyList(),
    ratings: Map<String, String> = emptyMap(), logo: String? = null, media: com.mhmmtbg.nastv.data.MediaInfo? = null, subNote: String? = null, showMedia: Boolean = false,
) {
    val p = pal
    Column(Modifier.padding(horizontal = 20.dp)) {
        if (original != null && !original.equals(title, ignoreCase = true)) {
            // Logo özgün dildeyse altına Türkçe adı yaz
            Txt(if (logo != null && p.dark) title else original, Type.subhead, p.label2, maxLines = 1)
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val parts = listOfNotNull(year?.toString(), runtime, extra)
            Txt(parts.joinToString("  ·  "), Type.footnote, p.label2, maxLines = 1)
            if (rating != null && ratings.isEmpty()) {
                if (parts.isNotEmpty()) Txt("  ·  ", Type.footnote, p.label2)
                Glyph(Ico.Star, p.accent, 13.dp)
                Spacer(Modifier.width(3.dp))
                Txt(fmtRating(rating) ?: "", Type.footnote, p.label2)
            }
        }
        if (ratings.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            RatingsRow(ratings)
        }
        if (showMedia) {
            Spacer(Modifier.height(12.dp))
            MediaInfoChips(media, tags, subNote)
        } else if (tags.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.filter { it != "1080p" }.forEach { t ->
                    Box(
                        Modifier.clip(R6).background(p.fill).padding(horizontal = 7.dp, vertical = 3.dp),
                    ) { Txt(t, Type.caption2, p.label, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun InfoGroup(rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    Box(Modifier.widthIn(max = 780.dp)) {
        Group("Bilgiler") {
            rows.forEachIndexed { i, (k, v) ->
                if (i > 0) RowDivider()
                ListRow(k, subtitle = v)
            }
        }
    }
}

@Composable
internal fun GenreChips(genres: List<String>, onClick: (String) -> Unit) {
    if (genres.isEmpty()) return
    val p = pal
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(genres) { g ->
            Box(Modifier.clip(CircleShape).background(p.fill).tap { onClick(g) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Txt(g, Type.footnote, p.label, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun Overview(text: String?, lines: Int = 5) {
    val p = pal
    var open by remember { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    if (text.isNullOrBlank()) return
    Column(Modifier.padding(horizontal = 20.dp).tap { open = !open }) {
        Txt(text, Type.callout, p.label, maxLines = if (open) Int.MAX_VALUE else lines, onOverflow = { if (!open) cut = it })
        if (!open && cut) Txt("Devamı", Type.subhead, p.accent, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun CastShelf(cast: List<CastMember>, director: String?) {
    if (cast.isEmpty() && director == null) return
    val p = pal
    Column {
        SectionHeader("Oyuncular ve ekip")
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val people = (director?.let { listOf(CastMember(it, "Yönetmen")) } ?: emptyList()) + cast
            items(people) { c ->
                Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(p.fill), contentAlignment = Alignment.Center) {
                        val initials = c.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }
                        Txt(initials.uppercase(), Type.headline.copy(fontFamily = Serif), p.label2)
                        if (c.profile != null) {
                            coil.compose.AsyncImage(
                                c.profile, c.name, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Txt(c.name, Type.caption, p.label, maxLines = 2, align = TextAlign.Center)
                    if (c.character.isNotBlank()) Txt(c.character, Type.caption2, p.label3, maxLines = 1, align = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun NotFound(nav: NavHostController) {
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        TopBackButton { nav.popBackStack() }
        Box(Modifier.align(Alignment.Center)) {
            EmptyState("Bulunamadı", "Bu öğe kütüphanede yok. Yeniden taramayı dene.", Ico.Info)
        }
    }
}

@Composable
fun MovieDetailScreen(nav: NavHostController, id: String) {
    val p = pal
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
    val hasTr = m.localSubs.isNotEmpty() || m.subs.any { it.lang == "tr" }
    LaunchedEffect(m.id) {
        repo.findPlayable(m.id)?.let { pl ->
            launch { Services.subs.prefetch(pl) }
            launch { Services.probe.probe(pl) }
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize().background(p.bg), state = listState,
        contentPadding = PaddingValues(
            start = sideGutter(1200.dp), end = sideGutter(1200.dp),
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            DetailHead(
                m.backdrop ?: m.poster, m.displayTitle, m.logo, { nav.popBackStack() },
                m.overview ?: if (!m.metaTried) "Bilgiler taramadan sonra indirilecek." else null,
                info = {
            TitleBlock(
                m.displayTitle, m.originalTitle, m.displayYear, fmtRuntime(m.runtime), m.rating, null, m.tags,
                ratings = m.ratings.ifEmpty { m.rating?.let { mapOf("imdb" to (fmtRating(it) ?: "")) } ?: emptyMap() },
                logo = m.logo, media = m.media, subNote = if (hasTr) "Türkçe (harici)" else null, showMedia = true,
            )
                },
            ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Pill(
                    if (resumable) "Devam et · ${fmtTime(pr!!.position)}" else "Oynat",
                    icon = Ico.Play, modifier = Modifier.fillMaxWidth(),
                ) { nav.navigate("player/${m.id}") }
                if (resumable) {
                    Spacer(Modifier.height(10.dp))
                    ProgressBar(pr!!.fraction, height = 4.dp)
                    Spacer(Modifier.height(4.dp))
                    Txt(fmtRemaining(pr.duration - pr.position), Type.caption, p.label2)
                }
                Spacer(Modifier.height(12.dp))
                ActionRow {
                    if (resumable) ActionTile(Ico.Refresh, "Baştan", modifier = Modifier.weight(1f)) {
                        repo.clearProgress(m.id); nav.navigate("player/${m.id}")
                    }
                    ActionTile(Ico.Captions, if (hasTr) "Altyazı ✓" else "Altyazı", active = hasTr, modifier = Modifier.weight(1f)) { showSubs = true }
                    ActionTile(Ico.CircleCheck, if (pr?.watched == true) "İzlendi" else "İzledim", active = pr?.watched == true, modifier = Modifier.weight(1f)) {
                        repo.setWatched(m.id, pr?.watched != true)
                    }
                    ActionTile(Ico.Pencil, "Eşleştir", modifier = Modifier.weight(1f)) { showMatch = true }
                    m.trailer?.let { t ->
                        ActionTile(Ico.Film, "Fragman", modifier = Modifier.weight(1f)) {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/watch?v=$t"))
                                )
                            }
                        }
                    }
                }
            }
            }
        }
        item { GenreChips(m.genres) { nav.openGenre(true, it) } }
        item { CastShelf(m.cast, m.director) }
        item {
            val similar = remember(lib.movies, m.id) { repo.similarMovies(lib.movies, m) }
            if (similar.isNotEmpty()) Shelf("Benzer filmler") {
                items(similar, key = { it.id }) { o ->
                    PosterTile(o.displayTitle, o.displayYear?.toString(), o.poster, null, progress[o.id]?.watched == true, width = if (LocalWide.current) 138.dp else 114.dp) {
                        nav.navigate("movie/${o.id}")
                    }
                }
            }
        }
        item {
            InfoGroup(
                listOfNotNull(
                    m.director?.let { "Yönetmen" to it },
                    m.writers.takeIf { it.isNotEmpty() }?.let { "Senaryo" to it.joinToString(", ") },
                    m.released?.let { "Vizyon" to formatDate(it) },
                    m.country?.let { "Ülke" to TrText.country(it) },
                    m.awards?.let { "Ödüller" to TrText.awards(it) },
                    m.overviewEn?.takeIf { it != m.overview }?.let { "Özet (İngilizce)" to it },
                ),
            )
        }
        item {
            Box(Modifier.widthIn(max = 780.dp)) { Group("Dosya") {
                ListRow("Ad", subtitle = m.fileName)
                RowDivider()
                ListRow("Boyut", value = fmtSize(m.size))
                RowDivider()
                val subsText = (m.localSubs.map { "Türkçe (indirildi)" } +
                    m.subs.map { "${it.lang.ifBlank { "?" }.uppercase()} (NAS)" }).distinct()
                ListRow("Harici altyazı", value = if (subsText.isEmpty()) "Yok" else subsText.joinToString(", "))
            } }
            Spacer(Modifier.height(16.dp))
        }
    }
    StatusStrip(listState)
    }

    if (showSubs) {
        repo.findPlayable(m.id)?.let { pl ->
            SubtitleSearchSheet(pl, onDismiss = { showSubs = false }) {
                Toast.makeText(context, "Türkçe altyazı kaydedildi", Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (showMatch) {
        RematchSheet("movie", m.parsedTitle, onDismiss = { showMatch = false }) { imdb ->
            scope.launch {
                runCatching { repo.rematchMovie(m.id, imdb) }
                    .onFailure { Toast.makeText(context, "Hata: ${it.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }
}

@Composable
fun ShowDetailScreen(nav: NavHostController, id: String) {
    val p = pal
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
    val wide = LocalWide.current
    val seasons = remember(s) { s.episodes.map { it.season }.distinct().sorted() }
    val upNext = remember(s, progress) { repo.upNext(s, progress) }
    var selSeason by rememberSaveable(id) { mutableStateOf(upNext?.season ?: seasons.firstOrNull() ?: 1) }
    val eps = remember(s, selSeason) { s.episodes.filter { it.season == selSeason }.sortedBy { it.episode } }
    LaunchedEffect(upNext?.id) {
        upNext?.let { e ->
            repo.findPlayable(e.id)?.let { pl ->
                launch { Services.subs.prefetch(pl) }
                launch { Services.probe.probe(pl) }
            }
        }
    }
    val seen = s.episodes.count { progress[it.id]?.watched == true }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize().background(p.bg), state = listState,
        contentPadding = PaddingValues(
            start = sideGutter(1200.dp), end = sideGutter(1200.dp),
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            DetailHead(
                s.backdrop ?: s.poster, s.displayTitle, s.logo, { nav.popBackStack() },
                s.overview ?: if (!s.metaTried) "Bilgiler taramadan sonra indirilecek." else null,
                info = {
            TitleBlock(
                s.displayTitle, s.originalTitle, s.displayYear, null, s.rating,
                "${seasons.size} sezon" + if (seen > 0) " · $seen/${s.episodes.size} izlendi" else "",
                ratings = s.ratings.ifEmpty { s.rating?.let { mapOf("imdb" to (fmtRating(it) ?: "")) } ?: emptyMap() },
                logo = s.logo, media = upNext?.media, tags = upNext?.tags ?: emptyList(), showMedia = upNext != null,
            )
                },
            ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                if (upNext != null) {
                    val upPr = progress[upNext.id]
                    Pill(
                        (if (upPr?.inProgress == true) "Devam et · " else "Oynat · ") + upNext.code,
                        icon = Ico.Play, modifier = Modifier.fillMaxWidth(),
                    ) { nav.navigate("player/${upNext.id}") }
                    Spacer(Modifier.height(6.dp))
                    Txt(upNext.displayTitle, Type.footnote, p.label2, maxLines = 1, modifier = Modifier.padding(horizontal = 4.dp))
                }
                Spacer(Modifier.height(12.dp))
                ActionRow {
                    val allSeen = s.episodes.isNotEmpty() && seen == s.episodes.size
                    ActionTile(Ico.CircleCheck, if (allSeen) "Hepsi izlendi" else "Sezonu izledim", active = allSeen, modifier = Modifier.weight(1f)) {
                        val target = eps.any { progress[it.id]?.watched != true }
                        repo.setWatched(eps.map { it.id }, target)
                    }
                    ActionTile(Ico.Pencil, "Eşleştir", modifier = Modifier.weight(1f)) { showMatch = true }
                }
            }
            }
        }
        item { GenreChips(s.genres) { nav.openGenre(false, it) } }
        item {
            ChipRow(seasons.map { if (it == 0) "Özel" else "Sezon $it" }, seasons.indexOf(selSeason).coerceAtLeast(0)) {
                selSeason = seasons[it]
            }
        }
        // Tablette bölümler iki sütun
        items(eps.chunked(if (wide) 2 else 1), key = { it.first().id }) { pair -> Row(Modifier.fillMaxWidth()) { pair.forEach { e ->
            Box(Modifier.weight(1f)) { EpisodeRow(
                e = e,
                fraction = progress[e.id]?.takeIf { it.inProgress }?.fraction,
                watched = progress[e.id]?.watched == true,
                onPlay = { nav.navigate("player/${e.id}") },
                onToggleWatched = { repo.setWatched(e.id, progress[e.id]?.watched != true) },
                onSubs = { subsFor = e.id },
            ) }
        }; if (wide && pair.size == 1) Spacer(Modifier.weight(1f)) } }
        item { CastShelf(s.cast, null) }
        item {
            val similar = remember(lib.shows, s.id) { repo.similarShows(lib.shows, s) }
            if (similar.isNotEmpty()) Shelf("Benzer diziler") {
                items(similar, key = { it.id }) { o ->
                    PosterTile(o.displayTitle, o.displayYear?.toString(), o.poster, null, false, width = if (LocalWide.current) 138.dp else 114.dp) { nav.navigate("show/${o.id}") }
                }
            }
        }
        item {
            InfoGroup(
                listOfNotNull(
                    s.writers.takeIf { it.isNotEmpty() }?.let { "Yaratıcı" to it.joinToString(", ") },
                    s.country?.let { "Ülke" to TrText.country(it) },
                    s.status?.let { "Durum" to TrText.status(it) },
                ),
            )
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    StatusStrip(listState)
    }

    subsFor?.let { eid ->
        repo.findPlayable(eid)?.let { pl ->
            SubtitleSearchSheet(pl, onDismiss = { subsFor = null }) {
                Toast.makeText(context, "Türkçe altyazı kaydedildi", Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (showMatch) {
        RematchSheet("series", s.parsedTitle, onDismiss = { showMatch = false }) { imdb ->
            scope.launch {
                runCatching { repo.rematchShow(s.id, imdb) }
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
    val p = pal
    val hasTr = e.localSubs.isNotEmpty() || e.subs.any { it.lang == "tr" }
    Row(
        Modifier.fillMaxWidth().tap(onClick = onPlay).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(136.dp).aspectRatio(16f / 9f)) {
            Artwork(e.still, e.code, Modifier.fillMaxSize())
            if (fraction != null) ProgressBar(fraction, Modifier.align(Alignment.BottomCenter).padding(6.dp))
            Box(
                Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0x73000000)),
                contentAlignment = Alignment.Center,
            ) { Glyph(Ico.Play, androidx.compose.ui.graphics.Color.White, 14.dp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Txt("${e.episode}. ${e.displayTitle}", Type.headline, maxLines = 2)
            val meta = listOfNotNull(fmtRuntime(e.runtime), e.airDate?.let { formatDate(it) }).joinToString(" · ")
            if (meta.isNotBlank()) Txt(meta, Type.caption, p.label2, maxLines = 1)
            e.overview?.let {
                Spacer(Modifier.height(3.dp))
                Txt(it, Type.footnote, p.label2, maxLines = 3)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(38.dp).tap(onClick = onToggleWatched), contentAlignment = Alignment.Center) {
                Glyph(if (watched) Ico.CircleCheck else Ico.Circle, if (watched) p.accent else p.label3, 22.dp)
            }
            Box(Modifier.size(38.dp).tap(onClick = onSubs), contentAlignment = Alignment.Center) {
                Glyph(Ico.Captions, if (hasTr) p.accent else p.label3, 20.dp)
            }
        }
    }
}

private val TR_MONTHS = listOf("Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara")

fun formatDate(iso: String): String {
    val parts = iso.take(10).split('-')
    val y = parts.getOrNull(0) ?: return iso
    val mo = parts.getOrNull(1)?.toIntOrNull() ?: return y
    val d = parts.getOrNull(2)?.toIntOrNull() ?: return "${TR_MONTHS.getOrElse(mo - 1) { "" }} $y"
    return "$d ${TR_MONTHS.getOrElse(mo - 1) { "" }} $y"
}
