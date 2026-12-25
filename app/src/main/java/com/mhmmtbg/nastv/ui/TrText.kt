package com.mhmmtbg.nastv.ui

import java.util.Locale

/** Kaynaklardan İngilizce gelen kısa bilgilerin Türkçe gösterimi (kayıtlı veri değişmez). */
object TrText {
    private val TR = Locale.forLanguageTag("tr")
    private val countries: Map<String, String> by lazy {
        Locale.getISOCountries().associate { c ->
            val l = Locale.Builder().setRegion(c).build()
            l.getDisplayCountry(Locale.ENGLISH).lowercase(Locale.ROOT) to l.getDisplayCountry(TR)
        } + mapOf("usa" to "ABD", "united states" to "ABD", "united states of america" to "ABD", "uk" to "Birleşik Krallık", "soviet union" to "Sovyetler Birliği", "west germany" to "Batı Almanya")
    }

    fun country(s: String): String = s.split(',').joinToString(", ") { c -> countries[c.trim().lowercase(Locale.ROOT)] ?: c.trim() }

    fun status(s: String): String = when (s.lowercase(Locale.ROOT)) {
        "continuing", "returning series" -> "Devam ediyor"
        "ended" -> "Sona erdi"
        "canceled", "cancelled" -> "İptal edildi"
        "in production" -> "Yapım aşamasında"
        else -> s
    }

    private val WON = Regex("""(?i)Won (\d+) ([A-Za-z ]+?)s?\.""")
    private val NOM = Regex("""(?i)Nominated for (\d+) ([A-Za-z ]+?)s?\.""")
    private val TOTAL = Regex("""(?i)(?:(\d+) wins?)?(?: & )?(?:(\d+) nominations?)?(?: total)?""")

    /** "Won 1 Oscar. 45 wins & 148 nominations total" → "1 Oscar · 45 ödül, 148 adaylık" */
    fun awards(s: String): String {
        val out = ArrayList<String>()
        WON.find(s)?.let { out += "${it.groupValues[1]} ${it.groupValues[2]}" }
        NOM.find(s)?.let { out += "${it.groupValues[1]} ${it.groupValues[2]} adaylığı" }
        val rest = s.substringAfterLast(". ", s).trim()
        TOTAL.matchEntire(rest)?.let { m ->
            val t = listOfNotNull(m.groupValues[1].ifEmpty { null }?.let { "$it ödül" }, m.groupValues[2].ifEmpty { null }?.let { "$it adaylık" })
            if (t.isNotEmpty()) out += t.joinToString(", ")
        }
        return if (out.isEmpty()) s else out.joinToString(" · ")
    }
}
