package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.xposed.XposedHookStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SystemGpsAlignmentStatus(
    val isMasterLocationEnabled: Boolean,
    val hasFineLocationPermission: Boolean,
    val isXposedModuleActive: Boolean,
    val isWorldReadableReady: Boolean,
    val summary: String
) {
    val isFullyAligned: Boolean
        get() = isMasterLocationEnabled && (isXposedModuleActive || isWorldReadableReady)
}

/**
 * Diagnóstico no bloqueante del sistema de ubicación y estado del módulo Xposed / LSPosed.
 * No solicita ni ejecuta comandos root (`su`).
 */
object GpsAlignmentHelper {

    suspend fun inspectAlignment(context: Context): SystemGpsAlignmentStatus = withContext(Dispatchers.IO) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val isLocationEnabled = locationManager?.let {
            runCatching { it.isLocationEnabled }.getOrDefault(false)
        } ?: false

        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val xposedState = XposedHookStatus.inspect(context)

        val summary = when {
            !isLocationEnabled ->
                "Activa la Ubicación del teléfono para que las apps procesen el GPS simulado"
            xposedState.isGhostModeReady ->
                "LSPosed Fantasma listo • Coordenadas publicadas sin root ni Mock Locations"
            xposedState.isModuleActive ->
                "LSPosed activo • Publicando coordenadas al scope configurado"
            xposedState.isWorldReadableSupported ->
                "XSharedPreferences listo • Marca android, GMS y tus apps en LSPosed"
            !hasFine ->
                "Concede permiso de Ubicación para centrar el mapa (opcional para Play/Stop)"
            else ->
                "Modo Xposed listo • Activa GPS ANTHI en LSPosed para inyectar en apps objetivo"
        }

        SystemGpsAlignmentStatus(
            isMasterLocationEnabled = isLocationEnabled,
            hasFineLocationPermission = hasFine,
            isXposedModuleActive = xposedState.isModuleActive,
            isWorldReadableReady = xposedState.isWorldReadableSupported,
            summary = summary
        )
    }
}
