package com.mytv.app

import android.app.Application
import android.content.Context
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mytv.app.network.TurboNetworkFactory
import java.io.File

class App : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Trava global contra crashes inesperados (Watchdog de Estabilidade)
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("WDTECH_FATAL", "Exceção não tratada capturada na thread [${thread.name}]: ${throwable.message}", throwable)
            try {
                val prefs = getSharedPreferences("wdtech_crash_log", Context.MODE_PRIVATE)
                prefs.edit().putString("last_crash", throwable.stackTraceToString()).apply()
            } catch (_: Throwable) {}

            // Se for em thread secundária/coroutine, nunca encerra o app
            if (thread.name != "main") {
                Log.w("WDTECH_FATAL", "Crash prevenido na thread secundária: ${thread.name}")
                return@setDefaultUncaughtExceptionHandler
            }

            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    /**
     * ImageLoader global otimizado para TV Boxes (pouca RAM):
     * - RGB_565 reduz pela metade o consumo de memória de capas e logos
     * - Cache em disco de 60 MB para abertura instantânea de posters e ícones
     * - Usa TurboNetworkFactory (Cloudflare DoH + DNS STB)
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { TurboNetworkFactory.getOkHttpClient(this) }
            .allowRgb565(true)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "wdtech_image_cache"))
                    .maxSizeBytes(60L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
