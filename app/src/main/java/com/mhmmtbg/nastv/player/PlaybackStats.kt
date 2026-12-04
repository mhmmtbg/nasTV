package com.mhmmtbg.nastv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import java.util.Locale

/** Oynatma sırasında çözücü, bit hızı ve düşen kare bilgisini toplar (teknik bilgiler paneli için). */
class PlaybackStats : AnalyticsListener {
    @Volatile var videoDecoder: String? = null
    @Volatile var audioDecoder: String? = null
    @Volatile var videoFormat: Format? = null
    @Volatile var audioFormat: Format? = null
    @Volatile var dropped: Int = 0

    fun reset() {
        videoDecoder = null; audioDecoder = null; videoFormat = null; audioFormat = null; dropped = 0
    }

    override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
        videoDecoder = decoderName
    }

    override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
        audioDecoder = decoderName
    }

    override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
        videoFormat = format
    }

    override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
        audioFormat = format
    }

    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
        dropped += droppedFrames
    }

    private fun mbps(bps: Int): String? =
        bps.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.1f Mbps", it / 1_000_000f) }

    /** Panelde gösterilecek satırlar (başlık → değer). */
    fun lines(player: ExoPlayer, displayMode: String?): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out += "Oynatma" to "Doğrudan (ham dosya, dönüştürme yok)"
        videoFormat?.let { v ->
            val hdr = when (v.colorInfo?.colorTransfer) {
                C.COLOR_TRANSFER_ST2084 -> "HDR (PQ)"
                C.COLOR_TRANSFER_HLG -> "HLG"
                else -> "SDR"
            }
            val dv = v.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION || (v.codecs ?: "").startsWith("dv")
            val fps = v.frameRate.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.3f", it).trimEnd('0').trimEnd('.') + " fps" }
            out += "Görüntü" to listOfNotNull(
                "${v.width}x${v.height}", v.codecs ?: v.sampleMimeType, fps, if (dv) "Dolby Vision" else hdr, mbps(v.bitrate),
            ).joinToString(" · ")
        }
        videoDecoder?.let { out += "Görüntü çözücü" to it + if (it.startsWith("c2.android") || it.startsWith("OMX.google")) " (yazılım)" else " (donanım)" }
        audioFormat?.let { a ->
            out += "Ses" to listOfNotNull(
                MediaProbe.audioCodec(a, emptyList()) ?: a.sampleMimeType, MediaProbe.channels(a.channelCount),
                a.sampleRate.takeIf { it > 0 }?.let { "${it / 1000} kHz" }, mbps(a.bitrate),
            ).joinToString(" · ")
            val encoded = a.sampleMimeType in setOf(
                MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC, MimeTypes.AUDIO_TRUEHD,
                MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_X,
            )
            val dec = audioDecoder
            out += "Ses çıkışı" to when {
                dec != null && dec.contains("ffmpeg", true) -> "Yazılımla çözülüyor (ffmpeg)"
                dec != null -> "Çözülüyor ($dec)"
                encoded -> "Doğrudan aktarım (passthrough)"
                else -> "PCM"
            }
        }
        displayMode?.let { out += "Ekran modu" to it }
        out += "Arabellek" to String.format(Locale.ROOT, "%.1f sn", player.totalBufferedDuration / 1000f)
        out += "Düşen kare" to dropped.toString()
        return out
    }
}
