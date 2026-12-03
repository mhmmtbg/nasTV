package com.mhmmtbg.nastv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.smb.NasDevice
import com.mhmmtbg.nastv.smb.NetDiscovery
import com.mhmmtbg.nastv.smb.SmbLogin
import com.mhmmtbg.nastv.smb.SmbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Step { Discover, Login, Share, Folder }

@Composable
fun SetupScreen(nav: NavHostController) {
    val p = pal
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur = Services.settings.current

    var step by remember { mutableStateOf(Step.Discover) }
    val devices = remember { mutableStateListOf<NasDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scanKey by remember { mutableIntStateOf(0) }

    var host by remember { mutableStateOf(cur.host) }
    var hostName by remember { mutableStateOf(cur.hostName) }
    var manual by remember { mutableStateOf("") }
    var user by remember { mutableStateOf(cur.user) }
    var pass by remember { mutableStateOf(cur.pass) }
    var guest by remember { mutableStateOf(false) }

    val shares = remember { mutableStateListOf<String>() }
    var share by remember { mutableStateOf(cur.share) }
    val path = remember { mutableStateListOf<String>() }
    val dirs = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun login() = SmbLogin(host, if (guest) "" else user, if (guest) "" else pass)

    LaunchedEffect(scanKey) {
        scanning = true; scanError = null; devices.clear()
        try {
            NetDiscovery.scan(ctx, Services.smb).collect { d ->
                if (devices.none { it.ip == d.ip }) devices += d
            }
        } catch (e: Exception) {
            scanError = e.message
        }
        scanning = false
    }

    fun loadDirs() {
        busy = true; error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Services.smb.listDirs(login(), share, path.joinToString("/")) } }
            r.onSuccess { dirs.clear(); dirs += it }.onFailure { error = SmbManager.friendly(it) }
            busy = false
        }
    }

    fun connect() {
        busy = true; error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Services.smb.listShares(login()) } }
            busy = false
            r.onSuccess {
                shares.clear(); shares += it
                if (it.isEmpty()) error = "Bu cihazda görünür paylaşım yok." else step = Step.Share
            }.onFailure { error = SmbManager.friendly(it) }
        }
    }

    fun pickDevice(ip: String, name: String?) {
        host = ip; hostName = name ?: ""
        error = null
        if (cur.host != ip) { user = ""; pass = "" }
        step = Step.Login
    }

    fun back() {
        error = null
        when (step) {
            Step.Discover -> nav.popBackStack()
            Step.Login -> step = Step.Discover
            Step.Share -> step = Step.Login
            Step.Folder -> if (path.isNotEmpty()) { path.removeAt(path.lastIndex); loadDirs() } else step = Step.Share
        }
    }
    BackHandler { back() }

    fun finish() {
        val changed = cur.host != host || cur.share != share || cur.basePath != path.joinToString("/")
        Services.repo.onConnectionChanged(changed)
        Services.settings.save(
            cur.copy(
                host = host, hostName = hostName, share = share, basePath = path.joinToString("/"),
                user = if (guest) "" else user, pass = if (guest) "" else pass, domain = "",
            )
        )
        Services.repo.startScan(false)
        nav.navigate("home") { popUpTo("home") { inclusive = true } }
    }

    Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding()) {
        // Üst çubuk
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.tap { back() }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(Ico.Back, p.accent, 20.dp)
                Txt(if (step == Step.Discover) "Kapat" else "Geri", Type.body, p.accent)
            }
            Spacer(Modifier.weight(1f))
            Txt("${step.ordinal + 1} / 4", Type.footnote, p.label3, modifier = Modifier.padding(end = 12.dp))
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding(),
        ) {
            val (title, text) = when (step) {
                Step.Discover -> "NAS'ını bulalım" to "Telefonunla aynı Wi-Fi ağında dosya paylaşımı açık cihazları arıyorum."
                Step.Login -> (hostName.ifBlank { host }) to "NAS'ta oturum açtığın kullanıcı adı ve şifreyi gir. Bilgiler yalnızca bu telefonda saklanır."
                Step.Share -> "Paylaşımı seç" to "Filmlerinin bulunduğu paylaşılan klasörü seç."
                Step.Folder -> "Klasörü seç" to "Film ve dizilerinin bulunduğu üst klasöre gir (ör. plex) ve onayla. Alt klasörlerin hepsi taranır."
            }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Txt(title, Type.largeTitle)
                Spacer(Modifier.height(8.dp))
                Txt(text, Type.callout, p.label2)
            }
            Spacer(Modifier.height(12.dp))

            when (step) {
                Step.Discover -> {
                    Group(if (devices.isEmpty() && !scanning) null else "Bulunan cihazlar") {
                        devices.forEachIndexed { i, d ->
                            if (i > 0) RowDivider(52.dp)
                            ListRow(d.title, icon = Ico.Server, subtitle = if (d.name != null) d.ip else "SMB", chevron = true) {
                                pickDevice(d.ip, d.name)
                            }
                        }
                        if (scanning) {
                            if (devices.isNotEmpty()) RowDivider(52.dp)
                            ListRow("Aranıyor…", icon = Ico.Wifi, iconTint = p.label3, titleColor = p.label2, trailing = { Spinner(size = 18.dp) })
                        } else if (devices.isEmpty()) {
                            ListRow(
                                "Cihaz bulunamadı", icon = Ico.Info, iconTint = p.label3,
                                subtitle = scanError ?: "NAS açık ve aynı ağda mı? Aşağıdan IP adresini elle de girebilirsin.",
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        Pill("Yeniden ara", icon = Ico.Refresh, primary = false, enabled = !scanning, modifier = Modifier.fillMaxWidth()) { scanKey++ }
                    }
                    Spacer(Modifier.height(24.dp))
                    Group("Elle ekle", footer = "Örnek: 192.168.1.20 ya da DS920.local") {
                        FieldRow("Adres", manual, { manual = it }, "IP ya da ad", keyboard = KeyboardType.Uri)
                        RowDivider()
                        ListRow("Devam", titleColor = if (manual.isBlank()) p.label3 else p.accent) {
                            val m = manual.trim().removePrefix("smb://").removePrefix("\\\\").trim('/', '\\')
                            if (m.isNotBlank()) pickDevice(m.substringBefore('/'), null)
                        }
                    }
                    if (cur.configured) {
                        Spacer(Modifier.height(24.dp))
                        Group("Kayıtlı bağlantı") {
                            ListRow(cur.hostName.ifBlank { cur.host }, icon = Ico.Server, subtitle = cur.host + cur.displayPath, chevron = true) {
                                pickDevice(cur.host, cur.hostName.ifBlank { null }); user = cur.user; pass = cur.pass
                            }
                        }
                    }
                }

                Step.Login -> {
                    Group {
                        FieldRow("Kullanıcı", if (guest) "" else user, { user = it; guest = false }, "kullanıcı adı")
                        RowDivider()
                        FieldRow("Şifre", if (guest) "" else pass, { pass = it; guest = false }, "şifre", password = true)
                    }
                    Spacer(Modifier.height(20.dp))
                    Group(footer = "Kullanıcı adı olmadan, misafir erişimiyle bağlanır. Çoğu NAS'ta misafir erişimi kapalıdır.") {
                        ListRow("Misafir olarak bağlan", icon = Ico.Person, trailing = { IosSwitch(guest) { guest = it } })
                    }
                    ErrorBox(error)
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        Pill(
                            if (busy) "Bağlanıyor…" else "Bağlan", icon = Ico.Lock, enabled = !busy && (guest || user.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
                        ) { connect() }
                    }
                }

                Step.Share -> {
                    Group("${hostName.ifBlank { host }} paylaşımları") {
                        shares.forEachIndexed { i, s ->
                            if (i > 0) RowDivider(52.dp)
                            ListRow(s, icon = Ico.Folder, chevron = true) {
                                share = s; path.clear(); step = Step.Folder; loadDirs()
                            }
                        }
                    }
                    ErrorBox(error)
                }

                Step.Folder -> {
                    Txt(
                        "/" + (listOf(share) + path).joinToString("/"), Type.footnote.copy(fontFamily = Serif), p.label2,
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp), maxLines = 2,
                    )
                    Group {
                        if (busy) {
                            ListRow("Yükleniyor…", titleColor = p.label2, trailing = { Spinner(size = 18.dp) })
                        } else if (dirs.isEmpty()) {
                            ListRow("Alt klasör yok", titleColor = p.label2, icon = Ico.Info, iconTint = p.label3)
                        }
                        if (!busy) dirs.forEachIndexed { i, d ->
                            if (i > 0) RowDivider(52.dp)
                            ListRow(d, icon = Ico.Folder, chevron = true) { path += d; loadDirs() }
                        }
                    }
                    ErrorBox(error)
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        if (step == Step.Folder) {
            Column(Modifier.fillMaxWidth().background(p.bg).navigationBarsPadding().padding(16.dp)) {
                Pill(
                    "Bu klasörü kullan", icon = Ico.Check, modifier = Modifier.fillMaxWidth(), enabled = !busy && error == null,
                ) { finish() }
            }
        }
    }
}

@Composable
private fun ErrorBox(error: String?) {
    if (error == null) return
    val p = pal
    Spacer(Modifier.height(14.dp))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(p.group, R12).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { Glyph(Ico.Info, p.danger, 22.dp) }
        Spacer(Modifier.width(10.dp))
        Txt(error, Type.subhead, p.label, align = TextAlign.Start)
    }
}
