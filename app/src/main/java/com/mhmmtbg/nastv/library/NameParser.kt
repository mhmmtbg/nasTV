package com.mhmmtbg.nastv.library

import java.util.Locale

/** Plex tarzı klasör/dosya adlarından film ve bölüm bilgisini çıkarır. */
object NameParser {

    val VIDEO_EXT = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "wmv", "ts", "m2ts", "mts", "webm",
        "mpg", "mpeg", "flv", "3gp", "ogm", "divx", "vob",
    )
    val SUB_EXT = setOf("srt", "ass", "ssa", "vtt")
    val PHOTO_EXT = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp")

    private val TR = Locale.forLanguageTag("tr")

    sealed class Parsed {
        data class MovieP(val title: String, val year: Int?, val tmdbId: Int?, val imdbId: String?) : Parsed()
        data class EpisodeP(
            val showKey: String,
            val showTitle: String,
            val showYear: Int?,
            val showTmdbId: Int?,
            val season: Int,
            val episode: Int,
            val episodeEnd: Int?,
            val episodeTitle: String?,
        ) : Parsed()
    }

    val EP_REGEX = Regex("""(?i)(?<![a-z0-9])s(\d{1,2})[ ._-]?e(\d{1,3})(?:-?e(\d{1,3}))?(?![0-9])""")
    private val EP_X_REGEX = Regex("""(?i)(?<![a-z0-9])(\d{1,2})x(\d{2,3})(?![0-9])""")
    private val SEASON_FOLDER = Regex("""(?i)^(?:season|sezon|series|staffel|saison|temporada|s)[ ._-]*(\d{1,2})$""")
    private val SPECIALS_FOLDER = Regex("""(?i)^(specials|özel|ozel)$""")
    private val EP_ONLY = Regex("""(?i)(?:^|[ ._-])(?:e|ep|episode|bölüm|bolum)[ ._-]?(\d{1,3})(?![0-9])""")
    private val LEADING_NUM = Regex("""^(\d{1,3})(?:[ ._-]|$)""")
    private val YEAR = Regex("""(?<![0-9A-Za-z])(19\d{2}|20\d{2})(?![0-9A-Za-z])""")
    private val PAREN_YEAR = Regex("""\((19\d{2}|20\d{2})\)""")
    private val TMDB_TAG = Regex("""(?i)[{\[]tmdb(?:id)?[-=](\d+)[}\]]""")
    private val IMDB_TAG = Regex("""(?i)[{\[]imdb(?:id)?[-=](tt\d+)[}\]]""")
    private val JUNK = Regex(
        """(?i)(?<![a-z0-9])(2160p|1080p|1080i|720p|576p|480p|4k|uhd|hdr10\+?|hdr|dolby[ ._-]?vision|bluray|blu-ray|bdrip|brrip|bdremux|remux|webrip|web-dl|webdl|web[ ._-]dl|hdtv|hdrip|dvdrip|dvdscr|xvid|divx|x264|x265|h[ .]?264|h[ .]?265|hevc|avc|aac\d?(?:\.\d)?|ac3|eac3|e-ac-3|dts(?:-hd)?|truehd|atmos|ddp?\d?[ .]?\d?|proper|repack|extended|unrated|uncut|imax|10bit|8bit|multi|dual|dublaj|türkçe|turkce|altyaz[ıi]l[ıi]|yify|yts|rarbg|nf|amzn|dsnp|hmax|atvp)(?![a-z0-9])"""
    )

    private val TV_ROOTS = setOf(
        "tv", "tv shows", "tvshows", "tv-shows", "shows", "series", "tv series",
        "dizi", "diziler", "tv dizileri", "anime",
    )
    private val MOVIE_ROOTS = setOf("movies", "movie", "films", "film", "filmler", "sinema")

    private val SKIP_DIRS = setOf(
        "extras", "featurettes", "behind the scenes", "deleted scenes", "interviews", "scenes",
        "shorts", "trailers", "other", "others", "sample", "samples", "subs", "subtitles",
        "plex versions", "@eadir", "#recycle", "\$recycle.bin", "system volume information",
        "lost+found", "#snapshot", ".streams",
    )

    fun skipDir(name: String): Boolean {
        val n = name.lowercase(TR)
        return n.startsWith(".") || n in SKIP_DIRS
    }

    fun ext(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun isTvRoot(name: String) = name.lowercase(TR).trim() in TV_ROOTS
    fun isMovieRoot(name: String) = name.lowercase(TR).trim() in MOVIE_ROOTS

    /**
     * @param relPath paylaşım köküne göre yol ("plex/Filmler/Dune (2021)/Dune.mkv")
     * @param baseDepth tarama kökünün derinliği (bu seviyeye kadarki klasörler başlık olarak kullanılmaz)
     */
    fun parse(relPath: String, baseDepth: Int): Parsed {
        val parts = relPath.split('/').filter { it.isNotEmpty() }
        val fileName = parts.last()
        val base = fileName.substringBeforeLast('.')
        val dirs = parts.dropLast(1)
        val parent = dirs.lastOrNull()
        val parentIsUsable = dirs.size > baseDepth

        val parentTrim = parent?.trim()
        val seasonFromFolder: Int? = if (parentTrim != null && parentIsUsable) {
            SEASON_FOLDER.find(parentTrim)?.groupValues?.get(1)?.toIntOrNull()
                ?: if (SPECIALS_FOLDER.matches(parentTrim)) 0 else null
        } else null

        var season: Int? = null
        var episode: Int? = null
        var episodeEnd: Int? = null
        var epStart = -1
        var epEnd = -1

        val m = EP_REGEX.find(base)
        if (m != null) {
            season = m.groupValues[1].toInt()
            episode = m.groupValues[2].toInt()
            episodeEnd = m.groupValues[3].toIntOrNull()?.takeIf { it > (episode ?: 0) }
            epStart = m.range.first; epEnd = m.range.last + 1
        } else {
            val mx = EP_X_REGEX.find(base)
            if (mx != null && !YEAR.matches(mx.value)) {
                season = mx.groupValues[1].toInt()
                episode = mx.groupValues[2].toInt()
                epStart = mx.range.first; epEnd = mx.range.last + 1
            } else if (seasonFromFolder != null) {
                val e = EP_ONLY.find(base) ?: LEADING_NUM.find(base)
                if (e != null) {
                    season = seasonFromFolder
                    episode = e.groupValues[1].toInt()
                    epStart = e.range.first; epEnd = e.range.last + 1
                }
            }
        }

        if (season != null && episode != null) {
            // Dizi klasörünü bul: "Dizi/Season 1/x.mkv" -> Dizi ; "Dizi/x.mkv" -> Dizi
            val showDirIdx = if (seasonFromFolder != null) dirs.size - 2 else dirs.size - 1
            val showDir = dirs.getOrNull(showDirIdx)?.takeIf {
                showDirIdx >= baseDepth && !isTvRoot(it) && !isMovieRoot(it) && SEASON_FOLDER.find(it.trim()) == null
            }
            val prefix = if (epStart > 0) base.substring(0, epStart) else ""
            val (title, year) = if (showDir != null) cleanWithYear(showDir) else cleanWithYear(prefix.ifBlank { base })
            val tmdb = showDir?.let { TMDB_TAG.find(it)?.groupValues?.get(1)?.toIntOrNull() }
            val key = if (showDir != null) "dir:" + dirs.take(showDirIdx + 1).joinToString("/")
            else "name:" + title.lowercase(TR)
            val epTitle = if (epEnd in 1 until base.length) {
                cleanEpisodeTitle(base.substring(epEnd))
            } else null
            return Parsed.EpisodeP(key, title, year, tmdb, season, episode, episodeEnd, epTitle)
        }

        // Film
        val useParent = parentTrim != null && parentIsUsable && !isMovieRoot(parentTrim) && !isTvRoot(parentTrim) &&
            (YEAR.containsMatchIn(parentTrim) || TMDB_TAG.containsMatchIn(parentTrim) || IMDB_TAG.containsMatchIn(parentTrim))
        val src = if (useParent) parentTrim!! else base
        val (title, year) = cleanWithYear(src)
        val tmdb = (TMDB_TAG.find(src) ?: TMDB_TAG.find(base))?.groupValues?.get(1)?.toIntOrNull()
        val imdb = (IMDB_TAG.find(src) ?: IMDB_TAG.find(base))?.groupValues?.get(1)
        val y = year ?: if (useParent) cleanWithYear(base).second else null
        return Parsed.MovieP(title, y, tmdb, imdb)
    }

    private fun cleanEpisodeTitle(raw: String): String? {
        var s = raw.replace('.', ' ').replace('_', ' ')
        JUNK.find(s)?.let { s = s.substring(0, it.range.first) }
        s = s.replace(Regex("""\[[^\]]*]"""), " ")
        s = s.trim(' ', '-', '–', ':')
        s = s.replace(Regex("""\s+"""), " ").trim()
        return s.takeIf { it.length >= 2 && !it.all { c -> c.isDigit() } }
    }

    /** "Blade.Runner.2049.2017.1080p" -> ("Blade Runner 2049", 2017) */
    fun cleanWithYear(raw: String): Pair<String, Int?> {
        var s = raw.replace(TMDB_TAG, " ").replace(IMDB_TAG, " ")
        s = s.replace(Regex("""\{[^}]*\}"""), " ")
        s = s.replace(Regex("""\[[^\]]*]"""), " ")
        s = s.replace('_', ' ')
        // Nokta ile ayrılmış adlar ("The.Matrix.1999") -> boşluk. "Mr. Robot" gibi tekil noktalar da boşluk olur.
        s = s.replace('.', ' ')

        var year: Int? = null
        val paren = PAREN_YEAR.find(s)
        if (paren != null && paren.range.first > 0) {
            year = paren.groupValues[1].toInt()
            s = s.substring(0, paren.range.first)
        } else {
            val junkPos = JUNK.find(s)?.range?.first ?: s.length
            val candidates = YEAR.findAll(s).filter { it.range.first > 0 && it.range.first < junkPos }.toList()
            val pick = candidates.lastOrNull()
            if (pick != null) {
                year = pick.value.toInt()
                s = s.substring(0, pick.range.first)
            }
        }
        JUNK.find(s)?.let { if (it.range.first > 0) s = s.substring(0, it.range.first) }
        s = s.replace(Regex("""[()\[\]{}]"""), " ")
        s = s.replace(Regex("""\s+"""), " ").trim().trim('-', '–', ' ', ',')
        if (s.isEmpty()) s = raw.trim()
        return s to year
    }

    /** Yan altyazı dosyasının dil etiketini bulur: "Film.tr.srt" -> "tr". Etiketsiz -> "tr" kabul edilir. */
    fun subLang(videoBase: String, subName: String): String {
        val middle = subName.substringBeforeLast('.').removePrefix(videoBase).trim('.', ' ', '_', '-')
        if (middle.isBlank()) return "tr"
        val tokens = middle.lowercase(TR).split('.', '_', ' ', '-', '[', ']', '(', ')').filter { it.isNotBlank() }
        for (t in tokens) {
            when (t) {
                "tr", "tur", "turkish", "türkçe", "turkce", "trk" -> return "tr"
                "en", "eng", "english", "ingilizce" -> return "en"
            }
        }
        return tokens.firstOrNull { it.length in 2..3 && it.all { c -> c.isLetter() } && it !in setOf("sdh", "cc", "hi", "forced") } ?: ""
    }


    private val PERSONAL = Regex(
        """(?i)^(vid|img|mvi|mov|dsc|dscn|dji|gopr|gp|gx|gh|pxl|signal|whatsapp|wa|screen[ _-]?recording|screenrecord|record|kayıt|kayit|video|trim|snapchat|telegram|insta|inshot|capcut|lv|vn)[ _-]?\d|^(\d{8}[ _-]?\d{6}|\d{4}[-_]\d{2}[-_]\d{2}[ _-]\d{2}[-_.]?\d{2}[-_.]?\d{2})|^vid-\d{8}-wa\d+|^[0-9a-f]{8}-[0-9a-f]{4}-|^lv_0|^ScreenRecorder|^whatsapp|^screenshot|^ekran kayd"""
    )

    /** Telefon/kamera/ekran kaydı gibi kişisel video dosya adı mı? */
    fun isPersonal(fileName: String): Boolean = PERSONAL.containsMatchIn(fileName.substringBeforeLast('.').trim())

    private val TAGS = listOf(
        Regex("""(?i)(?<![a-z0-9])(2160p|4k|uhd)(?![a-z0-9])""") to "4K",
        Regex("""(?i)(?<![a-z0-9])(dolby[ ._-]?vision|dovi|dv)(?![a-z0-9])""") to "Dolby Vision",
        Regex("""(?i)(?<![a-z0-9])hdr10(\+|plus|p)(?![a-z0-9])""") to "HDR10+",
        Regex("""(?i)(?<![a-z0-9])hdr(10)?(?![a-z0-9+])""") to "HDR10",
        Regex("""(?i)(?<![a-z0-9])hlg(?![a-z0-9])""") to "HLG",
        Regex("""(?i)(?<![a-z0-9])atmos(?![a-z0-9])""") to "Dolby Atmos",
        Regex("""(?i)(?<![a-z0-9])truehd(?![a-z0-9])""") to "TrueHD",
        Regex("""(?i)(?<![a-z0-9])dts[ ._-]?x(?![a-z0-9])""") to "DTS:X",
        Regex("""(?i)(?<![a-z0-9])dts[ ._-]?hd([ ._-]?ma)?(?![a-z0-9])""") to "DTS-HD",
        Regex("""(?i)(?<![a-z0-9])(ddp|dd\+|eac3|e-ac-3)(?![a-z])""") to "Dolby Digital+",
        Regex("""(?i)(?<![a-z0-9])(1080p)(?![a-z0-9])""") to "1080p",
    )

    /** Dosya adından görüntü/ses etiketleri (HDR, Dolby Vision, Atmos…). */
    fun mediaTags(fileName: String): List<String> {
        val n = fileName.substringBeforeLast('.')
        val out = ArrayList<String>()
        for ((r, t) in TAGS) if (r.containsMatchIn(n) && t !in out) out += t
        if ("HDR10+" in out) out.remove("HDR10")
        if ("4K" in out) out.remove("1080p")
        return out
    }

    fun isSample(name: String, size: Long): Boolean =
        size in 1 until 20L * 1024 * 1024 ||
            (Regex("""(?i)(?<![a-z])sample(?![a-z])""").containsMatchIn(name) && size < 400L * 1024 * 1024)
}
