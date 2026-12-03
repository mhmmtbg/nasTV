package com.mhmmtbg.nastv.subs

import android.util.Xml
import com.mhmmtbg.nastv.data.AppSettings
import com.mhmmtbg.nastv.net.arr
import com.mhmmtbg.nastv.net.b
import com.mhmmtbg.nastv.net.i
import com.mhmmtbg.nastv.net.objects
import com.mhmmtbg.nastv.net.obj
import com.mhmmtbg.nastv.net.parseObject
import com.mhmmtbg.nastv.net.s
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader

const val USER_AGENT = "nasTV v0.1"

data class SubQuery(
    val title: String,
    val year: Int?,
    val tmdbId: Int?,
    val imdbId: String?,
    val showTmdbId: Int?,
    val showImdbId: String?,
    val season: Int?,
    val episode: Int?,
    val fileName: String,
    val hash: String?,
    val isEpisode: Boolean,
)

data class SubResult(
    val provider: String,
    val id: String,
    val release: String,
    val hashMatch: Boolean = false,
    val downloads: Int = 0,
    val score: Int = 0,
) {
    val key: String get() = "$provider:$id"
}

interface SubtitleProvider {
    val name: String
    fun enabled(s: AppSettings): Boolean
    fun search(q: SubQuery, s: AppSettings): List<SubResult>
    /** Ham içerik: .srt metni ya da zip arşivi. */
    fun download(r: SubResult, s: AppSettings): ByteArray
}

private fun OkHttpClient.getBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray {
    val req = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        .apply { headers.forEach { (k, v) -> header(k, v) } }.build()
    newCall(req).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        return r.body?.bytes() ?: throw IOException("Boş yanıt")
    }
}

// ---------------- OpenSubtitles.com (REST API) ----------------

class OpenSubtitlesProvider(private val http: OkHttpClient) : SubtitleProvider {
    override val name = "OpenSubtitles"
    private val api = "https://api.opensubtitles.com/api/v1"
    private var token: String? = null
    private var tokenUser: String? = null

    override fun enabled(s: AppSettings) = s.osApiKey.isNotBlank()

    private fun base(s: AppSettings) = Request.Builder()
        .header("Api-Key", s.osApiKey.trim())
        .header("User-Agent", USER_AGENT)
        .header("Accept", "application/json")

    override fun search(q: SubQuery, s: AppSettings): List<SubResult> {
        val p = sortedMapOf<String, String>()
        p["languages"] = "tr"
        if (q.isEpisode) {
            when {
                q.showTmdbId != null -> p["parent_tmdb_id"] = q.showTmdbId.toString()
                q.showImdbId != null -> p["parent_imdb_id"] = q.showImdbId.removePrefix("tt").trimStart('0')
                else -> p["query"] = q.title.lowercase()
            }
            q.season?.let { p["season_number"] = it.toString() }
            q.episode?.let { p["episode_number"] = it.toString() }
        } else {
            when {
                q.tmdbId != null -> p["tmdb_id"] = q.tmdbId.toString()
                q.imdbId != null -> p["imdb_id"] = q.imdbId.removePrefix("tt").trimStart('0')
                else -> {
                    p["query"] = q.title.lowercase()
                    q.year?.let { p["year"] = it.toString() }
                }
            }
        }
        q.hash?.let { p["moviehash"] = it }
        val url = "$api/subtitles".toHttpUrl().newBuilder()
            .apply { p.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val body = http.newCall(base(s).url(url).build()).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw IOException("API anahtarı geçersiz (${r.code})")
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string() ?: ""
        }
        val data = parseObject(body).arr("data")?.objects() ?: return emptyList()
        return data.mapNotNull { item ->
            val a = item.obj("attributes") ?: return@mapNotNull null
            val file = a.arr("files")?.objects()?.firstOrNull() ?: return@mapNotNull null
            val fid = file.i("file_id") ?: return@mapNotNull null
            SubResult(
                provider = name,
                id = fid.toString(),
                release = a.s("release") ?: file.s("file_name") ?: "OpenSubtitles #$fid",
                hashMatch = a.b("moviehash_match") == true,
                downloads = a.i("download_count") ?: 0,
            )
        }
    }

    private fun ensureToken(s: AppSettings): String? {
        if (s.osUser.isBlank() || s.osPass.isBlank()) return null
        val t = token
        if (t != null && tokenUser == s.osUser) return t
        val json = buildJsonObject {
            put("username", s.osUser)
            put("password", s.osPass)
        }.toString()
        val req = base(s).url("$api/login")
            .post(json.toRequestBody("application/json".toMediaType())).build()
        val nt = http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            parseObject(r.body?.string() ?: "{}").s("token")
        }
        token = nt; tokenUser = s.osUser
        return nt
    }

    override fun download(r: SubResult, s: AppSettings): ByteArray {
        val tok = ensureToken(s)
        val json = buildJsonObject { put("file_id", r.id.toInt()) }.toString()
        val req = base(s).url("$api/download")
            .apply { if (tok != null) header("Authorization", "Bearer $tok") }
            .post(json.toRequestBody("application/json".toMediaType())).build()
        val link = http.newCall(req).execute().use { resp ->
            val b = resp.body?.string() ?: ""
            if (!resp.isSuccessful) {
                val msg = runCatching { parseObject(b).s("message") }.getOrNull()
                throw IOException("OpenSubtitles indirme hatası (${resp.code}) ${msg ?: ""}".trim())
            }
            parseObject(b).s("link") ?: throw IOException("OpenSubtitles bağlantı vermedi")
        }
        return http.getBytes(link)
    }
}

// ---------------- SubDL (api.subdl.com) ----------------

class SubdlProvider(private val http: OkHttpClient) : SubtitleProvider {
    override val name = "SubDL"
    override fun enabled(s: AppSettings) = s.subdlKey.isNotBlank()

    override fun search(q: SubQuery, s: AppSettings): List<SubResult> {
        val b = "https://api.subdl.com/api/v1/subtitles".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", s.subdlKey.trim())
            .addQueryParameter("languages", "TR")
            .addQueryParameter("subs_per_page", "30")
        if (q.isEpisode) {
            b.addQueryParameter("type", "tv")
            when {
                q.showTmdbId != null -> b.addQueryParameter("tmdb_id", q.showTmdbId.toString())
                q.showImdbId != null -> b.addQueryParameter("imdb_id", q.showImdbId)
                else -> b.addQueryParameter("film_name", q.title)
            }
            q.season?.let { b.addQueryParameter("season_number", it.toString()) }
            q.episode?.let { b.addQueryParameter("episode_number", it.toString()) }
        } else {
            b.addQueryParameter("type", "movie")
            when {
                q.tmdbId != null -> b.addQueryParameter("tmdb_id", q.tmdbId.toString())
                q.imdbId != null -> b.addQueryParameter("imdb_id", q.imdbId)
                else -> {
                    b.addQueryParameter("film_name", q.title)
                    q.year?.let { b.addQueryParameter("year", it.toString()) }
                }
            }
        }
        val body = http.newCall(Request.Builder().url(b.build()).header("User-Agent", USER_AGENT).build())
            .execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body?.string() ?: ""
            }
        val o = parseObject(body)
        if (o.b("status") == false) {
            val err = o.s("error") ?: return emptyList()
            if (err.contains("api", true) && err.contains("key", true)) throw IOException(err)
            return emptyList()
        }
        return o.arr("subtitles")?.objects()?.mapNotNull { it ->
            val url = it.s("url") ?: return@mapNotNull null
            SubResult(name, url, it.s("release_name") ?: it.s("name") ?: url)
        } ?: emptyList()
    }

    override fun download(r: SubResult, s: AppSettings): ByteArray =
        http.getBytes("https://dl.subdl.com" + (if (r.id.startsWith("/")) r.id else "/" + r.id))
}

// ---------------- Podnapisi.net (anahtarsız) ----------------

class PodnapisiProvider(private val http: OkHttpClient) : SubtitleProvider {
    override val name = "Podnapisi"
    override fun enabled(s: AppSettings) = s.podnapisi

    override fun search(q: SubQuery, s: AppSettings): List<SubResult> {
        val b = "https://www.podnapisi.net/subtitles/search/old".toHttpUrl().newBuilder()
            .addQueryParameter("sXML", "1")
            .addQueryParameter("sL", "tr")
            .addQueryParameter("sK", q.title)
        if (q.isEpisode) {
            q.season?.let { b.addQueryParameter("sTS", it.toString()) }
            q.episode?.let { b.addQueryParameter("sTE", it.toString()) }
        } else {
            q.year?.let { b.addQueryParameter("sY", it.toString()) }
        }
        val body = String(http.getBytes(b.build().toString()), Charsets.UTF_8)
        val out = ArrayList<SubResult>()
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(body))
        var tag: String? = null
        var inSub = false
        var pid: String? = null
        var release = ""
        var title = ""
        var lang = ""
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name
                    if (tag == "subtitle") {
                        inSub = true; pid = null; release = ""; title = ""; lang = ""
                    }
                }
                XmlPullParser.TEXT -> if (inSub) {
                    val t = parser.text?.trim() ?: ""
                    when (tag) {
                        "pid" -> pid = t
                        "release" -> release = t
                        "title" -> if (title.isEmpty()) title = t
                        "language" -> lang = t
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "subtitle") {
                        inSub = false
                        val id = pid
                        if (id != null && (lang.isEmpty() || lang.equals("tr", true))) {
                            out += SubResult(name, id, release.ifBlank { title.ifBlank { "Podnapisi $id" } })
                        }
                    }
                    tag = null
                }
            }
            ev = parser.next()
        }
        return out
    }

    override fun download(r: SubResult, s: AppSettings): ByteArray =
        http.getBytes("https://www.podnapisi.net/subtitles/${r.id}/download?container=zip")
}
