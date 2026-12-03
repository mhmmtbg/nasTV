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

object PlayerFactory {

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
            .setBufferDurationsMs(30_000, 120_000, 2_500, 5_000)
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
