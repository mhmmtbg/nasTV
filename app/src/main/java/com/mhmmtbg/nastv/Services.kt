package com.mhmmtbg.nastv

import android.app.Application
import com.mhmmtbg.nastv.data.SettingsStore
import com.mhmmtbg.nastv.library.LibraryRepository
import com.mhmmtbg.nastv.net.MetaClient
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
    lateinit var meta: MetaClient
        private set
    lateinit var repo: LibraryRepository
        private set
    lateinit var subs: SubtitleManager
        private set
    lateinit var media: com.mhmmtbg.nastv.media.PersonalMedia
        private set
    lateinit var probe: com.mhmmtbg.nastv.player.MediaProbe
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                val r = chain.request()
                // Wikimedia ve diğer açık servisler tanımlı bir User-Agent ister
                if (r.header("User-Agent") == null) chain.proceed(r.newBuilder().header("User-Agent", com.mhmmtbg.nastv.net.META_UA).build())
                else chain.proceed(r)
            }
            .build()
    }

    fun init(app: Application) {
        if (::settings.isInitialized) return
        settings = SettingsStore(app)
        smb = SmbManager(settings)
        meta = MetaClient(http)
        repo = LibraryRepository(app, settings, smb, meta, appScope)
        subs = SubtitleManager(app, settings, smb, http, repo)
        media = com.mhmmtbg.nastv.media.PersonalMedia(app, smb, repo)
        probe = com.mhmmtbg.nastv.player.MediaProbe(app, smb, repo)
    }
}
