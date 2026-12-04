package com.mhmmtbg.nastv

import com.mhmmtbg.nastv.player.Cue
import com.mhmmtbg.nastv.player.SubtitleCues
import com.mhmmtbg.nastv.subs.SubtitleManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleTest {

    private val srt = """
        1
        00:00:01,000 --> 00:00:03,500
        <i>Merhaba</i> dünya

        2
        00:00:05,000 --> 00:00:07,000
        İkinci satır
        devamı
    """.trimIndent()

    @Test fun parsesSrt() {
        val c = SubtitleCues.parseSrt(srt)
        assertEquals(2, c.size)
        assertEquals(1_000L, c[0].start)
        assertEquals(3_500L, c[0].end)
        assertEquals("Merhaba dünya", c[0].text)
        assertEquals("İkinci satır\ndevamı", c[1].text)
    }

    @Test fun parsesSrtWithoutBlankLines() {
        val c = SubtitleCues.parseSrt("1\n00:00:01,000 --> 00:00:02,000\nA\n2\n00:00:03,000 --> 00:00:04,000\nB")
        assertEquals(listOf("A", "B"), c.map { it.text })
    }

    @Test fun parsesAss() {
        val ass = """
            [Script Info]
            Title: x
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:02.50,0:00:04.00,Default,,0,0,0,,{\i1}Selam,{\i0} nasılsın\NNe haber
        """.trimIndent()
        val c = SubtitleCues.parseAss(ass)
        assertEquals(1, c.size)
        assertEquals(2_500L, c[0].start)
        assertEquals(4_000L, c[0].end)
        assertEquals("Selam, nasılsın\nNe haber", c[0].text)
    }

    @Test fun delayAndRatio() {
        val cues = listOf(Cue(10_000, 12_000, "x"))
        assertEquals("x", SubtitleCues.textAt(cues, 11_000, 0, 1.0))
        assertNull(SubtitleCues.textAt(cues, 11_000, 2_000, 1.0))      // 2 sn geç çıkıyor
        assertEquals("x", SubtitleCues.textAt(cues, 12_500, 2_000, 1.0))
        // 25 / 23.976 kare hızı farkı: orijinal 10 sn -> ~10.43 sn
        assertNull(SubtitleCues.textAt(cues, 10_200, 0, 25.0 / 23.976))
        assertEquals("x", SubtitleCues.textAt(cues, 10_600, 0, 25.0 / 23.976))
    }

    @Test fun overlappingLinesShownTogether() {
        val cues = listOf(Cue(0, 5_000, "a"), Cue(1_000, 3_000, "b"))
        assertEquals("a\nb", SubtitleCues.textAt(cues, 2_000, 0, 1.0))
    }

    @Test fun decodesTurkishEncodings() {
        val text = "Şoför çığlık attı"
        assertEquals(text, SubtitleManager.decode(text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, SubtitleManager.decode(text.toByteArray(charset("windows-1254"))))
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, SubtitleManager.decode(bom))
    }
}
