package com.mhmmtbg.nastv.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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
) {
    val configured: Boolean get() = host.isNotBlank() && share.isNotBlank()

    val displayPath: String
        get() = "/" + listOf(share, basePath).filter { it.isNotBlank() }.joinToString("/")
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val current: AppSettings get() = _flow.value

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
    )

    fun save(s: AppSettings) {
        val c = s.copy(
            host = s.host.trim(), share = s.share.trim().trim('/'), basePath = s.basePath.trim().trim('/'),
            user = s.user.trim(), domain = s.domain.trim(),
        )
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
            .apply()
        _flow.value = c
    }

    fun update(block: (AppSettings) -> AppSettings) = save(block(current))
}
