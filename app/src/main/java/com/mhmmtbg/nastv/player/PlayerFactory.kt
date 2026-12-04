package com.mhmmtbg.nastv.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.mhmmtbg.nastv.Services
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.smb.SmbManager
import com.mhmmtbg.nastv.subs.PreparedSub

/** Cihazın uygulamaya ayırdığı belleğe göre tampon/önbellek bütçesi. */
object MemoryBudget {
    private fun am(c: Context) = c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager

    /** Uygulamanın kullanabileceği Java belleği (MB). Manifest'te largeHeap açık. */
    fun heapMb(c: Context): Int = am(c).largeMemoryClass

    fun lowRam(c: Context): Boolean {
        val m = am(c)
        val info = android.app.ActivityManager.MemoryInfo().also { m.getMemoryInfo(it) }
        return m.isLowRamDevice || heapMb(c) <= 256 || info.totalMem < 2_600L * 1024 * 1024
    }

    /** Oynatıcı ileri tamponu: belleğin ~%35'i, 32–160 MB arası. */
    fun playerBufferBytes(c: Context): Int = ((heapMb(c) * 0.35).toInt().coerceIn(32, 160)) * 1024 * 1024
}

object PlayerFactory {
    /** Oynatma hızı uygulama açık kaldıkça hatırlanır (bölümden bölüme geçerken sıfırlanmaz). */
    @Volatile var sessionSpeed: Float = 1f


    fun create(context: Context): ExoPlayer {
        // Donanım çözücü yoksa (DTS, TrueHD, AC3 vb.) FFmpeg yazılım çözücüsü devreye girer.
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val selector = DefaultTrackSelector(context)
        selector.setParameters(
            selector.buildUponParameters()
                .setPreferredTextLanguage("tr")
                .setSelectUndeterminedTextLanguage(false)
        )
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, if (MemoryBudget.lowRam(context)) 50_000 else 90_000, 2_500, 5_000)
            // Tampon bellekte tutulur: cihazın bellek sınırına göre üst sınır (düşük RAM'li TV'de taşma olmasın)
            .setTargetBufferBytes(MemoryBudget.playerBufferBytes(context))
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(0, false)
            .build()
        return ExoPlayer.Builder(context, renderers)
            .setTrackSelector(selector)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(NasDataSourceFactory(context, Services.smb)))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
    }

    fun mediaItem(p: Playable, subs: List<PreparedSub>): MediaItem {
        val configs = subs.map { s ->
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(s.file))
                .setMimeType(s.mime)
                .setLanguage(s.lang.ifBlank { null })
                .setLabel(s.label)
                .setSelectionFlags(if (s.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        return MediaItem.Builder()
            .setUri(SmbManager.uriFor(p.path))
            .setMediaId(p.id)
            .setSubtitleConfigurations(configs)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(p.title).setSubtitle(p.subtitle).build())
            .build()
    }
}
