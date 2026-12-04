package com.mhmmtbg.nastv.net

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Bir platformdaki seçenek: abonelik, kiralama, satın alma, ücretsiz. */
data class WatchOffer(val provider: String, val kinds: List<String>, val url: String?, val quality: String?)

/**
 * Türkiye'de yasal olarak nerede izlenebildiği (JustWatch'ın herkese açık servisi; anahtar gerektirmez).
 * Bulunamazsa boş liste döner.
 */
class WhereToWatch(private val http: OkHttpClient) {

    private val query = """
        query Search(${'$'}filter: TitleFilter!, ${'$'}country: Country!, ${'$'}language: Language!, ${'$'}first: Int!) {
          popularTitles(country: ${'$'}country, filter: ${'$'}filter, first: ${'$'}first) {
            edges { node {
              objectType
              content(country: ${'$'}country, language: ${'$'}language) { title originalReleaseYear externalIds { imdbId } }
              offers(country: ${'$'}country, platform: WEB) {
                monetizationType presentationType standardWebURL
                package { clearName technicalName }
              }
            } }
          }
        }
    """.trimIndent()

    fun find(imdb: String, title: String, year: Int?, isShow: Boolean): List<WatchOffer> {
        val body = buildJsonObject {
            put("query", query)
            put("variables", buildJsonObject {
                put("first", 8)
                put("country", "TR")
                put("language", "tr")
                put("filter", buildJsonObject {
                    put("searchQuery", title)
                    put("objectTypes", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive(if (isShow) "SHOW" else "MOVIE"))))
                })
            })
        }.toString()
        val req = Request.Builder().url("https://apis.justwatch.com/graphql")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 12) nasTV")
            .header("Accept", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val nodes = http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return emptyList()
            parseObject(r.body?.string() ?: return emptyList())
                .obj("data")?.obj("popularTitles")?.arr("edges")?.objects()?.mapNotNull { it.obj("node") } ?: emptyList()
        }
        val node = pickNode(nodes, imdb, year) ?: return emptyList()
        return offersOf(node)
    }

    companion object {
        fun pickNode(nodes: List<JsonObject>, imdb: String, year: Int?): JsonObject? =
            nodes.firstOrNull { it.obj("content")?.obj("externalIds")?.s("imdbId") == imdb }
                ?: nodes.firstOrNull { n ->
                    val y = n.obj("content")?.i("originalReleaseYear")
                    year != null && y != null && kotlin.math.abs(y - year) <= 1 &&
                        n.obj("content")?.obj("externalIds")?.s("imdbId") == null
                }

        private val KIND = mapOf(
            "FLATRATE" to "Abonelik", "FREE" to "Ücretsiz", "ADS" to "Reklamlı ücretsiz",
            "RENT" to "Kirala", "BUY" to "Satın al",
        )
        private val ORDER = listOf("Abonelik", "Ücretsiz", "Reklamlı ücretsiz", "Kirala", "Satın al")

        /** Aynı platformun farklı kalite/fiyat kayıtlarını tek satırda toplar. */
        fun offersOf(node: JsonObject): List<WatchOffer> {
            val offers = node.arr("offers")?.objects() ?: return emptyList()
            data class Acc(val kinds: LinkedHashSet<String>, var url: String?, val q: LinkedHashSet<String>)
            val byProvider = LinkedHashMap<String, Acc>()
            for (o in offers) {
                val name = o.obj("package")?.s("clearName") ?: continue
                val kind = KIND[o.s("monetizationType")] ?: continue
                val acc = byProvider.getOrPut(name) { Acc(LinkedHashSet(), null, LinkedHashSet()) }
                acc.kinds += kind
                if (acc.url == null) acc.url = o.s("standardWebURL")
                o.s("presentationType")?.let { q -> if (q != "_") acc.q += q.replace("_4K", "4K").replace("_", "") }
            }
            return byProvider.map { (n, a) ->
                WatchOffer(n, a.kinds.sortedBy { ORDER.indexOf(it) }, a.url, a.q.firstOrNull { it == "4K" } ?: a.q.firstOrNull())
            }.sortedBy { ORDER.indexOf(it.kinds.first()) }
        }
    }
}
