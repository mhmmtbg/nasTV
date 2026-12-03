package com.mhmmtbg.nastv.subs

import android.content.Context
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.data.SettingsStore
import com.mhmmtbg.nastv.data.SubFile
import com.mhmmtbg.nastv.data.stableId
import com.mhmmtbg.nastv.library.LibraryRepository
import com.mhmmtbg.nastv.library.NameParser
import com.mhmmtbg.nastv.smb.SmbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

data class SubSearchOutcome(val results: List<SubResult>, val errors: List<String>)

data class PreparedSub(
    val file: File,
    val lang: String,
    val label: String,
    val mime: String,
    val isDefault: Boolean = false,
)

class SubtitleManager(
    context: Context,
    private val settings: SettingsStore,
    private val smb: SmbManager,
    http: OkHttpClient,
    private val repo: LibraryRepository,
) {
    val providers: List<SubtitleProvider> = listOf(
        StremioOpenSubtitlesProvider(http),
        PodnapisiProvider(http),
    )

    private val dlDir = File(context.filesDir, "subs").apply { mkdirs() }
    private val sideDir = File(context.cacheDir, "sidecar").apply { mkdirs() }

    fun anyProviderEnabled(): Boolean = providers.any { it.enabled(settings.current) }

    private fun buildQuery(p: Playable): SubQuery {
        val hs = runCatching { smb.osHash(p.path) }.getOrNull()
        val hash = hs?.first
        val size = hs?.second
        val sh = p.show
        val ep = p.episode
        return if (sh != null && ep != null) {
            SubQuery(
                title = sh.parsedTitle, year = sh.year ?: sh.parsedYear,
                tmdbId = null, imdbId = null, showTmdbId = sh.tmdbId, showImdbId = sh.imdbId,
                season = ep.season, episode = ep.episode, fileName = p.fileName, hash = hash, size = size, isEpisode = true,
            )
        } else {
            val m = p.movie
            SubQuery(
                title = m?.parsedTitle ?: p.title, year = m?.displayYear,
                tmdbId = m?.tmdbId, imdbId = m?.imdbId, showTmdbId = null, showImdbId = null,
                season = null, episode = null, fileName = p.fileName, hash = hash, size = size, isEpisode = false,
            )
        }
    }

    private fun tokens(s: String): Set<String> =
        s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()

    private fun score(r: SubResult, q: SubQuery): Int {
        var sc = 0
        if (r.hashMatch) sc += 100
        val a = tokens(r.release)
        val b = tokens(q.fileName.substringBeforeLast('.'))
        if (a.isNotEmpty() && b.isNotEmpty()) {
            sc += (60.0 * a.intersect(b).size / a.union(b).size).toInt()
        }
        if (q.isEpisode && q.season != null && q.episode != null) {
            val m = NameParser.EP_REGEX.find(r.release)
            if (m != null) {
                val s = m.groupValues[1].toInt()
                val e = m.groupValues[2].toInt()
                sc += if (s == q.season && e == q.episode) 20 else -60
            }
        }
        sc += when (r.provider) {
            "OpenSubtitles" -> 20 + maxOf(0, 25 - r.rank)
            else -> 0
        }
        sc += minOf(r.downloads / 2000, 5)
        return sc
    }

    suspend fun search(p: Playable): SubSearchOutcome = withContext(Dispatchers.IO) {
        val s = settings.current
        val active = providers.filter { it.enabled(s) }
        if (active.isEmpty()) return@withContext SubSearchOutcome(emptyList(), listOf("Ayarlar'da hiçbir altyazı kaynağı açık değil"))
        val q = buildQuery(p)
        val errors = ArrayList<String>()
        val parts = coroutineScope {
            active.map { prov ->
                async {
                    try {
                        prov.search(q, s)
                    } catch (e: Exception) {
                        synchronized(errors) { errors += "${prov.name}: ${e.message ?: e.javaClass.simpleName}" }
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        val results = parts.flatten()
            .map { it.copy(score = score(it, q)) }
            .distinctBy { it.key }
            .sortedByDescending { it.score }
        SubSearchOutcome(results, errors)
    }

    /** Altyazıyı indirir, UTF-8'e çevirip kaydeder, NAS'a kopyalar ve kütüphaneye işler. */
    suspend fun downloadAndApply(p: Playable, r: SubResult): SubFile = withContext(Dispatchers.IO) {
        val s = settings.current
        val prov = providers.first { it.name == r.provider }
        val raw = prov.download(r, s)
        val (name, bytes) = extract(raw, p)
        val text = decode(bytes)
        if (text.isBlank()) throw IOException("Altyazı dosyası boş")
        val ext = NameParser.ext(name).takeIf { it in NameParser.SUB_EXT } ?: "srt"
        dlDir.listFiles()?.filter { it.name.startsWith("${p.id}.tr.") }?.forEach { it.delete() }
        val f = File(dlDir, "${p.id}.tr.$ext")
        f.writeText(text, Charsets.UTF_8)
        var nasCopy: String? = null
        if (s.saveSubsToNas) {
            val rel = p.path.substringBeforeLast('.') + ".tr." + ext
            runCatching { smb.writeFile(rel, text.toByteArray(Charsets.UTF_8)) }.onSuccess { nasCopy = rel }
        }
        val sf = SubFile(f.absolutePath, "tr", local = true, nasCopy = nasCopy, source = "${r.provider}: ${r.release}")
        repo.setLocalSub(p.id, sf)
        sf
    }

    /** En iyi sonuçları sırayla dener. Başarılı olanı döner. */
    suspend fun autoFetch(p: Playable): SubResult? {
        val outcome = search(p)
        for (r in outcome.results.take(4)) {
            try {
                downloadAndApply(p, r)
                return r
            } catch (e: Exception) {
                // sıradakini dene
            }
        }
        return null
    }

    /** Oynatıcıya verilecek yerel, UTF-8 altyazı dosyalarını hazırlar. */
    suspend fun prepareAll(p: Playable): List<PreparedSub> = withContext(Dispatchers.IO) {
        val out = ArrayList<PreparedSub>()
        val usedNasCopies = HashSet<String>()
        for (sf in p.localSubs) {
            val f = File(sf.path)
            if (f.exists()) {
                out += PreparedSub(f, sf.lang, label(sf.lang, "indirildi"), mimeFor(f.name))
                sf.nasCopy?.let { usedNasCopies += it }
            } else if (sf.nasCopy != null) {
                // Başka cihazda indirilmiş: NAS'taki kopyayı kullan
                runCatching {
                    out += PreparedSub(cacheSidecar(sf.nasCopy), sf.lang, label(sf.lang, "indirildi"), mimeFor(sf.nasCopy))
                    usedNasCopies += sf.nasCopy
                }
            }
        }
        for (sf in p.sidecars) {
            if (sf.path in usedNasCopies) continue
            if (NameParser.ext(sf.path) !in NameParser.SUB_EXT) continue
            runCatching {
                out += PreparedSub(cacheSidecar(sf.path), sf.lang, label(sf.lang, "NAS"), mimeFor(sf.path))
            }
        }
        val defIdx = out.indexOfFirst { it.lang == "tr" }
        out.mapIndexed { i, ps -> ps.copy(isDefault = i == defIdx) }
    }

    private fun cacheSidecar(rel: String): File {
        val target = File(sideDir, stableId(rel) + "." + NameParser.ext(rel))
        if (!target.exists() || target.length() == 0L) {
            val bytes = smb.readAll(rel, 6 * 1024 * 1024)
            target.writeText(decode(bytes), Charsets.UTF_8)
        }
        return target
    }

    private fun label(lang: String, from: String): String {
        val l = when (lang) {
            "tr" -> "Türkçe"
            "en" -> "İngilizce"
            "" -> "Bilinmeyen dil"
            else -> lang.uppercase()
        }
        return "$l ($from)"
    }

    companion object {
        fun mimeFor(name: String): String = when (NameParser.ext(name)) {
            "ass", "ssa" -> "text/x-ssa"
            "vtt" -> "text/vtt"
            else -> "application/x-subrip"
        }

        /** UTF-8 / UTF-16 / Windows-1254 (Türkçe) kodlamalarını çözer. */
        fun decode(bytes: ByteArray): String {
            if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }
            if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return try {
                dec.decode(ByteBuffer.wrap(bytes)).toString()
            } catch (e: CharacterCodingException) {
                val cs = runCatching { Charset.forName("windows-1254") }.getOrNull()
                    ?: runCatching { Charset.forName("ISO-8859-9") }.getOrNull()
                    ?: Charsets.ISO_8859_1
                String(bytes, cs)
            }
        }

        private fun readZip(raw: ByteArray, cs: Charset): List<Pair<String, ByteArray>> {
            val out = ArrayList<Pair<String, ByteArray>>()
            ZipInputStream(ByteArrayInputStream(raw), cs).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    if (!e.isDirectory && NameParser.ext(e.name) in NameParser.SUB_EXT) {
                        out += e.name to z.readBytes()
                    }
                    e = z.nextEntry
                }
            }
            return out
        }

        fun extract(raw: ByteArray, p: Playable): Pair<String, ByteArray> {
            val isZip = raw.size > 4 && raw[0] == 'P'.code.toByte() && raw[1] == 'K'.code.toByte()
            if (!isZip) {
                if (raw.size > 4 && raw[0] == 'R'.code.toByte() && raw[1] == 'a'.code.toByte() && raw[2] == 'r'.code.toByte()) {
                    throw IOException("RAR arşivi desteklenmiyor")
                }
                return "altyazi.srt" to raw
            }
            val entries = runCatching { readZip(raw, Charsets.UTF_8) }.getOrElse { readZip(raw, Charsets.ISO_8859_1) }
            if (entries.isEmpty()) throw IOException("Arşivde altyazı dosyası yok")
            val ep = p.episode
            val ranked = entries.sortedByDescending { (name, _) ->
                var sc = 0
                if (ep != null) {
                    val m = NameParser.EP_REGEX.find(name)
                    if (m != null) {
                        sc += if (m.groupValues[1].toInt() == ep.season && m.groupValues[2].toInt() == ep.episode) 100 else -100
                    }
                }
                if (NameParser.ext(name) == "srt") sc += 10
                val low = name.lowercase()
                if (low.contains("tur") || low.contains(".tr.")) sc += 5
                sc
            }
            return ranked.first()
        }
    }
}
