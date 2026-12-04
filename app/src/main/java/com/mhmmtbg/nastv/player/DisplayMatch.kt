package com.mhmmtbg.nastv.player

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * TV'nin görüntü modunu içeriğe uydurur: 4K içerikte 4K'ya geçer, yenileme hızını filmin kare hızına
 * (23,976 / 24 / 25 / 29,97 / 50 / 59,94) eşler. Böylece TV arayüzünün 1080p 60 Hz modunda kalıp
 * ölçeklenmez ve takılma (judder) olmaz. Oynatıcı kapanınca eski mod geri yüklenir.
 */
object DisplayMatch {

    fun display(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= 30) activity.display else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay

    fun describe(activity: Activity): String? {
        val m = display(activity)?.mode ?: return null
        return "${m.physicalWidth}x${m.physicalHeight} @ ${fmtHz(m.refreshRate)}"
    }

    fun fmtHz(r: Float): String = String.format(java.util.Locale.ROOT, "%.3f", r).trimEnd('0').trimEnd('.') + " Hz"

    /** Uygun modu seçip uygular; seçilen modu döndürür (değişiklik yoksa null). */
    fun apply(activity: Activity, videoWidth: Int, videoHeight: Int, fps: Float): Display.Mode? {
        val d = display(activity) ?: return null
        val cur = d.mode
        val modes = d.supportedModes.toList()
        if (modes.size <= 1) return null

        // Çözünürlük: içerik mevcut moddan büyükse en yüksek çözünürlüğe çık, değilse mevcut çözünürlükte kal
        val needBigger = videoHeight > cur.physicalHeight + 16 || videoWidth > cur.physicalWidth + 16
        val maxArea = modes.maxOf { it.physicalWidth * it.physicalHeight }
        val sizeMatch: (Display.Mode) -> Boolean = if (needBigger) {
            { it.physicalWidth * it.physicalHeight == maxArea }
        } else {
            { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
        }
        val pool = modes.filter(sizeMatch).ifEmpty { return null }

        // Yenileme hızı: kare hızının tam katı olan en düşük hız (24 → 24/48, 23.976 → 23.976/47.95)
        val target = if (fps > 1f) {
            pool.mapNotNull { m ->
                val k = (m.refreshRate / fps).roundToInt()
                if (k < 1) return@mapNotNull null
                val err = abs(m.refreshRate - fps * k) / m.refreshRate
                if (err < 0.002f) Triple(m, k, err) else null
            }.sortedWith(compareBy({ it.second }, { it.third })).firstOrNull()?.first
        } else null
        val chosen = target ?: pool.minByOrNull { abs(it.refreshRate - cur.refreshRate) } ?: return null
        if (chosen.modeId == cur.modeId) return null
        val w = activity.window
        w.attributes = w.attributes.apply { preferredDisplayModeId = chosen.modeId }
        return chosen
    }

    fun reset(activity: Activity) {
        val w = activity.window
        if (w.attributes.preferredDisplayModeId != 0) w.attributes = w.attributes.apply { preferredDisplayModeId = 0 }
    }
}
