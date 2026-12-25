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
import androidx.compose.runtime.derivedStateOf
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

private fun describe(f: Format, type: Int): String {
    val parts = ArrayList<String>()
    f.label?.takeIf { it.isNotBlank() }?.let { parts += it }
    langName(f.language)?.let { if (parts.none { p -> p.equals(it, true) }) parts += it }
    if (type == C.TRACK_TYPE_AUDIO) {
        com.mhmmtbg.nastv.player.MediaProbe.audioCodec(f, emptyList())?.let { parts += it }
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
    val tv = LocalIsTv.current
    val vr = LocalIsVr.current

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
    var showSettings by remember { mutableStateOf(false) }
    var postPlay by remember { mutableStateOf<com.mhmmtbg.nastv.data.Episode?>(null) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var upNextDismissed by remember(currentId) { mutableStateOf(false) }
    var speed by remember { mutableStateOf(PlayerFactory.sessionSpeed) }
    var sleepUntil by remember { mutableStateOf<Long?>(null) }
    var sleepEndOfItem by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var scrubAt by remember { mutableStateOf<Long?>(null) }
    var statLines by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val stats = remember { com.mhmmtbg.nastv.player.PlaybackStats() }
    var resumeFrom by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }
    var playError by remember { mutableStateOf<String?>(null) }
    var retried by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<Triple<ImageVector, String, Float?>?>(null) }
    var seekPreview by remember { mutableStateOf<Long?>(null) }
    var tapFlash by remember { mutableStateOf<Pair<Boolean, Long>?>(null) }
    var sliderDrag by remember { mutableStateOf<Float?>(null) }

    // Harici altyazılar (kendi çizimimiz, anında zamanlama)
    var extSubs by remember { mutableStateOf<List<PreparedSub>>(emptyList()) }
    var activeExt by remember { mutableStateOf<PreparedSub?>(null) }
    var cues by remember { mutableStateOf<List<Cue>>(emptyList()) }
    var prefs by remember(currentId) { mutableStateOf(repo.itemPrefs(currentId)) }

    fun touch() { lastTouch = System.currentTimeMillis() }

    val rootFocus = remember { FocusRequester() }
    val resumeFocus = remember { FocusRequester() }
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
            cues = emptyList()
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

    // Uygulamadan çıkılınca (ana ekran, TV'yi kapatma) film arkada oynamaya devam etmesin
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { exo.pause(); saveNow() }

    // Kumanda/kulaklık medya tuşları ve sistemin "şu an oynatılıyor" bilgisi
    DisposableEffect(exo) {
        val session = runCatching {
            androidx.media3.session.MediaSession.Builder(context, exo).setId("nastv-" + System.nanoTime()).build()
        }.getOrNull()
        repo.playbackActive = true
        onDispose { session?.release() }
    }

    // Tam ekran, yatay, ekran açık, sinema ses ayarı (Atmos/passthrough için)
    DisposableEffect(Unit) {
        val window = activity?.window
        // VR panelinde ve TV'de yön kilitlemeye gerek yok
        if (!vr && !tv) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Bu bir film oynatıcısı: TV'ye "oyun" değil "video" olduğunu bildir (düşük gecikmeli oyun modu istenmez)
        if (android.os.Build.VERSION.SDK_INT >= 30) runCatching { window?.setPreferMinimalPostProcessing(false) }
        // Yenileme hızı uydurma kapalıysa oynatıcı da ekranın modunu değiştirmeye çalışmasın
        exo.setVideoChangeFrameRateStrategy(
            if (settings.matchFrameRate) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF,
        )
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
            repo.playbackActive = false
            activity?.let { runCatching { com.mhmmtbg.nastv.player.DisplayMatch.reset(it) } }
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
        activeExt = null; cues = emptyList()
        badges = p.movie?.tags ?: p.episode?.tags ?: emptyList()
        val prog = repo.progress.value[p.id]
        val start = if (prog != null && prog.inProgress) prog.position else 0L
        resumeFrom = start
        playError = null; retried = false
        // TV'de "Baştan başla" hemen seçili gelsin diye kontroller kapalı başlar
        if (tv && start > 0) controls = false
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        postPlay = null; countdown = null
        // Bu dizi/film için daha önce seçilen ses dili hatırlanır
        val langKey = p.show?.id ?: p.id
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setPreferredAudioLanguage(repo.itemPrefs(langKey).audioLang)
            .build()
        exo.setPlaybackSpeed(PlayerFactory.sessionSpeed)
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
        var lastSave = System.currentTimeMillis()
        while (isActive) {
            // Kontroller kapalıyken ekranda konumu gösteren bir şey yok; saniyede bir güncellemek yeterli
            delay(if (controls || scrubAt != null) 250 else 1_000)
            position = exo.currentPosition
            duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
            if (controls && playing && !showTracks && !showSync && !showSettings && !showSearch && sliderDrag == null && scrubAt == null &&
                System.currentTimeMillis() - lastTouch > 3_500
            ) controls = false
            if (exo.isPlaying && System.currentTimeMillis() - lastSave > 20_000) { saveNow(); lastSave = System.currentTimeMillis() }
        }
    }

    // Teknik bilgiler (saniyede bir)
    LaunchedEffect(showStats) {
        while (isActive && showStats) {
            statLines = stats.lines(exo, activity?.let { com.mhmmtbg.nastv.player.DisplayMatch.describe(it) })
            delay(1_000)
        }
    }

    LaunchedEffect(message) { if (message != null) { delay(4_000); message = null } }
    LaunchedEffect(resumeFrom) { if (resumeFrom > 0) { delay(9_000); resumeFrom = 0 } }
    LaunchedEffect(tapFlash) { if (tapFlash != null) { delay(650); tapFlash = null } }

    val onEnded = rememberUpdatedState {
        val d = exo.duration
        if (d > 0) repo.saveProgress(idState.value, d, d)
        val next = repo.nextEpisode(idState.value)
        when {
            sleepEndOfItem -> onBack()
            next == null -> onBack()
            else -> {
                // Uzun süredir kumandaya dokunulmadıysa (uyuyakalmış olabilir) otomatik oynatma yok
                val idle = System.currentTimeMillis() - lastTouch > 2 * 60 * 60 * 1000L
                postPlay = next.episode
                countdown = if (settings.autoNext && !idle) settings.nextCountdown.coerceAtLeast(1) else null
                controls = false
            }
        }
    }

    LaunchedEffect(postPlay, countdown) {
        val n = postPlay ?: return@LaunchedEffect
        val c = countdown ?: return@LaunchedEffect
        if (c <= 0) { postPlay = null; countdown = null; currentId = n.id; return@LaunchedEffect }
        delay(1_000)
        countdown = c - 1
    }

    // Uyku zamanlayıcısı
    LaunchedEffect(sleepUntil) {
        val t = sleepUntil ?: return@LaunchedEffect
        delay((t - System.currentTimeMillis()).coerceAtLeast(0))
        exo.pause(); saveNow()
        sleepUntil = null
        message = "Uyku zamanlayıcısı: oynatma durduruldu"
    }
    val matchRef = rememberUpdatedState(settings.matchFrameRate && tv)
    var matchedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentId) { stats.reset() }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                if (playbackState == Player.STATE_READY) { playError = null; retried = false }
                if (playbackState == Player.STATE_ENDED) onEnded.value()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onTracksChanged(tracks: Tracks) {
                val p = repo.findPlayable(idState.value)
                badges = FormatBadges.of(tracks, p?.movie?.tags ?: p?.episode?.tags ?: emptyList())
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                // TV'de görüntü modunu içeriğe uydur (çözünürlük + kare hızı); her dosyada bir kez
                if (!matchRef.value || matchedFor == idState.value || videoSize.width <= 0) return
                val act = activity ?: return
                val fmt = exo.videoFormat ?: return
                matchedFor = idState.value
                runCatching {
                    com.mhmmtbg.nastv.player.DisplayMatch.apply(act, fmt.width.takeIf { it > 0 } ?: videoSize.width, fmt.height.takeIf { it > 0 } ?: videoSize.height, fmt.frameRate)
                }.getOrNull()?.let { m ->
                    message = "Ekran ${m.physicalWidth}x${m.physicalHeight} · ${com.mhmmtbg.nastv.player.DisplayMatch.fmtHz(m.refreshRate)} moduna geçti"
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                // Dosyanın sonu eksik: yeniden denemek işe yaramaz
                val broken = error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                val io = error.errorCode in 2000..2999 && !broken
                if (io && !retried) {
                    // NAS uykudan uyanıyor ya da Wi-Fi anlık kesildi: kaldığı yerden bir kez kendiliğinden dene
                    retried = true
                    message = "Bağlantı koptu, yeniden deneniyor…"
                    scope.launch { delay(2_000); exo.prepare(); exo.play() }
                    return
                }
                playError = if (broken) "Dosya eksik görünüyor; NAS'a kopyalanırken yarım kalmış olabilir."
                else if (io) "NAS'taki dosyaya ulaşılamıyor. NAS açık mı, aynı ağda mısın?"
                else "Bu dosya oynatılamadı (${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')})."
            }
        }
        exo.addListener(l)
        exo.addAnalyticsListener(stats)
        onDispose { exo.removeListener(l); exo.removeAnalyticsListener(stats) }
    }

    fun seekBy(ms: Long) {
        val d = exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        exo.seekTo((exo.currentPosition + ms).coerceIn(0, d))
    }

    fun togglePlay() {
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    // TV: kontroller açıkken Geri tuşu önce onları kapatır
    val panelOpen = showTracks || showSync || showSearch || showSettings
    val nextEp = remember(currentId) { repo.nextEpisode(currentId) }
    // Yalnızca sonuç değişince yeniden çizim olur, konum her ilerlediğinde değil
    val upNextVisible by remember(currentId, nextEp) {
        derivedStateOf {
            nextEp != null && postPlay == null && !upNextDismissed && duration > 120_000 && (duration - position) in 1..25_000 &&
                !(showTracks || showSync || showSearch || showSettings)
        }
    }
    BackHandler(enabled = tv && controls && !panelOpen) { controls = false }
    val resumeVisible = resumeFrom > 0 && !controls
    LaunchedEffect(controls, tv, panelOpen, upNextVisible, postPlay, resumeVisible) {
        if (!tv || panelOpen || upNextVisible || postPlay != null) return@LaunchedEffect
        if (resumeVisible) {
            // "Baştan başla" kumandayla seçilebilsin: açılışta odak bu düğmede
            delay(120); runCatching { resumeFocus.requestFocus() }; return@LaunchedEffect
        }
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
                if (!tv) return@onPreviewKeyEvent false
                if (e.key == Key.Back) {
                    // Geri tek basışta tek adım: açık panel → kontroller → oynatıcıdan çıkış
                    if (e.type == KeyEventType.KeyUp) when {
                        panelOpen -> { showTracks = false; showSync = false; showSearch = false; showSettings = false; touch() }
                        postPlay != null -> { postPlay = null; onBack() }
                        upNextVisible -> upNextDismissed = true
                        controls && playError == null -> controls = false
                        else -> onBack()
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                touch()
                when (e.key) {
                    Key.MediaPlayPause -> { togglePlay(); controls = true; true }
                    Key.MediaPlay -> { exo.play(); true }
                    Key.MediaPause -> { exo.pause(); controls = true; true }
                    Key.MediaFastForward -> { seekBy(30_000); tapFlash = true to System.nanoTime(); true }
                    Key.MediaRewind -> { seekBy(-30_000); tapFlash = false to System.nanoTime(); true }
                    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight ->
                        if (resumeVisible) { resumeFrom = 0; controls = true; true }
                        else if (controls || panelOpen || postPlay != null || upNextVisible) false
                        else when (e.key) {
                            Key.DirectionLeft -> { seekBy(-10_000); tapFlash = false to System.nanoTime(); true }
                            Key.DirectionRight -> { seekBy(10_000); tapFlash = true to System.nanoTime(); true }
                            else -> { controls = true; true }
                        }
                    else -> if (controls || panelOpen || postPlay != null || upNextVisible || resumeVisible) false else when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); controls = true; true }
                        Key.Menu -> { controls = true; true }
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

        if (buffering && hud == null && playable != null && playError == null) {
            Box(Modifier.align(Alignment.Center)) { Spinner(size = 36.dp) }
        }

        // Kontroller (boş alanlardaki dokunuşlar alttaki el hareketi katmanına geçer)
        if (controls && !panelOpen && postPlay == null && playError == null) {
            val c = remember(currentId) {
                PlayerActions(
                    seekBy = { seekBy(it); touch() }, seekTo = { exo.seekTo(it); touch() }, toggle = { togglePlay(); touch() },
                    touch = { touch() }, tracks = { showTracks = true; touch() }, sync = { showSync = true; touch() },
                    settings = { showSettings = true; touch() },
                    zoom = { zoom = !zoom; touch(); if (!tv) message = if (zoom) "Ekranı doldur" else "Tüm görüntü" },
                    prev = repo.previousEpisode(currentId)?.let { p -> { saveNow(); currentId = p.id } },
                    next = repo.nextEpisode(currentId)?.let { n -> { saveNow(); currentId = n.id } },
                    back = onBack,
                )
            }
            val st = PlayerUi(playable?.title ?: "", playable?.subtitle, badges, playable?.isEpisode == true, playing, zoom, activeExt != null)
            if (tv) TvControls(st, c, { position }, { duration }, playFocus) { scrubAt = it }
            else TouchControls(st, c, { seekPreview ?: position }, { duration }, dragging = { sliderDrag = it; seekPreview = it?.let { f -> (f * duration).toLong() }; touch() })
        }

        // Harici altyazı (kontur çizgili, gölgesiz); kendi içinde güncellenir
        SubtitleLayer(
            exo, cues, prefs.subDelayMs, prefs.subRatio, subScale, tv,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = 48.dp, end = if (panelOpen) 400.dp else 48.dp, bottom = if (controls) (if (tv) 150.dp else 104.dp) else 26.dp),
        )

        playError?.let { e ->
            PlayerErrorBox(e, onRetry = { playError = null; retried = false; exo.prepare(); exo.play() }, onBack = onBack)
        }

        if (resumeFrom > 0 && !(tv && controls)) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = if (tv) 44.dp else 20.dp, bottom = if (tv) 40.dp else 84.dp)
                    .background(Color(0xD9000000), R12).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("${fmtTime(resumeFrom)} noktasından devam", Type.footnote, Color.White)
                Spacer(Modifier.width(10.dp))
                com.mhmmtbg.nastv.ui.ChipButton("Baştan başla", Modifier.focusRequester(resumeFocus)) {
                    exo.seekTo(0); resumeFrom = 0; touch()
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

        if (showTracks) {
            TrackSheet(
                    onAudioLang = { lang ->
                        val key = playable?.show?.id ?: currentId
                        repo.setItemPrefs(key, repo.itemPrefs(key).copy(audioLang = lang, updatedAt = System.currentTimeMillis()))
                    },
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
                androidx.compose.runtime.CompositionLocalProvider(LocalTranslucentSheets provides true) {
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
        // Bitime az kala "Sıradaki bölüm" kartı
        val nextEpisode = nextEp?.episode
        if (upNextVisible && nextEp != null && nextEpisode != null) {
            com.mhmmtbg.nastv.ui.UpNextCard(
                nextEpisode, nextEp.show ?: playable?.show,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = if (controls) 150.dp else 28.dp),
                onPlay = { saveNow(); repo.saveProgress(currentId, duration, duration); currentId = nextEp.id },
                onDismiss = { upNextDismissed = true },
            )
        }
        postPlay?.let { n ->
            com.mhmmtbg.nastv.ui.PostPlayOverlay(
                n, playable?.show, countdown,
                onPlay = { postPlay = null; countdown = null; currentId = n.id },
                onCancel = { countdown = null },
                onBack = { postPlay = null; onBack() },
            )
        }
        if (showStats && statLines.isNotEmpty()) {
            com.mhmmtbg.nastv.ui.StatsBox(statLines, Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = if (controls) 96.dp else 24.dp))
        }
        if (showSettings) {
            com.mhmmtbg.nastv.ui.PlayerSettingsPanel(
                matchFrameRate = settings.matchFrameRate,
                onMatchFrameRate = { v -> Services.settings.update { it.copy(matchFrameRate = v) }; if (!v) activity?.let { com.mhmmtbg.nastv.player.DisplayMatch.reset(it) } else matchedFor = null },
                canMatch = tv,
                showStats = showStats,
                onShowStats = { showStats = it },
                subScale = settings.subScale,
                onSubScale = { v -> Services.settings.update { it.copy(subScale = v) } },
                zoom = zoom,
                onZoom = { zoom = it },
                speed = speed,
                onSpeed = { v -> speed = v; PlayerFactory.sessionSpeed = v; exo.setPlaybackSpeed(v) },
                sleepLabel = when {
                    sleepEndOfItem -> "Bu bölüm/film bitince"
                    sleepUntil != null -> "${((sleepUntil!! - System.currentTimeMillis()) / 60_000 + 1)} dk sonra"
                    else -> null
                },
                onSleep = { mins ->
                    when (mins) {
                        0 -> { sleepUntil = null; sleepEndOfItem = false }
                        -1 -> { sleepUntil = null; sleepEndOfItem = true }
                        else -> { sleepEndOfItem = false; sleepUntil = System.currentTimeMillis() + mins * 60_000L }
                    }
                },
                autoNext = settings.autoNext,
                onAutoNext = { v -> Services.settings.update { it.copy(autoNext = v) } },
                showAutoNext = playable?.isEpisode == true,
                onDismiss = { showSettings = false; touch() },
            )
        }
    }

}

@Composable
private fun TrackSheet(
    player: Player,
    onAudioLang: (String?) -> Unit,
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
        if (type == C.TRACK_TYPE_AUDIO) onAudioLang(opt.group.getTrackFormat(opt.index).language)
        onDismiss()
    }

    SidePanel("Altyazı ve ses", onDismiss) {
        LazyColumn(Modifier.weight(1f, fill = false)) {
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
            items(audio) { o -> OptionRow(o.label, o.selected, autoFocus = false) { select(C.TRACK_TYPE_AUDIO, o) } }
        }
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, autoFocus: Boolean = true, onClick: () -> Unit) {
    val p = pal
    val fr = remember { FocusRequester() }
    val tv = LocalIsTv.current
    // TV'de panel açılınca odak etkin seçenekte başlar (yanlışlıkla kapatılmasın)
    if (tv && selected && autoFocus) LaunchedEffect(Unit) { delay(180); runCatching { fr.requestFocus() } }
    Row(
        Modifier.focusRequester(fr).fillMaxWidth().tap(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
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

    SidePanel("Altyazı zamanlaması", onDismiss, width = 340.dp, fullHeight = false) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(fmtDelay(prefs.subDelayMs), Type.title2, modifier = Modifier.weight(1f))
                if (prefs.subDelayMs != 0L || prefs.subRatio != 1.0) {
                    Pill("Sıfırla", primary = false) { onChange(prefs.copy(subDelayMs = 0, subRatio = 1.0)) }
                }
            }
            Txt("Erken çıkıyorsa artıya, geç çıkıyorsa eksiye", Type.caption, p.label2)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1000L to "−1", -100L to "−0,1", 100L to "+0,1", 1000L to "+1").forEach { (d, l) ->
                    Pill(l, primary = false, modifier = Modifier.weight(1f)) { onChange(prefs.copy(subDelayMs = prefs.subDelayMs + d)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Txt("Film ilerledikçe kayıyorsa", Type.caption, p.label2)
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("Kayma yok", "Gitgide geç", "Gitgide erken"), ratioIdx, Modifier.fillMaxWidth()) {
                onChange(prefs.copy(subRatio = ratios[it]))
            }
            Spacer(Modifier.height(12.dp))
            Txt("Hızlı eşleme: şu an duyduğun repliği seç", Type.caption, p.label2)
        }
        Spacer(Modifier.height(6.dp))
        if (cues.isEmpty()) {
            Txt("Altyazı yükleniyor…", Type.body, p.label2, modifier = Modifier.padding(20.dp))
        } else {
            LazyColumn(Modifier.heightIn(max = 190.dp)) {
                items(nearby) { c ->
                    val shownAt = (c.start * prefs.subRatio).toLong() + prefs.subDelayMs
                    Row(
                        Modifier.fillMaxWidth().tap {
                            val delayMs = positionMs() - (c.start * prefs.subRatio).toLong()
                            onChange(prefs.copy(subDelayMs = delayMs))
                        }.padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Txt(fmtTime(shownAt), Type.footnote, if (shownAt <= now) p.accent else p.label3, modifier = Modifier.width(64.dp))
                        Txt(c.text.replace('\n', ' '), Type.footnote, p.label, maxLines = 2)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Harici altyazı katmanı. Yalnızca gösterilen satır değişince çizilir; oynatıcının geri kalanına dokunmaz. */
@Composable
private fun SubtitleLayer(exo: ExoPlayer, cues: List<Cue>, delayMs: Long, ratio: Double, scale: Float, tv: Boolean, modifier: Modifier) {
    if (cues.isEmpty()) return
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(cues, delayMs, ratio) {
        while (isActive) {
            text = SubtitleCues.textAt(cues, exo.currentPosition, delayMs, ratio)
            delay(if (exo.isPlaying) 60 else 250)
        }
    }
    val t = text ?: return
    val size = (if (tv) 25 else 21) * scale
    val style = Type.body.copy(fontSize = size.sp, lineHeight = (size * 1.28f).sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    val outline = remember(style) { style.copy(drawStyle = Stroke(width = 7f, join = StrokeJoin.Round)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Txt(t, outline, Color.Black, align = TextAlign.Center)
        Txt(t, style, Color.White, align = TextAlign.Center)
    }
}
