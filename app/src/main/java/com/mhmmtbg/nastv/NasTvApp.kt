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

    override fun newImageLoader(): ImageLoader {
        val low = com.mhmmtbg.nastv.player.MemoryBudget.lowRam(this)
        return ImageLoader.Builder(this)
            .okHttpClient(Services.http)
            // Afiş sunucuları kısa önbellek süresi gönderiyor; yine de diskteki kopyayı kullan,
            // sekme değiştirince görseller yeniden indirilmesin
            .respectCacheHeaders(false)
            // Düşük RAM'li cihazlarda görseller yarı bellekle (RGB565) tutulur, böylece önbellekte daha çok afiş kalır
            .allowRgb565(low)
            .memoryCache {
                MemoryCache.Builder(this).maxSizePercent(if (low) 0.18 else 0.25).build()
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
}
