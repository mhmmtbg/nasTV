package com.mhmmtbg.nastv.library

import android.content.Context
import jcifs.smb.SmbException
import com.mhmmtbg.nastv.data.CastMember
import com.mhmmtbg.nastv.data.Episode
import com.mhmmtbg.nastv.data.LibraryData
import com.mhmmtbg.nastv.data.Movie
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.data.Progress
import com.mhmmtbg.nastv.data.SettingsStore
import com.mhmmtbg.nastv.data.Show
import com.mhmmtbg.nastv.data.SubFile
import com.mhmmtbg.nastv.data.stableId
import com.mhmmtbg.nastv.net.LenientJson
import com.mhmmtbg.nastv.net.MetaClient
import com.mhmmtbg.nastv.net.MetaHit
import com.mhmmtbg.nastv.net.arr
import com.mhmmtbg.nastv.net.i
import com.mhmmtbg.nastv.net.objects
import com.mhmmtbg.nastv.net.s
import com.mhmmtbg.nastv.smb.SmbManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

data class ScanState(
    val running: Boolean = false,
    val message: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val error: String? = null,
)

private data class FoundFile(
    val path: String,
    val name: String,
    val size: Long,
    val created: Long,
    val subs: List<SubFile>,
)

class LibraryRepository(
    context: Context,
    private val settings: SettingsStore,
    private val smb: SmbManager,
    private val meta: MetaClient,
    private val scope: CoroutineScope,
) {
    private val libFile = File(context.filesDir, "library2.json")
    private val progFile = File(context.filesDir, "progress.json")
    private val saveMutex = Mutex()

    private val _library = MutableStateFlow(LibraryData())
    val library: StateFlow<LibraryData> = _library

    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> = _progress

    private val _scan = MutableStateFlow(ScanState())
    val scanState: StateFlow<ScanState> = _scan

    private var scanJob: Job? = null
    private val progSerializer = MapSerializer(String.serializer(), Progress.serializer())

    init {
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (libFile.exists()) _library.value = LenientJson.decodeFromString(LibraryData.serializer(), libFile.readText())
            }
            runCatching {
                if (progFile.exists()) _progress.value = LenientJson.decodeFromString(progSerializer, progFile.readText())
            }
        }
    }

    // ---------- Kalıcılık ----------

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) {
            f.delete(); tmp.renameTo(f)
        }
    }

    private suspend fun saveLibrary() = withContext(Dispatchers.IO) {
        saveMutex.withLock {
            writeAtomic(libFile, LenientJson.encodeToString(LibraryData.serializer(), _library.value))
        }
    }

    private suspend fun saveProgressFile() = withContext(Dispatchers.IO) {
        saveMutex.withLock {
            writeAtomic(progFile, LenientJson.encodeToString(progSerializer, _progress.value))
        }
    }

    // ---------- Sorgular ----------

    fun findPlayable(id: String): Playable? = findPlayableIn(_library.value, id)

    fun findPlayableIn(lib: LibraryData, id: String): Playable? {
        lib.movies.firstOrNull { it.id == id }?.let { m ->
            return Playable(m.id, m.path, m.fileName, m.displayTitle, m.displayYear?.toString(), m, null, null)
        }
        for (sh in lib.shows) {
            val e = sh.episodes.firstOrNull { it.id == id } ?: continue
            return Playable(e.id, e.path, e.fileName, sh.displayTitle, "${e.code} · ${e.displayTitle}", null, sh, e)
        }
        return null
    }

    fun nextEpisode(id: String): Playable? {
        val lib = _library.value
        val sh = lib.shows.firstOrNull { s -> s.episodes.any { it.id == id } } ?: return null
        val eps = sh.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val idx = eps.indexOfFirst { it.id == id }
        val next = eps.getOrNull(idx + 1) ?: return null
        return findPlayableIn(lib, next.id)
    }

    /** Dizide sıradaki oynatılacak bölüm: yarım kalan en son bölüm ya da ilk izlenmemiş bölüm. */
    fun upNext(show: Show, prog: Map<String, Progress>): Episode? {
        val eps = show.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val inProg = eps.filter { prog[it.id]?.inProgress == true }.maxByOrNull { prog[it.id]!!.updatedAt }
        if (inProg != null) return inProg
        val lastWatchedIdx = eps.indexOfLast { prog[it.id]?.watched == true }
        return eps.getOrNull(lastWatchedIdx + 1) ?: eps.firstOrNull()
    }

    fun continueWatching(lib: LibraryData, prog: Map<String, Progress>): List<Pair<Playable, Progress>> =
        prog.entries.filter { it.value.inProgress }
            .sortedByDescending { it.value.updatedAt }
            .mapNotNull { (id, p) -> findPlayableIn(lib, id)?.let { it to p } }
            .take(20)

    // ---------- İlerleme ----------

    fun saveProgress(id: String, position: Long, duration: Long) {
        if (duration <= 0) return
        val watched = position >= duration * 0.92
        _progress.update { it + (id to Progress(position, duration, System.currentTimeMillis(), watched)) }
        scope.launch { saveProgressFile() }
    }

    fun setWatched(id: String, watched: Boolean) {
        _progress.update { map ->
            if (watched) {
                val d = map[id]?.duration ?: 1L
                map + (id to Progress(d, d, System.currentTimeMillis(), true))
            } else map - id
        }
        scope.launch { saveProgressFile() }
    }

    fun clearProgress(id: String) {
        _progress.update { it - id }
        scope.launch { saveProgressFile() }
    }

    // ---------- Altyazı kaydı ----------

    fun setLocalSub(id: String, sub: SubFile) {
        _library.update { lib ->
            lib.copy(
                movies = lib.movies.map { m ->
                    if (m.id == id) m.copy(localSubs = m.localSubs.filter { it.lang != sub.lang } + sub) else m
                },
                shows = lib.shows.map { sh ->
                    if (sh.episodes.none { it.id == id }) sh else sh.copy(episodes = sh.episodes.map { e ->
                        if (e.id == id) e.copy(localSubs = e.localSubs.filter { it.lang != sub.lang } + sub) else e
                    })
                },
            )
        }
        scope.launch { saveLibrary() }
    }

    // ---------- Tarama ----------

    fun startScan(forceMeta: Boolean = false) {
        if (scanJob?.isActive == true) return
        scanJob = scope.launch(Dispatchers.IO) { scan(forceMeta) }
    }

    private suspend fun scan(forceMeta: Boolean) {
        val s = settings.current
        if (!s.configured) {
            _scan.value = ScanState(error = "Önce Ayarlar'dan NAS adresini gir")
            return
        }
        _scan.value = ScanState(true, "NAS'a bağlanılıyor…")
        try {
            val found = ArrayList<FoundFile>()
            walk(s.basePath, found)
            _scan.value = ScanState(true, "${found.size} video bulundu, kütüphane hazırlanıyor…")
            val built = build(found, _library.value, s.basePath)
            _library.value = built
            saveLibrary()
            fetchMetadata(forceMeta)
            saveLibrary()
            val lib = _library.value
            val eps = lib.shows.sumOf { it.episodes.size }
            _scan.value = ScanState(false, "${lib.movies.size} film, ${lib.shows.size} dizi, $eps bölüm")
        } catch (e: Exception) {
            _scan.value = ScanState(false, error = "Tarama hatası: ${SmbManager.friendly(e)}")
        }
    }

    private fun walk(base: String, out: MutableList<FoundFile>) {
        val root = base.trim('/')
        val queue = ArrayDeque<String>()
        queue.addLast(root)
        var dirs = 0
        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            val entries = try {
                smb.list(dir)
            } catch (e: SmbException) {
                if (dir == root) throw IOException("'${root.ifEmpty { "/" }}' klasörü açılamadı: ${SmbManager.friendly(e)}")
                continue
            }
            dirs++
            if (dirs % 10 == 0) _scan.value = ScanState(true, "Taranıyor… ${out.size} video, $dirs klasör")
            val subs = entries.filter { !it.isDir && NameParser.ext(it.name) in NameParser.SUB_EXT }
            for (e in entries) {
                val rel = if (dir.isEmpty()) e.name else "$dir/${e.name}"
                if (e.isDir) {
                    if (!NameParser.skipDir(e.name)) queue.addLast(rel)
                } else if (NameParser.ext(e.name) in NameParser.VIDEO_EXT && !NameParser.isSample(e.name, e.size)) {
                    val vb = e.name.substringBeforeLast('.')
                    val side = subs.filter { it.name.startsWith("$vb.") }.map {
                        SubFile(
                            path = if (dir.isEmpty()) it.name else "$dir/${it.name}",
                            lang = NameParser.subLang(vb, it.name),
                        )
                    }
                    out += FoundFile(rel, e.name, e.size, e.created, side)
                }
            }
        }
    }

    private fun build(found: List<FoundFile>, old: LibraryData, basePath: String): LibraryData {
        val baseDepth = basePath.split('/').count { it.isNotBlank() }
        val oldMovies = old.movies.associateBy { it.path }
        val oldShows = old.shows.associateBy { it.key }
        val oldEps = old.shows.flatMap { it.episodes }.associateBy { it.path }
        val movies = ArrayList<Movie>()
        val groups = LinkedHashMap<String, MutableList<Pair<NameParser.Parsed.EpisodeP, FoundFile>>>()

        for (f in found) {
            when (val p = NameParser.parse(f.path, baseDepth)) {
                is NameParser.Parsed.MovieP -> {
                    val o = oldMovies[f.path]
                    movies += o?.copy(
                        fileName = f.name, size = f.size, subs = f.subs,
                        parsedTitle = p.title, parsedYear = p.year,
                        tmdbId = o.tmdbId ?: p.tmdbId, imdbId = o.imdbId ?: p.imdbId,
                    ) ?: Movie(
                        id = stableId("m:" + f.path), path = f.path, fileName = f.name, size = f.size,
                        addedAt = f.created, parsedTitle = p.title, parsedYear = p.year,
                        tmdbId = p.tmdbId, imdbId = p.imdbId, subs = f.subs,
                    )
                }
                is NameParser.Parsed.EpisodeP -> groups.getOrPut(p.showKey) { mutableListOf() }.add(p to f)
            }
        }

        val shows = groups.map { (key, list) ->
            val first = list.first().first
            val eps = list.map { (p, f) ->
                val oe = oldEps[f.path]
                oe?.copy(
                    fileName = f.name, size = f.size, subs = f.subs,
                    season = p.season, episode = p.episode, episodeEnd = p.episodeEnd, fileTitle = p.episodeTitle,
                ) ?: Episode(
                    id = stableId("e:" + f.path), path = f.path, fileName = f.name, size = f.size,
                    addedAt = f.created, season = p.season, episode = p.episode, episodeEnd = p.episodeEnd,
                    fileTitle = p.episodeTitle, subs = f.subs,
                )
            }.sortedWith(compareBy({ it.season }, { it.episode }))
            val o = oldShows[key]
            o?.copy(episodes = eps, parsedTitle = first.showTitle, parsedYear = first.showYear, tmdbId = o.tmdbId ?: first.showTmdbId)
                ?: Show(
                    id = stableId("s:$key"), key = key, parsedTitle = first.showTitle,
                    parsedYear = first.showYear, tmdbId = first.showTmdbId, episodes = eps,
                )
        }
        return LibraryData(movies, shows, System.currentTimeMillis())
    }

    // ---------- Metadata ----------

    private suspend fun fetchMetadata(force: Boolean) = coroutineScope {
        val lib = _library.value
        val movies = lib.movies.filter { force || !it.metaTried }
        val shows = lib.shows.filter { force || !it.metaTried || it.episodes.any { e -> !e.metaTried } }
        val total = movies.size + shows.size
        if (total == 0) return@coroutineScope
        val done = AtomicInteger(0)
        val sem = Semaphore(4)
        fun tick() {
            val n = done.incrementAndGet()
            _scan.value = ScanState(true, "Bilgiler indiriliyor… $n / $total", n, total)
            if (n % 25 == 0) scope.launch { saveLibrary() }
        }
        val jobs = movies.map { m ->
            launch {
                sem.withPermit {
                    runCatching { enrichMovie(m) }.onSuccess { replaceMovie(it) }
                    tick()
                }
            }
        } + shows.map { sh ->
            launch {
                sem.withPermit {
                    runCatching { enrichShow(sh) }.onSuccess { replaceShow(it) }
                    tick()
                }
            }
        }
        jobs.joinAll()
    }

    private fun replaceMovie(m: Movie) = _library.update { lib ->
        lib.copy(movies = lib.movies.map { if (it.id == m.id) m.copy(subs = it.subs, localSubs = it.localSubs) else it })
    }

    private fun replaceShow(s: Show) = _library.update { lib ->
        lib.copy(shows = lib.shows.map { cur ->
            if (cur.id != s.id) cur else {
                val byId = s.episodes.associateBy { it.id }
                s.copy(episodes = cur.episodes.map { e ->
                    val n = byId[e.id] ?: return@map e
                    n.copy(subs = e.subs, localSubs = e.localSubs)
                })
            }
        })
    }

    private fun strList(d: JsonObject?, key: String): List<String> =
        d?.arr(key)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { c -> c.isNotBlank() } }
            ?: emptyList()

    private fun findImdb(type: String, title: String, year: Int?): MetaHit? =
        meta.search(type, title, year).firstOrNull()

    private fun pickOverview(tr: String?, en: String?): String? =
        if (tr != null && tr.length >= 80) tr else en ?: tr

    private fun enrichMovie(m: Movie): Movie {
        val hit = if (m.imdbId == null) findImdb("movie", m.parsedTitle, m.parsedYear) else null
        val imdb = m.imdbId ?: hit?.imdbId ?: return m.copy(metaTried = true)
        val d = meta.meta("movie", imdb)
        val tr = runCatching { meta.turkish(imdb) }.getOrNull()
        val en = d?.s("name") ?: hit?.title
        return m.copy(
            imdbId = imdb,
            title = tr?.title ?: en ?: m.parsedTitle,
            originalTitle = en,
            year = d?.s("releaseInfo")?.take(4)?.toIntOrNull() ?: d?.s("year")?.take(4)?.toIntOrNull() ?: hit?.year ?: m.parsedYear,
            overview = pickOverview(tr?.overview, d?.s("description")),
            tagline = null,
            poster = d?.s("poster") ?: hit?.poster ?: MetaClient.posterFallback(imdb),
            backdrop = d?.s("background") ?: MetaClient.backdropFallback(imdb),
            logo = d?.s("logo"),
            director = strList(d, "director").firstOrNull(),
            rating = d?.s("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0 },
            runtime = MetaClient.runtimeMinutes(d?.s("runtime")),
            genres = (strList(d, "genres").ifEmpty { strList(d, "genre") }).map { MetaClient.trGenre(it) },
            cast = strList(d, "cast").take(15).map { CastMember(it) },
            metaTried = true,
        )
    }

    private fun enrichShow(sh: Show): Show {
        val hit = if (sh.imdbId == null) findImdb("series", sh.parsedTitle, sh.parsedYear) else null
        val imdb = sh.imdbId ?: hit?.imdbId
            ?: return sh.copy(metaTried = true, episodes = sh.episodes.map { it.copy(metaTried = true) })
        val d = meta.meta("series", imdb)
        val tr = runCatching { meta.turkish(imdb) }.getOrNull()
        val videos = HashMap<Pair<Int, Int>, JsonObject>()
        d?.arr("videos")?.objects()?.forEach { v ->
            val se = v.i("season") ?: return@forEach
            val ep = v.i("episode") ?: v.i("number") ?: return@forEach
            videos[se to ep] = v
        }
        val eps = sh.episodes.map { e ->
            val v = videos[e.season to e.episode] ?: return@map e.copy(metaTried = true)
            e.copy(
                title = v.s("name") ?: v.s("title"),
                overview = v.s("overview") ?: v.s("description"),
                still = v.s("thumbnail"),
                airDate = (v.s("released") ?: v.s("firstAired"))?.take(10),
                metaTried = true,
            )
        }
        val en = d?.s("name") ?: hit?.title
        return sh.copy(
            imdbId = imdb,
            title = tr?.title ?: en ?: sh.parsedTitle,
            originalTitle = en,
            year = d?.s("releaseInfo")?.take(4)?.toIntOrNull() ?: d?.s("year")?.take(4)?.toIntOrNull() ?: hit?.year ?: sh.parsedYear,
            overview = pickOverview(tr?.overview, d?.s("description")),
            poster = d?.s("poster") ?: hit?.poster ?: MetaClient.posterFallback(imdb),
            backdrop = d?.s("background") ?: MetaClient.backdropFallback(imdb),
            logo = d?.s("logo"),
            rating = d?.s("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0 },
            genres = (strList(d, "genres").ifEmpty { strList(d, "genre") }).map { MetaClient.trGenre(it) },
            cast = strList(d, "cast").take(15).map { CastMember(it) },
            status = d?.s("status"),
            metaTried = true,
            episodes = eps,
        )
    }

    // ---------- Elle eşleştirme ----------

    suspend fun searchMeta(type: String, query: String): List<MetaHit> =
        withContext(Dispatchers.IO) { meta.search(type, query, null) }

    suspend fun rematchMovie(id: String, imdb: String) = withContext(Dispatchers.IO) {
        val m = _library.value.movies.firstOrNull { it.id == id } ?: return@withContext
        val upd = enrichMovie(m.copy(imdbId = imdb))
        replaceMovie(upd)
        saveLibrary()
    }

    suspend fun rematchShow(id: String, imdb: String) = withContext(Dispatchers.IO) {
        val sh = _library.value.shows.firstOrNull { it.id == id } ?: return@withContext
        val upd = enrichShow(sh.copy(imdbId = imdb))
        replaceShow(upd)
        saveLibrary()
    }
}
