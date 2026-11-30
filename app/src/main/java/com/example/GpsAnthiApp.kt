package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

class GpsAnthiApp : Application() {

    private val appInitScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        const val SPOOF_CHANNEL_ID = "gps_anthi_spoof_channel"
        private const val OSMDROID_PREFS = "gps_anthi_osmdroid_prefs"
        private const val TILE_CACHE_MAX_BYTES = 48L * 1024L * 1024L // 48 MB máx. en disco
        private const val TILE_CACHE_TRIM_BYTES = 32L * 1024L * 1024L // Recortar a 32 MB
        private const val TILE_EXPIRATION_MS = 7L * 24L * 60L * 60L * 1000L // 7 días

        @Volatile
        private var osmdroidConfigured = false

        /**
         * Configura límites de memoria/disco de osmdroid sin bloquear el hilo principal.
         */
        fun ensureOsmdroidConfigured(context: Context) {
            if (osmdroidConfigured) return
            synchronized(this) {
                if (osmdroidConfigured) return
                val appCtx = context.applicationContext
                val config = Configuration.getInstance()
                config.userAgentValue = BuildConfig.APPLICATION_ID
                val baseDir = File(appCtx.cacheDir, "osmdroid").apply { if (!exists()) mkdirs() }
                val tileDir = File(baseDir, "tiles").apply { if (!exists()) mkdirs() }
                config.osmdroidBasePath = baseDir
                config.osmdroidTileCache = tileDir
                config.tileFileSystemCacheMaxBytes = TILE_CACHE_MAX_BYTES
                config.tileFileSystemCacheTrimBytes = TILE_CACHE_TRIM_BYTES
                config.expirationOverrideDuration = TILE_EXPIRATION_MS
                config.cacheMapTileCount = 12
                config.tileDownloadThreads = 2
                config.tileFileSystemThreads = 2
                config.tileDownloadMaxQueueSize = 16
                osmdroidConfigured = true
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureOsmdroidConfigured(this)
        createNotificationChannel()
        warmAndTrimOsmdroidCacheAsync()
    }

    private fun warmAndTrimOsmdroidCacheAsync() {
        appInitScope.launch {
            runCatching {
                val prefs = getSharedPreferences(OSMDROID_PREFS, Context.MODE_PRIVATE)
                val config = Configuration.getInstance()
                config.load(this@GpsAnthiApp, prefs)
                // Reafirma límites luego de cargar preferencias para evitar crecimiento sin control
                config.tileFileSystemCacheMaxBytes = TILE_CACHE_MAX_BYTES
                config.tileFileSystemCacheTrimBytes = TILE_CACHE_TRIM_BYTES
                config.expirationOverrideDuration = TILE_EXPIRATION_MS
                config.cacheMapTileCount = 12
                trimOversizedTileCacheIfNeeded(config.osmdroidTileCache)
            }
        }
    }

    private fun trimOversizedTileCacheIfNeeded(tileDir: File?) {
        if (tileDir == null || !tileDir.exists()) return
        val files = tileDir.walkTopDown().filter { it.isFile }.toList()
        var totalSize = files.sumOf { it.length() }
        if (totalSize <= TILE_CACHE_MAX_BYTES) return

        val now = System.currentTimeMillis()
        val sortedByAge = files.sortedBy { it.lastModified() }
        for (file in sortedByAge) {
            val expired = (now - file.lastModified()) > TILE_EXPIRATION_MS
            if (totalSize > TILE_CACHE_TRIM_BYTES || expired) {
                val size = file.length()
                if (file.delete()) {
                    totalSize -= size
                }
            } else {
                break
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                SPOOF_CHANNEL_ID,
                "Simulación GPS Activa",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene la ubicación simulada activa en primer plano"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }
}
