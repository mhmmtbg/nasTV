package com.mhmmtbg.nastv.player

import java.io.File

/** Zamanı ayarlanabilir altyazı satırı (ms). */
data class Cue(val start: Long, val end: Long, val text: String)

/**
 * Harici altyazıları kendimiz çiziyoruz; böylece gecikme ve kare hızı düzeltmesi
 * oynatmayı durdurmadan anında uygulanabiliyor.
 */
object SubtitleCues {

    private val SRT_TIME = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val VTT_SHORT = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{3})""")
    private val TAGS = Regex("""<[^>]+>""")
    private val ASS_TAGS = Regex("""\{[^}]*\}""")

    fun load(f: File): List<Cue> {
        val text = f.readText(Charsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n').removePrefix("﻿")
        val ext = f.name.substringAfterLast('.').lowercase()
        val cues = when {
            ext == "ass" || ext == "ssa" || text.contains("[Events]") -> parseAss(text)
            else -> parseSrt(text)
        }
        return cues.filter { it.text.isNotBlank() && it.end > it.start }.sortedBy { it.start }
    }

    private fun ms(h: String?, m: String, s: String, frac: String): Long {
        val f = frac.padEnd(3, '0').take(3).toLong()
        return ((h?.toLongOrNull() ?: 0L) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + f
    }

    private fun clean(t: String): String =
        t.replace(TAGS, "").replace(ASS_TAGS, "").replace("&nbsp;", " ").replace("&amp;", "&")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    fun parseSrt(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        val lines = text.split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val m = SRT_TIME.find(line)
            val start: Long
            val end: Long
            if (m != null) {
                val g = m.groupValues
                start = ms(g[1], g[2], g[3], g[4]); end = ms(g[5], g[6], g[7], g[8])
            } else {
                val v = VTT_SHORT.find(line)
                if (v == null) { i++; continue }
                val g = v.groupValues
                start = ms(g[1].ifEmpty { null }, g[2], g[3], g[4]); end = ms(g[5].ifEmpty { null }, g[6], g[7], g[8])
            }
            i++
            val sb = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                // Bir sonraki zaman satırına geldiysek dur (boş satırsız dosyalar için)
                if (SRT_TIME.containsMatchIn(lines[i])) break
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(lines[i])
                i++
            }
            var body = sb.toString()
            // Sonraki bloğun sıra numarası yanlışlıkla eklendiyse at
            if (i < lines.size && SRT_TIME.containsMatchIn(lines[i])) {
                val ls = body.lines()
                if (ls.size > 1 && ls.last().trim().all { it.isDigit() }) body = ls.dropLast(1).joinToString("\n")
            }
            out += Cue(start, end, clean(body))
        }
        return out
    }

    private fun assTime(t: String): Long? {
        val p = t.trim().split(':')
        if (p.size != 3) return null
        val sec = p[2].split('.')
        val cs = sec.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0L
        return ((p[0].toLongOrNull() ?: return null) * 3600 + (p[1].toLongOrNull() ?: return null) * 60 +
            (sec[0].toLongOrNull() ?: return null)) * 1000 + cs * 10
    }

    fun parseAss(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        var format: List<String> = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        var inEvents = false
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.startsWith("[")) { inEvents = line.equals("[Events]", true); continue }
            if (!inEvents) continue
            if (line.startsWith("Format:", true)) {
                format = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                continue
            }
            if (!line.startsWith("Dialogue:", true)) continue
            val parts = line.substringAfter(':').split(',', limit = format.size)
            if (parts.size < format.size) continue
            val start = assTime(parts[format.indexOf("start").coerceAtLeast(0)]) ?: continue
            val end = assTime(parts[format.indexOf("end").coerceAtLeast(0)]) ?: continue
            val txt = parts.last().replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
            out += Cue(start, end, clean(txt))
        }
        return out
    }

    /** Görünen zaman = orijinal × oran + gecikme. Verilen anda gösterilecek metin. */
    fun textAt(cues: List<Cue>, posMs: Long, delayMs: Long, ratio: Double): String? {
        if (cues.isEmpty()) return null
        val t = ((posMs - delayMs) / ratio).toLong()
        var lo = 0
        var hi = cues.size - 1
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].start <= t) { idx = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (idx < 0) return null
        val sb = ArrayList<String>()
        var j = idx
        // Çakışan satırları da göster
        while (j >= 0 && idx - j < 6) {
            val c = cues[j]
            if (c.start <= t && t < c.end) sb.add(0, c.text)
            j--
        }
        return sb.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** Konuma yakın satırlar (elle eşleme listesi için). */
    fun around(cues: List<Cue>, posMs: Long, delayMs: Long, ratio: Double, before: Int = 6, after: Int = 10): List<Cue> {
        if (cues.isEmpty()) return emptyList()
        val t = ((posMs - delayMs) / ratio).toLong()
        val idx = cues.indexOfFirst { it.start >= t }.let { if (it < 0) cues.size - 1 else it }
        return cues.subList((idx - before).coerceAtLeast(0), (idx + after).coerceAtMost(cues.size))
    }
}
