package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

class GpsAnthiApp : Application() {

    private val appInitScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        private const val TAG = "GpsAnthiApp"
        const val SPOOF_CHANNEL_ID = "gps_anthi_spoof_channel"
        private const val OSMDROID_PREFS = "gps_anthi_osmdroid_prefs"
        private const val TILE_CACHE_MAX_BYTES = 48L * 1024L * 1024L // 48 MB máx. en disco
        private const val TILE_CACHE_TRIM_BYTES = 32L * 1024L * 1024L // Recortar a 32 MB
        private const val TILE_EXPIRATION_MS = 7L * 24L * 60L * 60L * 1000L // 7 días

        @Volatile
        private var osmdroidConfigured = false

        @Volatile
        var firebaseInitError: String? = null
            private set

        fun ensureFirebaseInitializedSafely(context: Context): Boolean {
            val appCtx = context.applicationContext ?: context
            return try {
                if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
                    firebaseInitError = null
                    true
                } else {
                    val initialized = FirebaseApp.initializeApp(appCtx)
                    if (initialized != null || FirebaseApp.getApps(appCtx).isNotEmpty()) {
                        firebaseInitError = null
                        true
                    } else {
                        firebaseInitError = "Firebase no configurado en este APK (falta google-services.json)."
                        false
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "FirebaseApp.initializeApp falló de forma controlada: ${t.message}")
                firebaseInitError = t.localizedMessage
                    ?: "No se pudo inicializar Firebase (verifica google-services.json)."
                false
            }
        }

        /**
         * Configura límites de memoria/disco de osmdroid sin bloquear el hilo principal.
         */
        fun ensureOsmdroidConfigured(context: Context) {
            if (osmdroidConfigured) return
            synchronized(this) {
                if (osmdroidConfigured) return
                runCatching {
                    val appCtx = context.applicationContext ?: context
                    val config = Configuration.getInstance()
                    config.userAgentValue = BuildConfig.APPLICATION_ID
                    val baseDir = File(appCtx.cacheDir, "osmdroid")
                    val tileDir = File(baseDir, "tiles")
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
                }.onFailure { error ->
                    Log.w(TAG, "Error no fatal configurando osmdroid: ${error.message}")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureFirebaseInitializedSafely(this)
        ensureOsmdroidConfigured(this)
        createNotificationChannel()
        warmAndTrimOsmdroidCacheAsync()
    }

    private fun warmAndTrimOsmdroidCacheAsync() {
        appInitScope.launch {
            runCatching {
                val baseDir = File(cacheDir, "osmdroid").apply { if (!exists()) mkdirs() }
                val tileDir = File(baseDir, "tiles").apply { if (!exists()) mkdirs() }
                val prefs = getSharedPreferences(OSMDROID_PREFS, Context.MODE_PRIVATE)
                val config = Configuration.getInstance()
                config.load(this@GpsAnthiApp, prefs)
                config.osmdroidBasePath = baseDir
                config.osmdroidTileCache = tileDir
                config.tileFileSystemCacheMaxBytes = TILE_CACHE_MAX_BYTES
                config.tileFileSystemCacheTrimBytes = TILE_CACHE_TRIM_BYTES
                config.expirationOverrideDuration = TILE_EXPIRATION_MS
                config.cacheMapTileCount = 12
                trimOversizedTileCacheIfNeeded(tileDir)
            }.onFailure { error ->
                Log.w(TAG, "Error no fatal preparando caché osmdroid: ${error.message}")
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
            runCatching {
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
            }.onFailure { error ->
                Log.w(TAG, "Error no fatal creando canal de notificación: ${error.message}")
            }
        }
    }
}
