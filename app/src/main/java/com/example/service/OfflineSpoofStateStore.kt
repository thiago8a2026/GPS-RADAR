package com.example.service

import android.content.Context
import android.content.SharedPreferences

data class PersistedSpoofState(
    val lastLat: Double,
    val lastLng: Double,
    val lastAltitude: Double,
    val lastBearing: Float,
    val lastSpeed: Float,
    val isMockingActive: Boolean,
    val isActivated: Boolean,
    val engineMode: SpoofEngineMode,
    val activeMode: String,
    val coverageRadiusMeters: Int,
    val jitterEnabled: Boolean,
    val updatedAtMs: Long
)

/**
 * Persistencia local en SharedPreferences completamente independiente de la red.
 * Conserva en almacenamiento no volátil las últimas coordenadas activas, parámetros
 * de movimiento, estado de simulación y activación válida del usuario.
 */
object OfflineSpoofStateStore {

    const val PREFS_NAME = "gps_anthi_offline_spoof_prefs"

    const val KEY_LAST_LAT = "last_lat"
    const val KEY_LAST_LNG = "last_lng"
    const val KEY_LAST_ALTITUDE = "last_altitude"
    const val KEY_LAST_BEARING = "last_bearing"
    const val KEY_LAST_SPEED = "last_speed"
    const val KEY_IS_MOCKING_ACTIVE = "is_mocking_active"
    const val KEY_IS_ACTIVATED = "is_activated"

    const val KEY_ENGINE_MODE = "engine_mode"
    const val KEY_ACTIVE_MODE = "active_mode"
    const val KEY_COVERAGE_RADIUS_METERS = "coverage_radius_meters"
    const val KEY_JITTER_ENABLED = "jitter_enabled"
    const val KEY_UPDATED_AT_MS = "updated_at_ms"

    const val MODE_FIXED = "FIXED"
    const val MODE_ROUTE = "ROUTE"
    const val MODE_COVERAGE_RADIUS = "COVERAGE_RADIUS"

    private const val DEFAULT_ALTITUDE = 960.0

    @Volatile
    private var cachedInMemoryState: PersistedSpoofState? = null

    private fun prefs(context: Context): SharedPreferences {
        val appCtx = context.applicationContext ?: context
        return appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun saveSelectedPoint(
        context: Context,
        latitude: Double,
        longitude: Double,
        altitude: Double = DEFAULT_ALTITUDE,
        bearing: Float = 0f,
        speed: Float = 0f,
        engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context),
        immediate: Boolean = true
    ) {
        val clampedLat = latitude.coerceIn(-90.0, 90.0)
        val clampedLng = longitude.coerceIn(-180.0, 180.0)
        val current = loadState(context)
        saveActiveState(
            context = context,
            latitude = clampedLat,
            longitude = clampedLng,
            altitude = altitude,
            bearing = bearing,
            speed = speed,
            isMockingActive = current?.isMockingActive == true,
            isActivated = current?.isActivated ?: isActivated(context),
            engineMode = engineMode,
            activeMode = current?.activeMode ?: MODE_FIXED,
            coverageRadiusMeters = current?.coverageRadiusMeters ?: 500,
            jitterEnabled = current?.jitterEnabled ?: true,
            immediate = immediate
        )
    }

    fun saveActiveState(
        context: Context,
        latitude: Double,
        longitude: Double,
        altitude: Double = DEFAULT_ALTITUDE,
        bearing: Float = 0f,
        speed: Float = 0f,
        isMockingActive: Boolean = true,
        isActivated: Boolean = isActivated(context),
        engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context),
        activeMode: String = MODE_FIXED,
        coverageRadiusMeters: Int = 500,
        jitterEnabled: Boolean = true,
        immediate: Boolean = false
    ) {
        val clampedLat = latitude.coerceIn(-90.0, 90.0)
        val clampedLng = longitude.coerceIn(-180.0, 180.0)
        val nowMs = System.currentTimeMillis()
        val snapshot = PersistedSpoofState(
            lastLat = clampedLat,
            lastLng = clampedLng,
            lastAltitude = altitude,
            lastBearing = bearing,
            lastSpeed = speed,
            isMockingActive = isMockingActive,
            isActivated = isActivated,
            engineMode = engineMode,
            activeMode = activeMode,
            coverageRadiusMeters = coverageRadiusMeters,
            jitterEnabled = jitterEnabled,
            updatedAtMs = nowMs
        )
        cachedInMemoryState = snapshot

        runCatching {
            val editor = prefs(context).edit()
                .putString(KEY_LAST_LAT, clampedLat.toString())
                .putString(KEY_LAST_LNG, clampedLng.toString())
                .putString(KEY_LAST_ALTITUDE, altitude.toString())
                .putFloat(KEY_LAST_BEARING, bearing)
                .putFloat(KEY_LAST_SPEED, speed)
                .putBoolean(KEY_IS_MOCKING_ACTIVE, isMockingActive)
                .putBoolean(KEY_IS_ACTIVATED, isActivated)
                .putString(KEY_ENGINE_MODE, engineMode.name)
                .putString(KEY_ACTIVE_MODE, activeMode)
                .putInt(KEY_COVERAGE_RADIUS_METERS, coverageRadiusMeters)
                .putBoolean(KEY_JITTER_ENABLED, jitterEnabled)
                .putLong(KEY_UPDATED_AT_MS, nowMs)
            if (immediate) {
                editor.commit()
            } else {
                editor.apply()
            }
        }
    }

    fun setMockingActive(context: Context, active: Boolean) {
        cachedInMemoryState = cachedInMemoryState?.copy(
            isMockingActive = active,
            updatedAtMs = System.currentTimeMillis()
        )
        runCatching {
            prefs(context).edit()
                .putBoolean(KEY_IS_MOCKING_ACTIVE, active)
                .putLong(KEY_UPDATED_AT_MS, System.currentTimeMillis())
                .commit()
        }
    }

    fun setActivated(context: Context, activated: Boolean) {
        cachedInMemoryState = cachedInMemoryState?.copy(isActivated = activated)
        runCatching {
            prefs(context).edit()
                .putBoolean(KEY_IS_ACTIVATED, activated)
                .commit()
        }
    }

    fun isMockingActive(context: Context): Boolean {
        cachedInMemoryState?.let { return it.isMockingActive }
        return runCatching {
            prefs(context).getBoolean(KEY_IS_MOCKING_ACTIVE, false)
        }.getOrDefault(false)
    }

    fun isActivated(context: Context): Boolean {
        cachedInMemoryState?.let { if (it.isActivated) return true }
        return runCatching {
            prefs(context).getBoolean(KEY_IS_ACTIVATED, false)
        }.getOrDefault(false)
    }

    fun loadState(context: Context): PersistedSpoofState? {
        cachedInMemoryState?.let { return it }
        return runCatching {
            val sp = prefs(context)
            val lat = sp.getString(KEY_LAST_LAT, null)?.toDoubleOrNull() ?: return null
            val lng = sp.getString(KEY_LAST_LNG, null)?.toDoubleOrNull() ?: return null
            if (lat.isNaN() || lng.isNaN() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                return null
            }
            val alt = sp.getString(KEY_LAST_ALTITUDE, null)?.toDoubleOrNull() ?: DEFAULT_ALTITUDE
            val state = PersistedSpoofState(
                lastLat = lat,
                lastLng = lng,
                lastAltitude = if (alt.isNaN()) DEFAULT_ALTITUDE else alt,
                lastBearing = sp.getFloat(KEY_LAST_BEARING, 0f),
                lastSpeed = sp.getFloat(KEY_LAST_SPEED, 0f),
                isMockingActive = sp.getBoolean(KEY_IS_MOCKING_ACTIVE, false),
                isActivated = sp.getBoolean(KEY_IS_ACTIVATED, false),
                engineMode = SpoofEngineMode.fromName(sp.getString(KEY_ENGINE_MODE, null)),
                activeMode = sp.getString(KEY_ACTIVE_MODE, MODE_FIXED) ?: MODE_FIXED,
                coverageRadiusMeters = sp.getInt(KEY_COVERAGE_RADIUS_METERS, 500),
                jitterEnabled = sp.getBoolean(KEY_JITTER_ENABLED, true),
                updatedAtMs = sp.getLong(KEY_UPDATED_AT_MS, 0L)
            )
            cachedInMemoryState = state
            state
        }.getOrNull()
    }

    internal fun clearCacheForTesting() {
        cachedInMemoryState = null
    }
}
