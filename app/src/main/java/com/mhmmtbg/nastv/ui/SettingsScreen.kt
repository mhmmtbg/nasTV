package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.BuildConfig
import com.mhmmtbg.nastv.Services
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(nav: NavHostController) {
    val p = pal
    val store = Services.settings
    val s by store.flow.collectAsState()
    val scan by Services.repo.scanState.collectAsState()
    val lib by Services.repo.library.collectAsState()
    var scale by remember(s.subScale) { mutableFloatStateOf(s.subScale) }

    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState())) {
        LargeTitle("Ayarlar")
        Spacer(Modifier.height(12.dp))

        Group("NAS") {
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
        val eps = lib.shows.sumOf { it.episodes.size }
        val last = if (lib.lastScan > 0) " Son tarama: " +
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lib.lastScan)) + "." else ""
        Group("Kütüphane", footer = "${lib.movies.size} film, ${lib.shows.size} dizi, $eps bölüm.$last") {
            ListRow(
                "Şimdi tara", icon = Ico.Refresh,
                titleColor = if (s.configured && !scan.running) p.label else p.label3,
                subtitle = "Yeni eklenen dosyaları bulur",
            ) { if (s.configured && !scan.running) Services.repo.startScan(false) }
            RowDivider(52.dp)
            ListRow(
                "Tüm bilgileri yeniden indir", icon = Ico.Sparkle,
                titleColor = if (s.configured && !scan.running) p.label else p.label3,
                subtitle = "Afiş, özet ve bölüm adlarını tazeler",
            ) { if (s.configured && !scan.running) Services.repo.startScan(true) }
        }
        Spacer(Modifier.height(28.dp))

        Group(
            "Altyazı",
            footer = "Türkçe altyazılar OpenSubtitles ve Podnapisi'den hesap gerekmeden indirilir. Windows-1254 gibi eski kodlamalar otomatik düzeltilir.",
        ) {
            ListRow(
                "Otomatik Türkçe altyazı", icon = Ico.Captions,
                subtitle = "Türkçe altyazı yoksa oynatırken bulur",
                trailing = { IosSwitch(s.autoSubs) { v -> store.update { it.copy(autoSubs = v) } } },
            )
            RowDivider(52.dp)
            ListRow(
                "NAS'a da kaydet", icon = Ico.Folder,
                subtitle = "Video yanına .tr.srt olarak yazar",
                trailing = { IosSwitch(s.saveSubsToNas) { v -> store.update { it.copy(saveSubsToNas = v) } } },
            )
            RowDivider(52.dp)
            Column(Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)) {
                Txt("Yazı boyutu · %${(scale * 100).toInt()}", Type.body)
                Slider(
                    value = scale, onValueChange = { scale = it },
                    onValueChangeFinished = { store.update { it.copy(subScale = scale) } },
                    valueRange = 0.6f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = p.label, activeTrackColor = p.accent, inactiveTrackColor = p.fill2,
                        activeTickColor = p.accent, inactiveTickColor = p.fill2,
                    ),
                )
            }
        }
        Spacer(Modifier.height(28.dp))

        Group("Hakkında", footer = "Film ve dizi bilgileri Cinemeta, IMDb ve Vikipedi'den alınır.") {
            ListRow("Sürüm", value = BuildConfig.VERSION_NAME)
        }
        Spacer(Modifier.height(32.dp))
    }
}
