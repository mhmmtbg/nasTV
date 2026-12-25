package com.mhmmtbg.nastv.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Bağlantı bilgileri yalnızca cihazda kalır; diğer tercihler (SharedPrefs) NAS'taki
 * .nastv/settings.json ile cihazlar arasında eşitlenir.
 */
data class AppSettings(
    val host: String = "",
    val hostName: String = "",
    val share: String = "",
    val basePath: String = "",
    val user: String = "",
    val pass: String = "",
    val domain: String = "",
    val autoSubs: Boolean = true,
    val saveSubsToNas: Boolean = true,
    val subScale: Float = 1.0f,
    val hidePersonal: Boolean = true,
    val hideUnmatched: Boolean = true,
    val excludedDirs: List<String> = emptyList(),
    val personalRoots: List<String> = emptyList(),
    val gridCols: Int = 0,
    val matchFrameRate: Boolean = false,
    val autoNext: Boolean = true,
    val nextCountdown: Int = 10,
    val sharedUpdatedAt: Long = 0,
) {
    val configured: Boolean get() = host.isNotBlank() && share.isNotBlank()

    val displayPath: String
        get() = "/" + listOf(share, basePath).filter { it.isNotBlank() }.joinToString("/")

    fun toShared() = SharedPrefs(autoSubs, saveSubsToNas, subScale, hidePersonal, hideUnmatched, excludedDirs, personalRoots, sharedUpdatedAt)

    fun withShared(sp: SharedPrefs) = copy(
        autoSubs = sp.autoSubs, saveSubsToNas = sp.saveSubsToNas, subScale = sp.subScale,
        hidePersonal = sp.hidePersonal, hideUnmatched = sp.hideUnmatched, excludedDirs = sp.excludedDirs,
        personalRoots = sp.personalRoots,
        sharedUpdatedAt = sp.updatedAt,
    )

    fun isExcluded(path: String): Boolean = excludedDirs.any { d -> path == d || path.startsWith("$d/") }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val current: AppSettings get() = _flow.value

    val forcedUi: String get() = prefs.getString("uiMode", "") ?: ""

    /** Paylaşılan tercih değişince çağrılır (NAS'a yazmak için). */
    var onSharedChanged: ((SharedPrefs) -> Unit)? = null

    private fun str(k: String) = prefs.getString(k, "") ?: ""

    private fun load() = AppSettings(
        host = str("host"),
        hostName = str("hostName"),
        share = str("share"),
        basePath = str("basePath"),
        user = str("user"),
        pass = str("pass"),
        domain = str("domain"),
        autoSubs = prefs.getBoolean("autoSubs", true),
        saveSubsToNas = prefs.getBoolean("saveSubsToNas", true),
        subScale = prefs.getFloat("subScale", 1.0f),
        hidePersonal = prefs.getBoolean("hidePersonal", true),
        hideUnmatched = prefs.getBoolean("hideUnmatched", true),
        excludedDirs = str("excludedDirs").split('\n').filter { it.isNotBlank() },
        personalRoots = str("personalRoots").split('\n').filter { it.isNotBlank() },
        gridCols = prefs.getInt("gridCols", 0),
        matchFrameRate = prefs.getBoolean("matchFrameRate2", false),
        autoNext = prefs.getBoolean("autoNext", true),
        nextCountdown = prefs.getInt("nextCountdown", 10),
        sharedUpdatedAt = prefs.getLong("sharedUpdatedAt", 0L),
    )

    private fun persist(c: AppSettings) {
        prefs.edit()
            .putString("host", c.host)
            .putString("hostName", c.hostName)
            .putString("share", c.share)
            .putString("basePath", c.basePath)
            .putString("user", c.user)
            .putString("pass", c.pass)
            .putString("domain", c.domain)
            .putBoolean("autoSubs", c.autoSubs)
            .putBoolean("saveSubsToNas", c.saveSubsToNas)
            .putFloat("subScale", c.subScale)
            .putBoolean("hidePersonal", c.hidePersonal)
            .putBoolean("hideUnmatched", c.hideUnmatched)
            .putString("excludedDirs", c.excludedDirs.joinToString("\n"))
            .putString("personalRoots", c.personalRoots.joinToString("\n"))
            .putInt("gridCols", c.gridCols)
            .putBoolean("matchFrameRate2", c.matchFrameRate)
            .putBoolean("autoNext", c.autoNext)
            .putInt("nextCountdown", c.nextCountdown)
            .putLong("sharedUpdatedAt", c.sharedUpdatedAt)
            .apply()
        _flow.value = c
    }

    fun save(s: AppSettings) {
        val old = current
        var c = s.copy(
            host = s.host.trim(), share = s.share.trim().trim('/'), basePath = s.basePath.trim().trim('/'),
            user = s.user.trim(), domain = s.domain.trim(),
        )
        val sharedChanged = old.toShared().copy(updatedAt = 0) != c.toShared().copy(updatedAt = 0)
        if (sharedChanged) c = c.copy(sharedUpdatedAt = System.currentTimeMillis())
        persist(c)
        if (sharedChanged) onSharedChanged?.invoke(c.toShared())
    }

    fun update(block: (AppSettings) -> AppSettings) = save(block(current))

    /** NAS'tan gelen tercihleri, yereldekinden yeniyse uygular. */
    fun applyRemote(sp: SharedPrefs): Boolean {
        if (sp.updatedAt <= current.sharedUpdatedAt) return false
        persist(current.withShared(sp))
        return true
    }
}
