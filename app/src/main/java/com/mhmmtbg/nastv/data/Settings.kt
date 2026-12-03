package com.mhmmtbg.nastv.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AppSettings(
    val host: String = "",
    val share: String = "",
    val basePath: String = "",
    val user: String = "",
    val pass: String = "",
    val domain: String = "",
    val tmdbKey: String = "",
    val osApiKey: String = "",
    val osUser: String = "",
    val osPass: String = "",
    val subdlKey: String = "",
    val podnapisi: Boolean = true,
    val autoSubs: Boolean = true,
    val saveSubsToNas: Boolean = true,
    val subScale: Float = 1.0f,
) {
    val configured: Boolean get() = host.isNotBlank() && share.isNotBlank()

    /** smb://host/share/base biçiminde gösterim. */
    val smbUrl: String
        get() = if (host.isBlank()) "" else buildString {
            append("smb://").append(host)
            if (share.isNotBlank()) append('/').append(share)
            if (basePath.isNotBlank()) append('/').append(basePath.trim('/'))
        }

    companion object {
        /** "smb://192.168.1.5/Media/Plex", "\\\\nas\\plex" veya "nas/plex" girdisini çözer. */
        fun parseSmbUrl(input: String): Triple<String, String, String> {
            var s = input.trim()
            s = s.replace('\\', '/')
            s = s.replace(Regex("^(?i)smb:/*"), "")
            s = s.trim('/')
            val parts = s.split('/').filter { it.isNotBlank() }
            val host = parts.getOrElse(0) { "" }
            val share = parts.getOrElse(1) { "" }
            val base = parts.drop(2).joinToString("/")
            return Triple(host, share, base)
        }
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val current: AppSettings get() = _flow.value

    private fun str(k: String) = prefs.getString(k, "") ?: ""

    private fun load() = AppSettings(
        host = str("host"),
        share = str("share"),
        basePath = str("basePath"),
        user = str("user"),
        pass = str("pass"),
        domain = str("domain"),
        tmdbKey = str("tmdbKey"),
        osApiKey = str("osApiKey"),
        osUser = str("osUser"),
        osPass = str("osPass"),
        subdlKey = str("subdlKey"),
        podnapisi = prefs.getBoolean("podnapisi", true),
        autoSubs = prefs.getBoolean("autoSubs", true),
        saveSubsToNas = prefs.getBoolean("saveSubsToNas", true),
        subScale = prefs.getFloat("subScale", 1.0f),
    )

    fun save(s: AppSettings) {
        prefs.edit()
            .putString("host", s.host.trim())
            .putString("share", s.share.trim())
            .putString("basePath", s.basePath.trim().trim('/'))
            .putString("user", s.user.trim())
            .putString("pass", s.pass)
            .putString("domain", s.domain.trim())
            .putString("tmdbKey", s.tmdbKey.trim())
            .putString("osApiKey", s.osApiKey.trim())
            .putString("osUser", s.osUser.trim())
            .putString("osPass", s.osPass)
            .putString("subdlKey", s.subdlKey.trim())
            .putBoolean("podnapisi", s.podnapisi)
            .putBoolean("autoSubs", s.autoSubs)
            .putBoolean("saveSubsToNas", s.saveSubsToNas)
            .putFloat("subScale", s.subScale)
            .apply()
        _flow.value = s.copy(
            host = s.host.trim(), share = s.share.trim(), basePath = s.basePath.trim().trim('/'),
            user = s.user.trim(), domain = s.domain.trim(), tmdbKey = s.tmdbKey.trim(),
            osApiKey = s.osApiKey.trim(), osUser = s.osUser.trim(), subdlKey = s.subdlKey.trim(),
        )
    }
}
