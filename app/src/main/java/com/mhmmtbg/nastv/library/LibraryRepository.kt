package com.mhmmtbg.nastv.library

import android.content.Context
import com.mhmmtbg.nastv.data.AppSettings
import com.mhmmtbg.nastv.data.CastMember
import com.mhmmtbg.nastv.data.Episode
import com.mhmmtbg.nastv.data.ItemPrefs
import com.mhmmtbg.nastv.data.LibraryData
import com.mhmmtbg.nastv.data.Movie
import com.mhmmtbg.nastv.data.PersonalItem
import com.mhmmtbg.nastv.data.Playable
import com.mhmmtbg.nastv.data.Progress
import com.mhmmtbg.nastv.data.SettingsStore
import com.mhmmtbg.nastv.data.SharedPrefs
import com.mhmmtbg.nastv.data.Show
import com.mhmmtbg.nastv.data.SubFile
import com.mhmmtbg.nastv.data.stableId
import com.mhmmtbg.nastv.net.LenientJson
import com.mhmmtbg.nastv.net.MetaClient
import com.mhmmtbg.nastv.net.MetaHit
import com.mhmmtbg.nastv.net.Person
import com.mhmmtbg.nastv.net.arr
import com.mhmmtbg.nastv.net.i
import com.mhmmtbg.nastv.net.obj
import com.mhmmtbg.nastv.net.objects
import com.mhmmtbg.nastv.net.s
import com.mhmmtbg.nastv.smb.SmbManager
import jcifs.smb.SmbException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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

/** Bilgi şeması sürümü; artınca kayıtlı öğeler bir kez yeniden zenginleştirilir. */
const val META_VERSION = 4

data class SyncState(
    val lastSync: Long = 0,
    val onNas: Boolean = false,
    val error: String? = null,
)

private data class FoundFile(
    val path: String,
    val name: String,
    val size: Long,
    val created: Long,
    val subs: List<SubFile>,
)

/**
 * Kütüphane, izleme durumu ve öğe tercihleri.
 * Asıl kopya NAS'taki <klasör>/.nastv/ içinde tutulur; cihazdaki kopya yalnızca hızlı açılış önbelleğidir.
 */
class LibraryRepository(
    private val appContext: Context,
    private val settings: SettingsStore,
    private val smb: SmbManager,
    private val meta: MetaClient,
    private val scope: CoroutineScope,
) {
    private val libFile = File(appContext.filesDir, "library3.json")
    private val progFile = File(appContext.filesDir, "progress.json")
    private val itemsFile = File(appContext.filesDir, "items.json")
    private val saveMutex = Mutex()
    private val nasMutex = Mutex()

    private val _library = MutableStateFlow(LibraryData())
    val library: StateFlow<LibraryData> = _library

    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> = _progress

    private val _items = MutableStateFlow<Map<String, ItemPrefs>>(emptyMap())
    val items: StateFlow<Map<String, ItemPrefs>> = _items

    private val _scan = MutableStateFlow(ScanState())
    val scanState: StateFlow<ScanState> = _scan

    private val _sync = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _sync

    /** Gizleme kuralları uygulanmış, ekranda gösterilecek kütüphane. */
    val shown: StateFlow<LibraryData> = combine(_library, settings.flow) { lib, s -> visible(lib, s) }
        .stateIn(scope, SharingStarted.Eagerly, LibraryData())

    private var scanJob: Job? = null
    private var pushJob: Job? = null
    private var lastStartSync = 0L
    @Volatile private var pulledOnce = false
    private val progSerializer = MapSerializer(String.serializer(), Progress.serializer())
    private val itemsSerializer = MapSerializer(String.serializer(), ItemPrefs.serializer())

    private val loadJob: Job = scope.launch(Dispatchers.IO) {
        run {
            runCatching {
                if (libFile.exists()) _library.value = LenientJson.decodeFromString(LibraryData.serializer(), libFile.readText())
            }
            runCatching {
                if (progFile.exists()) _progress.value = LenientJson.decodeFromString(progSerializer, progFile.readText())
            }
            runCatching {
                if (itemsFile.exists()) _items.value = LenientJson.decodeFromString(itemsSerializer, itemsFile.readText())
            }
        }
    }

    init {
        settings.onSharedChanged = { schedulePush() }
    }

    // ---------- Görünürlük ----------

    fun isHiddenMovie(m: Movie, s: AppSettings): Boolean =
        s.isExcluded(m.path) ||
            (s.hidePersonal && m.imdbId == null && NameParser.isPersonal(m.fileName)) ||
            (s.hideUnmatched && m.metaTried && m.imdbId == null)

    fun isHiddenShow(sh: Show, s: AppSettings): Boolean =
        (s.hideUnmatched && sh.metaTried && sh.imdbId == null) || sh.episodes.all { s.isExcluded(it.path) }

    private fun visible(lib: LibraryData, s: AppSettings): LibraryData = lib.copy(
        movies = lib.movies.filter { !isHiddenMovie(it, s) },
        shows = lib.shows.filter { !isHiddenShow(it, s) }.map { sh ->
            if (s.excludedDirs.isEmpty()) sh else sh.copy(episodes = sh.episodes.filter { !s.isExcluded(it.path) })
        },
    )

    // ---------- Yerel önbellek ----------

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) {
            f.delete(); tmp.renameTo(f)
        }
    }

    private suspend fun saveLocal() = withContext(Dispatchers.IO) {
        saveMutex.withLock {
            writeAtomic(libFile, LenientJson.encodeToString(LibraryData.serializer(), _library.value))
            writeAtomic(progFile, LenientJson.encodeToString(progSerializer, _progress.value))
            writeAtomic(itemsFile, LenientJson.encodeToString(itemsSerializer, _items.value))
        }
    }

    /** Değişiklikleri cihaza hemen, NAS'a kısa bir gecikmeyle yazar. */
    private var localJob: Job? = null

    private fun persist() {
        localJob?.cancel()
        localJob = scope.launch {
            delay(1_500)
            saveLocal()
        }
        schedulePush()
    }

    // ---------- NAS senkronizasyonu ----------

    private fun nasDir(): String = (settings.current.basePath.trim('/') + "/.nastv").trim('/')

    /** NAS'taki verileri okuyup yerelle birleştirir. */
    suspend fun pullFromNas() {
        withContext(Dispatchers.IO) {
            if (!settings.current.configured) return@withContext
            nasMutex.withLock {
                val dir = nasDir()
                try {
                    smb.readTextOrNull("$dir/settings.json")?.let {
                        runCatching { LenientJson.decodeFromString(SharedPrefs.serializer(), it) }.getOrNull()
                            ?.let { sp -> settings.applyRemote(sp) }
                    }
                    smb.readTextOrNull("$dir/library.json")?.let {
                        val remote = LenientJson.decodeFromString(LibraryData.serializer(), it)
                        _library.update { l -> SyncMerge.library(l, remote) }
                    }
                    smb.readTextOrNull("$dir/progress.json")?.let {
                        val remote = LenientJson.decodeFromString(progSerializer, it)
                        _progress.update { l -> SyncMerge.progress(l, remote) }
                    }
                    smb.readTextOrNull("$dir/items.json")?.let {
                        val remote = LenientJson.decodeFromString(itemsSerializer, it)
                        _items.update { l -> SyncMerge.items(l, remote) }
                    }
                    _sync.value = _sync.value.copy(lastSync = System.currentTimeMillis(), error = null)
                    pulledOnce = true
                } catch (e: Exception) {
                    _sync.value = _sync.value.copy(error = "NAS'tan okunamadı: ${SmbManager.friendly(e)}")
                }
            }
            saveLocal()
        }
    }

    private fun schedulePush() {
        pushJob?.cancel()
        pushJob = scope.launch(Dispatchers.IO) {
            delay(4_000)
            pushToNas()
        }
    }

    /** Yereldeki verileri NAS'a yazar (önce uzaktakiyle birleştirerek). */
    suspend fun pushToNas() {
        withContext(Dispatchers.IO) {
            if (!settings.current.configured) return@withContext
            // Bu oturumda NAS'tan hiç okumadıysak önce oku; boş veriyle üzerine yazmayalım
            if (!pulledOnce) pullFromNas()
            if (!pulledOnce) return@withContext
            nasMutex.withLock {
                val dir = nasDir()
                try {
                    smb.ensureDir(dir)
                    // Başka bir cihazın yazdığı ilerlemeyi ezmemek için önce birleştir
                    smb.readTextOrNull("$dir/progress.json")?.let {
                        runCatching { LenientJson.decodeFromString(progSerializer, it) }.getOrNull()
                            ?.let { r -> _progress.update { l -> SyncMerge.progress(l, r) } }
                    }
                    smb.readTextOrNull("$dir/items.json")?.let {
                        runCatching { LenientJson.decodeFromString(itemsSerializer, it) }.getOrNull()
                            ?.let { r -> _items.update { l -> SyncMerge.items(l, r) } }
                    }
                    smb.writeTextAtomic("$dir/library.json", LenientJson.encodeToString(LibraryData.serializer(), _library.value))
                    smb.writeTextAtomic("$dir/progress.json", LenientJson.encodeToString(progSerializer, _progress.value))
                    smb.writeTextAtomic("$dir/items.json", LenientJson.encodeToString(itemsSerializer, _items.value))
                    smb.writeTextAtomic("$dir/settings.json", LenientJson.encodeToString(SharedPrefs.serializer(), settings.current.toShared()))
                    _sync.value = SyncState(System.currentTimeMillis(), onNas = true, error = null)
                } catch (e: Exception) {
                    _sync.value = _sync.value.copy(onNas = false, error = "NAS'a yazılamadı: ${SmbManager.friendly(e)}")
                }
            }
        }
    }

    /** NAS ya da klasör değiştiyse eski kütüphane bırakılır; yeni yerin verisi okunur. */
    fun onConnectionChanged(changed: Boolean) {
        pulledOnce = false
        lastStartSync = System.currentTimeMillis()
        if (changed) {
            _library.value = LibraryData()
            _progress.value = emptyMap()
            _items.value = emptyMap()
            scope.launch { saveLocal() }
        }
    }

    /** Uygulama her açıldığında: NAS'tan çek, yeni dosyaları tara, geri yaz. */
    fun onAppStart() {
        if (!settings.current.configured) return
        val now = System.currentTimeMillis()
        if (now - lastStartSync < 90_000 || scanJob?.isActive == true) return
        lastStartSync = now
        scanJob = scope.launch(Dispatchers.IO) {
            loadJob.join()
            _scan.value = ScanState(true, "NAS ile eşitleniyor…")
            pullFromNas()
            scan(false)
        }
    }

    // ---------- Sorgular ----------

    fun findPlayable(id: String): Playable? = findPlayableIn(_library.value, id)

    /** "Benzer içerikler": ortak tür sayısına, aynı yönetmene ve puana göre sıralı (kütüphanedekiler arasından). */
    fun similarMovies(all: List<Movie>, m: Movie, limit: Int = 15): List<Movie> =
        Similarity.rank(all.filter { it.id != m.id && it.imdbId != null }, m.genres, m.director, m.cast.map { it.name }, limit,
            genresOf = { it.genres }, directorOf = { it.director }, castOf = { it.cast.map { c -> c.name } }, ratingOf = { it.rating })

    fun similarShows(all: List<com.mhmmtbg.nastv.data.Show>, s: com.mhmmtbg.nastv.data.Show, limit: Int = 15) =
        Similarity.rank(all.filter { it.id != s.id && it.imdbId != null }, s.genres, null, s.cast.map { it.name }, limit,
            genresOf = { it.genres }, directorOf = { null }, castOf = { it.cast.map { c -> c.name } }, ratingOf = { it.rating })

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

    fun previousEpisode(id: String): Playable? {
        val lib = _library.value
        val sh = lib.shows.firstOrNull { s -> s.episodes.any { it.id == id } } ?: return null
        val eps = sh.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val idx = eps.indexOfFirst { it.id == id }
        val prev = eps.getOrNull(idx - 1) ?: return null
        return findPlayableIn(lib, prev.id)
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

    /** Gizlenen öğeler (kişisel, eşleşmeyen, hariç tutulan klasörler). */
    fun hiddenItems(lib: LibraryData, s: AppSettings): Pair<List<Movie>, List<Show>> =
        lib.movies.filter { isHiddenMovie(it, s) } to lib.shows.filter { isHiddenShow(it, s) }

    /** Tarama kökünün altındaki 1. ve 2. seviye klasörler ve içerdikleri video sayısı. */
    fun folderTree(lib: LibraryData, s: AppSettings): List<Pair<String, Int>> {
        val base = s.basePath.trim('/')
        val counts = HashMap<String, Int>()
        val paths = lib.movies.map { it.path } + lib.shows.flatMap { sh -> sh.episodes.map { it.path } }
        for (p in paths) {
            val rel = if (base.isEmpty()) p else p.removePrefix("$base/")
            val parts = rel.split('/').dropLast(1)
            for (depth in 1..minOf(2, parts.size)) {
                val key = (if (base.isEmpty()) "" else "$base/") + parts.take(depth).joinToString("/")
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        return counts.entries.sortedBy { it.key.lowercase() }.map { it.key to it.value }
    }

    // ---------- İlerleme ----------

    fun saveProgress(id: String, position: Long, duration: Long) {
        if (duration <= 0) return
        val watched = position >= duration * 0.92
        _progress.update { it + (id to Progress(position, duration, System.currentTimeMillis(), watched)) }
        persist()
    }

    fun setWatched(id: String, watched: Boolean) {
        _progress.update { map ->
            val d = map[id]?.duration ?: 1L
            map + (id to Progress(if (watched) d else 0L, d, System.currentTimeMillis(), watched))
        }
        persist()
    }

    fun clearProgress(id: String) {
        _progress.update { map ->
            val d = map[id]?.duration ?: 1L
            map + (id to Progress(0L, d, System.currentTimeMillis(), false))
        }
        persist()
    }

    // ---------- Öğe tercihleri (altyazı zamanlaması) ----------

    fun itemPrefs(id: String): ItemPrefs = _items.value[id] ?: ItemPrefs()

    fun setItemPrefs(id: String, p: ItemPrefs) {
        _items.update { it + (id to p.copy(updatedAt = System.currentTimeMillis())) }
        persist()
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
        persist()
    }

    // ---------- Tarama ----------

    fun startScan(forceMeta: Boolean = false) {
        if (scanJob?.isActive == true) return
        scanJob = scope.launch(Dispatchers.IO) {
            loadJob.join()
            scan(forceMeta)
        }
    }

    private suspend fun scan(forceMeta: Boolean) {
        val s = settings.current
        if (!s.configured) {
            _scan.value = ScanState(error = "Önce NAS'ını bağla")
            return
        }
        if (!pulledOnce) pullFromNas()
        _scan.value = ScanState(true, "Klasörler taranıyor…")
        try {
            val found = ArrayList<FoundFile>()
            walk(s.basePath, s, found)
            val before = _library.value
            val built = build(found, before, s.basePath)
            _scan.value = ScanState(true, "Kişisel klasörler taranıyor…")
            val personal = buildPersonal(found, s, _library.value.personal)
            _library.value = built.copy(personal = personal)
            saveLocal()
            fetchMetadata(forceMeta)
            saveLocal()
            pushToNas()
            val oldPaths = (before.movies.map { it.path } + before.shows.flatMap { sh -> sh.episodes.map { it.path } }).toSet()
            val newCount = found.count { it.path !in oldPaths }
            _scan.value = ScanState(false, if (newCount > 0 && before.lastScan > 0) "$newCount yeni dosya eklendi" else "")
        } catch (e: Exception) {
            _scan.value = ScanState(false, error = "Tarama yapılamadı: ${SmbManager.friendly(e)}")
        }
    }

    private fun walk(base: String, s: AppSettings, out: MutableList<FoundFile>) {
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
                    if (!NameParser.skipDir(e.name) && !s.isExcluded(rel)) queue.addLast(rel)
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
                    val tags = NameParser.mediaTags(f.name)
                    movies += o?.copy(
                        fileName = f.name, size = f.size, subs = f.subs, tags = tags,
                        parsedTitle = p.title, parsedYear = p.year,
                        tmdbId = o.tmdbId ?: p.tmdbId, imdbId = o.imdbId ?: p.imdbId,
                    ) ?: Movie(
                        id = stableId("m:" + f.path), path = f.path, fileName = f.name, size = f.size,
                        addedAt = f.created, parsedTitle = p.title, parsedYear = p.year,
                        tmdbId = p.tmdbId, imdbId = p.imdbId, subs = f.subs, tags = tags,
                    )
                }
                is NameParser.Parsed.EpisodeP -> groups.getOrPut(p.showKey) { mutableListOf() }.add(p to f)
            }
        }

        val shows = groups.map { (key, list) ->
            val first = list.first().first
            val eps = list.map { (p, f) ->
                val oe = oldEps[f.path]
                val tags = NameParser.mediaTags(f.name)
                oe?.copy(
                    fileName = f.name, size = f.size, subs = f.subs, tags = tags,
                    season = p.season, episode = p.episode, episodeEnd = p.episodeEnd, fileTitle = p.episodeTitle,
                ) ?: Episode(
                    id = stableId("e:" + f.path), path = f.path, fileName = f.name, size = f.size,
                    addedAt = f.created, season = p.season, episode = p.episode, episodeEnd = p.episodeEnd,
                    fileTitle = p.episodeTitle, subs = f.subs, tags = tags,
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

    // ---------- Kişisel fotoğraf / videolar ----------

    private fun walkPersonal(s: AppSettings): List<Triple<String, String, com.mhmmtbg.nastv.smb.SmbEntry>> {
        val out = ArrayList<Triple<String, String, com.mhmmtbg.nastv.smb.SmbEntry>>()
        for (root in s.personalRoots) {
            val share = root.substringBefore('/').trim()
            if (share.isEmpty()) continue
            val base = root.substringAfter('/', "").trim('/')
            val queue = ArrayDeque<String>()
            queue.addLast(base)
            var dirs = 0
            while (queue.isNotEmpty()) {
                val dir = queue.removeFirst()
                val entries = try {
                    smb.listIn(share, dir)
                } catch (e: Exception) {
                    continue
                }
                if (++dirs % 10 == 0) _scan.value = ScanState(true, "Kişisel klasörler taranıyor… ${out.size} dosya")
                for (e in entries) {
                    val rel = if (dir.isEmpty()) e.name else "$dir/${e.name}"
                    if (e.isDir) {
                        if (!NameParser.skipDir(e.name)) queue.addLast(rel)
                    } else {
                        val ext = NameParser.ext(e.name)
                        val ok = (ext in NameParser.PHOTO_EXT && e.size > 2_000) ||
                            (ext in NameParser.VIDEO_EXT && e.size > 100_000)
                        if (ok) out += Triple(share, rel, e)
                    }
                }
            }
        }
        return out
    }

    private fun buildPersonal(found: List<FoundFile>, s: AppSettings, old: List<PersonalItem>): List<PersonalItem> {
        val oldById = old.associateBy { it.id }
        val items = LinkedHashMap<String, PersonalItem>()
        fun add(n: PersonalItem) {
            val o = oldById[n.id]
            items[n.id] = if (o == null) n else n.copy(
                taken = o.taken, width = o.width, height = o.height, durationMs = o.durationMs,
                thumbKey = if (o.size == n.size && o.modified == n.modified) o.thumbKey else null,
            )
        }
        // Film klasöründe bulunan telefon/kamera videoları
        for (f in found) {
            if (!NameParser.isPersonal(f.name)) continue
            add(PersonalItem(stableId("p:${s.share}/${f.path}"), s.share, f.path, f.name, f.size, f.created, video = true))
        }
        // Kullanıcının seçtiği kişisel klasörler (herhangi bir paylaşımda)
        for ((share, rel, e) in walkPersonal(s)) {
            val video = NameParser.ext(e.name) in NameParser.VIDEO_EXT
            add(PersonalItem(stableId("p:$share/$rel"), share, rel, e.name, e.size, e.modified.takeIf { it > 0 } ?: e.created, video = video))
        }
        return items.values.toList()
    }

    /** Küçük resim üretilirken öğrenilen çekim tarihi, boyut ve süre. */
    fun updatePersonalMeta(id: String, taken: Long?, width: Int?, height: Int?, durationMs: Long?, thumbKey: String?) {
        _library.update { lib ->
            lib.copy(personal = lib.personal.map { p ->
                if (p.id != id) p else p.copy(
                    taken = taken ?: p.taken, width = width ?: p.width, height = height ?: p.height,
                    durationMs = durationMs ?: p.durationMs, thumbKey = thumbKey ?: p.thumbKey,
                )
            })
        }
        persist()
    }

    fun nasThumbDir(): String = nasDir() + "/thumbs"

    // ---------- Metadata ----------

    private suspend fun fetchMetadata(force: Boolean) = coroutineScope {
        val lib = _library.value
        val s = settings.current
        val retryAt = System.currentTimeMillis() - 3L * 24 * 3600 * 1000
        val movies = lib.movies.filter {
            (force && !NameParser.isPersonal(it.fileName)) || !it.metaTried ||
                (it.imdbId != null && it.metaVersion < META_VERSION) ||
                (it.imdbId == null && it.metaAt < retryAt && !NameParser.isPersonal(it.fileName) && !s.isExcluded(it.path))
        }
        val shows = lib.shows.filter {
            force || !it.metaTried || it.episodes.any { e -> !e.metaTried } ||
                (it.imdbId != null && it.metaVersion < META_VERSION) ||
                (it.imdbId == null && it.metaAt < retryAt)
        }
        val total = movies.size + shows.size
        if (total == 0) return@coroutineScope
        val done = AtomicInteger(0)
        val sem = Semaphore(if (com.mhmmtbg.nastv.player.MemoryBudget.lowRam(appContext)) 3 else 5)
        fun tick() {
            val n = done.incrementAndGet()
            if (n == total || n % 5 == 0) _scan.value = ScanState(true, "Bilgiler indiriliyor… $n / $total", n, total)
            if (n % 25 == 0) scope.launch { saveLocal() }
        }
        // Sonuçlar toplu halde uygulanır: her film için ayrı güncelleme tüm ekranları yeniden çizdirip
        // zayıf TV işlemcilerinde arayüzü takıltıyordu
        val pendingM = java.util.concurrent.ConcurrentHashMap<String, Movie>()
        val pendingS = java.util.concurrent.ConcurrentHashMap<String, Show>()
        fun flush() {
            if (pendingM.isEmpty() && pendingS.isEmpty()) return
            val ms = HashMap<String, Movie>(); pendingM.keys.toList().forEach { k -> pendingM.remove(k)?.let { ms[k] = it } }
            val ss = HashMap<String, Show>(); pendingS.keys.toList().forEach { k -> pendingS.remove(k)?.let { ss[k] = it } }
            _library.update { lib -> applyBatch(lib, ms, ss) }
        }
        val flusher = launch {
            while (true) { delay(2_000); flush() }
        }
        val jobs = movies.map { m ->
            launch {
                sem.withPermit {
                    if (NameParser.isPersonal(m.fileName) || s.isExcluded(m.path)) {
                        pendingM[m.id] = m.copy(metaTried = true)
                    } else {
                        runCatching { enrichMovie(m) }.onSuccess { pendingM[it.id] = it }
                    }
                    tick()
                }
            }
        } + shows.map { sh ->
            launch {
                sem.withPermit {
                    runCatching { enrichShow(sh) }.onSuccess { pendingS[it.id] = it }
                    tick()
                }
            }
        }
        jobs.joinAll()
        flusher.cancel()
        flush()
    }

    private fun applyBatch(lib: LibraryData, ms: Map<String, Movie>, ss: Map<String, Show>): LibraryData = lib.copy(
        movies = if (ms.isEmpty()) lib.movies else lib.movies.map { cur ->
            ms[cur.id]?.copy(subs = cur.subs, localSubs = cur.localSubs) ?: cur
        },
        shows = if (ss.isEmpty()) lib.shows else lib.shows.map { cur ->
            val s = ss[cur.id] ?: return@map cur
            val byId = s.episodes.associateBy { it.id }
            s.copy(episodes = cur.episodes.map { e ->
                val n = byId[e.id] ?: return@map e
                n.copy(subs = e.subs, localSubs = e.localSubs)
            })
        },
    )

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

    /** Oyuncular: önce fotoğraflı listeler (app_extras / credits_cast), yoksa yalnız adlar. */
    private fun castOf(d: JsonObject?): List<CastMember> {
        if (d == null) return emptyList()
        val extras = d.obj("app_extras")?.arr("cast")?.objects()?.mapNotNull { c ->
            val name = c.s("name") ?: return@mapNotNull null
            CastMember(name, c.s("character") ?: "", c.s("photo") ?: c.s("profile_path")?.let { MetaClient.tmdbProfile(it) })
        } ?: emptyList()
        if (extras.isNotEmpty()) return extras.take(20)
        val credits = d.arr("credits_cast")?.objects()?.mapNotNull { c ->
            val name = c.s("name") ?: return@mapNotNull null
            CastMember(name, c.s("character") ?: "", c.s("profile_path")?.let { MetaClient.tmdbProfile(it) })
        } ?: emptyList()
        if (credits.isNotEmpty()) return credits.take(20)
        val links = d.arr("links")?.objects()?.filter { it.s("category").equals("Cast", true) }?.mapNotNull { it.s("name") }
            ?: emptyList()
        return links.ifEmpty { strList(d, "cast") }.take(20).map { CastMember(it) }
    }

    /** Cinemeta oyuncularına Wikidata/TVmaze fotoğraflarını ekler; Cinemeta boşsa onların listesini kullanır. */
    private fun withPhotos(base: List<CastMember>, people: List<Person>): List<CastMember> {
        if (people.isEmpty()) return base
        if (base.isEmpty()) return people.take(20).map { CastMember(it.name, it.character ?: "", it.photo) }
        val byName = people.associateBy { MetaClient.normName(it.name) }
        val merged = base.map { c ->
            val p = byName[MetaClient.normName(c.name)]
            if (p == null) c else c.copy(
                profile = c.profile ?: p.photo,
                character = c.character.ifBlank { p.character ?: "" },
            )
        }
        // Cinemeta'da adı farklı yazılmış ama fotoğraflı oyuncu çoksa onların listesini tercih et
        val mergedPhotos = merged.count { it.profile != null }
        val peoplePhotos = people.take(20).count { it.photo != null }
        return if (peoplePhotos > mergedPhotos * 2 && peoplePhotos >= 4)
            people.take(20).map { CastMember(it.name, it.character ?: "", it.photo) }
        else merged
    }

    private fun peopleOf(d: JsonObject?, extrasKey: String, linkCat: String, plain: String): List<String> {
        if (d == null) return emptyList()
        val ex = d.obj("app_extras")?.arr(extrasKey)?.objects()?.mapNotNull { it.s("name") } ?: emptyList()
        if (ex.isNotEmpty()) return ex
        val links = d.arr("links")?.objects()?.filter { it.s("category").equals(linkCat, true) }?.mapNotNull { it.s("name") }
            ?: emptyList()
        if (links.isNotEmpty()) return links
        return strList(d, plain)
    }

    private fun ratingsFor(d: JsonObject?, im: com.mhmmtbg.nastv.net.ImdbInfo?, wikidata: Map<String, String>?): Map<String, String> =
        Ratings.merge(d?.s("imdbRating"), im?.rating, im?.metascore, wikidata)

    /**
     * Oyuncu listesi: Cinemeta sırası korunur, fotoğraflar IMDb'den eklenir. Hâlâ fotoğrafsız oyuncu çoksa
     * [more] (Wikidata / TVmaze) da denenir.
     */
    private fun mergeCast(cinemeta: List<CastMember>, imdb: List<Person>, more: () -> List<Person>): List<CastMember> {
        var cast = withPhotos(cinemeta, imdb)
        val missing = cast.count { it.profile == null }
        if (cast.isEmpty() || missing * 2 > cast.size) cast = withPhotos(cast, more())
        return cast
    }

    /** Dosyanın teknik bilgisi (çözünürlük, HDR, ses, altyazı); bir kez okunur ve NAS'a kaydedilir. */
    fun setMediaInfo(id: String, info: com.mhmmtbg.nastv.data.MediaInfo) {
        _library.update { lib ->
            lib.copy(
                movies = lib.movies.map { if (it.id == id) it.copy(media = info) else it },
                shows = lib.shows.map { sh ->
                    if (sh.episodes.none { it.id == id }) sh
                    else sh.copy(episodes = sh.episodes.map { if (it.id == id) it.copy(media = info) else it })
                },
            )
        }
        persist()
    }

    private fun trailerOf(d: JsonObject?): String? =
        d?.arr("trailers")?.objects()?.firstOrNull()?.s("source")
            ?: d?.arr("trailerStreams")?.objects()?.firstOrNull()?.s("ytId")

    private fun findImdb(type: String, title: String, year: Int?): MetaHit? =
        meta.search(type, title, year).firstOrNull()

    private fun pickOverview(tr: String?, en: String?): String? =
        if (tr != null && tr.length >= 80) tr else en ?: tr

    private suspend fun enrichMovie(m: Movie): Movie = kotlinx.coroutines.coroutineScope {
        enrichMovieInner(m, this)
    }

    private suspend fun enrichMovieInner(m: Movie, cs: kotlinx.coroutines.CoroutineScope): Movie {
        val hit = if (m.imdbId == null) findImdb("movie", m.parsedTitle, m.parsedYear) else null
        // Eşleşme bulunamadıysa birkaç gün sonra yeniden denenir
        val imdb = m.imdbId ?: hit?.imdbId ?: return m.copy(metaTried = true, metaAt = System.currentTimeMillis())
        // Kaynaklar aynı anda sorgulanır (sırayla beklemek yerine)
        val dA = cs.async(Dispatchers.IO) { runCatching { meta.meta("movie", imdb) }.getOrNull() }
        val imA = cs.async(Dispatchers.IO) { runCatching { meta.imdbTitle(imdb) }.getOrNull() }
        val trA = cs.async(Dispatchers.IO) { runCatching { meta.turkish(imdb) }.getOrNull() }
        val wdA = cs.async(Dispatchers.IO) { runCatching { meta.wikidataRatings(imdb) }.getOrNull() }
        val d = dA.await()
        val im = imA.await()
        // İki kaynak da yanıt vermediyse (ağ sorunu) bilgileri yarım kaydetme; sonraki açılışta yeniden denenir
        if (d == null && im == null) throw java.io.IOException("meta unavailable")
        val tr = trA.await()
        val wd = wdA.await()
        val en = d?.s("name") ?: im?.title ?: hit?.title
        val desc = d?.s("description")?.takeIf { it.isNotBlank() } ?: im?.plot
        val cinCast = castOf(d)
        val cast = mergeCast(cinCast, im?.cast ?: emptyList()) { runCatching { meta.wikidataCast(imdb) }.getOrDefault(emptyList()) }
        return m.copy(
            imdbId = imdb,
            title = tr?.title ?: en ?: m.parsedTitle,
            originalTitle = en,
            year = d?.s("releaseInfo")?.take(4)?.toIntOrNull() ?: d?.s("year")?.take(4)?.toIntOrNull() ?: im?.year ?: hit?.year ?: m.parsedYear,
            overview = pickOverview(tr?.overview, desc),
            overviewEn = desc,
            tagline = null,
            poster = d?.s("poster") ?: hit?.poster ?: im?.poster ?: MetaClient.posterFallback(imdb),
            backdrop = d?.s("background") ?: MetaClient.backdropFallback(imdb),
            logo = d?.s("logo"),
            director = peopleOf(d, "directors", "Directors", "director").firstOrNull() ?: im?.directors?.firstOrNull(),
            writers = peopleOf(d, "writers", "Writers", "writer").ifEmpty { im?.writers ?: emptyList() }.take(4),
            country = d?.s("country") ?: im?.countries?.takeIf { it.isNotEmpty() }?.joinToString(", "),
            awards = d?.s("awards"),
            released = d?.s("released")?.take(10) ?: im?.released,
            trailer = trailerOf(d),
            rating = d?.s("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0 } ?: im?.rating,
            runtime = MetaClient.runtimeMinutes(d?.s("runtime")).takeIf { (it ?: 0) > 0 } ?: im?.runtime,
            genres = (strList(d, "genres").ifEmpty { strList(d, "genre") }.ifEmpty { im?.genres ?: emptyList() }).map { MetaClient.trGenre(it) },
            cast = cast,
            ratings = ratingsFor(d, im, wd),
            metaTried = true,
            metaAt = System.currentTimeMillis(),
            metaVersion = META_VERSION,
        )
    }

    private suspend fun enrichShow(sh: Show): Show = kotlinx.coroutines.coroutineScope { enrichShowInner(sh, this) }

    private suspend fun enrichShowInner(sh: Show, cs: kotlinx.coroutines.CoroutineScope): Show {
        val hit = if (sh.imdbId == null) findImdb("series", sh.parsedTitle, sh.parsedYear) else null
        val imdb = sh.imdbId ?: hit?.imdbId
            ?: return sh.copy(metaTried = true, metaAt = System.currentTimeMillis(), episodes = sh.episodes.map { it.copy(metaTried = true) })
        val dA = cs.async(Dispatchers.IO) { runCatching { meta.meta("series", imdb) }.getOrNull() }
        val imA = cs.async(Dispatchers.IO) { runCatching { meta.imdbTitle(imdb) }.getOrNull() }
        val trA = cs.async(Dispatchers.IO) { runCatching { meta.turkish(imdb) }.getOrNull() }
        val wdA = cs.async(Dispatchers.IO) { runCatching { meta.wikidataRatings(imdb) }.getOrNull() }
        val tvA = cs.async(Dispatchers.IO) { runCatching { meta.tvmazeCast(imdb) }.getOrDefault(emptyList()) }
        val d = dA.await()
        val im = imA.await()
        if (d == null && im == null) throw java.io.IOException("meta unavailable")
        val tr = trA.await()
        val wd = wdA.await()
        val tvCast = tvA.await()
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
        val en = d?.s("name") ?: im?.title ?: hit?.title
        val desc = d?.s("description")?.takeIf { it.isNotBlank() } ?: im?.plot
        return sh.copy(
            imdbId = imdb,
            title = tr?.title ?: en ?: sh.parsedTitle,
            originalTitle = en,
            year = d?.s("releaseInfo")?.take(4)?.toIntOrNull() ?: d?.s("year")?.take(4)?.toIntOrNull() ?: im?.year ?: hit?.year ?: sh.parsedYear,
            overview = pickOverview(tr?.overview, desc),
            poster = d?.s("poster") ?: hit?.poster ?: im?.poster ?: MetaClient.posterFallback(imdb),
            backdrop = d?.s("background") ?: MetaClient.backdropFallback(imdb),
            logo = d?.s("logo"),
            rating = d?.s("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0 } ?: im?.rating,
            genres = (strList(d, "genres").ifEmpty { strList(d, "genre") }.ifEmpty { im?.genres ?: emptyList() }).map { MetaClient.trGenre(it) },
            cast = mergeCast(castOf(d), im?.cast ?: emptyList()) {
                tvCast
                    .ifEmpty { runCatching { meta.wikidataCast(imdb) }.getOrDefault(emptyList()) }
            },
            writers = peopleOf(d, "writers", "Writers", "writer").ifEmpty { im?.writers ?: emptyList() }.take(4),
            country = d?.s("country") ?: im?.countries?.takeIf { it.isNotEmpty() }?.joinToString(", "),
            trailer = trailerOf(d),
            ratings = ratingsFor(d, im, wd),
            status = d?.s("status"),
            metaTried = true,
            metaAt = System.currentTimeMillis(),
            metaVersion = META_VERSION,
            episodes = eps,
        )
    }

    // ---------- Keşfet ----------

    private val discoverCache = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val where = com.mhmmtbg.nastv.net.WhereToWatch(com.mhmmtbg.nastv.Services.http)

    /** Kütüphanede olmayan bir filmin bilgileri (indirilir, bellekte tutulur; kütüphaneye eklenmez). */
    suspend fun discoverMovie(imdb: String): Movie = withContext(Dispatchers.IO) {
        (discoverCache["m:$imdb"] as? Movie) ?: enrichMovie(
            Movie(id = "d:$imdb", path = "", fileName = "", parsedTitle = imdb, imdbId = imdb),
        ).also { discoverCache["m:$imdb"] = it }
    }

    suspend fun discoverShow(imdb: String): Show = withContext(Dispatchers.IO) {
        (discoverCache["s:$imdb"] as? Show) ?: enrichShow(
            Show(id = "d:$imdb", key = "d:$imdb", parsedTitle = imdb, imdbId = imdb),
        ).also { discoverCache["s:$imdb"] = it }
    }

    suspend fun catalog(type: String, id: String, genre: String? = null): List<MetaHit> = withContext(Dispatchers.IO) {
        val key = "c:$type:$id:$genre"
        @Suppress("UNCHECKED_CAST")
        (discoverCache[key] as? List<MetaHit>) ?: meta.catalog(type, id, genre).also { if (it.isNotEmpty()) discoverCache[key] = it }
    }

    suspend fun whereToWatch(imdb: String, title: String, year: Int?, isShow: Boolean): List<com.mhmmtbg.nastv.net.WatchOffer> =
        withContext(Dispatchers.IO) {
            val key = "w:$imdb"
            @Suppress("UNCHECKED_CAST")
            (discoverCache[key] as? List<com.mhmmtbg.nastv.net.WatchOffer>)
                ?: runCatching { where.find(imdb, title, year, isShow) }.getOrDefault(emptyList()).also { discoverCache[key] = it }
        }

    /** Bu IMDb kimliği kütüphanede varsa yerel ayrıntı sayfasının yolu. */
    fun localRouteFor(imdb: String, lib: LibraryData = shown.value): String? =
        lib.movies.firstOrNull { it.imdbId == imdb }?.let { "movie/${it.id}" }
            ?: lib.shows.firstOrNull { it.imdbId == imdb }?.let { "show/${it.id}" }

    /** İzleyeceklerim listesi (en son eklenen önce). */
    fun watchlistOf(items: Map<String, ItemPrefs>): List<com.mhmmtbg.nastv.data.WatchEntry> =
        items.values.mapNotNull { it.watch }.filter { !it.removed }.sortedByDescending { it.addedAt }

    fun inWatchlist(imdb: String): Boolean = _items.value["w:$imdb"]?.watch?.removed == false

    fun setWatchlist(e: com.mhmmtbg.nastv.data.WatchEntry, add: Boolean) {
        val now = System.currentTimeMillis()
        setItemPrefs("w:${e.imdb}", ItemPrefs(watch = e.copy(removed = !add, addedAt = if (add) now else e.addedAt)))
    }

    // ---------- Elle eşleştirme ----------

    suspend fun searchMeta(type: String, query: String): List<MetaHit> =
        withContext(Dispatchers.IO) { meta.search(type, query, null) }

    suspend fun rematchMovie(id: String, imdb: String) {
        withContext(Dispatchers.IO) {
            val m = _library.value.movies.firstOrNull { it.id == id } ?: return@withContext
            replaceMovie(enrichMovie(m.copy(imdbId = imdb)))
            persist()
        }
    }

    suspend fun rematchShow(id: String, imdb: String) {
        withContext(Dispatchers.IO) {
            val sh = _library.value.shows.firstOrNull { it.id == id } ?: return@withContext
            replaceShow(enrichShow(sh.copy(imdbId = imdb)))
            persist()
        }
    }
}
