package com.example.xposed

import android.content.Context
import android.content.SharedPreferences

data class XposedSpoofSnapshot(
    val isActive: Boolean,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double = 960.0,
    val bearing: Float = 0f,
    val speedMps: Float = 0f,
    val accuracy: Float = 3.0f,
    val jitterEnabled: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Puente de estado sin dependencias directas de Xposed API ni comandos root (`su`)
 * para evitar NoClassDefFoundError en el proceso de la app.
 *
 * Publica coordenadas (latitud, longitud, altitud, velocidad, rumbo, precisión y estado Play/Stop)
 * usando MODE_WORLD_READABLE (inyectado automáticamente por LSPosed New XSharedPreferences
 * con xposedminversion >= 93) y respaldo a MODE_PRIVATE.
 */
object XposedStateBridge {

    const val PREFS_NAME = "gps_anthi_xposed_state"

    const val KEY_IS_ACTIVE = "is_spoofing_active"
    const val KEY_LAT_BITS = "latitude_bits"
    const val KEY_LNG_BITS = "longitude_bits"
    const val KEY_ALT_BITS = "altitude_bits"
    const val KEY_BEARING = "bearing"
    const val KEY_SPEED_MPS = "speed_mps"
    const val KEY_ACCURACY = "accuracy"
    const val KEY_JITTER = "jitter_enabled"
    const val KEY_UPDATED_AT = "updated_at_ms"

    @Suppress("DEPRECATION")
    private fun openPrefs(context: Context): SharedPreferences {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE)
        } catch (_: SecurityException) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    /**
     * Escribe sincrónicamente (.commit()) desde Dispatchers.IO o hilo de control
     * para propagación inmediata hacia los procesos enganchados por LSPosed.
     */
    fun writeState(context: Context, snapshot: XposedSpoofSnapshot): Boolean {
        return runCatching {
            val prefs = openPrefs(context)
            prefs.edit()
                .putBoolean(KEY_IS_ACTIVE, snapshot.isActive)
                .putLong(KEY_LAT_BITS, java.lang.Double.doubleToRawLongBits(snapshot.latitude))
                .putLong(KEY_LNG_BITS, java.lang.Double.doubleToRawLongBits(snapshot.longitude))
                .putLong(KEY_ALT_BITS, java.lang.Double.doubleToRawLongBits(snapshot.altitude))
                .putFloat(KEY_BEARING, snapshot.bearing)
                .putFloat(KEY_SPEED_MPS, snapshot.speedMps)
                .putFloat(KEY_ACCURACY, snapshot.accuracy)
                .putBoolean(KEY_JITTER, snapshot.jitterEnabled)
                .putLong(KEY_UPDATED_AT, snapshot.updatedAtMs)
                .commit()
        }.getOrDefault(false)
    }

    fun readLocalState(context: Context): XposedSpoofSnapshot? {
        return runCatching {
            val prefs = openPrefs(context)
            val isActive = prefs.getBoolean(KEY_IS_ACTIVE, false)
            val latBits = prefs.getLong(KEY_LAT_BITS, 0L)
            val lngBits = prefs.getLong(KEY_LNG_BITS, 0L)
            if (latBits == 0L && lngBits == 0L) return null
            val altBits = prefs.getLong(
                KEY_ALT_BITS,
                java.lang.Double.doubleToRawLongBits(960.0)
            )
            XposedSpoofSnapshot(
                isActive = isActive,
                latitude = java.lang.Double.longBitsToDouble(latBits),
                longitude = java.lang.Double.longBitsToDouble(lngBits),
                altitude = java.lang.Double.longBitsToDouble(altBits),
                bearing = prefs.getFloat(KEY_BEARING, 0f),
                speedMps = prefs.getFloat(KEY_SPEED_MPS, 0f),
                accuracy = prefs.getFloat(KEY_ACCURACY, 3.0f),
                jitterEnabled = prefs.getBoolean(KEY_JITTER, true),
                updatedAtMs = prefs.getLong(KEY_UPDATED_AT, 0L)
            )
        }.getOrNull()
    }

    fun clearState(context: Context): Boolean {
        return runCatching {
            val prefs = openPrefs(context)
            prefs.edit()
                .putBoolean(KEY_IS_ACTIVE, false)
                .putFloat(KEY_SPEED_MPS, 0f)
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .commit()
        }.getOrDefault(false)
    }
}
