package com.mhmmtbg.nastv.ui

import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.BuildConfig
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.library.NameParser
import com.mhmmtbg.nastv.player.DeviceCaps
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
private fun Check(ok: Boolean) {
    val p = pal
    Glyph(if (ok) Ico.CircleCheck else Ico.Circle, if (ok) p.success else p.label3, 20.dp)
}

@Composable
fun SettingsScreen(nav: NavHostController) {
    val p = pal
    val context = LocalContext.current
    val store = Services.settings
    val s by store.flow.collectAsState()
    val scan by Services.repo.scanState.collectAsState()
    val sync by Services.repo.syncState.collectAsState()
    val lib by Services.repo.library.collectAsState()
    val shown by Services.repo.shown.collectAsState()
    var scale by remember(s.subScale) { mutableFloatStateOf(s.subScale) }
    val caps = remember { DeviceCaps.get(context) }
    val hiddenCount = (lib.movies.size - shown.movies.size) + (lib.shows.size - shown.shows.size)

    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState())) {
        LargeTitle("Ayarlar")
        Spacer(Modifier.height(12.dp))

        Group(
            "NAS",
            footer = when {
                !s.configured -> null
                sync.error != null -> sync.error
                sync.onNas -> "Kütüphane, izleme durumu ve ayarlar NAS'taki .nastv klasöründe tutuluyor; tüm cihazların aynı veriyi görür. Son eşitleme: " +
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sync.lastSync)) + "."
                else -> "Uygulama her açıldığında NAS ile eşitlenir ve yeni eklenenleri tarar."
            },
        ) {
            if (s.configured) {
                ListRow(
                    s.hostName.ifBlank { s.host }, icon = Ico.Server,
                    subtitle = "${s.host}${s.displayPath}" + if (s.user.isNotBlank()) " · ${s.user}" else " · misafir",
                    chevron = true,
                ) { nav.navigate("setup") }
            } else {
                ListRow("NAS'ını bağla", icon = Ico.Wifi, titleColor = p.accent, chevron = true) { nav.navigate("setup") }
            }
        }
        Spacer(Modifier.height(28.dp))

        if (scan.running || scan.error != null) {
            ScanCard(scan)
            Spacer(Modifier.height(12.dp))
        }
        val eps = shown.shows.sumOf { it.episodes.size }
        Group("Kütüphane", footer = "${shown.movies.size} film, ${shown.shows.size} dizi, $eps bölüm gösteriliyor.") {
            val active = s.configured && !scan.running
            ListRow("Şimdi tara", icon = Ico.Refresh, titleColor = if (active) p.label else p.label3) {
                if (active) Services.repo.startScan(false)
            }
            RowDivider(52.dp)
            ListRow("Tüm bilgileri yeniden indir", icon = Ico.Sparkle, titleColor = if (active) p.label else p.label3) {
                if (active) Services.repo.startScan(true)
            }
            RowDivider(52.dp)
            ListRow(
                "Taranacak klasörler", icon = Ico.Folder,
                value = if (s.excludedDirs.isEmpty()) "Hepsi" else "${s.excludedDirs.size} kapalı",
                chevron = true,
            ) { nav.navigate("folders") }
            RowDivider(52.dp)
            ListRow(
                "Kişisel videoları gizle", icon = Ico.Person,
                subtitle = "Telefon/kamera kayıtları (VID_, IMG_, PXL_ …)",
                trailing = { IosSwitch(s.hidePersonal) { v -> store.update { it.copy(hidePersonal = v) } } },
            )
            RowDivider(52.dp)
            ListRow(
                "Tanınmayanları gizle", icon = Ico.Info,
                subtitle = "Film/dizi olarak eşleşmeyen videolar",
                trailing = { IosSwitch(s.hideUnmatched) { v -> store.update { it.copy(hideUnmatched = v) } } },
            )
            RowDivider(52.dp)
            ListRow("Gizlenenler", icon = Ico.Circle, value = hiddenCount.toString(), chevron = true) { nav.navigate("hidden") }
        }
        Spacer(Modifier.height(28.dp))

        Group(
            "Altyazı",
            footer = "Türkçe altyazılar OpenSubtitles ve Podnapisi'den hesap gerekmeden gelir. Oynatırken saat simgesinden zamanlamayı ayarlayabilirsin; ayar o video için hatırlanır.",
        ) {
            ListRow(
                "Otomatik Türkçe altyazı", icon = Ico.Captions,
                trailing = { IosSwitch(s.autoSubs) { v -> store.update { it.copy(autoSubs = v) } } },
            )
            RowDivider(52.dp)
            ListRow(
                "NAS'a da kaydet", icon = Ico.Folder,
                subtitle = "Video yanına .tr.srt olarak",
                trailing = { IosSwitch(s.saveSubsToNas) { v -> store.update { it.copy(saveSubsToNas = v) } } },
            )
            RowDivider(52.dp)
            Column(Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)) {
                Txt("Yazı boyutu · %${(scale * 100).toInt()}", Type.body)
                Slider(
                    value = scale, onValueChange = { scale = it },
                    onValueChangeFinished = { store.update { it.copy(subScale = scale) } },
                    valueRange = 0.6f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = p.label, activeTrackColor = p.accent, inactiveTrackColor = p.fill2),
                )
            }
        }
        Spacer(Modifier.height(28.dp))

        Group(
            "Bu cihaz",
            footer = "Dolby Vision çözücüsü olmayan cihazlarda Dolby Vision filmler HDR10 katmanıyla oynatılır. Atmos sesi, destekleyen kulaklık/hoparlöre ya da TV'ye bağlıyken aktarılır; aksi halde çok kanallı olarak çözülür.",
        ) {
            ListRow("Dolby Vision", trailing = { Check(caps.dvDecoder) })
            RowDivider()
            ListRow("HDR10", trailing = { Check(caps.displayHdr10 || caps.displayDv) })
            RowDivider()
            ListRow("HDR10+", trailing = { Check(caps.displayHdr10Plus) })
            RowDivider()
            ListRow("HLG", trailing = { Check(caps.displayHlg) })
            RowDivider()
            ListRow("Dolby Atmos (E-AC-3 JOC)", trailing = { Check(caps.atmosDecoder) })
            RowDivider()
            ListRow("Dolby TrueHD · DTS", subtitle = "Gerekirse yazılımla çözülür", trailing = { Check(true) })
        }
        Spacer(Modifier.height(28.dp))

        Group("Hakkında", footer = "Bilgiler Cinemeta, IMDb ve Vikipedi'den alınır.") {
            ListRow("Sürüm", value = BuildConfig.VERSION_NAME)
        }
        Spacer(Modifier.height(32.dp))
    }
}

/** Taranacak klasörleri seçme. */
@Composable
fun FoldersScreen(nav: NavHostController) {
    val p = pal
    val store = Services.settings
    val s by store.flow.collectAsState()
    val scan by Services.repo.scanState.collectAsState()
    val base = s.basePath.trim('/')
    var dir by rememberSaveable { mutableStateOf(base) }
    var changed by remember { mutableStateOf(false) }
    // NAS'taki gerçek klasörler (kapatılanlar da listede kalır, yeniden açılabilir)
    val listing by androidx.compose.runtime.produceState<List<String>?>(null, dir) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                Services.smb.list(dir).filter { it.isDir && !com.mhmmtbg.nastv.library.NameParser.skipDir(it.name) }
                    .map { if (dir.isEmpty()) it.name else "$dir/${it.name}" }.sortedBy { it.lowercase() }
            }.getOrDefault(emptyList())
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        SubHeader("Taranacak klasörler") { if (dir != base) dir = dir.substringBeforeLast('/', base).ifEmpty { base } else nav.popBackStack() }
        LazyColumn {
            item {
                Txt(
                    "Açık klasörler taranır, kapalılar taranmaz ve kütüphanede görünmez. Alt klasörlere girmek için klasöre dokun.",
                    Type.footnote, p.label2, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                )
            }
            item {
                val rel = if (base.isEmpty()) dir else dir.removePrefix(base).trim('/')
                Txt(
                    "/" + listOf(base, rel).filter { it.isNotEmpty() }.joinToString("/"),
                    Type.footnote, p.label3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
                )
            }
            item {
                Group {
                    val l = listing
                    when {
                        l == null -> Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spinner(size = 16.dp); Spacer(Modifier.width(10.dp)); Txt("Klasörler okunuyor…", Type.body, p.label2)
                        }
                        l.isEmpty() -> ListRow("Alt klasör yok", titleColor = p.label2)
                        else -> l.forEachIndexed { i, path ->
                            if (i > 0) RowDivider(52.dp)
                            val parentOff = s.excludedDirs.any { path.startsWith("$it/") }
                            val on = !s.isExcluded(path)
                            ListRow(
                                path.substringAfterLast('/'),
                                icon = Ico.Folder, iconTint = if (on) p.accent else p.label3,
                                titleColor = if (on) p.label else p.label3,
                                trailing = {
                                    if (!parentOff) IosSwitch(on) { v ->
                                        changed = true
                                        store.update { st ->
                                            st.copy(excludedDirs = if (v) st.excludedDirs.filter { it != path } else (st.excludedDirs + path).distinct())
                                        }
                                    }
                                },
                                onClick = { if (on) dir = path },
                            )
                        }
                    }
                }
            }
            if (dir == base && (listing?.size ?: 0) > 1) item {
                Spacer(Modifier.height(12.dp))
                Group {
                    ListRow("Hepsini aç", icon = Ico.CircleCheck) {
                        changed = true
                        store.update { st -> st.copy(excludedDirs = emptyList()) }
                    }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Group(footer = if (changed) "Kapattıkların hemen gizlendi; yeni açtıkların için taramayı başlat." else null) {
                    ListRow(
                        if (scan.running) "Taranıyor…" else "Şimdi tara", icon = Ico.Refresh,
                        titleColor = if (scan.running) p.label3 else p.accent,
                    ) { if (!scan.running) Services.repo.startScan(false) }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/** Gizlenen videolar: kişisel, tanınmayan, hariç klasör. Elle eşleştirilebilir. */
@Composable
fun HiddenScreen(nav: NavHostController) {
    val p = pal
    val scope = rememberCoroutineScope()
    val s by Services.settings.flow.collectAsState()
    val lib by Services.repo.library.collectAsState()
    val (movies, shows) = remember(lib, s) { Services.repo.hiddenItems(lib, s) }
    var match by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        SubHeader("Gizlenenler") { nav.popBackStack() }
        LazyColumn {
            item {
                Txt(
                    "Bir filmi ya da diziyi kütüphaneye almak için dokunup doğru eşleşmeyi seç.",
                    Type.footnote, p.label2, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                )
            }
            if (movies.isEmpty() && shows.isEmpty()) item {
                EmptyState("Gizlenen bir şey yok", "Tüm videolar kütüphanede görünüyor.", Ico.CircleCheck)
            }
            itemsIndexed(movies, key = { _, m -> m.id }) { i, m ->
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (i == 0) Txt("VİDEOLAR", Type.footnote, p.label2, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 7.dp))
                    val reason = when {
                        s.isExcluded(m.path) -> "Hariç klasörde"
                        NameParser.isPersonal(m.fileName) -> "Kişisel video"
                        else -> "Tanınmadı"
                    }
                    Row(
                        Modifier.fillMaxWidth().background(p.group, R12).tap { match = Triple(m.id, m.parsedTitle, true) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(40.dp).aspectRatio(2f / 3f)) { Artwork(m.poster, "", Modifier.fillMaxSize(), R6) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Txt(m.fileName, Type.subhead, maxLines = 2)
                            Txt("$reason · ${m.path.substringBeforeLast('/')}", Type.caption, p.label2, maxLines = 1)
                        }
                        Glyph(Ico.Pencil, p.label3, 18.dp)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            itemsIndexed(shows, key = { _, sh -> sh.id }) { i, sh ->
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (i == 0) Txt("DİZİLER", Type.footnote, p.label2, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 7.dp))
                    Row(
                        Modifier.fillMaxWidth().background(p.group, R12).tap { match = Triple(sh.id, sh.parsedTitle, false) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Txt(sh.parsedTitle, Type.subhead, maxLines = 1)
                            Txt("${sh.episodes.size} bölüm · Tanınmadı", Type.caption, p.label2)
                        }
                        Glyph(Ico.Pencil, p.label3, 18.dp)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    match?.let { (id, title, isMovie) ->
        RematchSheet(if (isMovie) "movie" else "series", title, onDismiss = { match = null }) { imdb ->
            scope.launch {
                if (isMovie) Services.repo.rematchMovie(id, imdb) else Services.repo.rematchShow(id, imdb)
            }
        }
    }
}

@Composable
fun SubHeader(title: String, onBack: () -> Unit) {
    val p = pal
    Box(Modifier.fillMaxWidth().statusBarsPadding().height(52.dp)) {
        Row(
            Modifier.align(Alignment.CenterStart).tap(onClick = onBack).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(Ico.Back, p.accent, 20.dp)
            Txt("Ayarlar", Type.body, p.accent)
        }
        Txt(title, Type.headline, modifier = Modifier.align(Alignment.Center))
    }
}
