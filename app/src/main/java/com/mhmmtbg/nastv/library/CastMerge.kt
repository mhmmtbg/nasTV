package com.mhmmtbg.nastv.library

import com.mhmmtbg.nastv.data.CastMember
import com.mhmmtbg.nastv.net.MetaClient
import com.mhmmtbg.nastv.net.Person

/** Oyuncu listelerini birleştirir: başroller (ana listenin sırası) önde kalır, diğer kaynaklar fotoğraf ve eksikleri ekler. */
object CastMerge {
    fun merge(base: List<CastMember>, people: List<Person>, limit: Int = 20): List<CastMember> {
        if (people.isEmpty()) return base.take(limit)
        val byName = LinkedHashMap<String, Person>()
        people.forEach { p -> byName.putIfAbsent(MetaClient.normName(p.name), p) }
        val out = base.map { c ->
            val p = byName.remove(MetaClient.normName(c.name)) ?: return@map c
            c.copy(profile = c.profile ?: p.photo, character = c.character.ifBlank { p.character ?: "" })
        }
        // Ana listede olmayanlar: fotoğraflılar önce, kendi sıralarıyla
        val rest = byName.values.map { CastMember(it.name, it.character ?: "", it.photo) }
        return (out + rest.sortedBy { it.profile == null }).take(limit)
    }
}
