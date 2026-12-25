package com.mhmmtbg.nastv

import com.mhmmtbg.nastv.data.ItemPrefs
import com.mhmmtbg.nastv.data.LibraryData
import com.mhmmtbg.nastv.data.Movie
import com.mhmmtbg.nastv.data.Progress
import com.mhmmtbg.nastv.library.Ratings
import com.mhmmtbg.nastv.library.Similarity
import com.mhmmtbg.nastv.library.SyncMerge
import com.mhmmtbg.nastv.net.MetaClient
import com.mhmmtbg.nastv.player.DisplayMatch
import com.mhmmtbg.nastv.player.DisplayMatch.ModeSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayMatchTest {
    private val m1080p60 = ModeSpec(1, 1920, 1080, 60f)
    private val m1080p24 = ModeSpec(2, 1920, 1080, 23.976f)
    private val m2160p60 = ModeSpec(3, 3840, 2160, 60f)
    private val m2160p24 = ModeSpec(4, 3840, 2160, 23.976f)
    private val m2160p50 = ModeSpec(5, 3840, 2160, 50f)
    private val m2160p2400 = ModeSpec(6, 3840, 2160, 24f)
    private val all = listOf(m1080p60, m1080p24, m2160p60, m2160p24, m2160p50, m2160p2400)

    @Test fun neverChangesResolutionOnlyRefresh() =
        assertEquals(m1080p24, DisplayMatch.pick(all, m1080p60, 3840, 1600, 23.976f))

    @Test fun exact24fpsPicks24Hz() =
        assertEquals(m2160p2400, DisplayMatch.pick(all, m2160p60, 3840, 2160, 24f))

    @Test fun hdFilmKeepsResolution() =
        assertEquals(m1080p24, DisplayMatch.pick(all, m1080p60, 1920, 800, 23.976f))

    @Test fun pal25fpsUses50Hz() =
        assertEquals(m2160p50, DisplayMatch.pick(all, m2160p60, 3840, 2160, 25f))

    @Test fun alreadyMatchingNoChange() =
        assertNull(DisplayMatch.pick(all, m2160p24, 3840, 2160, 23.976f))

    @Test fun singleModeNoChange() =
        assertNull(DisplayMatch.pick(listOf(m1080p60), m1080p60, 3840, 2160, 23.976f))
}

class SyncMergeTest {
    private fun movie(path: String, tried: Boolean, at: Long, ver: Int, title: String) =
        Movie(id = path, path = path, fileName = path, parsedTitle = title, title = title, metaTried = tried, metaAt = at, metaVersion = ver)

    @Test fun newestProgressWins() {
        val a = mapOf("x" to Progress(10, 100, 1), "y" to Progress(50, 100, 5))
        val b = mapOf("x" to Progress(70, 100, 3), "y" to Progress(20, 100, 2), "z" to Progress(1, 100, 1))
        val m = SyncMerge.progress(a, b)
        assertEquals(70L, m["x"]!!.position)
        assertEquals(50L, m["y"]!!.position)
        assertEquals(3, m.size)
    }

    @Test fun newestItemPrefsWin() {
        val m = SyncMerge.items(mapOf("a" to ItemPrefs(subDelayMs = 100, updatedAt = 1)), mapOf("a" to ItemPrefs(subDelayMs = 900, updatedAt = 2)))
        assertEquals(900L, m["a"]!!.subDelayMs)
    }

    @Test fun libraryPrefersFetchedAndNewerVersion() {
        val local = LibraryData(movies = listOf(movie("a.mkv", true, 100, 3, "Eski"), movie("b.mkv", false, 0, 0, "Yerel")))
        val remote = LibraryData(movies = listOf(movie("a.mkv", true, 50, 4, "Yeni sürüm"), movie("b.mkv", true, 10, 4, "Uzak")))
        val m = SyncMerge.library(local, remote).movies.associateBy { it.path }
        assertEquals("Yeni sürüm", m["a.mkv"]!!.title)
        assertEquals("Uzak", m["b.mkv"]!!.title)
    }
}

class SmallLogicTest {
    @Test fun ratingsMerge() {
        val r = Ratings.merge(null, 8.06, 74, mapOf("rt" to "91"))
        assertEquals("8.1", r["imdb"])
        assertEquals("91", r["rt"])
        assertEquals("74", r["mc"])
        val r2 = Ratings.merge("7.5", 8.0, 50, mapOf("mc" to "61"))
        assertEquals("7.5", r2["imdb"])
        assertEquals("61", r2["mc"])
        assertEquals(emptyMap<String, String>(), Ratings.merge("0", null, null, null))
    }

    @Test fun similarityNeedsSharedGenres() {
        val items = listOf("a" to listOf("Dram", "Bilimkurgu"), "b" to listOf("Komedi"), "c" to listOf("Dram", "Bilimkurgu", "Gerilim"))
        val r = Similarity.rank(items, listOf("Dram", "Bilimkurgu"), null, emptyList(), 10,
            genresOf = { it.second }, directorOf = { null }, castOf = { emptyList() }, ratingOf = { null })
        assertEquals(listOf("a", "c"), r.map { it.first })
    }

    @Test fun runtimeParsing() {
        assertEquals(142, MetaClient.runtimeMinutes("2h 22min"))
        assertEquals(95, MetaClient.runtimeMinutes("95 min"))
        assertNull(MetaClient.runtimeMinutes(""))
    }

    @Test fun imdbImageResized() {
        assertEquals(
            "https://m.media-amazon.com/images/M/abc@._V1_QL75_UX300_.jpg",
            MetaClient.imdbImg("https://m.media-amazon.com/images/M/abc@._V1_.jpg", 300),
        )
    }

    @Test fun nameNormalization() {
        assertEquals(MetaClient.normName("Rebecca Ferguson"), MetaClient.normName("rebecca  ferguson"))
        assertEquals(MetaClient.normName("Penélope Cruz"), MetaClient.normName("Penelope Cruz"))
    }
}

class WhereToWatchTest {
    private fun node(json: String) = com.mhmmtbg.nastv.net.parseObject(json)

    @Test fun groupsOffersPerProvider() {
        val n = node(
            """{"content":{"title":"Dune","originalReleaseYear":2021,"externalIds":{"imdbId":"tt1160419"}},
               "offers":[
                 {"monetizationType":"FLATRATE","presentationType":"_4K","standardWebURL":"https://a/1","package":{"clearName":"HBO Max"}},
                 {"monetizationType":"FLATRATE","presentationType":"HD","standardWebURL":"https://a/2","package":{"clearName":"HBO Max"}},
                 {"monetizationType":"BUY","presentationType":"HD","standardWebURL":"https://b/1","package":{"clearName":"Apple TV"}},
                 {"monetizationType":"RENT","presentationType":"HD","standardWebURL":"https://b/1","package":{"clearName":"Apple TV"}}
               ]}"""
        )
        val o = com.mhmmtbg.nastv.net.WhereToWatch.offersOf(n)
        assertEquals(listOf("HBO Max", "Apple TV"), o.map { it.provider })
        assertEquals(listOf("Abonelik"), o[0].kinds)
        assertEquals("4K", o[0].quality)
        assertEquals("https://a/1", o[0].url)
        assertEquals(listOf("Kirala", "Satın al"), o[1].kinds)
    }

    @Test fun picksNodeByImdbThenYear() {
        val a = node("""{"content":{"originalReleaseYear":1984,"externalIds":{"imdbId":"tt0087182"}}}""")
        val b = node("""{"content":{"originalReleaseYear":2021,"externalIds":{"imdbId":"tt1160419"}}}""")
        assertEquals(b, com.mhmmtbg.nastv.net.WhereToWatch.pickNode(listOf(a, b), "tt1160419", 2021))
        val c = node("""{"content":{"originalReleaseYear":2021,"externalIds":{}}}""")
        assertEquals(c, com.mhmmtbg.nastv.net.WhereToWatch.pickNode(listOf(a, c), "tt9999999", 2021))
        assertNull(com.mhmmtbg.nastv.net.WhereToWatch.pickNode(listOf(a), "tt9999999", 2021))
    }
}

class PresentationTest {
    private fun cast(vararg n: String) = n.map { com.mhmmtbg.nastv.data.CastMember(it) }
    private fun person(n: String, photo: String? = null) = com.mhmmtbg.nastv.net.Person(n, "rol", photo)

    @Test fun leadActorsStayFirst() {
        val r = com.mhmmtbg.nastv.library.CastMerge.merge(
            cast("Marlon Brando", "Al Pacino"),
            listOf(person("Roman Coppola", "r.jpg"), person("Vito Scotti"), person("Al Pacino", "a.jpg"), person("Sofia Coppola", "s.jpg")),
        )
        assertEquals(listOf("Marlon Brando", "Al Pacino", "Roman Coppola", "Sofia Coppola", "Vito Scotti"), r.map { it.name })
        assertEquals("a.jpg", r[1].profile)
        assertEquals("rol", r[1].character)
    }

    @Test fun encyclopediaSuffixRemoved() {
        assertEquals("Oppenheimer", com.mhmmtbg.nastv.data.cleanTitle("Oppenheimer (film)"))
        assertEquals("Gladyatör", com.mhmmtbg.nastv.data.cleanTitle("Gladyatör (2000 film)"))
        assertEquals("Dark", com.mhmmtbg.nastv.data.cleanTitle("Dark (dizi)"))
        assertEquals("Birdman (Cahilliğin Umulmayan Erdemi)", com.mhmmtbg.nastv.data.cleanTitle("Birdman (Cahilliğin Umulmayan Erdemi)"))
    }

    @Test fun fileYearWinsWhenClose() {
        fun y(parsed: Int?, meta: Int?) = Movie(id = "x", path = "x", fileName = "x", parsedTitle = "x", parsedYear = parsed, year = meta).displayYear
        assertEquals(2001, y(2001, 2003))
        assertEquals(1998, y(2010, 1998))
        assertEquals(2014, y(null, 2014))
    }

    @Test fun sameContentIgnoresScanTime() {
        val a = LibraryData(lastScan = 1); val b = LibraryData(lastScan = 2)
        org.junit.Assert.assertTrue(a.sameContent(b))
    }

    @Test fun focusScrollKeepsNeighbourVisible() {
        val s = com.mhmmtbg.nastv.ui.tv.MarginScroll(50f)
        assertEquals(0f, s.calculateScrollDistance(100f, 200f, 1000f))
        assertEquals(-40f, s.calculateScrollDistance(10f, 200f, 1000f))
        assertEquals(150f, s.calculateScrollDistance(900f, 200f, 1000f))
    }
}

class TrTextTest {
    @Test fun awards() {
        assertEquals("1 Oscar · 45 ödül, 148 adaylık", com.mhmmtbg.nastv.ui.TrText.awards("Won 1 Oscar. 45 wins & 148 nominations total"))
        assertEquals("4 Oscar · 165 ödül, 139 adaylık", com.mhmmtbg.nastv.ui.TrText.awards("Won 4 Oscars. 165 wins & 139 nominations total"))
        assertEquals("3 ödül", com.mhmmtbg.nastv.ui.TrText.awards("3 wins"))
        assertEquals("Başka bir metin", com.mhmmtbg.nastv.ui.TrText.awards("Başka bir metin"))
    }

    @Test fun countries() {
        assertEquals("ABD, Fransa", com.mhmmtbg.nastv.ui.TrText.country("United States, France"))
        assertEquals("Atlantis", com.mhmmtbg.nastv.ui.TrText.country("Atlantis"))
    }
}
