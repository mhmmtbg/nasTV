package com.mhmmtbg.nastv

import android.app.Application
import com.mhmmtbg.nastv.data.SettingsStore
import com.mhmmtbg.nastv.library.LibraryRepository
import com.mhmmtbg.nastv.net.TmdbClient
import com.mhmmtbg.nastv.smb.SmbManager
import com.mhmmtbg.nastv.subs.SubtitleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object Services {
    lateinit var settings: SettingsStore
        private set
    lateinit var smb: SmbManager
        private set
    lateinit var tmdb: TmdbClient
        private set
    lateinit var repo: LibraryRepository
        private set
    lateinit var subs: SubtitleManager
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun init(app: Application) {
        if (::settings.isInitialized) return
        settings = SettingsStore(app)
        smb = SmbManager(settings)
        tmdb = TmdbClient(http) { settings.current.tmdbKey }
        repo = LibraryRepository(app, settings, smb, tmdb, appScope)
        subs = SubtitleManager(app, settings, smb, http, repo)
    }
}
