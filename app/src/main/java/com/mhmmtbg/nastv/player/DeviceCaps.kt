package com.mhmmtbg.nastv.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil

/** Cihazın HDR / Dolby desteği. */
data class DeviceCaps(
    val dvDecoder: Boolean,
    val hevcDecoder: Boolean,
    val displayHdr10: Boolean,
    val displayHdr10Plus: Boolean,
    val displayDv: Boolean,
    val displayHlg: Boolean,
    val atmosDecoder: Boolean,
    val eac3Decoder: Boolean,
    val trueHdDecoder: Boolean,
    val dtsDecoder: Boolean,
) {
    companion object {
        @Volatile private var cached: DeviceCaps? = null

        private fun has(mime: String): Boolean = runCatching {
            MediaCodecUtil.getDecoderInfos(mime, false, false).isNotEmpty()
        }.getOrDefault(false)

        @Suppress("DEPRECATION")
        fun get(context: Context): DeviceCaps {
            cached?.let { return it }
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val types = runCatching {
                dm.getDisplay(Display.DEFAULT_DISPLAY)?.hdrCapabilities?.supportedHdrTypes?.toList()
            }.getOrNull() ?: emptyList()
            val c = DeviceCaps(
                dvDecoder = has(MimeTypes.VIDEO_DOLBY_VISION),
                hevcDecoder = has(MimeTypes.VIDEO_H265),
                displayHdr10 = Display.HdrCapabilities.HDR_TYPE_HDR10 in types,
                displayHdr10Plus = android.os.Build.VERSION.SDK_INT >= 29 && Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS in types,
                displayDv = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in types,
                displayHlg = Display.HdrCapabilities.HDR_TYPE_HLG in types,
                atmosDecoder = has(MimeTypes.AUDIO_E_AC3_JOC),
                eac3Decoder = has(MimeTypes.AUDIO_E_AC3),
                trueHdDecoder = has(MimeTypes.AUDIO_TRUEHD),
                dtsDecoder = has(MimeTypes.AUDIO_DTS) || has(MimeTypes.AUDIO_DTS_HD),
            )
            cached = c
            return c
        }
    }
}

object FormatBadges {
    private fun selected(tracks: Tracks, type: Int): Format? {
        for (g in tracks.groups) {
            if (g.type != type) continue
            for (i in 0 until g.length) if (g.isTrackSelected(i)) return g.getTrackFormat(i)
        }
        return null
    }

    /** Oynayan parçalardan görüntü/ses rozetleri (dosya adındaki etiketlerle tamamlanır). */
    fun of(tracks: Tracks, fileTags: List<String>): List<String> {
        val out = ArrayList<String>()
        val v = selected(tracks, C.TRACK_TYPE_VIDEO)
        if (v != null) {
            if (v.width >= 3200 || v.height >= 2000) out += "4K"
            val dv = v.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ||
                (v.codecs?.let { it.startsWith("dvh") || it.startsWith("dva") || it.startsWith("dav") } == true) ||
                "Dolby Vision" in fileTags
            if (dv) out += "Dolby Vision"
            when (v.colorInfo?.colorTransfer) {
                C.COLOR_TRANSFER_ST2084 -> out += if ("HDR10+" in fileTags) "HDR10+" else "HDR10"
                C.COLOR_TRANSFER_HLG -> out += "HLG"
                else -> if (!dv) fileTags.firstOrNull { it.startsWith("HDR") }?.let { out += it }
            }
        } else {
            out += fileTags.filter { it in setOf("4K", "Dolby Vision", "HDR10+", "HDR10", "HLG") }
        }
        val a = selected(tracks, C.TRACK_TYPE_AUDIO)
        if (a != null) {
            val name = when (a.sampleMimeType) {
                MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos"
                MimeTypes.AUDIO_TRUEHD -> if ("Dolby Atmos" in fileTags) "Dolby Atmos" else "Dolby TrueHD"
                MimeTypes.AUDIO_E_AC3 -> if ("Dolby Atmos" in fileTags) "Dolby Atmos" else "Dolby Digital+"
                MimeTypes.AUDIO_AC3 -> "Dolby Digital"
                MimeTypes.AUDIO_DTS_X -> "DTS:X"
                MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
                MimeTypes.AUDIO_DTS -> "DTS"
                else -> null
            }
            if (name != null) out += name
            when (a.channelCount) {
                6 -> out += "5.1"
                8 -> out += "7.1"
            }
        } else {
            out += fileTags.filter { it in setOf("Dolby Atmos", "TrueHD", "DTS:X", "DTS-HD", "Dolby Digital+") }
        }
        return out.distinct()
    }
}
