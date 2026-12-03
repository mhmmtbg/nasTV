package com.mhmmtbg.nastv.subs

import android.util.Xml
import com.mhmmtbg.nastv.data.AppSettings
import com.mhmmtbg.nastv.net.arr
import com.mhmmtbg.nastv.net.objects
import com.mhmmtbg.nastv.net.parseObject
import com.mhmmtbg.nastv.net.s
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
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
    val size: Long?,
    val isEpisode: Boolean,
)

data class SubResult(
    val provider: String,
    val id: String,
    val release: String,
    val hashMatch: Boolean = false,
    val downloads: Int = 0,
    val score: Int = 0,
    val rank: Int = 0,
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

// ---------------- OpenSubtitles (Stremio'nun açık eklentisi, anahtarsız) ----------------

class StremioOpenSubtitlesProvider(private val http: OkHttpClient) : SubtitleProvider {
    override val name = "OpenSubtitles"
    override fun enabled(s: AppSettings) = true

    private fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    override fun search(q: SubQuery, s: AppSettings): List<SubResult> {
        val (type, id) = if (q.isEpisode) {
            val sid = q.showImdbId ?: return emptyList()
            "series" to "$sid:${q.season ?: 1}:${q.episode ?: 1}"
        } else {
            "movie" to (q.imdbId ?: return emptyList())
        }
        val extras = listOfNotNull(
            q.hash?.let { "videoHash=$it" },
            q.size?.let { "videoSize=$it" },
            "filename=${enc(q.fileName)}",
        ).joinToString("&")
        val url = "https://opensubtitles-v3.strem.io/subtitles/$type/$id/$extras.json"
        val body = String(http.getBytes(url), Charsets.UTF_8)
        val list = parseObject(body).arr("subtitles")?.objects() ?: return emptyList()
        return list.filter {
            val l = (it.s("lang") ?: "").lowercase()
            l == "tur" || l == "tr" || l.startsWith("turk")
        }.mapIndexedNotNull { idx, o ->
            val link = o.s("url") ?: return@mapIndexedNotNull null
            SubResult(name, link, "OpenSubtitles · Türkçe #${idx + 1}", rank = idx)
        }
    }

    override fun download(r: SubResult, s: AppSettings): ByteArray = http.getBytes(r.id)
}

// ---------------- Podnapisi.net (anahtarsız) ----------------

class PodnapisiProvider(private val http: OkHttpClient) : SubtitleProvider {
    override val name = "Podnapisi"
    override fun enabled(s: AppSettings) = true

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
