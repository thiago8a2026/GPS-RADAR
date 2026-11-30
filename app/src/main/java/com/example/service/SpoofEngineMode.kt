package com.example.service

import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Modos de ejecución soportados para la simulación GPS en GPS ANTHI:
 * - [LSPOSED_NO_SU]: Puente nativo Xposed / LSPosed (sin solicitar permiso root `su`).
 * - [ROOT_SU]: Solicita y usa shell superusuario (`su` / `libsu`) únicamente bajo selección explícita.
 * - [STANDARD_MOCK]: Proveedores de prueba estándar de Android (Opciones de desarrollador).
 */
enum class SpoofEngineMode(
    val shortLabel: String,
    val title: String,
    val description: String
) {
    LSPOSED_NO_SU(
        shortLabel = "LSPosed",
        title = "LSPosed / Xposed (sin su)",
        description = "Publica coordenadas para el módulo LSPosed sin solicitar permisos root."
    ),
    ROOT_SU(
        shortLabel = "Root (su)",
        title = "Modo Root (su)",
        description = "Activa comandos de superusuario (libsu) solo cuando seleccionas este modo."
    ),
    STANDARD_MOCK(
        shortLabel = "Sin Root",
        title = "Sin Root (Mock estándar)",
        description = "Usa Ubicaciones Simuladas estándar desde Opciones de desarrollador."
    );

    companion object {
        private const val ENGINE_PREFS_NAME = "gps_anthi_engine_prefs"
        private const val KEY_ENGINE_MODE = "selected_engine_mode"

        fun fromName(name: String?): SpoofEngineMode =
            entries.firstOrNull { it.name == name } ?: LSPOSED_NO_SU

        fun loadSaved(context: Context): SpoofEngineMode = runCatching {
            val appCtx = context.applicationContext ?: context
            val prefs = appCtx.getSharedPreferences(ENGINE_PREFS_NAME, Context.MODE_PRIVATE)
            fromName(prefs.getString(KEY_ENGINE_MODE, LSPOSED_NO_SU.name))
        }.getOrDefault(LSPOSED_NO_SU)

        fun save(context: Context, mode: SpoofEngineMode) {
            runCatching {
                val appCtx = context.applicationContext ?: context
                appCtx.getSharedPreferences(ENGINE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_ENGINE_MODE, mode.name)
                    .apply()
            }
        }

        fun openDeveloperOptions(context: Context): Boolean {
            val intents = listOf(
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            for (intent in intents) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val launched = runCatching {
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (launched) return true
            }
            return false
        }
    }
}
