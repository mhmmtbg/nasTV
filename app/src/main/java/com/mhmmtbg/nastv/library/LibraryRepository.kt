package com.mhmmtbg.nastv.library

import android.content.Context
import com.hierynomus.mssmb2.SMBApiException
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
import com.mhmmtbg.nastv.net.TmdbClient
import com.mhmmtbg.nastv.net.arr
import com.mhmmtbg.nastv.net.d
import com.mhmmtbg.nastv.net.i
import com.mhmmtbg.nastv.net.obj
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
    private val tmdb: TmdbClient,
    private val scope: CoroutineScope,
) {
    private val libFile = File(context.filesDir, "library.json")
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
            if (tmdb.hasKey()) fetchMetadata(forceMeta)
            saveLibrary()
            val lib = _library.value
            val eps = lib.shows.sumOf { it.episodes.size }
            val note = if (!tmdb.hasKey()) " (TMDB anahtarı yok, afişler indirilmedi)" else ""
            _scan.value = ScanState(false, "${lib.movies.size} film, ${lib.shows.size} dizi ($eps bölüm)$note")
        } catch (e: Exception) {
            _scan.value = ScanState(false, error = "Tarama hatası: ${e.message ?: e.javaClass.simpleName}")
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
            } catch (e: SMBApiException) {
                if (dir == root) throw IOException("'${root.ifEmpty { "/" }}' klasörü açılamadı: ${e.status}")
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

    private fun castOf(d: JsonObject): List<CastMember> =
        d.obj("credits")?.arr("cast")?.objects()?.take(15)?.mapNotNull { c ->
            val name = c.s("name") ?: return@mapNotNull null
            CastMember(name, c.s("character") ?: "", c.s("profile_path"))
        } ?: emptyList()

    private fun genresOf(d: JsonObject): List<String> =
        d.arr("genres")?.objects()?.mapNotNull { it.s("name") } ?: emptyList()

    private fun findId(type: String, title: String, year: Int?): Int? {
        val first = tmdb.search(type, title, year).firstOrNull()?.id
        if (first != null || year == null) return first
        return tmdb.search(type, title, null).firstOrNull()?.id
    }

    private fun enrichMovie(m: Movie): Movie {
        val id = m.tmdbId
            ?: m.imdbId?.let { im -> tmdb.findByImdb(im)?.takeIf { it.second == "movie" }?.first }
            ?: findId("movie", m.parsedTitle, m.parsedYear)
            ?: return m.copy(metaTried = true)
        val d = tmdb.details("movie", id, "tr-TR", "credits")
        val en = if (d.s("overview") == null || d.s("poster_path") == null)
            runCatching { tmdb.details("movie", id, "en-US", null) }.getOrNull() else null
        return m.copy(
            tmdbId = id,
            imdbId = d.s("imdb_id") ?: m.imdbId,
            title = d.s("title"),
            originalTitle = d.s("original_title"),
            year = d.s("release_date")?.take(4)?.toIntOrNull() ?: m.parsedYear,
            overview = d.s("overview") ?: en?.s("overview"),
            tagline = d.s("tagline"),
            poster = d.s("poster_path") ?: en?.s("poster_path"),
            backdrop = d.s("backdrop_path") ?: en?.s("backdrop_path"),
            rating = d.d("vote_average")?.takeIf { it > 0 },
            runtime = d.i("runtime")?.takeIf { it > 0 },
            genres = genresOf(d),
            cast = castOf(d),
            metaTried = true,
        )
    }

    private val placeholder = Regex("""(?i)^(bölüm|episode)\s*\d+$""")
    private fun isPlaceholder(n: String?) = n == null || placeholder.matches(n.trim())

    private fun enrichShow(sh: Show): Show {
        val id = sh.tmdbId
            ?: sh.imdbId?.let { im -> tmdb.findByImdb(im)?.takeIf { it.second == "tv" }?.first }
            ?: findId("tv", sh.parsedTitle, sh.parsedYear)
            ?: return sh.copy(metaTried = true, episodes = sh.episodes.map { it.copy(metaTried = true) })
        val d = tmdb.details("tv", id, "tr-TR", "credits,external_ids")
        val en = if (d.s("overview") == null || d.s("poster_path") == null)
            runCatching { tmdb.details("tv", id, "en-US", null) }.getOrNull() else null

        val trEps = HashMap<Pair<Int, Int>, JsonObject>()
        val enEps = HashMap<Pair<Int, Int>, JsonObject>()
        for (n in sh.episodes.map { it.season }.distinct()) {
            val so = runCatching { tmdb.season(id, n, "tr-TR") }.getOrNull() ?: continue
            val list = so.arr("episodes")?.objects() ?: emptyList()
            list.forEach { e -> e.i("episode_number")?.let { trEps[n to it] = e } }
            if (list.any { it.s("overview") == null || isPlaceholder(it.s("name")) }) {
                runCatching { tmdb.season(id, n, "en-US") }.getOrNull()
                    ?.arr("episodes")?.objects()
                    ?.forEach { e -> e.i("episode_number")?.let { enEps[n to it] = e } }
            }
        }
        val eps = sh.episodes.map { e ->
            val tr = trEps[e.season to e.episode]
            val en2 = enEps[e.season to e.episode]
            if (tr == null && en2 == null) e.copy(metaTried = true)
            else e.copy(
                title = tr?.s("name")?.takeUnless { isPlaceholder(it) } ?: en2?.s("name") ?: tr?.s("name"),
                overview = tr?.s("overview") ?: en2?.s("overview"),
                still = tr?.s("still_path") ?: en2?.s("still_path"),
                airDate = tr?.s("air_date") ?: en2?.s("air_date"),
                runtime = tr?.i("runtime") ?: en2?.i("runtime"),
                metaTried = true,
            )
        }
        return sh.copy(
            tmdbId = id,
            imdbId = d.obj("external_ids")?.s("imdb_id") ?: sh.imdbId,
            title = d.s("name"),
            originalTitle = d.s("original_name"),
            year = d.s("first_air_date")?.take(4)?.toIntOrNull() ?: sh.parsedYear,
            overview = d.s("overview") ?: en?.s("overview"),
            poster = d.s("poster_path") ?: en?.s("poster_path"),
            backdrop = d.s("backdrop_path") ?: en?.s("backdrop_path"),
            rating = d.d("vote_average")?.takeIf { it > 0 },
            genres = genresOf(d),
            cast = castOf(d),
            status = d.s("status"),
            metaTried = true,
            episodes = eps,
        )
    }

    // ---------- Elle eşleştirme ----------

    suspend fun searchTmdb(type: String, query: String): List<com.mhmmtbg.nastv.net.TmdbHit> =
        withContext(Dispatchers.IO) { tmdb.search(type, query, null) }

    suspend fun rematchMovie(id: String, tmdbId: Int) = withContext(Dispatchers.IO) {
        val m = _library.value.movies.firstOrNull { it.id == id } ?: return@withContext
        val upd = enrichMovie(m.copy(tmdbId = tmdbId, imdbId = null))
        replaceMovie(upd)
        saveLibrary()
    }

    suspend fun rematchShow(id: String, tmdbId: Int) = withContext(Dispatchers.IO) {
        val sh = _library.value.shows.firstOrNull { it.id == id } ?: return@withContext
        val upd = enrichShow(sh.copy(tmdbId = tmdbId, imdbId = null))
        replaceShow(upd)
        saveLibrary()
    }
}
