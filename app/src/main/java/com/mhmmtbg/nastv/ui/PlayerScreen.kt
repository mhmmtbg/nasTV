package com.mhmmtbg.nastv.ui

import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.mhmmtbg.nastv.ui.tv.TvButton
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.ItemPrefs
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.player.Cue
import com.mhmmtbg.nastv.player.FormatBadges
import com.mhmmtbg.nastv.player.PlayerFactory
import com.mhmmtbg.nastv.player.SubtitleCues
import com.mhmmtbg.nastv.subs.PreparedSub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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

private fun codecName(mime: String?): String? = when (mime) {
    "audio/eac3-joc" -> "Dolby Atmos"
    "audio/true-hd" -> "Dolby TrueHD"
    "audio/eac3" -> "Dolby Digital+"
    "audio/ac3" -> "Dolby Digital"
    "audio/vnd.dts.uhd;profile=p2" -> "DTS:X"
    "audio/vnd.dts.hd" -> "DTS-HD"
    "audio/vnd.dts" -> "DTS"
    null -> null
    else -> mime.substringAfter('/').uppercase()
}

private fun describe(f: Format, type: Int): String {
    val parts = ArrayList<String>()
    f.label?.takeIf { it.isNotBlank() }?.let { parts += it }
    langName(f.language)?.let { if (parts.none { p -> p.equals(it, true) }) parts += it }
    if (type == C.TRACK_TYPE_AUDIO) {
        codecName(f.sampleMimeType)?.let { parts += it }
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

private fun fmtDelay(ms: Long): String {
    val s = String.format(Locale.forLanguageTag("tr"), "%.2f", abs(ms) / 1000.0)
    return (if (ms > 0) "+" else if (ms < 0) "−" else "") + s + " sn"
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
    val idState = rememberUpdatedState(currentId)

    // Oynatıcı durumu
    var controls by remember { mutableStateOf(true) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var buffering by remember { mutableStateOf(true) }
    var badges by remember { mutableStateOf<List<String>>(emptyList()) }
    var zoom by remember { mutableStateOf(false) }

    // Katmanlar
    var showTracks by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showSync by remember { mutableStateOf(false) }
    var resumeFrom by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }
    var hud by remember { mutableStateOf<Triple<ImageVector, String, Float?>?>(null) }
    var seekPreview by remember { mutableStateOf<Long?>(null) }
    var tapFlash by remember { mutableStateOf<Pair<Boolean, Long>?>(null) }
    var sliderDrag by remember { mutableStateOf<Float?>(null) }

    // Harici altyazılar (kendi çizimimiz, anında zamanlama)
    var extSubs by remember { mutableStateOf<List<PreparedSub>>(emptyList()) }
    var activeExt by remember { mutableStateOf<PreparedSub?>(null) }
    var cues by remember { mutableStateOf<List<Cue>>(emptyList()) }
    var subText by remember { mutableStateOf<String?>(null) }
    var prefs by remember(currentId) { mutableStateOf(repo.itemPrefs(currentId)) }

    fun touch() { lastTouch = System.currentTimeMillis() }

    val tv = LocalIsTv.current
    val vr = LocalIsVr.current
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }

    fun saveNow() {
        val d = exo.duration
        if (d > 0 && d != C.TIME_UNSET) repo.saveProgress(idState.value, exo.currentPosition, d)
    }

    fun setPrefs(p: ItemPrefs) {
        prefs = p
        repo.setItemPrefs(idState.value, p)
    }

    fun disableEmbeddedText() {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    fun activateExternal(ps: PreparedSub?, remember: Boolean = true) {
        activeExt = ps
        if (ps == null) {
            cues = emptyList(); subText = null
            return
        }
        disableEmbeddedText()
        scope.launch {
            cues = withContext(Dispatchers.IO) { runCatching { SubtitleCues.load(ps.file) }.getOrDefault(emptyList()) }
        }
        if (remember) setPrefs(prefs.copy(subFile = ps.label))
    }

    suspend fun refreshExternal(autoSelect: Boolean) {
        val p = repo.findPlayable(idState.value) ?: return
        val list = Services.subs.prepareAll(p)
        extSubs = list
        if (autoSelect && prefs.subFile != "") {
            val pick = list.firstOrNull { it.label == prefs.subFile } ?: list.firstOrNull { it.lang == "tr" }
            if (pick != null) activateExternal(pick, remember = false)
        }
    }

    // Tam ekran, yatay, ekran açık, sinema ses ayarı (Atmos/passthrough için)
    DisposableEffect(Unit) {
        val window = activity?.window
        // VR panelinde ve TV'de yön kilitlemeye gerek yok
        if (!vr && !tv) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ctrl = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        exo.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        onDispose {
            saveNow()
            exo.release()
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.let { w ->
                w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Dosyayı yükle + harici altyazı + otomatik Türkçe altyazı
    LaunchedEffect(currentId) {
        val p = playable ?: return@LaunchedEffect
        activeExt = null; cues = emptyList(); subText = null
        badges = p.movie?.tags ?: p.episode?.tags ?: emptyList()
        val prog = repo.progress.value[p.id]
        val start = if (prog != null && prog.inProgress) prog.position else 0L
        resumeFrom = start
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        exo.setMediaItem(PlayerFactory.mediaItem(p, emptyList()), start)
        exo.prepare()
        exo.playWhenReady = true
        refreshExternal(autoSelect = true)
        // Türkçe altyazı yoksa aramayı hemen arka planda başlat (oynatma hazır olmasını beklemeden)
        if (settings.autoSubs && activeExt == null && prefs.subFile != "") Services.subs.prefetch(p)

        if (settings.autoSubs && activeExt == null && prefs.subFile != "") {
            var waited = 0
            while (exo.playbackState != Player.STATE_READY && waited < 30_000) {
                delay(300); waited += 300
            }
            if (!hasTurkishText(exo)) {
                message = "Türkçe altyazı aranıyor…"
                val res = runCatching { Services.subs.autoFetch(p) }.getOrNull()
                if (res != null) {
                    refreshExternal(autoSelect = true)
                    message = "Türkçe altyazı yüklendi"
                } else {
                    message = "Türkçe altyazı bulunamadı"
                }
            }
        }
    }

    // Konum, otomatik gizleme, ilerleme kaydı
    LaunchedEffect(currentId) {
        var tick = 0
        while (isActive) {
            delay(250)
            position = exo.currentPosition
            duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
            if (controls && playing && !showTracks && !showSync && sliderDrag == null &&
                System.currentTimeMillis() - lastTouch > 3_500
            ) controls = false
            if (++tick % 20 == 0 && exo.isPlaying) saveNow()
        }
    }

    // Harici altyazıyı oynatma konumuna göre çiz
    LaunchedEffect(cues, prefs.subDelayMs, prefs.subRatio) {
        while (isActive) {
            subText = if (cues.isEmpty()) null
            else SubtitleCues.textAt(cues, exo.currentPosition, prefs.subDelayMs, prefs.subRatio)
            delay(40)
        }
    }

    LaunchedEffect(message) { if (message != null) { delay(4_000); message = null } }
    LaunchedEffect(resumeFrom) { if (resumeFrom > 0) { delay(9_000); resumeFrom = 0 } }
    LaunchedEffect(tapFlash) { if (tapFlash != null) { delay(650); tapFlash = null } }

    val onEnded = rememberUpdatedState {
        val d = exo.duration
        if (d > 0) repo.saveProgress(idState.value, d, d)
        val next = repo.nextEpisode(idState.value)
        if (next != null) currentId = next.id else onBack()
    }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                if (playbackState == Player.STATE_ENDED) onEnded.value()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onTracksChanged(tracks: Tracks) {
                val p = repo.findPlayable(idState.value)
                badges = FormatBadges.of(tracks, p?.movie?.tags ?: p?.episode?.tags ?: emptyList())
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                message = "Oynatma hatası: ${error.errorCodeName}" + (error.cause?.message?.let { " – $it" } ?: "")
            }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }

    fun seekBy(ms: Long) {
        val d = exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        exo.seekTo((exo.currentPosition + ms).coerceIn(0, d))
    }

    fun togglePlay() {
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    // TV: kontroller açıkken Geri tuşu önce onları kapatır
    BackHandler(enabled = tv && controls && !showTracks && !showSync && !showSearch) { controls = false }
    LaunchedEffect(controls, tv) {
        if (!tv) return@LaunchedEffect
        delay(60)
        runCatching { if (controls) playFocus.requestFocus() else rootFocus.requestFocus() }
    }

    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val subScale = settings.subScale
    val white15 = Color(0x26FFFFFF)
    val white20 = Color(0x33FFFFFF)

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (!tv || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                touch()
                when (e.key) {
                    Key.MediaPlayPause -> { togglePlay(); controls = true; true }
                    Key.MediaPlay -> { exo.play(); true }
                    Key.MediaPause -> { exo.pause(); controls = true; true }
                    Key.MediaFastForward -> { seekBy(30_000); tapFlash = true to System.nanoTime(); true }
                    Key.MediaRewind -> { seekBy(-30_000); tapFlash = false to System.nanoTime(); true }
                    else -> if (controls) false else when (e.key) {
                        Key.DirectionLeft -> { seekBy(-10_000); tapFlash = false to System.nanoTime(); true }
                        Key.DirectionRight -> { seekBy(10_000); tapFlash = true to System.nanoTime(); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); controls = true; true }
                        Key.DirectionUp, Key.DirectionDown, Key.Menu -> { controls = true; true }
                        else -> false
                    }
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exo
                    useController = false
                    setBackgroundColor(android.graphics.Color.BLACK)
                    keepScreenOn = true
                    subtitleView?.setStyle(
                        CaptionStyleCompat(
                            android.graphics.Color.WHITE, android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK, null,
                        )
                    )
                }
            },
            update = { v ->
                v.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subScale)
                v.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            },
            modifier = Modifier.fillMaxSize(),
        )

        // El hareketleri: dokun = kontroller, çift dokun = ±10 sn / oynat-duraklat,
        // yatay kaydır = sar, sağda dikey = ses, solda dikey = parlaklık
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controls = !controls; touch() },
                        onDoubleTap = { o ->
                            val w = size.width
                            when {
                                o.x < w * 0.38f -> { seekBy(-10_000); tapFlash = false to System.nanoTime() }
                                o.x > w * 0.62f -> { seekBy(10_000); tapFlash = true to System.nanoTime() }
                                else -> { if (exo.isPlaying) exo.pause() else exo.play(); controls = true; touch() }
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    var mode = 0
                    var acc = Offset.Zero
                    var startX = 0f
                    var startPos = 0L
                    var startVol = 0f
                    var startBright = 0.5f
                    val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    detectDragGestures(
                        onDragStart = { o ->
                            mode = 0; acc = Offset.Zero; startX = o.x
                            startPos = exo.currentPosition
                            startVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                            val wb = activity?.window?.attributes?.screenBrightness ?: -1f
                            startBright = if (wb in 0f..1f) wb else runCatching {
                                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
                            }.getOrDefault(0.5f)
                        },
                        onDragEnd = {
                            if (mode == 1) seekPreview?.let { exo.seekTo(it) }
                            seekPreview = null; hud = null; mode = 0
                        },
                        onDragCancel = { seekPreview = null; hud = null; mode = 0 },
                    ) { change, drag ->
                        change.consume()
                        acc += drag
                        if (mode == 0 && acc.getDistance() > 28f) {
                            mode = if (abs(acc.x) > abs(acc.y)) 1 else if (startX < size.width / 2f && !vr) 3 else 2
                        }
                        when (mode) {
                            1 -> {
                                val d = exo.duration.takeIf { it > 0 } ?: 0L
                                val range = minOf(180_000L, maxOf(d, 1L)).toFloat()
                                val target = (startPos + acc.x / size.width * range).toLong().coerceIn(0L, maxOf(d, 0L))
                                seekPreview = target
                                val diff = target - startPos
                                hud = Triple(
                                    if (diff >= 0) Ico.Forward else Ico.Rewind,
                                    (if (diff >= 0) "+" else "−") + fmtTime(abs(diff)) + "   ·   " + fmtTime(target),
                                    if (d > 0) target.toFloat() / d else null,
                                )
                            }
                            2 -> {
                                val v = (startVol - acc.y / (size.height * 0.8f)).coerceIn(0f, 1f)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol).roundToInt(), 0)
                                hud = Triple(if (v <= 0f) Ico.Mute else Ico.Volume, "Ses %${(v * 100).roundToInt()}", v)
                            }
                            3 -> {
                                val b = (startBright - acc.y / (size.height * 0.8f)).coerceIn(0.02f, 1f)
                                activity?.window?.let { w ->
                                    w.attributes = w.attributes.apply { screenBrightness = b }
                                }
                                hud = Triple(Ico.Sun, "Parlaklık %${(b * 100).roundToInt()}", b)
                            }
                        }
                    }
                },
        )

        // Harici altyazı (kontur çizgili, gölgesiz)
        subText?.let { t ->
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(start = 48.dp, end = 48.dp, bottom = if (controls) 104.dp else 26.dp),
                contentAlignment = Alignment.Center,
            ) {
                val style = Type.body.copy(
                    fontSize = (21 * subScale).sp, lineHeight = (27 * subScale).sp,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                )
                Txt(t, style.copy(drawStyle = Stroke(width = 6f, join = StrokeJoin.Round)), Color.Black, align = TextAlign.Center)
                Txt(t, style, Color.White, align = TextAlign.Center)
            }
        }

        // Çift dokunma geri bildirimi
        tapFlash?.let { (fwd, _) ->
            Box(
                Modifier.align(if (fwd) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 56.dp)
                    .size(96.dp).clip(CircleShape).background(Color(0x66000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Glyph(if (fwd) Ico.Forward else Ico.Rewind, Color.White, 30.dp)
                    Txt(if (fwd) "+10 sn" else "−10 sn", Type.footnote, Color.White)
                }
            }
        }

        // Kaydırma göstergesi
        hud?.let { (icon, text, frac) ->
            Column(
                Modifier.align(Alignment.Center).clip(R16).background(Color(0xCC111111))
                    .widthIn(min = 200.dp).padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Glyph(icon, Color.White, 30.dp)
                Spacer(Modifier.height(8.dp))
                Txt(text, Type.headline, Color.White)
                if (frac != null) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.width(170.dp)) { ProgressBar(frac, height = 4.dp) }
                }
            }
        }

        if (buffering && hud == null && playable != null) {
            Box(Modifier.align(Alignment.Center)) { Spinner(size = 36.dp) }
        }

        // Kontroller (boş alanlardaki dokunuşlar alttaki el hareketi katmanına geçer)
        if (controls && tv) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
            Column(Modifier.align(Alignment.TopStart).padding(horizontal = 48.dp, vertical = 32.dp)) {
                Txt(playable?.title ?: "", Type.largeTitle, Color.White, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    playable?.subtitle?.let {
                        Txt(it, Type.callout, Color(0xFFD5D0C6), maxLines = 1)
                        Spacer(Modifier.width(12.dp))
                    }
                    badges.take(5).forEach { b ->
                        Box(
                            Modifier.padding(end = 6.dp).clip(R6).background(white20)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) { Txt(b, Type.caption, Color.White, maxLines = 1) }
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 48.dp, vertical = 32.dp)) {
                ProgressBar(if (duration > 0) position.toFloat() / duration else 0f, height = 5.dp)
                Spacer(Modifier.height(8.dp))
                Row {
                    Txt(fmtTime(position), Type.subhead, Color.White)
                    Spacer(Modifier.weight(1f))
                    Txt("−" + fmtTime((duration - position).coerceAtLeast(0)), Type.subhead, Color.White)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvButton("10 sn", icon = Ico.Rewind) { seekBy(-10_000); touch() }
                    TvButton(if (playing) "Duraklat" else "Oynat", Modifier.focusRequester(playFocus), icon = if (playing) Ico.Pause else Ico.Play, primary = true) {
                        togglePlay(); touch()
                    }
                    TvButton("10 sn", icon = Ico.Forward) { seekBy(10_000); touch() }
                    TvButton("Altyazı ve ses", icon = Ico.Captions) { showTracks = true; touch() }
                    if (activeExt != null) TvButton("Zamanlama", icon = Ico.Clock) { showSync = true; touch() }
                    TvButton(if (zoom) "Tüm görüntü" else "Doldur", icon = if (zoom) Ico.Shrink else Ico.Expand) { zoom = !zoom; touch() }
                    if (playable?.isEpisode == true && repo.nextEpisode(currentId) != null) {
                        TvButton("Sonraki bölüm", icon = Ico.Next) {
                            saveNow()
                            repo.nextEpisode(currentId)?.let { currentId = it.id }
                        }
                    }
                }
            }
        }

        if (controls && !tv) {
            Box(Modifier.fillMaxSize().background(Color(0x59000000)))
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconButton(Ico.Back, tint = Color.White, bg = white20) { onBack() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Txt(playable?.title ?: "", Type.title3.copy(fontFamily = Serif), Color.White, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        playable?.subtitle?.let {
                            Txt(it, Type.footnote, Color(0xFFD5D0C6), maxLines = 1)
                            if (badges.isNotEmpty()) Spacer(Modifier.width(10.dp))
                        }
                        badges.take(5).forEach { b ->
                            Box(
                                Modifier.padding(end = 6.dp).clip(R6).background(white20)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) { Txt(b, Type.caption2, Color.White, maxLines = 1) }
                        }
                    }
                }
                if (activeExt != null) {
                    RoundIconButton(Ico.Clock, tint = Color.White, bg = white20) { showSync = true; touch() }
                    Spacer(Modifier.width(10.dp))
                }
                RoundIconButton(Ico.Captions, tint = Color.White, bg = white20) { showTracks = true; touch() }
                Spacer(Modifier.width(10.dp))
                RoundIconButton(if (zoom) Ico.Shrink else Ico.Expand, tint = Color.White, bg = white20) {
                    zoom = !zoom; touch()
                    message = if (zoom) "Ekranı doldur" else "Tüm görüntü"
                }
                if (playable?.isEpisode == true && repo.nextEpisode(currentId) != null) {
                    Spacer(Modifier.width(10.dp))
                    RoundIconButton(Ico.Next, tint = Color.White, bg = white20) {
                        saveNow()
                        repo.nextEpisode(currentId)?.let { currentId = it.id }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconButton(Ico.Rewind, tint = Color.White, bg = white15, size = 54.dp) { seekBy(-10_000); touch() }
                RoundIconButton(if (playing) Ico.Pause else Ico.Play, tint = Color.Black, bg = Color.White, size = 74.dp) {
                    if (exo.isPlaying) exo.pause() else exo.play(); touch()
                }
                RoundIconButton(Ico.Forward, tint = Color.White, bg = white15, size = 54.dp) { seekBy(10_000); touch() }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(fmtTime(seekPreview ?: position), Type.footnote, Color.White)
                val frac = sliderDrag ?: if (duration > 0) (position.toFloat() / duration) else 0f
                Slider(
                    value = frac.coerceIn(0f, 1f),
                    onValueChange = { sliderDrag = it; seekPreview = (it * duration).toLong(); touch() },
                    onValueChangeFinished = {
                        sliderDrag?.let { exo.seekTo((it * duration).toLong()) }
                        sliderDrag = null; seekPreview = null
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White, activeTrackColor = Color.White,
                        inactiveTrackColor = Color(0x55FFFFFF),
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                )
                Txt("−" + fmtTime((duration - position).coerceAtLeast(0)), Type.footnote, Color.White)
            }
        }

        if (resumeFrom > 0) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 84.dp)
                    .background(Color(0xD9000000), R12).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("${fmtTime(resumeFrom)} noktasından devam", Type.footnote, Color.White)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.background(white20, R10).tap { exo.seekTo(0); resumeFrom = 0 }.padding(horizontal = 12.dp, vertical = 7.dp)) {
                    Txt("Baştan başla", Type.footnote, Color.White)
                }
            }
        }

        message?.let {
            Txt(
                it, Type.subhead, Color.White,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 76.dp)
                    .background(Color(0xD9000000), R12).padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }

        if (playable == null) {
            Txt("Dosya kütüphanede bulunamadı", Type.body, Color.White, modifier = Modifier.align(Alignment.Center))
        }
    }

    if (showTracks) {
        TrackSheet(
            player = exo,
            external = extSubs,
            activeExternal = activeExt,
            onExternal = { activateExternal(it); showTracks = false },
            onEmbedded = { activateExternal(null); setPrefs(prefs.copy(subFile = null)) },
            onOff = { activateExternal(null); disableEmbeddedText(); setPrefs(prefs.copy(subFile = "")) },
            onSync = { showTracks = false; showSync = true },
            onDismiss = { showTracks = false; touch() },
            onSearch = { showTracks = false; showSearch = true },
        )
    }
    if (showSearch) {
        repo.findPlayable(currentId)?.let { p ->
            SubtitleSearchSheet(p, onDismiss = { showSearch = false }) {
                scope.launch {
                    refreshExternal(autoSelect = false)
                    extSubs.firstOrNull { it.lang == "tr" && it.label.contains("indirildi") }?.let { activateExternal(it) }
                    setPrefs(prefs.copy(subDelayMs = 0, subRatio = 1.0))
                    message = "Altyazı yüklendi"
                }
            }
        }
    }
    if (showSync) {
        SubtitleSyncSheet(
            cues = cues,
            positionMs = { exo.currentPosition },
            prefs = prefs,
            onChange = { setPrefs(it) },
            onDismiss = { showSync = false; touch() },
        )
    }
}

@Composable
private fun TrackSheet(
    player: Player,
    external: List<PreparedSub>,
    activeExternal: PreparedSub?,
    onExternal: (PreparedSub) -> Unit,
    onEmbedded: () -> Unit,
    onOff: () -> Unit,
    onSync: () -> Unit,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
) {
    val p = pal
    val text = remember { tracksOf(player, C.TRACK_TYPE_TEXT) }
    val audio = remember { tracksOf(player, C.TRACK_TYPE_AUDIO) }
    val embeddedOff = remember {
        player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || text.none { it.selected }
    }

    fun select(type: Int, opt: TrackOpt) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.index))
            .build()
        if (type == C.TRACK_TYPE_TEXT) onEmbedded()
        onDismiss()
    }

    Sheet("Altyazı ve ses", onDismiss) {
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            item { Txt("ALTYAZI", Type.footnote, p.label2, modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 4.dp)) }
            item { OptionRow("Kapalı", activeExternal == null && embeddedOff) { onOff(); onDismiss() } }
            items(external) { s -> OptionRow(s.label, activeExternal == s) { onExternal(s) } }
            items(text) { o ->
                OptionRow(o.label + " · dosya içi", activeExternal == null && o.selected && !embeddedOff) { select(C.TRACK_TYPE_TEXT, o) }
            }
            if (activeExternal != null) item {
                ListRow("Zamanlamayı ayarla", icon = Ico.Clock, titleColor = p.accent, onClick = onSync)
            }
            item { ListRow("İnternette Türkçe altyazı ara", icon = Ico.Search, titleColor = p.accent, onClick = onSearch) }
            item { Spacer(Modifier.height(10.dp)) }
            item { Txt("SES", Type.footnote, p.label2, modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 4.dp)) }
            if (audio.isEmpty()) item { Txt("Ses parçası yok", Type.body, p.label2, modifier = Modifier.padding(20.dp)) }
            items(audio) { o -> OptionRow(o.label, o.selected) { select(C.TRACK_TYPE_AUDIO, o) } }
        }
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = pal
    Row(
        Modifier.fillMaxWidth().tap(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp)) {
            if (selected) Glyph(Ico.Check, p.accent, 20.dp)
        }
        Txt(label, Type.body, if (selected) p.label else p.label2, maxLines = 1)
    }
}

/**
 * Altyazı zamanlaması: düğmelerle ince ayar, "duyduğun repliğe dokun" ile tek dokunuşta eşleme
 * ve kare hızı farkından doğan kaymayı düzeltme. Değişiklikler anında uygulanır ve NAS'a kaydedilir.
 */
@Composable
private fun SubtitleSyncSheet(
    cues: List<Cue>,
    positionMs: () -> Long,
    prefs: ItemPrefs,
    onChange: (ItemPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = pal
    var now by remember { mutableLongStateOf(positionMs()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            now = positionMs(); delay(500)
        }
    }
    val nearby = remember(cues, now / 3000, prefs.subDelayMs, prefs.subRatio) {
        SubtitleCues.around(cues, now, prefs.subDelayMs, prefs.subRatio)
    }
    val ratios = listOf(1.0, 23.976 / 25.0, 25.0 / 23.976)
    val ratioIdx = ratios.indexOfFirst { abs(it - prefs.subRatio) < 0.0005 }.coerceAtLeast(0)

    Sheet("Altyazı zamanlaması", onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(fmtDelay(prefs.subDelayMs), Type.title1, modifier = Modifier.weight(1f))
                if (prefs.subDelayMs != 0L || prefs.subRatio != 1.0) {
                    Pill("Sıfırla", primary = false) { onChange(prefs.copy(subDelayMs = 0, subRatio = 1.0)) }
                }
            }
            Txt("Altyazı konuşmadan önce çıkıyorsa artıya, sonra çıkıyorsa eksiye kaydır.", Type.footnote, p.label2)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1000L to "−1", -100L to "−0,1", 100L to "+0,1", 1000L to "+1").forEach { (d, l) ->
                    Pill(l, primary = false, modifier = Modifier.weight(1f)) { onChange(prefs.copy(subDelayMs = prefs.subDelayMs + d)) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Txt("Film ilerledikçe kayıyorsa", Type.footnote, p.label2)
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("Kayma yok", "Gitgide geç", "Gitgide erken"), ratioIdx, Modifier.fillMaxWidth()) {
                onChange(prefs.copy(subRatio = ratios[it]))
            }
            Spacer(Modifier.height(18.dp))
            Txt("Hızlı eşleme", Type.headline)
            Txt("Şu an duyduğun repliğe dokun; altyazı o ana oturur.", Type.footnote, p.label2)
        }
        Spacer(Modifier.height(6.dp))
        if (cues.isEmpty()) {
            Txt("Altyazı yükleniyor…", Type.body, p.label2, modifier = Modifier.padding(20.dp))
        } else {
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
                items(nearby) { c ->
                    val shownAt = (c.start * prefs.subRatio).toLong() + prefs.subDelayMs
                    Row(
                        Modifier.fillMaxWidth().tap {
                            val delayMs = positionMs() - (c.start * prefs.subRatio).toLong()
                            onChange(prefs.copy(subDelayMs = delayMs))
                        }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Txt(fmtTime(shownAt), Type.footnote, if (shownAt <= now) p.accent else p.label3, modifier = Modifier.width(64.dp))
                        Txt(c.text.replace('\n', ' '), Type.callout, p.label, maxLines = 2)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
