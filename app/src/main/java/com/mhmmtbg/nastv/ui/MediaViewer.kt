package com.mhmmtbg.nastv.ui

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.PersonalItem
import com.mhmmtbg.nastv.player.PlayerFactory
import com.mhmmtbg.nastv.smb.SmbManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Kişisel fotoğraf/video görüntüleyici. Yana kaydırarak (TV'de sol/sağ ile) öğeler arasında geçilir.
 * Fotoğraflar iki parmakla ya da çift dokunarak yakınlaştırılır.
 */
@Composable
fun MediaViewer(nav: NavHostController, kind: String, startId: String) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val tv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val lib by Services.repo.library.collectAsState()
    val videoMode = kind == "v"
    val items = remember(lib.personal, kind) {
        lib.personal.filter { it.video == videoMode }.sortedByDescending { it.date }
    }
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { TopBackButton { nav.popBackStack() } }
        return
    }
    val startIndex = remember(items) { items.indexOfFirst { it.id == startId }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = startIndex) { items.size }
    var zoomed by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    val exo: ExoPlayer? = remember { if (videoMode) PlayerFactory.create(context) else null }
    var playing by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ctrl = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        exo?.addListener(l)
        onDispose {
            exo?.removeListener(l)
            exo?.release()
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Sayfa değişince: yakınlaştırmayı sıfırla, videoyu yükle
    LaunchedEffect(pager.settledPage) {
        zoomed = false
        val item = items.getOrNull(pager.settledPage) ?: return@LaunchedEffect
        if (item.video && exo != null) {
            exo.setMediaItem(MediaItem.fromUri(SmbManager.uriFor(item.path, item.share)))
            exo.prepare()
            exo.playWhenReady = true
        }
    }
    // Kontrolleri otomatik gizle
    LaunchedEffect(chrome, playing) {
        if (chrome && (playing || !videoMode)) {
            delay(3_500)
            chrome = false
        }
    }
    if (tv) LaunchedEffect(Unit) { delay(100); runCatching { rootFocus.requestFocus() } }

    fun go(delta: Int) {
        val t = (pager.currentPage + delta).coerceIn(0, items.size - 1)
        scope.launch { pager.animateScrollToPage(t) }
    }

    val current = items.getOrNull(pager.currentPage)

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(rootFocus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                chrome = true
                when (e.key) {
                    Key.DirectionLeft -> { go(-1); true }
                    Key.DirectionRight -> { go(1); true }
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause -> {
                        exo?.let { if (it.isPlaying) it.pause() else it.play() }
                        true
                    }
                    Key.MediaFastForward -> { exo?.let { it.seekTo(it.currentPosition + 10_000) }; true }
                    Key.MediaRewind -> { exo?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }; true }
                    else -> false
                }
            },
    ) {
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            userScrollEnabled = !zoomed,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            if (item.video) {
                VideoPage(item, if (page == pager.settledPage) exo else null, chrome) { chrome = !chrome }
            } else {
                PhotoPage(item, onZoom = { if (page == pager.currentPage) zoomed = it }) { chrome = !chrome }
            }
        }

        if (chrome && current != null) {
            Row(
                Modifier.fillMaxWidth().background(Color(0x8C000000)).statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconButton(Ico.Back, tint = Color.White, bg = Color(0x33FFFFFF)) { nav.popBackStack() }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Txt(fullDateLabel(current.date), Type.headline, Color.White, maxLines = 1)
                    Txt(
                        listOfNotNull(
                            current.name,
                            current.width?.let { w -> current.height?.let { h -> "$w×$h" } },
                            fmtSize(current.size),
                        ).joinToString(" · "),
                        Type.caption, Color(0xFFD5D0C6), maxLines = 1,
                    )
                }
                Txt("${pager.currentPage + 1} / ${items.size}", Type.footnote, Color.White)
            }
        }
    }
}

@Composable
private fun PhotoPage(item: PersonalItem, onZoom: (Boolean) -> Unit, onTap: () -> Unit) {
    val thumb = remember(item.id) { Services.media.cachedThumb(item) }
    val full by produceState<File?>(null, item.id) { value = Services.media.fullPhoto(item) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { o ->
                        if (scale > 1f) {
                            scale = 1f; offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = Offset((size.width / 2f - o.x) * 1.5f, (size.height / 2f - o.y) * 1.5f)
                        }
                        onZoom(scale > 1f)
                    },
                )
            }
            .pointerInput(item.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        val fingers = ev.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            scale = (scale * ev.calculateZoom()).coerceIn(1f, 6f)
                            offset = if (scale > 1f) offset + ev.calculatePan() else Offset.Zero
                            onZoom(scale > 1f)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val layer = Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale
            translationX = offset.x; translationY = offset.y
        }
        val f = full
        if (f != null) {
            AsyncImage(f, item.name, contentScale = ContentScale.Fit, modifier = layer)
        } else {
            if (thumb != null) AsyncImage(thumb, item.name, contentScale = ContentScale.Fit, modifier = layer)
            Spinner(size = 28.dp)
        }
    }
}

@Composable
private fun VideoPage(item: PersonalItem, exo: ExoPlayer?, chrome: Boolean, onTap: () -> Unit) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    if (exo != null) {
        LaunchedEffect(exo) {
            while (isActive) {
                position = exo.currentPosition
                duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
                playing = exo.isPlaying
                delay(250)
            }
        }
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }) {
        if (exo != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = exo
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { v -> if (v.player !== exo) v.player = exo },
                onRelease = { v -> v.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PersonalThumb(item, Modifier.fillMaxSize(), showBadge = false)
            Glyph(Ico.Play, Color.White, 44.dp, Modifier.align(Alignment.Center))
        }

        if (exo != null && chrome) {
            RoundIconButton(
                if (playing) Ico.Pause else Ico.Play, Modifier.align(Alignment.Center),
                tint = Color.Black, bg = Color.White, size = 68.dp,
            ) { if (exo.isPlaying) exo.pause() else exo.play() }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x8C000000))
                    .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(fmtTime(position), Type.footnote, Color.White)
                Slider(
                    value = (drag ?: if (duration > 0) position.toFloat() / duration else 0f).coerceIn(0f, 1f),
                    onValueChange = { drag = it },
                    onValueChangeFinished = { drag?.let { exo.seekTo((it * duration).toLong()) }; drag = null },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x55FFFFFF)),
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Txt(fmtTime(duration), Type.footnote, Color.White)
            }
        }
    }
}
