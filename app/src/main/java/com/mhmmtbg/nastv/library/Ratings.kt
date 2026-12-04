package com.mhmmtbg.nastv.library

import java.util.Locale

/** Puan kaynaklarını tek haritada birleştirir: imdb, rt, rtAudience, mc. */
object Ratings {
    fun merge(cinemetaImdb: String?, imdbRating: Double?, metascore: Int?, wikidata: Map<String, String>?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val imdb = cinemetaImdb?.trim()?.takeIf { v -> v.toDoubleOrNull()?.let { it > 0 } == true }
            ?: imdbRating?.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.1f", it) }
        imdb?.let { out["imdb"] = it }
        wikidata?.forEach { (k, v) -> if (v.isNotBlank()) out[k] = v }
        if ("mc" !in out) metascore?.takeIf { it in 1..100 }?.let { out["mc"] = it.toString() }
        return out
    }
}
