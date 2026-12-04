package com.mhmmtbg.nastv.library

/** Kütüphane içi benzerlik puanı (ağ gerektirmez, test edilebilir saf mantık). */
object Similarity {
    fun score(genresA: List<String>, genresB: List<String>, dirA: String?, dirB: String?, castA: List<String>, castB: List<String>): Int {
        val g = genresA.toSet().intersect(genresB.toSet()).size
        if (g == 0 && (dirA == null || dirA != dirB)) return 0
        var s = g * 10
        if (dirA != null && dirA == dirB) s += 15
        s += castA.take(8).toSet().intersect(castB.take(8).toSet()).size * 6
        return s
    }

    fun <T> rank(
        items: List<T>,
        genres: List<String>,
        director: String?,
        cast: List<String>,
        limit: Int,
        genresOf: (T) -> List<String>,
        directorOf: (T) -> String?,
        castOf: (T) -> List<String>,
        ratingOf: (T) -> Double?,
    ): List<T> = items.asSequence()
        .map { it to score(genres, genresOf(it), director, directorOf(it), cast, castOf(it)) }
        .filter { it.second >= 20 || (it.second >= 10 && genres.size == 1) }
        .sortedWith(compareByDescending<Pair<T, Int>> { it.second }.thenByDescending { ratingOf(it.first) ?: 0.0 })
        .take(limit).map { it.first }.toList()
}
