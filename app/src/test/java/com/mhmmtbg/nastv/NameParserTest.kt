package com.mhmmtbg.nastv

import com.mhmmtbg.nastv.library.NameParser
import com.mhmmtbg.nastv.library.NameParser.Parsed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NameParserTest {

    @Test fun movieFromYearFolder() {
        val p = NameParser.parse("plex/Filmler/Dune (2021)/Dune.Part.One.2021.2160p.mkv", 2) as Parsed.MovieP
        assertEquals("Dune", p.title)
        assertEquals(2021, p.year)
    }

    @Test fun movieWithNumberInTitle() {
        val p = NameParser.parse("plex/Filmler/Blade.Runner.2049.2017.1080p.BluRay.mkv", 2) as Parsed.MovieP
        assertEquals("Blade Runner 2049", p.title)
        assertEquals(2017, p.year)
    }

    @Test fun episodeInSeasonFolder() {
        val p = NameParser.parse("plex/Diziler/Silo/Season 1/Silo.S01E02.720p.mkv", 2) as Parsed.EpisodeP
        assertEquals("Silo", p.showTitle)
        assertEquals(1, p.season)
        assertEquals(2, p.episode)
        // "720p" bölüm numarası sanılmamalı
        assertNull(p.episodeEnd)
    }

    @Test fun multiEpisodeFile() {
        val p = NameParser.parse("Show/Show.S01E01E02.mkv", 0) as Parsed.EpisodeP
        assertEquals(1, p.episode)
        assertEquals(2, p.episodeEnd)
    }

    @Test fun xStyleEpisode() {
        val p = NameParser.parse("Diziler/Lost/Lost 1x05.mkv", 1) as Parsed.EpisodeP
        assertEquals(1, p.season)
        assertEquals(5, p.episode)
        assertEquals("Lost", p.showTitle)
    }

    @Test fun sameShowSameKeyAcrossSeasons() {
        val a = NameParser.parse("plex/Diziler/Silo/Season 1/Silo.S01E01.mkv", 2) as Parsed.EpisodeP
        val b = NameParser.parse("plex/Diziler/Silo/Season 2/Silo.S02E01.mkv", 2) as Parsed.EpisodeP
        assertEquals(a.showKey, b.showKey)
    }

    @Test fun mediaTags() {
        val t = NameParser.mediaTags("Movie.2023.2160p.DV.HDR10+.TrueHD.Atmos.mkv")
        assertTrue("4K" in t)
        assertTrue("Dolby Vision" in t)
        assertTrue("HDR10+" in t)
        assertTrue("Dolby Atmos" in t)
        assertFalse("HDR10" in t)
        assertFalse("1080p" in t)
    }

    @Test fun personalVideosDetected() {
        assertTrue(NameParser.isPersonal("IMG_20230101_120000.mp4"))
        assertTrue(NameParser.isPersonal("VID-20230101-WA0001.mp4"))
        assertTrue(NameParser.isPersonal("20230514_183012.mp4"))
        assertFalse(NameParser.isPersonal("Inception.2010.1080p.mkv"))
        assertFalse(NameParser.isPersonal("Silo.S01E01.mkv"))
    }

    @Test fun subtitleLanguage() {
        assertEquals("tr", NameParser.subLang("Movie", "Movie.tr.srt"))
        assertEquals("en", NameParser.subLang("Movie", "Movie.eng.srt"))
        assertEquals("tr", NameParser.subLang("Movie", "Movie.srt"))
    }

    @Test fun samplesSkipped() {
        assertTrue(NameParser.isSample("sample.mkv", 50L * 1024 * 1024))
        assertFalse(NameParser.isSample("Movie.mkv", 2L * 1024 * 1024 * 1024))
    }
}
