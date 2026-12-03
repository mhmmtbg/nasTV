package com.mhmmtbg.nastv.net

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import kotlin.math.abs

const val META_UA = "nasTV/0.2 (https://github.com/mhmmtbg/nasTV)"

data class MetaHit(
    val imdbId: String,
    val title: String,
    val year: Int?,
    val poster: String?,
    val type: String,
)

data class TrInfo(val title: String?, val overview: String?)

/**
 * Anahtar gerektirmeyen açık kaynaklar:
 *  - Cinemeta (Stremio'nun açık meta servisi): arama, afiş, arka plan, özet, oyuncular, bölümler
 *  - IMDb öneri servisi: yedek arama
 *  - Wikidata + Türkçe Vikipedi: Türkçe ad ve özet
 */
class MetaClient(private val http: OkHttpClient) {

    private val cinemeta = "https://v3-cinemeta.strem.io"

    private fun getJson(url: String): JsonObject? {
        val req = Request.Builder().url(url)
            .header("User-Agent", META_UA)
            .header("Accept", "application/json")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body?.string() ?: return null
            return parseObject(body)
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun yearOf(o: JsonObject, vararg keys: String): Int? {
        for (k in keys) {
            val p = o[k] as? JsonPrimitive ?: continue
            val y = p.content.take(4).toIntOrNull()
            if (y != null) return y
        }
        return null
    }

    /** @param type "movie" ya da "series" */
    fun search(type: String, query: String, year: Int?): List<MetaHit> {
        val hits = ArrayList<MetaHit>()
        var err: Exception? = null
        try {
            getJson("$cinemeta/catalog/$type/top/search=${enc(query)}.json")
                ?.arr("metas")?.objects()?.forEach { m ->
                    val id = m.s("imdb_id") ?: m.s("id") ?: return@forEach
                    if (!id.startsWith("tt")) return@forEach
                    hits += MetaHit(id, m.s("name") ?: query, yearOf(m, "releaseInfo", "year"), m.s("poster"), type)
                }
        } catch (e: Exception) {
            err = e
        }
        if (hits.isEmpty()) {
            try {
                hits += imdbSuggest(type, query)
            } catch (e: Exception) {
                if (err != null) throw e
            }
        }
        if (year == null) return hits
        return hits.sortedBy {
            val y = it.year
            when {
                y == year -> 0
                y != null && abs(y - year) <= 1 -> 1
                else -> 2
            }
        }
    }

    private fun imdbSuggest(type: String, query: String): List<MetaHit> {
        val q = query.lowercase().trim()
        val first = q.firstOrNull { it in 'a'..'z' || it in '0'..'9' } ?: 'x'
        val o = getJson("https://v3.sg.media-imdb.com/suggestion/$first/${enc(q)}.json") ?: return emptyList()
        return o.arr("d")?.objects()?.mapNotNull { d ->
            val id = d.s("id") ?: return@mapNotNull null
            if (!id.startsWith("tt")) return@mapNotNull null
            val qid = d.s("qid") ?: ""
            val isSeries = qid == "tvSeries" || qid == "tvMiniSeries"
            val isMovie = qid == "movie" || qid == "tvMovie" || qid == "video"
            if ((type == "series" && !isSeries) || (type == "movie" && !isMovie)) return@mapNotNull null
            MetaHit(id, d.s("l") ?: q, d.i("y"), d.obj("i")?.s("imageUrl"), type)
        } ?: emptyList()
    }

    fun meta(type: String, imdb: String): JsonObject? = getJson("$cinemeta/meta/$type/$imdb.json")?.obj("meta")

    /** Wikidata üzerinden Türkçe başlık ve Türkçe Vikipedi özeti. */
    fun turkish(imdb: String): TrInfo? {
        val searchUrl = "https://www.wikidata.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("list", "search")
            .addQueryParameter("srsearch", "haswbstatement:P345=$imdb")
            .addQueryParameter("srlimit", "1")
            .addQueryParameter("format", "json")
            .build().toString()
        val q = getJson(searchUrl)?.obj("query")?.arr("search")?.objects()?.firstOrNull()?.s("title") ?: return null
        val entUrl = "https://www.wikidata.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "wbgetentities")
            .addQueryParameter("ids", q)
            .addQueryParameter("props", "labels|sitelinks")
            .addQueryParameter("languages", "tr")
            .addQueryParameter("sitefilter", "trwiki")
            .addQueryParameter("format", "json")
            .build().toString()
        val e = getJson(entUrl)?.obj("entities")?.obj(q) ?: return null
        val label = e.obj("labels")?.obj("tr")?.s("value")
        val wikiTitle = e.obj("sitelinks")?.obj("trwiki")?.s("title")
        val extract = wikiTitle?.let { t ->
            runCatching {
                getJson("https://tr.wikipedia.org/api/rest_v1/page/summary/${enc(t.replace(' ', '_'))}")?.s("extract")
            }.getOrNull()
        }
        return TrInfo(label ?: wikiTitle, extract)
    }

    companion object {
        private val GENRES = mapOf(
            "action" to "Aksiyon", "adventure" to "Macera", "animation" to "Animasyon", "comedy" to "Komedi",
            "crime" to "Suç", "documentary" to "Belgesel", "drama" to "Dram", "family" to "Aile",
            "fantasy" to "Fantastik", "history" to "Tarih", "horror" to "Korku", "music" to "Müzik",
            "musical" to "Müzikal", "mystery" to "Gizem", "romance" to "Romantik", "sci-fi" to "Bilim Kurgu",
            "science fiction" to "Bilim Kurgu", "sport" to "Spor", "thriller" to "Gerilim", "war" to "Savaş",
            "western" to "Western", "biography" to "Biyografi", "reality-tv" to "Gerçeklik", "talk-show" to "Sohbet",
            "game-show" to "Yarışma", "news" to "Haber", "short" to "Kısa", "film-noir" to "Kara Film",
            "adult" to "Yetişkin", "anime" to "Anime",
        )

        fun trGenre(g: String): String = GENRES[g.lowercase().trim()] ?: g

        fun tmdbProfile(path: String): String =
            if (path.startsWith("http")) path else "https://image.tmdb.org/t/p/w185" + (if (path.startsWith("/")) path else "/$path")

        fun posterFallback(imdb: String) = "https://images.metahub.space/poster/medium/$imdb/img"
        fun backdropFallback(imdb: String) = "https://images.metahub.space/background/medium/$imdb/img"

        fun runtimeMinutes(s: String?): Int? {
            if (s.isNullOrBlank()) return null
            val h = Regex("""(\d+)\s*h""").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val m = Regex("""(\d+)\s*m""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                ?: if (h == 0) Regex("""(\d+)""").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0 else 0
            return (h * 60 + m).takeIf { it in 1..900 }
        }
    }
}
