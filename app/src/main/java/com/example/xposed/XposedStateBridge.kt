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
 * Puente de estado sin dependencias directas de Xposed API para evitar NoClassDefFoundError
 * en dispositivos donde LSPosed no está instalado.
 *
 * Usa MODE_WORLD_READABLE (inyectado transparentemente por LSPosed) con respaldo a MODE_PRIVATE.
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
    private fun openWritablePrefs(context: Context): SharedPreferences {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE)
        } catch (_: SecurityException) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    /**
     * Escribe sincrónicamente (.commit()) desde Dispatchers.IO para propagación inmediata
     * hacia los procesos enganchados por LSPosed.
     */
    fun writeState(context: Context, snapshot: XposedSpoofSnapshot): Boolean {
        return runCatching {
            val prefs = openWritablePrefs(context)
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

    fun clearState(context: Context): Boolean {
        return runCatching {
            val prefs = openWritablePrefs(context)
            prefs.edit()
                .putBoolean(KEY_IS_ACTIVE, false)
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .commit()
        }.getOrDefault(false)
    }
}
