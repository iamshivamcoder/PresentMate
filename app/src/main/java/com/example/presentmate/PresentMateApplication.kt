package com.example.presentmate

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import org.osmdroid.config.Configuration
import java.io.File

import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration as WorkConfiguration
import javax.inject.Inject

@HiltAndroidApp
class PresentMateApplication : Application(), WorkConfiguration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    companion object {
        const val OSM_USER_AGENT = "PresentMate/2.2.0.4 (Android; https://github.com/iamshivamcoder/PresentMate)"
        private const val PREFS_OSMDROID = "presentmate_osmdroid"
        private const val KEY_TILE_CACHE_CLEARED_V2 = "tile_cache_cleared_v2"
    }

    override fun onCreate() {
        super.onCreate()
        // Use a named SharedPreferences to initialize osmdroid configuration
        val prefs = getSharedPreferences(PREFS_OSMDROID, MODE_PRIVATE)
        val osmdroidBasePath = File(filesDir, "osmdroid").apply { mkdirs() }
        val osmdroidTileCache = File(cacheDir, "osmdroid/tiles").apply { mkdirs() }

        // One-time cache wipe to purge any "403 Access blocked" tiles cached from tile.openstreetmap.org
        if (!prefs.getBoolean(KEY_TILE_CACHE_CLEARED_V2, false)) {
            osmdroidTileCache.deleteRecursively()
            osmdroidTileCache.mkdirs()
            prefs.edit().putBoolean(KEY_TILE_CACHE_CLEARED_V2, true).apply()
        }

        Configuration.getInstance().apply {
            userAgentValue = OSM_USER_AGENT
            this.osmdroidBasePath = osmdroidBasePath
            this.osmdroidTileCache = osmdroidTileCache
            load(this@PresentMateApplication, prefs)
            // Re-apply after load so stale or empty preferences never revert them
            userAgentValue = OSM_USER_AGENT
            this.osmdroidBasePath = osmdroidBasePath
            this.osmdroidTileCache = osmdroidTileCache
        }
    }
}
