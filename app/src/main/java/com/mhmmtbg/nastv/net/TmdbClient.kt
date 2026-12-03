package com.mhmmtbg.nastv.net

import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class TmdbHit(
    val id: Int,
    val title: String,
    val year: String?,
    val poster: String?,
    val overview: String?,
)

/** TMDB v3 istemcisi. v3 API anahtarı (32 karakter) veya v4 okuma jetonu (Bearer) kabul eder. */
class TmdbClient(private val http: OkHttpClient, private val key: () -> String) {

    fun hasKey(): Boolean = key().isNotBlank()

    private fun get(path: String, params: Map<String, String?>): JsonObject {
        val k = key().trim()
        if (k.isEmpty()) throw IOException("TMDB API anahtarı girilmemiş")
        val bearer = k.length > 40
        val url = "https://api.themoviedb.org/3/$path".toHttpUrl().newBuilder().apply {
            params.forEach { (name, value) -> if (!value.isNullOrBlank()) addQueryParameter(name, value) }
            if (!bearer) addQueryParameter("api_key", k)
        }.build()
        val req = Request.Builder().url(url)
            .header("Accept", "application/json")
            .apply { if (bearer) header("Authorization", "Bearer $k") }
            .build()
        repeat(4) { attempt ->
            http.newCall(req).execute().use { r ->
                if (r.code == 429) {
                    Thread.sleep(1200L * (attempt + 1))
                    return@use
                }
                val body = r.body?.string() ?: ""
                if (r.code == 401) throw IOException("TMDB anahtarı geçersiz (401)")
                if (!r.isSuccessful) throw IOException("TMDB HTTP ${r.code}")
                return parseObject(body)
            }
        }
        throw IOException("TMDB istek limiti aşıldı")
    }

    fun search(type: String, query: String, year: Int?): List<TmdbHit> {
        val yearKey = if (type == "movie") "year" else "first_air_date_year"
        val o = get(
            "search/$type",
            mapOf("query" to query, "language" to "tr-TR", "include_adult" to "false", yearKey to year?.toString()),
        )
        return o.arr("results")?.objects()?.mapNotNull { r ->
            val id = r.i("id") ?: return@mapNotNull null
            TmdbHit(
                id = id,
                title = r.s("title") ?: r.s("name") ?: "?",
                year = (r.s("release_date") ?: r.s("first_air_date"))?.take(4),
                poster = r.s("poster_path"),
                overview = r.s("overview"),
            )
        } ?: emptyList()
    }

    fun details(type: String, id: Int, lang: String, append: String?): JsonObject =
        get("$type/$id", mapOf("language" to lang, "append_to_response" to append))

    fun season(tvId: Int, season: Int, lang: String): JsonObject =
        get("tv/$tvId/season/$season", mapOf("language" to lang))

    /** IMDb kimliğinden TMDB kimliği; ikinci değer "movie" ya da "tv". */
    fun findByImdb(imdb: String): Pair<Int, String>? {
        val o = get("find/$imdb", mapOf("external_source" to "imdb_id"))
        o.arr("movie_results")?.objects()?.firstOrNull()?.i("id")?.let { return it to "movie" }
        o.arr("tv_results")?.objects()?.firstOrNull()?.i("id")?.let { return it to "tv" }
        return null
    }
}
