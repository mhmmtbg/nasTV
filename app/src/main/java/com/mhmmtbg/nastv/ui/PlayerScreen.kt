package com.mhmmtbg.nastv.ui

import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.player.PlayerFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

private data class TrackOpt(val group: Tracks.Group, val index: Int, val label: String, val selected: Boolean)

private fun langName(code: String?): String? {
    if (code.isNullOrBlank() || code == "und") return null
    return when (code.lowercase()) {
        "tr", "tur" -> "Türkçe"
        "en", "eng" -> "İngilizce"
        else -> runCatching { Locale.forLanguageTag(code).getDisplayLanguage(Locale.forLanguageTag("tr")) }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: code
    }
}

private fun describe(f: Format, type: Int): String {
    val parts = ArrayList<String>()
    f.label?.takeIf { it.isNotBlank() }?.let { parts += it }
    langName(f.language)?.let { if (parts.none { p -> p.equals(it, true) }) parts += it }
    if (type == C.TRACK_TYPE_AUDIO) {
        val codec = f.sampleMimeType?.substringAfter('/')?.uppercase()
        if (codec != null) parts += codec
        if (f.channelCount > 0) parts += when (f.channelCount) {
            1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> "${f.channelCount} kanal"
        }
    }
    return parts.joinToString(" · ").ifBlank { "Parça" }
}

private fun tracksOf(player: Player, type: Int): List<TrackOpt> =
    player.currentTracks.groups.filter { it.type == type }.flatMap { g ->
        (0 until g.length).filter { g.isTrackSupported(it) }.map { i ->
            TrackOpt(g, i, describe(g.getTrackFormat(i), type), g.isTrackSelected(i))
        }
    }

private fun hasTurkishText(player: Player): Boolean =
    player.currentTracks.groups.any { g ->
        g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { i ->
            val l = g.getTrackFormat(i).language?.lowercase()
            l == "tr" || l == "tur"
        }
    }

@Composable
fun PlayerScreen(initialId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val repo = Services.repo
    val scope = rememberCoroutineScope()
    val settings by Services.settings.flow.collectAsState()

    var currentId by rememberSaveable { mutableStateOf(initialId) }
    val playable: Playable? = remember(currentId) { repo.findPlayable(currentId) }
    val exo: ExoPlayer = remember { PlayerFactory.create(context) }

    var controlsVisible by remember { mutableStateOf(true) }
    var showTracks by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var resumeFrom by remember { mutableStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }
    val idState = rememberUpdatedState(currentId)

    fun saveNow() {
        val d = exo.duration
        if (d > 0 && d != C.TIME_UNSET) repo.saveProgress(idState.value, exo.currentPosition, d)
    }

    // Tam ekran, yatay, ekran açık
    DisposableEffect(Unit) {
        val window = activity?.window
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ctrl = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            saveNow()
            exo.release()
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    suspend fun reloadKeepingPosition() {
        val p = repo.findPlayable(idState.value) ?: return
        val pos = exo.currentPosition
        val play = exo.playWhenReady
        val subs = Services.subs.prepareAll(p)
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        exo.setMediaItem(PlayerFactory.mediaItem(p, subs), pos)
        exo.prepare()
        exo.playWhenReady = play
    }

    // Dosyayı yükle + otomatik Türkçe altyazı
    LaunchedEffect(currentId) {
        val p = playable ?: return@LaunchedEffect
        val prog = repo.progress.value[p.id]
        val start = if (prog != null && prog.inProgress) prog.position else 0L
        resumeFrom = start
        val subs = Services.subs.prepareAll(p)
        exo.setMediaItem(PlayerFactory.mediaItem(p, subs), start)
        exo.prepare()
        exo.playWhenReady = true

        if (settings.autoSubs && subs.none { it.lang == "tr" } && Services.subs.anyProviderEnabled()) {
            var waited = 0
            while (exo.playbackState != Player.STATE_READY && waited < 30_000) {
                delay(300); waited += 300
            }
            if (!hasTurkishText(exo)) {
                message = "Türkçe altyazı aranıyor…"
                val res = runCatching { Services.subs.autoFetch(p) }.getOrNull()
                if (res != null) {
                    reloadKeepingPosition()
                    message = "Türkçe altyazı yüklendi (${res.provider})"
                } else {
                    message = "Türkçe altyazı bulunamadı"
                }
            }
        }
    }

    // İlerlemeyi düzenli kaydet
    LaunchedEffect(currentId) {
        while (isActive) {
            delay(5_000)
            if (exo.isPlaying) saveNow()
        }
    }

    LaunchedEffect(message) {
        if (message != null) {
            delay(4_500)
            message = null
        }
    }
    LaunchedEffect(resumeFrom) {
        if (resumeFrom > 0) {
            delay(9_000)
            resumeFrom = 0
        }
    }

    val onEnded = rememberUpdatedState {
        val d = exo.duration
        if (d > 0) repo.saveProgress(idState.value, d, d)
        val next = repo.nextEpisode(idState.value)
        if (next != null) currentId = next.id else onBack()
    }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onEnded.value()
            }

            override fun onPlayerError(error: PlaybackException) {
                message = "Oynatma hatası: ${error.errorCodeName}" + (error.cause?.message?.let { " – $it" } ?: "")
            }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exo
                    useController = true
                    setShowSubtitleButton(false)
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    controllerShowTimeoutMs = 3500
                    setBackgroundColor(android.graphics.Color.BLACK)
                    keepScreenOn = true
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { v -> controlsVisible = v == View.VISIBLE }
                    )
                    subtitleView?.setStyle(
                        CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null,
                        )
                    )
                }
            },
            update = { v ->
                v.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * settings.subScale)
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (controlsVisible) {
            Row(
                Modifier.fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(playable?.title ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    playable?.subtitle?.let {
                        Text(it, color = Color(0xFFBBBBBB), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(onClick = { showTracks = true }) { Text("Altyazı / Ses", color = Color.White) }
                if (playable?.isEpisode == true && repo.nextEpisode(currentId) != null) {
                    TextButton(onClick = {
                        saveNow()
                        repo.nextEpisode(currentId)?.let { currentId = it.id }
                    }) { Text("Sonraki bölüm", color = Accent) }
                }
            }
        }

        if (resumeFrom > 0) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 72.dp)
                    .background(Color(0xCC000000), CardShape).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${fmtTime(resumeFrom)} noktasından devam ediliyor", color = Color.White, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { exo.seekTo(0); resumeFrom = 0 }) { Text("Baştan başla", color = Accent) }
            }
        }

        message?.let {
            Text(
                it, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp)
                    .background(Color(0xCC000000), CardShape).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        if (playable == null) {
            Text("Dosya kütüphanede bulunamadı", color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
    }

    if (showTracks) {
        TrackDialog(
            player = exo,
            onDismiss = { showTracks = false },
            onSearch = { showTracks = false; showSearch = true },
        )
    }
    if (showSearch) {
        val p = repo.findPlayable(currentId)
        if (p != null) {
            SubtitleSearchDialog(p, onDismiss = { showSearch = false }) {
                scope.launch {
                    reloadKeepingPosition()
                    message = "Altyazı yüklendi"
                }
            }
        }
    }
}

@Composable
private fun TrackDialog(player: Player, onDismiss: () -> Unit, onSearch: () -> Unit) {
    val text = remember { tracksOf(player, C.TRACK_TYPE_TEXT) }
    val audio = remember { tracksOf(player, C.TRACK_TYPE_AUDIO) }
    val textDisabled = remember { player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || text.none { it.selected } }

    fun select(type: Int, opt: TrackOpt) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.index))
            .build()
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        title = { Text("Altyazı ve ses") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item { Text("Altyazı", color = Accent, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 6.dp)) }
                item {
                    OptionRow("Kapalı", textDisabled) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                        onDismiss()
                    }
                }
                items(text) { o -> OptionRow(o.label, o.selected && !textDisabled) { select(C.TRACK_TYPE_TEXT, o) } }
                item {
                    TextButton(onClick = onSearch) { Text("İnternetten Türkçe altyazı ara…", color = Accent) }
                }
                item { HorizontalDivider(color = Surface2) }
                item { Text("Ses", color = Accent, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 6.dp)) }
                if (audio.isEmpty()) item { Text("Ses parçası yok", color = Muted) }
                items(audio) { o -> OptionRow(o.label, o.selected) { select(C.TRACK_TYPE_AUDIO, o) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp)) {
            if (selected) Icon(Icons.Filled.Check, null, tint = Accent)
        }
        Text(label, color = if (selected) Color.White else Color(0xFFCCCCCC))
    }
}
