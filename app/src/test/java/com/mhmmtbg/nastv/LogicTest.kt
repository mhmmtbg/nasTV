package com.mhmmtbg.nastv

import com.mhmmtbg.nastv.data.ItemPrefs
import com.mhmmtbg.nastv.data.LibraryData
import com.mhmmtbg.nastv.data.Movie
import com.mhmmtbg.nastv.data.Progress
import com.mhmmtbg.nastv.library.Ratings
import com.mhmmtbg.nastv.library.Similarity
import com.mhmmtbg.nastv.library.SyncMerge
import com.mhmmtbg.nastv.media.BlockCache
import com.mhmmtbg.nastv.net.MetaClient
import com.mhmmtbg.nastv.player.DisplayMatch
import com.mhmmtbg.nastv.player.DisplayMatch.ModeSpec
import org.junit.Assert.assertArrayEquals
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

    @Test fun blockCacheReadsCorrectlyWithFewFetches() {
        val data = ByteArray(1_000_000) { (it % 251).toByte() }
        val cache = BlockCache(data.size.toLong(), 64 * 1024, 4) { pos, buf, n ->
            System.arraycopy(data, pos.toInt(), buf, 0, n); n
        }
        val out = ByteArray(5000)
        for (i in 0 until 50) {
            val pos = 100_000L + i * 1000
            assertEquals(1000, cache.read(pos, out, 0, 1000))
            assertArrayEquals(data.copyOfRange(pos.toInt(), pos.toInt() + 1000), out.copyOf(1000))
        }
        // 50 küçük okuma yalnızca 1-2 ağ okuması yapmalı
        org.junit.Assert.assertTrue("fetches=${cache.fetches}", cache.fetches <= 2)
        // blok sınırını aşan okuma
        assertEquals(5000, cache.read(65_000, out, 0, 5000))
        assertArrayEquals(data.copyOfRange(65_000, 70_000), out)
        // dosya sonu
        assertEquals(10, cache.read(999_990, out, 0, 5000))
        assertEquals(-1, cache.read(1_000_000, out, 0, 10))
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
