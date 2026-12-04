package com.mhmmtbg.nastv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

class NasTvApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Services.init(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(Services.http)
            .memoryCache {
                val low = com.mhmmtbg.nastv.player.MemoryBudget.lowRam(this)
                MemoryCache.Builder(this).maxSizePercent(if (low) 0.10 else 0.20).build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("img"))
                    .maxSizeBytes(300L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
}
