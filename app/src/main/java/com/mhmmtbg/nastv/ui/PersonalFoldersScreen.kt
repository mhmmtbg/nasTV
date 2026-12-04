package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.smb.SmbLogin
import com.mhmmtbg.nastv.smb.SmbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Kişisel fotoğraf/video klasörlerini seçme (NAS'taki herhangi bir paylaşımdan). */
@Composable
fun PersonalFoldersScreen(nav: NavHostController) {
    val p = pal
    val scope = rememberCoroutineScope()
    val s by Services.settings.flow.collectAsState()
    var browsing by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<String?>(null) }
    val path = remember { mutableStateListOf<String>() }
    val entries = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var changed by remember { mutableStateOf(false) }

    fun load() {
        busy = true; error = null
        scope.launch {
            val login = SmbLogin.of(Services.settings.current)
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val sh = share
                    if (sh == null) Services.smb.listShares(login) else Services.smb.listDirs(login, sh, path.joinToString("/"))
                }
            }
            r.onSuccess { entries.clear(); entries += it }.onFailure { error = SmbManager.friendly(it) }
            busy = false
        }
    }
    LaunchedEffect(browsing) { if (browsing) { share = null; path.clear(); load() } }

    fun back() {
        when {
            !browsing -> nav.popBackStack()
            path.isNotEmpty() -> { path.removeAt(path.lastIndex); load() }
            share != null -> { share = null; load() }
            else -> browsing = false
        }
    }
    androidx.activity.compose.BackHandler { back() }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        SubHeader(if (browsing) "Klasör seç" else "Kişisel klasörler") { back() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (!browsing) {
                Txt(
                    "Fotoğraf ve videoların bu klasörlerden (alt klasörler dahil) toplanır ve yalnızca Kişisel bölümünde görünür; film ve dizi listelerine karışmaz.",
                    Type.footnote, p.label2, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                )
                Group {
                    s.personalRoots.forEachIndexed { i, root ->
                        if (i > 0) RowDivider(52.dp)
                        ListRow(
                            root.substringAfterLast('/').ifBlank { root }, icon = Ico.Folder,
                            subtitle = "/$root",
                            trailing = {
                                RoundIconButton(Ico.Close, size = 30.dp, tint = p.label2) {
                                    Services.settings.update { st -> st.copy(personalRoots = st.personalRoots - root) }
                                    changed = true
                                }
                            },
                        )
                    }
                    if (s.personalRoots.isNotEmpty()) RowDivider(52.dp)
                    ListRow("Klasör ekle", icon = Ico.Plus, titleColor = p.accent) { browsing = true }
                }
                if (changed) {
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        Pill("Şimdi tara", icon = Ico.Refresh, modifier = Modifier.fillMaxWidth()) {
                            Services.repo.startScan(false)
                            nav.popBackStack()
                        }
                    }
                }
            } else {
                Txt(
                    "/" + (listOfNotNull(share) + path).joinToString("/"),
                    Type.footnote.copy(fontFamily = Serif), p.label2,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp), maxLines = 2,
                )
                Group(if (share == null) "Paylaşımlar" else null) {
                    if (busy) ListRow("Yükleniyor…", titleColor = p.label2, trailing = { Spinner(size = 18.dp) })
                    else if (entries.isEmpty()) ListRow("Alt klasör yok", titleColor = p.label2, icon = Ico.Info, iconTint = p.label3)
                    if (!busy) entries.forEachIndexed { i, name ->
                        if (i > 0) RowDivider(52.dp)
                        ListRow(name, icon = if (share == null) Ico.Server else Ico.Folder, chevron = true) {
                            if (share == null) share = name else path += name
                            load()
                        }
                    }
                }
                error?.let { Txt(it, Type.subhead, p.danger, modifier = Modifier.padding(horizontal = 32.dp, vertical = 10.dp)) }
            }
        }
        if (browsing && share != null) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Pill("Bu klasörü ekle", icon = Ico.Check, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                    val root = (listOfNotNull(share) + path).joinToString("/")
                    Services.settings.update { st -> st.copy(personalRoots = (st.personalRoots + root).distinct()) }
                    changed = true
                    browsing = false
                }
            }
        }
    }
}
