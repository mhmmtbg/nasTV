package com.mhmmtbg.nastv.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.MetadataRetriever
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.mhmmtbg.nastv.data.MediaInfo
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.library.LibraryRepository
import com.mhmmtbg.nastv.smb.SmbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Dosyayı oynatmadan parçalarını okur (çözünürlük, HDR türü, codec, ses kanalları, altyazılar).
 * Sonuç kütüphaneye yazılır ve NAS ile eşitlenir; her dosya bir kez okunur.
 */
class MediaProbe(
    private val context: Context,
    private val smb: SmbManager,
    private val repo: LibraryRepository,
) {
    private val sem = Semaphore(1)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    suspend fun probe(p: Playable) {
        val existing = p.movie?.media ?: p.episode?.media
        if (existing != null || !inFlight.add(p.id)) return
        try {
            val info = withContext(Dispatchers.IO) {
                sem.withPermit {
                    val factory = DefaultMediaSourceFactory(NasDataSourceFactory(context, smb))
                    val item = MediaItem.fromUri(SmbManager.uriFor(p.path))
                    @Suppress("DEPRECATION")
                    val groups = MetadataRetriever.retrieveMetadata(factory, item).get(45, TimeUnit.SECONDS)
                    val formats = ArrayList<Pair<Int, Format>>()
                    for (i in 0 until groups.length) {
                        val g = groups[i]
                        val type = MimeTypes.getTrackType(g.getFormat(0).sampleMimeType)
                        for (j in 0 until g.length) formats += type to g.getFormat(j)
                    }
                    describe(formats, p.movie?.tags ?: p.episode?.tags ?: emptyList())
                }
            }
            repo.setMediaInfo(p.id, info)
        } catch (e: Exception) {
            // Okunamadıysa sessizce geç; dosya adındaki etiketler gösterilmeye devam eder
        } finally {
            inFlight.remove(p.id)
        }
    }

    companion object {
        private val TR = Locale.forLanguageTag("tr")

        fun langName(code: String?): String? {
            if (code.isNullOrBlank() || code == "und") return null
            return when (code.lowercase()) {
                "tr", "tur" -> "Türkçe"
                "en", "eng" -> "İngilizce"
                else -> runCatching { Locale.forLanguageTag(code).getDisplayLanguage(TR) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.titlecase(TR) } ?: code
            }
        }

        private fun videoCodec(f: Format): String? {
            val c = f.codecs?.lowercase() ?: ""
            return when {
                f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION || c.startsWith("dvh") || c.startsWith("dav") -> {
                    val prof = Regex("""dv[ha][e1]\.(\d+)""").find(c)?.groupValues?.get(1)?.toIntOrNull()
                    "HEVC" + (prof?.let { " · Profil $it" } ?: "")
                }
                c.startsWith("hvc1.2") || c.startsWith("hev1.2") -> "HEVC Main 10"
                f.sampleMimeType == MimeTypes.VIDEO_H265 -> "HEVC"
                f.sampleMimeType == MimeTypes.VIDEO_H264 -> "AVC"
                f.sampleMimeType == MimeTypes.VIDEO_AV1 -> "AV1"
                f.sampleMimeType == MimeTypes.VIDEO_VP9 -> "VP9"
                else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
            }
        }

        fun audioCodec(f: Format, tags: List<String>): String? = when (f.sampleMimeType) {
            MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital+ Atmos"
            MimeTypes.AUDIO_TRUEHD -> if ("Dolby Atmos" in tags) "Dolby TrueHD Atmos" else "Dolby TrueHD"
            MimeTypes.AUDIO_E_AC3 -> if ("Dolby Atmos" in tags) "Dolby Digital+ Atmos" else "Dolby Digital+"
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_DTS_X -> "DTS:X"
            MimeTypes.AUDIO_DTS_HD -> if ("DTS:X" in tags) "DTS:X" else "DTS-HD MA"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_MPEG -> "MP3"
            null -> null
            else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
        }

        fun channels(n: Int): String? = when (n) {
            1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; 0, -1 -> null; else -> "$n kanal"
        }

        fun describe(tracks: List<Pair<Int, Format>>, tags: List<String>): MediaInfo {
            val v = tracks.firstOrNull { it.first == C.TRACK_TYPE_VIDEO }?.second
            val badges = ArrayList<String>()
            var video: String? = null
            if (v != null) {
                val res = when {
                    v.width >= 3200 || v.height >= 2000 -> "4K"
                    v.width >= 1800 || v.height >= 1000 -> "1080p"
                    v.width >= 1200 || v.height >= 700 -> "720p"
                    v.height > 0 -> "${v.height}p"
                    else -> null
                }
                val c = v.codecs?.lowercase() ?: ""
                val dv = v.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION || c.startsWith("dvh") || c.startsWith("dav") ||
                    "Dolby Vision" in tags
                val hdr = when (v.colorInfo?.colorTransfer) {
                    C.COLOR_TRANSFER_ST2084 -> if ("HDR10+" in tags) "HDR10+" else "HDR10"
                    C.COLOR_TRANSFER_HLG -> "HLG"
                    else -> tags.firstOrNull { it == "HDR10+" || it == "HDR10" }
                }
                res?.let { badges += it }
                if (dv) badges += "Dolby Vision"
                hdr?.let { badges += it }
                val fps = v.frameRate.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.3f", it).trimEnd('0').trimEnd('.') + " fps" }
                video = listOfNotNull(
                    listOfNotNull(res, if (dv) "Dolby Vision" else null, hdr).joinToString(" "),
                    videoCodec(v), fps,
                ).filter { it.isNotBlank() }.joinToString(" · ")
            }
            val audio = tracks.filter { it.first == C.TRACK_TYPE_AUDIO }.map { (_, f) ->
                listOfNotNull(f.label?.takeIf { it.isNotBlank() } ?: langName(f.language), audioCodec(f, tags), channels(f.channelCount))
                    .joinToString(" · ")
            }.filter { it.isNotBlank() }.distinct()
            tracks.firstOrNull { it.first == C.TRACK_TYPE_AUDIO }?.second?.let { a ->
                audioCodec(a, tags)?.takeIf { it.contains("Atmos") || it.startsWith("DTS") || it.contains("TrueHD") }?.let { badges += it }
            }
            val subs = tracks.filter { it.first == C.TRACK_TYPE_TEXT }.map { (_, f) ->
                val kind = when (f.sampleMimeType) {
                    MimeTypes.APPLICATION_PGS -> "PGS"
                    MimeTypes.APPLICATION_VOBSUB -> "VobSub"
                    MimeTypes.TEXT_SSA -> "ASS"
                    else -> null
                }
                listOfNotNull(langName(f.language) ?: f.label, f.label?.takeIf { l -> langName(f.language) != null && l.isNotBlank() && !l.equals(langName(f.language), true) }, kind)
                    .joinToString(" · ")
            }.filter { it.isNotBlank() }.distinct()
            return MediaInfo(video, audio, subs, badges.distinct(), System.currentTimeMillis())
        }
    }
}
