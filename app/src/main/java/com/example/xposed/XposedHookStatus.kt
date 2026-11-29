package com.example.xposed

import android.content.Context
import androidx.annotation.Keep

data class XposedDiagnosticState(
    val isModuleActive: Boolean,
    val isWorldReadableSupported: Boolean,
    val frameworkLabel: String
) {
    val isGhostModeReady: Boolean
        get() = isModuleActive && isWorldReadableSupported
}

/**
 * Punto de autoverificación (self-check) enganchado por GpsAnthiXposedModule cuando
 * el módulo está habilitado en LSPosed / EdXposed.
 */
@Keep
object XposedHookStatus {

    @Keep
    @JvmStatic
    fun isModuleActive(): Boolean = false

    @Keep
    @JvmStatic
    fun getHookFrameworkName(): String = "Puente Xposed"

    @Suppress("DEPRECATION")
    fun isWorldReadableSupported(context: Context): Boolean {
        return try {
            context.getSharedPreferences(
                XposedStateBridge.PREFS_NAME,
                Context.MODE_WORLD_READABLE
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun inspect(context: Context): XposedDiagnosticState {
        val active = isModuleActive()
        val worldReadable = isWorldReadableSupported(context)
        val label = when {
            active && worldReadable -> "LSPosed: Fantasma Activo"
            active -> "LSPosed: Hook Activo"
            worldReadable -> "LSPosed: XSharedPrefs Listo"
            else -> "Modo Xposed / LSPosed (sin su)"
        }
        return XposedDiagnosticState(
            isModuleActive = active,
            isWorldReadableSupported = worldReadable,
            frameworkLabel = label
        )
    }
}
