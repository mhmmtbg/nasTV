package com.mhmmtbg.nastv.library

import com.mhmmtbg.nastv.data.ItemPrefs
import com.mhmmtbg.nastv.data.LibraryData
import com.mhmmtbg.nastv.data.Movie
import com.mhmmtbg.nastv.data.PersonalItem
import com.mhmmtbg.nastv.data.Progress
import com.mhmmtbg.nastv.data.Show

/** NAS ile cihaz arasındaki eşitlemede kayıtların birleştirilmesi (saf mantık, birim testli). */
object SyncMerge {
    fun progress(a: Map<String, Progress>, b: Map<String, Progress>): Map<String, Progress> {
        val out = HashMap(a)
        for ((k, v) in b) {
            val cur = out[k]
            if (cur == null || v.updatedAt > cur.updatedAt) out[k] = v
        }
        return out
    }

    fun items(a: Map<String, ItemPrefs>, b: Map<String, ItemPrefs>): Map<String, ItemPrefs> {
        val out = HashMap(a)
        for ((k, v) in b) {
            val cur = out[k]
            if (cur == null || v.updatedAt > cur.updatedAt) out[k] = v
        }
        return out
    }

    /** Önce bilgisi indirilmiş olan, sonra daha yeni sürümle indirilmiş olan, sonra daha yeni tarihli olan kazanır. */
    fun <T> pick(l: T?, r: T, lTried: Boolean, rTried: Boolean, lAt: Long, rAt: Long, lVer: Int = 0, rVer: Int = 0): T =
        when {
            l == null -> r
            rTried && !lTried -> r
            lTried && !rTried -> l
            rVer > lVer -> r
            lVer > rVer -> l
            rAt >= lAt -> r
            else -> l
        }

    /** Uzak kütüphaneyi yerelle birleştirir: aynı dosya için bilgisi daha dolu/yeni olan kazanır. */
    fun library(local: LibraryData, remote: LibraryData): LibraryData {
        val lm = local.movies.associateBy { it.path }
        val movies = LinkedHashMap<String, Movie>()
        local.movies.forEach { movies[it.path] = it }
        remote.movies.forEach { r ->
            val l = lm[r.path]
            val chosen = pick(l, r, l?.metaTried == true, r.metaTried, l?.metaAt ?: 0L, r.metaAt, l?.metaVersion ?: 0, r.metaVersion)
            val subs = ((l?.localSubs ?: emptyList()) + r.localSubs).distinctBy { it.lang + it.nasCopy }
            movies[r.path] = chosen.copy(localSubs = subs)
        }
        val ls = local.shows.associateBy { it.key }
        val shows = LinkedHashMap<String, Show>()
        local.shows.forEach { shows[it.key] = it }
        remote.shows.forEach { r ->
            val l = ls[r.key]
            val chosen = pick(l, r, l?.metaTried == true, r.metaTried, l?.metaAt ?: 0L, r.metaAt, l?.metaVersion ?: 0, r.metaVersion)
            val other = if (chosen === r) l else r
            val otherEps = other?.episodes?.associateBy { it.path } ?: emptyMap()
            val merged = chosen.episodes.map { e ->
                val o = otherEps[e.path] ?: return@map e
                e.copy(localSubs = (e.localSubs + o.localSubs).distinctBy { it.lang + it.nasCopy })
            }
            val extra = other?.episodes?.filter { o -> chosen.episodes.none { it.path == o.path } } ?: emptyList()
            shows[r.key] = chosen.copy(episodes = (merged + extra).sortedWith(compareBy({ it.season }, { it.episode })))
        }
        val lp = local.personal.associateBy { it.id }
        val personal = LinkedHashMap<String, PersonalItem>()
        local.personal.forEach { personal[it.id] = it }
        remote.personal.forEach { r ->
            val l = lp[r.id]
            personal[r.id] = if (l == null) r else l.copy(
                taken = l.taken ?: r.taken, width = l.width ?: r.width, height = l.height ?: r.height,
                durationMs = l.durationMs ?: r.durationMs, thumbKey = l.thumbKey ?: r.thumbKey,
            )
        }
        return LibraryData(movies.values.toList(), shows.values.toList(), maxOf(local.lastScan, remote.lastScan), personal.values.toList())
    }

}
