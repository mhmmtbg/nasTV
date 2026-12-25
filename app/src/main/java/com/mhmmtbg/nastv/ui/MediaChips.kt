package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.mhmmtbg.nastv.data.MediaInfo

/** Puan kaynakları ve gösterim adları (marka logosu yerine sade metin). */
fun ratingItems(r: Map<String, String>): List<Pair<String, String>> = listOfNotNull(
    r["imdb"]?.let { "IMDb" to it },
    r["rt"]?.let { "Rotten Tomatoes" to "%$it" },
    r["rtAudience"]?.let { "İzleyici" to "%$it" },
    r["mc"]?.let { "Metacritic" to it },
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RatingsRow(ratings: Map<String, String>, style: TextStyle = Type.footnote, modifier: Modifier = Modifier) {
    val items = ratingItems(ratings)
    if (items.isEmpty()) return
    val p = pal
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (src, value) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(4.dp)).background(p.fill).padding(horizontal = 5.dp, vertical = 1.dp)) {
                    Txt(src, Type.caption2, p.label2, maxLines = 1)
                }
                Spacer(Modifier.width(6.dp))
                Txt(value, style, p.label, maxLines = 1)
            }
        }
    }
}

/** "4K Dolby Vision · HEVC Main 10", "İngilizce · DTS-HD MA · 5.1", "Türkçe" gibi dosya bilgisi çipleri. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MediaInfoChips(
    media: MediaInfo?,
    fallbackTags: List<String>,
    subtitleNote: String? = null,
    modifier: Modifier = Modifier,
    translucent: Boolean = false,
) {
    val p = pal
    val chips = ArrayList<Pair<ImageVector, String>>()
    // Çipte öz bilgi: "4K Dolby Vision · HEVC"; profil ve kare hızı ayrıntı listesinde
    if (media?.video != null) chips += Ico.Film to media.video.split(" · ").filter { !it.startsWith("Profil") && !it.endsWith("fps") }.joinToString(" · ")
    else if (fallbackTags.isNotEmpty()) chips += Ico.Film to fallbackTags.filter { it != "1080p" || fallbackTags.size == 1 }.joinToString(" · ")
    media?.audio?.firstOrNull()?.let { a ->
        chips += Ico.Speaker to (a + if (media.audio.size > 1) "  +${media.audio.size - 1}" else "")
    }
    val subs = listOfNotNull(subtitleNote) + (media?.subs ?: emptyList()).sortedByDescending { it.startsWith("Türkçe") }
    if (subs.isNotEmpty()) chips += Ico.Captions to ("Altyazı: " + subs.first() + if (subs.size > 1) "  +${subs.size - 1}" else "")
    if (chips.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { (icon, text) ->
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (translucent) Color(0x99000000) else p.fill)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(icon, if (translucent) Color.White else p.label2, 14.dp)
                Spacer(Modifier.width(6.dp))
                Txt(text, Type.caption, if (translucent) Color.White else p.label, maxLines = 1)
            }
        }
    }
}
