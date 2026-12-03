package com.mhmmtbg.nastv.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mhmmtbg.nastv.BuildConfig
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Accent,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Muted)
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    password: Boolean = false,
    placeholder: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (password) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(title: String, desc: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (desc != null) Hint(desc)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.Black),
        )
    }
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = Services.settings
    val current by store.flow.collectAsState()
    val scan by Services.repo.scanState.collectAsState()
    val lib by Services.repo.library.collectAsState()

    var d by remember { mutableStateOf(current) }
    var smbUrl by remember { mutableStateOf(current.smbUrl) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    fun merged(): AppSettings {
        val (h, s, b) = AppSettings.parseSmbUrl(smbUrl)
        return d.copy(host = h, share = s, basePath = b)
    }

    fun save(): AppSettings {
        val m = merged()
        store.save(m)
        d = store.current
        smbUrl = store.current.smbUrl
        return m
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Ayarlar") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle("NAS bağlantısı (SMB)")
            Field("NAS yolu", smbUrl, { smbUrl = it }, placeholder = "smb://192.168.1.20/paylasim/plex")
            Hint("Biçim: smb://IP/paylaşım-adı/klasör. Örn. Synology'de 'video' paylaşımı içindeki plex klasörü için smb://192.168.1.20/video/plex")
            Field("Kullanıcı adı", d.user, { d = d.copy(user = it) }, placeholder = "boş bırakılırsa misafir")
            Field("Şifre", d.pass, { d = d.copy(pass = it) }, password = true)
            Field("Etki alanı (isteğe bağlı)", d.domain, { d = d.copy(domain = it) }, placeholder = "WORKGROUP")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !testing,
                    onClick = {
                        testing = true
                        testResult = "Bağlanılıyor…"
                        val s = merged()
                        scope.launch {
                            testResult = withContext(Dispatchers.IO) {
                                runCatching { Services.smb.test(s) }.fold(
                                    { list ->
                                        val dirs = list.filter { it.isDir }.map { it.name }
                                        "✓ Bağlandı. ${list.size} öğe" +
                                            if (dirs.isNotEmpty()) ": " + dirs.take(8).joinToString(", ") else ""
                                    },
                                    { "✗ Bağlanamadı: ${it.message ?: it.javaClass.simpleName}" },
                                )
                            }
                            testing = false
                        }
                    },
                ) { Text("Bağlantıyı test et") }
            }
            testResult?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("✗")) Color(0xFFFF8A80) else Muted)
            }

            HorizontalDivider(color = Surface2)
            SectionTitle("Film/dizi bilgileri (TMDB)")
            Field("TMDB API anahtarı veya okuma jetonu", d.tmdbKey, { d = d.copy(tmdbKey = it) }, password = true)
            Hint("Ücretsiz: themoviedb.org → hesap → Ayarlar → API. 'API Key' ya da 'API Read Access Token' yapıştırılabilir. Afiş, özet, oyuncular ve bölüm adları Türkçe çekilir.")

            HorizontalDivider(color = Surface2)
            SectionTitle("Türkçe altyazı")
            SwitchRow("Otomatik Türkçe altyazı", "Oynatırken Türkçe altyazı yoksa en uygununu bulup yükler", d.autoSubs) { d = d.copy(autoSubs = it) }
            SwitchRow("Altyazıyı NAS'a da kaydet", "Video yanına .tr.srt olarak yazar (Plex de görür)", d.saveSubsToNas) { d = d.copy(saveSubsToNas = it) }
            SwitchRow("Podnapisi.net", "Anahtar gerektirmez", d.podnapisi) { d = d.copy(podnapisi = it) }
            Field("OpenSubtitles API anahtarı", d.osApiKey, { d = d.copy(osApiKey = it) }, password = true)
            Field("OpenSubtitles kullanıcı adı (isteğe bağlı)", d.osUser, { d = d.copy(osUser = it) })
            Field("OpenSubtitles şifre (isteğe bağlı)", d.osPass, { d = d.copy(osPass = it) }, password = true)
            Hint("opensubtitles.com → Profil → API Consumers bölümünden ücretsiz anahtar alınır. Giriş bilgileri günlük indirme hakkını artırır. Dosya imzasıyla birebir eşleşen altyazıyı bulur.")
            Field("SubDL API anahtarı", d.subdlKey, { d = d.copy(subdlKey = it) }, password = true)
            Hint("subdl.com → Panel → API bölümünden ücretsiz alınır.")
            Text("Altyazı boyutu: ${(d.subScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = d.subScale, onValueChange = { d = d.copy(subScale = it) }, valueRange = 0.6f..2.0f,
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
            )

            HorizontalDivider(color = Surface2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        save()
                        Toast.makeText(context, "Kaydedildi", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Surface2, contentColor = Color.White),
                ) { Text("Kaydet") }
                Button(
                    enabled = !scan.running,
                    onClick = {
                        save()
                        Services.repo.startScan(false)
                        Toast.makeText(context, "Tarama başladı", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                ) { Text("Kaydet ve tara") }
            }
            OutlinedButton(
                enabled = !scan.running,
                onClick = { save(); Services.repo.startScan(true) },
            ) { Text("Tüm bilgileri yeniden indir") }
            ScanBanner(scan)

            SectionTitle("Kütüphane")
            val eps = lib.shows.sumOf { it.episodes.size }
            Hint("${lib.movies.size} film, ${lib.shows.size} dizi, $eps bölüm")
            if (lib.lastScan > 0) {
                Hint("Son tarama: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lib.lastScan)))
            }
            Hint("Sürüm ${BuildConfig.VERSION_NAME}")
            Spacer(Modifier.height(24.dp))
        }
    }
}
