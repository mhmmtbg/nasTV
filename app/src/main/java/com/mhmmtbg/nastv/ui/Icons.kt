package com.mhmmtbg.nastv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Sade, ince çizgili, SF Symbols ruhunda kendi ikon setimiz. */
object Ico {
    private fun line(name: String, vararg paths: String, stroke: Float = 1.7f): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private fun solid(name: String, d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
            .build()

    val Home = line("home", "M3.5 10.5 12 3.8l8.5 6.7", "M5.5 9v10.2a.8.8 0 0 0 .8.8H10v-5.5h4V20h3.7a.8.8 0 0 0 .8-.8V9")
    val Film = line(
        "film",
        "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
        "M8 4v16", "M16 4v16", "M4 9h4", "M4 15h4", "M16 9h4", "M16 15h4",
    )
    val Tv = line(
        "tv",
        "M4.5 7h15a1.5 1.5 0 0 1 1.5 1.5v9a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 17.5v-9A1.5 1.5 0 0 1 4.5 7z",
        "M8.5 3.5 12 7l3.5-3.5",
    )
    val Search = line("search", "M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z", "M15.5 15.5 20 20")
    val Sliders = line("sliders", "M4 7h9", "M17 7h3", "M15 5v4", "M4 17h3", "M11 17h9", "M9 15v4")
    val Play = solid("play", "M8 5.2v13.6a.9.9 0 0 0 1.37.77l10.9-6.8a.9.9 0 0 0 0-1.54L9.37 4.43A.9.9 0 0 0 8 5.2z")
    val Back = line("back", "M15 5l-7 7 7 7", stroke = 2f)
    val Chevron = line("chev", "M9.5 6l6 6-6 6", stroke = 2f)
    val ChevronDown = line("chevd", "M6 9.5l6 6 6-6", stroke = 2f)
    val Check = line("check", "M5 12.5l4.5 4.5L19 7.5", stroke = 2f)
    val Refresh = line("refresh", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 4.5v4h-4")
    val Captions = line(
        "cc",
        "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
        "M7 15h4", "M13 15h4", "M7 11h10",
    )
    val Speaker = line("speaker", "M4 9.5h3.5L12 6v12l-4.5-3.5H4z", "M15.5 9.5a3.5 3.5 0 0 1 0 5", "M18 7.5a6.5 6.5 0 0 1 0 9")
    val Next = line("next", "M6 6l7 6-7 6", "M17 6v12")
    val Server = line(
        "server",
        "M5.5 4h13A1.5 1.5 0 0 1 20 5.5v4a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 9.5v-4A1.5 1.5 0 0 1 5.5 4z",
        "M5.5 13h13a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18.5v-4A1.5 1.5 0 0 1 5.5 13z",
        "M8 7.5h.01", "M8 16.5h.01", "M12 7.5h4", "M12 16.5h4",
    )
    val Folder = line("folder", "M3.5 7.5a2 2 0 0 1 2-2h3.8l2 2.2h7.2a2 2 0 0 1 2 2v7.8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z")
    val Close = line("close", "M6.5 6.5l11 11", "M17.5 6.5l-11 11", stroke = 2f)
    val Circle = line("circle", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z")
    val CircleCheck = line("ccheck", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M8.3 12.3l2.6 2.6 4.9-5.2")
    val Wifi = line("wifi", "M2.5 9a14 14 0 0 1 19 0", "M5.5 12.5a9.5 9.5 0 0 1 13 0", "M8.7 15.8a5 5 0 0 1 6.6 0", "M12 19h.01")
    val Lock = line("lock", "M7.5 11V8a4.5 4.5 0 0 1 9 0v3", "M6.5 11h11a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z")
    val Star = solid("star", "M12 3.6l2.5 5.1 5.6.8-4 3.9.9 5.6L12 16.4 7 19l1-5.6-4.1-3.9 5.6-.8z")
    val Pencil = line("pencil", "M4.5 19.5h3.8L19 8.8 15.2 5 4.5 15.7z", "M13.5 6.7l3.8 3.8")
    val Plus = line("plus", "M12 5v14", "M5 12h14")
    val Info = line("info", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M12 11v5", "M12 8h.01")
    val Person = line("person", "M12 4a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7z", "M5 20a7 7 0 0 1 14 0")
    val Sparkle = line("sparkle", "M12 3v4", "M12 17v4", "M3 12h4", "M17 12h4", "M6.3 6.3l2.4 2.4", "M15.3 15.3l2.4 2.4", "M6.3 17.7l2.4-2.4", "M15.3 8.7l2.4-2.4")
    val Pause = solid("pause", "M7.5 5h2.6a.9.9 0 0 1 .9.9v12.2a.9.9 0 0 1-.9.9H7.5a.9.9 0 0 1-.9-.9V5.9a.9.9 0 0 1 .9-.9zM13.9 5h2.6a.9.9 0 0 1 .9.9v12.2a.9.9 0 0 1-.9.9h-2.6a.9.9 0 0 1-.9-.9V5.9a.9.9 0 0 1 .9-.9z")
    val Rewind = line("rew", "M4.5 12a7.5 7.5 0 1 0 2.2-5.3", "M4.5 4.5v4h4", "M10 10v5", "M13 10h2.5v5H13z")
    val Forward = line("fwd", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 4.5v4h-4", "M9 10v5", "M12 10h2.5v5H12z")
    val Volume = line("vol", "M4 9.5h3.5L12 6v12l-4.5-3.5H4z", "M15.5 9.5a3.5 3.5 0 0 1 0 5", "M18 7.5a6.5 6.5 0 0 1 0 9")
    val Mute = line("mute", "M4 9.5h3.5L12 6v12l-4.5-3.5H4z", "M16 10l4 4", "M20 10l-4 4")
    val Sun = line("sun", "M12 8.5a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7z", "M12 3v2", "M12 19v2", "M3 12h2", "M19 12h2", "M5.6 5.6l1.4 1.4", "M17 17l1.4 1.4", "M5.6 18.4 7 17", "M17 7l1.4-1.4")
    val Expand = line("expand", "M4 9V5h4", "M20 9V5h-4", "M4 15v4h4", "M20 15v4h-4")
    val Shrink = line("shrink", "M8 4v4H4", "M16 4v4h4", "M8 20v-4H4", "M16 20v-4h4")
    val Clock = line("clock", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M12 7.5V12l3 2")
    val Minus = line("minus", "M5 12h14")
    val Photo = line(
        "photo",
        "M5 4.5h14a1.5 1.5 0 0 1 1.5 1.5v12a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18V6A1.5 1.5 0 0 1 5 4.5z",
        "M3.5 16l5-5 4 4 2.5-2.5 5.5 5.5", "M15.5 8.2h.01",
    )
    val Video = line(
        "video",
        "M4.5 6.5h10a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5h-10A1.5 1.5 0 0 1 3 16V8a1.5 1.5 0 0 1 1.5-1.5z",
        "M16 10.5l5-3v9l-5-3",
    )
    val GridIcon = line("grid", "M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M13 13h7v7h-7z")
    val Gear = line(
        "gear",
        "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z",
        "M19.4 13.4l1.6 1.2-1.8 3.1-1.9-.6a7.4 7.4 0 0 1-1.7 1l-.4 2h-3.6l-.4-2a7.4 7.4 0 0 1-1.7-1l-1.9.6-1.8-3.1 1.6-1.2a7.5 7.5 0 0 1 0-2.8l-1.6-1.2 1.8-3.1 1.9.6a7.4 7.4 0 0 1 1.7-1l.4-2h3.6l.4 2a7.4 7.4 0 0 1 1.7 1l1.9-.6 1.8 3.1-1.6 1.2a7.5 7.5 0 0 1 0 2.8z",
    )
    val Moon = line("moon", "M19.5 14.5A7.5 7.5 0 0 1 9.5 4.5a7.5 7.5 0 1 0 10 10z")
    val Stats = line("stats", "M5 19V11", "M10 19V5", "M15 19v-6", "M20 19V9")
    val Previous = line("previous", "M17 6l-7 6 7 6", "M7 6v12")
}
