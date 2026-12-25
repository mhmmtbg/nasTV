package com.mhmmtbg.nastv.data

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** Dosyanın gerçek görüntü/ses/altyazı parçaları (oynatmadan okunur). */
@Serializable
data class MediaInfo(
    val video: String? = null,
    val audio: List<String> = emptyList(),
    val subs: List<String> = emptyList(),
    val badges: List<String> = emptyList(),
    val probedAt: Long = 0,
)

@Serializable
data class CastMember(
    val name: String,
    val character: String = "",
    val profile: String? = null,
)

/**
 * Altyazı dosyası.
 * local=false: NAS üzerindeki yan dosya (path paylaşım köküne göre).
 * local=true: uygulamanın indirdiği dosya (path mutlak yerel yol).
 */
@Serializable
data class SubFile(
    val path: String,
    val lang: String = "",
    val local: Boolean = false,
    val nasCopy: String? = null,
    val source: String? = null,
)

@Serializable
data class Movie(
    val id: String,
    val path: String,
    val fileName: String,
    val size: Long = 0,
    val addedAt: Long = 0,
    val parsedTitle: String,
    val parsedYear: Int? = null,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val title: String? = null,
    val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    val overviewEn: String? = null,
    val tagline: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val director: String? = null,
    val writers: List<String> = emptyList(),
    val country: String? = null,
    val awards: String? = null,
    val released: String? = null,
    val trailer: String? = null,
    val ratings: Map<String, String> = emptyMap(),
    val media: MediaInfo? = null,
    val tags: List<String> = emptyList(),
    val rating: Double? = null,
    val runtime: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val metaTried: Boolean = false,
    val metaAt: Long = 0,
    val metaVersion: Int = 0,
    val subs: List<SubFile> = emptyList(),
    val localSubs: List<SubFile> = emptyList(),
) {
    val displayTitle: String get() = title?.let(::cleanTitle) ?: parsedTitle

    /** Kaynaklar bazen başka ülkenin vizyon yılını verir; dosyadaki yıl yakınsa o doğrudur. */
    val displayYear: Int?
        get() = if (parsedYear != null && year != null && kotlin.math.abs(parsedYear - year) <= 3) parsedYear else year ?: parsedYear
}

@Serializable
data class Episode(
    val id: String,
    val path: String,
    val fileName: String,
    val size: Long = 0,
    val addedAt: Long = 0,
    val season: Int,
    val episode: Int,
    val episodeEnd: Int? = null,
    val fileTitle: String? = null,
    val title: String? = null,
    val overview: String? = null,
    val still: String? = null,
    val airDate: String? = null,
    val runtime: Int? = null,
    val tags: List<String> = emptyList(),
    val media: MediaInfo? = null,
    val metaTried: Boolean = false,
    val subs: List<SubFile> = emptyList(),
    val localSubs: List<SubFile> = emptyList(),
) {
    val displayTitle: String get() = title ?: fileTitle ?: "Bölüm $episode"
    val code: String
        get() = "S${season}:B$episode" + (episodeEnd?.let { "-$it" } ?: "")
}

@Serializable
data class Show(
    val id: String,
    val key: String,
    val parsedTitle: String,
    val parsedYear: Int? = null,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val title: String? = null,
    val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val status: String? = null,
    val country: String? = null,
    val writers: List<String> = emptyList(),
    val trailer: String? = null,
    val ratings: Map<String, String> = emptyMap(),
    val metaTried: Boolean = false,
    val metaAt: Long = 0,
    val metaVersion: Int = 0,
    val episodes: List<Episode> = emptyList(),
) {
    val displayTitle: String get() = title?.let(::cleanTitle) ?: parsedTitle
    val displayYear: Int? get() = year ?: parsedYear
    val addedAt: Long get() = episodes.maxOfOrNull { it.addedAt } ?: 0L
}

@Serializable
data class ItemPrefs(
    val subDelayMs: Long = 0,
    val subRatio: Double = 1.0,
    val subFile: String? = null,
    val audioLang: String? = null,
    val watch: WatchEntry? = null,
    val updatedAt: Long = 0,
)

/** "İzleyeceklerim" listesindeki bir film/dizi (NAS'ta eşitlenir; silinince removed=true kalır). */
@Serializable
data class WatchEntry(
    val imdb: String,
    val type: String,
    val title: String,
    val year: Int? = null,
    val poster: String? = null,
    val addedAt: Long = 0,
    val removed: Boolean = false,
)

@Serializable
data class SharedPrefs(
    val autoSubs: Boolean = true,
    val saveSubsToNas: Boolean = true,
    val subScale: Float = 1.0f,
    val hidePersonal: Boolean = true,
    val hideUnmatched: Boolean = true,
    val excludedDirs: List<String> = emptyList(),
    val personalRoots: List<String> = emptyList(),
    val updatedAt: Long = 0,
)

@Serializable
data class LibraryData(
    val movies: List<Movie> = emptyList(),
    val shows: List<Show> = emptyList(),
    val lastScan: Long = 0,
) {
    /** Tarama zamanı dışında aynı mı (eşitse yeniden çizim ve yazma yapılmaz). */
    fun sameContent(o: LibraryData) = movies == o.movies && shows == o.shows
}

@Serializable
data class Progress(
    val position: Long,
    val duration: Long,
    val updatedAt: Long,
    val watched: Boolean = false,
) {
    val fraction: Float get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val inProgress: Boolean
        get() = !watched && duration > 0 && position > 30_000 && position < duration * 0.92
}

/** Oynatılabilir tek bir dosya (film ya da bölüm). */
data class Playable(
    val id: String,
    val path: String,
    val fileName: String,
    val title: String,
    val subtitle: String?,
    val movie: Movie?,
    val show: Show?,
    val episode: Episode?,
) {
    val sidecars: List<SubFile> get() = movie?.subs ?: episode?.subs ?: emptyList()
    val localSubs: List<SubFile> get() = movie?.localSubs ?: episode?.localSubs ?: emptyList()
    val isEpisode: Boolean get() = episode != null
}

private val WIKI_SUFFIX = Regex("""\s*\((?:[^()]*\s)?(?:film|filmi|dizi|dizisi|film serisi|mini dizi|televizyon dizisi|anime)\)$""", RegexOption.IGNORE_CASE)

/** "Oppenheimer (film)" gibi ansiklopedi ayraçlarını atar. */
fun cleanTitle(t: String): String = if (t.endsWith(')')) t.replace(WIKI_SUFFIX, "").ifBlank { t } else t

fun stableId(s: String): String {
    val d = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
    return d.take(8).joinToString("") { "%02x".format(it) }
}
