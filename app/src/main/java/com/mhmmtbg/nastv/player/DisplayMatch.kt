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

    /** Ekran modunun test edilebilir özeti. */
    data class ModeSpec(val id: Int, val width: Int, val height: Int, val refresh: Float)

    /**
     * Saf seçim mantığı: içerik mevcut moddan büyükse en yüksek çözünürlüğe çık, değilse mevcut çözünürlükte kal;
     * yenileme hızı kare hızının tam katı olan en düşük hız. Değişiklik gerekmiyorsa null.
     */
    fun pick(modes: List<ModeSpec>, cur: ModeSpec, videoWidth: Int, videoHeight: Int, fps: Float): ModeSpec? {
        if (modes.size <= 1) return null
        val needBigger = videoHeight > cur.height + 16 || videoWidth > cur.width + 16
        val maxArea = modes.maxOf { it.width * it.height }
        val pool = modes.filter {
            if (needBigger) it.width * it.height == maxArea else it.width == cur.width && it.height == cur.height
        }.ifEmpty { return null }
        val target = if (fps > 1f) {
            pool.mapNotNull { m ->
                val k = (m.refresh / fps).roundToInt()
                if (k < 1) return@mapNotNull null
                val err = abs(m.refresh - fps * k) / m.refresh
                if (err < 0.002f) Triple(m, k, err) else null
            }.sortedWith(compareBy({ it.second }, { it.third })).firstOrNull()?.first
        } else null
        val chosen = target ?: pool.minByOrNull { abs(it.refresh - cur.refresh) } ?: return null
        return chosen.takeIf { it.id != cur.id }
    }

    /** Uygun modu seçip uygular; seçilen modu döndürür (değişiklik yoksa null). */
    fun apply(activity: Activity, videoWidth: Int, videoHeight: Int, fps: Float): Display.Mode? {
        val d = display(activity) ?: return null
        val cur = d.mode
        fun spec(m: Display.Mode) = ModeSpec(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate)
        val modes = d.supportedModes.toList()
        val chosen = pick(modes.map(::spec), spec(cur), videoWidth, videoHeight, fps) ?: return null
        val mode = modes.firstOrNull { it.modeId == chosen.id } ?: return null
        val w = activity.window
        w.attributes = w.attributes.apply { preferredDisplayModeId = mode.modeId }
        return mode
    }

    fun reset(activity: Activity) {
        val w = activity.window
        if (w.attributes.preferredDisplayModeId != 0) w.attributes = w.attributes.apply { preferredDisplayModeId = 0 }
    }
}
