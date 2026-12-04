package com.mhmmtbg.nastv.net

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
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

/** IMDb'nin kendi (anahtarsız) GraphQL servisinden gelen bilgiler; Cinemeta'da eksik kalanları tamamlar. */
data class ImdbInfo(
    val title: String? = null,
    val originalTitle: String? = null,
    val year: Int? = null,
    val plot: String? = null,
    val runtime: Int? = null,
    val genres: List<String> = emptyList(),
    val poster: String? = null,
    val rating: Double? = null,
    val metascore: Int? = null,
    val released: String? = null,
    val countries: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val cast: List<Person> = emptyList(),
)

/** Oyuncu ve fotoğrafı (Wikidata / TVmaze). */
data class Person(val name: String, val character: String?, val photo: String?)

/**
 * Anahtar gerektirmeyen açık kaynaklar:
 *  - Cinemeta (Stremio'nun açık meta servisi): arama, afiş, arka plan, özet, oyuncular, bölümler
 *  - IMDb öneri servisi: yedek arama
 *  - Wikidata + Türkçe Vikipedi: Türkçe ad ve özet
 */
class MetaClient(private val http: OkHttpClient) {

    private val cinemeta = "https://v3-cinemeta.strem.io"
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(8) { r -> Thread(r, "meta").apply { isDaemon = true } }

    private fun getJson(url: String): JsonObject? {
        val req = Request.Builder().url(url)
            .header("User-Agent", META_UA)
            .header("Accept", "application/json")
            .build()
        // Yoğunluk (429/503) olursa kısa bir beklemeyle iki kez daha dene
        for (attempt in 0..2) {
            http.newCall(req).execute().use { r ->
                if (r.code == 404) return null
                if ((r.code == 429 || r.code >= 500) && attempt < 2) {
                    Thread.sleep(1500L * (attempt + 1))
                    return@use
                }
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val body = r.body?.string() ?: return null
                return parseObject(body)
            }
        }
        return null
    }

    private fun imdbGql(query: String, imdb: String): JsonObject? {
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("query", JsonPrimitive(query))
            put("variables", kotlinx.serialization.json.buildJsonObject { put("id", JsonPrimitive(imdb)) })
        }.toString()
        val req = Request.Builder().url("https://caching.graphql.imdb.com/")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 12) nasTV")
            .header("Accept", "application/json")
            .header("x-imdb-user-language", "en-US")
            .header("x-imdb-user-country", "US")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val o = parseObject(r.body?.string() ?: return null) ?: return null
            return o.obj("data")?.obj("title")
        }
    }

    /** IMDb'den özet, süre, tür, puan, Metacritic, yönetmen/senarist ve fotoğraflı oyuncu listesi. */
    fun imdbTitle(imdb: String): ImdbInfo? {
        // Dört sorgu aynı anda gönderilir
        val coreF = pool.submit<JsonObject?> { runCatching {
            imdbGql(
                """query T(${'$'}id: ID!) { title(id: ${'$'}id) {
                    titleText { text } originalTitleText { text } releaseYear { year }
                    runtime { seconds } ratingsSummary { aggregateRating }
                    plot { plotText { plainText } } genres { genres { text } } primaryImage { url }
                    releaseDate { day month year } countriesOfOrigin { countries { text } }
                } }""",
                imdb,
            )
        }.getOrNull() }
        val metaF = pool.submit<JsonObject?> { runCatching {
            imdbGql("""query T(${'$'}id: ID!) { title(id: ${'$'}id) { metacritic { metascore { score } } } }""", imdb)
        }.getOrNull() }
        val castQ = { withChars: Boolean ->
            imdbGql(
                """query T(${'$'}id: ID!) { title(id: ${'$'}id) {
                    credits(first: 30, filter: { categories: ["cast"] }) { edges { node {
                        name { nameText { text } primaryImage { url } }
                        ${if (withChars) "... on Cast { characters { name } }" else ""}
                    } } }
                } }""",
                imdb,
            )
        }
        val castF = pool.submit<JsonObject?> { runCatching { castQ(true) }.getOrNull() ?: runCatching { castQ(false) }.getOrNull() }
        val crewF = pool.submit<JsonObject?> { runCatching {
            imdbGql(
                """query T(${'$'}id: ID!) { title(id: ${'$'}id) {
                    directors: credits(first: 3, filter: { categories: ["director"] }) { edges { node { name { nameText { text } } } } }
                    writers: credits(first: 4, filter: { categories: ["writer"] }) { edges { node { name { nameText { text } } } } }
                } }""",
                imdb,
            )
        }.getOrNull() }
        fun <T> java.util.concurrent.Future<T>.safe(): T? = runCatching { get(30, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull()
        val core = coreF.safe()
        val meta = metaF.safe()
        val castObj = castF.safe()
        val crew = crewF.safe()
        if (core == null && castObj == null) return null

        fun names(o: JsonObject?, key: String): List<String> =
            o?.obj(key)?.arr("edges")?.objects()?.mapNotNull { it.obj("node")?.obj("name")?.obj("nameText")?.s("text") }?.distinct() ?: emptyList()

        val cast = castObj?.obj("credits")?.arr("edges")?.objects()?.mapNotNull { e ->
            val n = e.obj("node") ?: return@mapNotNull null
            val nm = n.obj("name") ?: return@mapNotNull null
            val name = nm.obj("nameText")?.s("text") ?: return@mapNotNull null
            val ch = n.arr("characters")?.objects()?.firstOrNull()?.s("name")
            Person(name, ch, nm.obj("primaryImage")?.s("url")?.let { imdbImg(it, 300) })
        }?.distinctBy { it.name } ?: emptyList()
        val rd = core?.obj("releaseDate")
        val released = rd?.let { r ->
            val y = r.i("year") ?: return@let null
            val m = r.i("month") ?: return@let null
            val d = r.i("day") ?: 1
            String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", y, m, d)
        }
        return ImdbInfo(
            title = core?.obj("titleText")?.s("text"),
            originalTitle = core?.obj("originalTitleText")?.s("text"),
            year = core?.obj("releaseYear")?.i("year"),
            plot = core?.obj("plot")?.obj("plotText")?.s("plainText"),
            runtime = core?.obj("runtime")?.i("seconds")?.let { it / 60 }?.takeIf { it > 0 },
            genres = core?.obj("genres")?.arr("genres")?.objects()?.mapNotNull { it.s("text") } ?: emptyList(),
            poster = core?.obj("primaryImage")?.s("url")?.let { imdbImg(it, 500) },
            rating = core?.obj("ratingsSummary")?.d("aggregateRating")?.takeIf { it > 0 },
            metascore = meta?.obj("metacritic")?.obj("metascore")?.i("score"),
            released = released,
            countries = core?.obj("countriesOfOrigin")?.arr("countries")?.objects()?.mapNotNull { it.s("text") } ?: emptyList(),
            directors = names(crew, "directors"),
            writers = names(crew, "writers"),
            cast = cast,
        )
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
        // Sonuç yoksa ya da hiçbiri dosyadaki yıla uymuyorsa (ör. aynı adlı yeni çekim) IMDb önerilerine de bak
        val yearMiss = year != null && hits.none { h -> h.year != null && abs(h.year - year) <= 1 }
        if (hits.isEmpty() || yearMiss) {
            try {
                imdbSuggest(type, query).forEach { h -> if (hits.none { it.imdbId == h.imdbId }) hits += h }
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

    /** Cinemeta katalogları: "top" (popüler), "imdbRating" (en yüksek puanlı); isteğe bağlı tür süzgeci. */
    fun catalog(type: String, id: String, genre: String? = null): List<MetaHit> {
        val extra = genre?.let { "/genre=${enc(it)}" } ?: ""
        return getJson("$cinemeta/catalog/$type/$id$extra.json")?.arr("metas")?.objects()?.mapNotNull { m ->
            val imdb = m.s("imdb_id") ?: m.s("id") ?: return@mapNotNull null
            if (!imdb.startsWith("tt")) return@mapNotNull null
            MetaHit(imdb, m.s("name") ?: return@mapNotNull null, yearOf(m, "releaseInfo", "year"), m.s("poster"), type)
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


    /**
     * Wikidata SPARQL: filmin/dizinin oyuncu kadrosu ve Wikimedia Commons fotoğrafları (anahtarsız).
     */
    fun wikidataCast(imdb: String): List<Person> {
        val q = """
            SELECT ?actor ?actorLabel ?image ?ord ?roleLabel ?charName WHERE {
              ?film wdt:P345 "$imdb" .
              ?film p:P161 ?st .
              ?st ps:P161 ?actor .
              OPTIONAL { ?actor wdt:P18 ?image . }
              OPTIONAL { ?st pq:P1545 ?ord . }
              OPTIONAL { ?st pq:P453 ?role . }
              OPTIONAL { ?st pq:P4633 ?charName . }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "tr,en". }
            } LIMIT 80
        """.trimIndent()
        val url = "https://query.wikidata.org/sparql".toHttpUrl().newBuilder()
            .addQueryParameter("query", q)
            .addQueryParameter("format", "json")
            .build().toString()
        val rows = getJson(url)?.obj("results")?.arr("bindings")?.objects() ?: return emptyList()
        fun v(o: JsonObject, k: String): String? = o.obj(k)?.s("value")
        val seen = LinkedHashMap<String, Pair<Int, Person>>()
        rows.forEachIndexed { idx, r ->
            val id = v(r, "actor") ?: return@forEachIndexed
            val name = v(r, "actorLabel")?.takeIf { !it.matches(Regex("""Q\d+""")) } ?: return@forEachIndexed
            val photo = v(r, "image")?.let { commonsThumb(it) }
            val role = v(r, "charName") ?: v(r, "roleLabel")?.takeIf { !it.matches(Regex("""Q\d+""")) }
            val ord = v(r, "ord")?.toIntOrNull() ?: (1000 + idx)
            val prev = seen[id]
            if (prev == null) seen[id] = ord to Person(name, role, photo)
            else seen[id] = minOf(prev.first, ord) to prev.second.copy(
                photo = prev.second.photo ?: photo, character = prev.second.character ?: role,
            )
        }
        return seen.values.sortedBy { it.first }.map { it.second }
    }

    /**
     * Wikidata "review score" kayıtları: Rotten Tomatoes (eleştirmen + izleyici) ve Metacritic.
     * Anahtar gerektirmez; anahtarlar: rt, rtAudience, mc.
     */
    fun wikidataRatings(imdb: String): Map<String, String> {
        val q = """
            SELECT ?score ?by ?methodLabel ?date WHERE {
              ?film wdt:P345 "$imdb" .
              ?film p:P444 ?st .
              ?st ps:P444 ?score .
              OPTIONAL { ?st pq:P447 ?by . }
              OPTIONAL { ?st pq:P459 ?method . }
              OPTIONAL { ?st pq:P585 ?date . }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
            } LIMIT 60
        """.trimIndent()
        val url = "https://query.wikidata.org/sparql".toHttpUrl().newBuilder()
            .addQueryParameter("query", q).addQueryParameter("format", "json").build().toString()
        val rows = getJson(url)?.obj("results")?.arr("bindings")?.objects() ?: return emptyMap()
        fun v(o: JsonObject, k: String): String? = o.obj(k)?.s("value")
        data class R(val key: String, val value: String, val date: String)
        val found = ArrayList<R>()
        for (r in rows) {
            val score = v(r, "score")?.trim() ?: continue
            val by = v(r, "by") ?: ""
            val method = (v(r, "methodLabel") ?: "").lowercase()
            val date = v(r, "date") ?: ""
            when {
                by.endsWith("/Q105584") -> {
                    val pct = Regex("""(\d{1,3})\s*%""").find(score)?.groupValues?.get(1) ?: continue
                    val key = if (method.contains("audience") || method.contains("popcorn")) "rtAudience" else "rt"
                    found += R(key, pct, date)
                }
                by.endsWith("/Q150248") -> {
                    val n = Regex("""^(\d{1,3})""").find(score)?.groupValues?.get(1) ?: continue
                    if (!score.contains("/10") || score.contains("/100")) found += R("mc", n, date)
                }
            }
        }
        // Her kaynak için en güncel kayıt
        return found.groupBy { it.key }.mapValues { (_, l) -> l.maxByOrNull { it.date }!!.value }
    }

    /** TVmaze: dizinin oyuncuları ve fotoğrafları (anahtarsız). */
    fun tvmazeCast(imdb: String): List<Person> {
        val show = getJson("https://api.tvmaze.com/lookup/shows?imdb=$imdb") ?: return emptyList()
        val id = show.i("id") ?: return emptyList()
        val req = Request.Builder().url("https://api.tvmaze.com/shows/$id/cast")
            .header("User-Agent", META_UA).header("Accept", "application/json").build()
        val body = http.newCall(req).execute().use { r -> if (!r.isSuccessful) return emptyList(); r.body?.string() ?: "[]" }
        val arr = LenientJson.parseToJsonElement(body) as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.objects().mapNotNull { c ->
            val person = c.obj("person") ?: return@mapNotNull null
            val name = person.s("name") ?: return@mapNotNull null
            val img = person.obj("image")?.let { it.s("medium") ?: it.s("original") }
            Person(name, c.obj("character")?.s("name"), img?.replace("http://", "https://"))
        }.distinctBy { it.name }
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

        /** Commons dosya adresini küçük boyutlu, https bağlantıya çevirir. */
        fun commonsThumb(u: String): String {
            val https = u.replace("http://", "https://")
            return if (https.contains("Special:FilePath")) "$https?width=300" else https
        }

        fun normName(n: String): String =
            java.text.Normalizer.normalize(n.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "").replace('ı', 'i').replace(Regex("[^a-z0-9]"), "")

        fun tmdbProfile(path: String): String =
            if (path.startsWith("http")) path else "https://image.tmdb.org/t/p/w185" + (if (path.startsWith("/")) path else "/$path")

        /** IMDb görselini küçük boyutta ister (asıl dosyalar birkaç MB olabiliyor). */
        fun imdbImg(url: String, width: Int): String =
            if (url.contains("._V1_")) url.substringBefore("._V1_") + "._V1_QL75_UX${width}_.jpg" else url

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
