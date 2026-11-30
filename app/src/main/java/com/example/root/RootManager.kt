package com.example.root

import com.example.BuildConfig
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class RootStatus {
    STANDBY_NON_ROOT,
    CHECKING,
    GRANTED,
    DENIED,
    UNAVAILABLE
}

data class RootDiagnostics(
    val status: RootStatus = RootStatus.STANDBY_NON_ROOT,
    val message: String = "Sin llamadas su (modo LSPosed / Sin Root activo)"
) {
    val isGranted: Boolean
        get() = status == RootStatus.GRANTED
}

data class RootCommandResult(
    val exitCode: Int,
    val output: String,
    val error: String,
    val timedOut: Boolean = false
) {
    val isSuccess: Boolean
        get() = exitCode == 0 && !timedOut
}

/**
 * Gestor root opt-in basado en libsu.
 * IMPORTANTE: Nunca ejecuta ni solicita `su` al iniciar la app ni en modos LSPosed / Sin Root.
 * Solo abre shell `su` cuando el usuario selecciona explícitamente el modo Root (`su`).
 */
object RootManager {

    private val _rootState = MutableStateFlow(RootDiagnostics())
    val rootState: StateFlow<RootDiagnostics> = _rootState.asStateFlow()

    @Volatile
    private var builderInitialized = false

    private fun ensureShellBuilderConfigured() {
        if (builderInitialized) return
        synchronized(this) {
            if (builderInitialized) return
            runCatching {
                Shell.enableVerboseLogging = BuildConfig.DEBUG
                Shell.setDefaultBuilder(
                    Shell.Builder.create()
                        .setFlags(Shell.FLAG_MOUNT_MASTER)
                        .setTimeout(8)
                )
            }
            builderInitialized = true
        }
    }

    fun hasActiveRootShell(): Boolean =
        runCatching { Shell.getCachedShell()?.isRoot == true }.getOrDefault(false)

    fun resetToStandby(modeLabel: String = "LSPosed / Sin Root") {
        _rootState.value = RootDiagnostics(
            status = RootStatus.STANDBY_NON_ROOT,
            message = "Sin solicitudes su ($modeLabel)"
        )
    }

    suspend fun verifyRootAccess(
        forceRefresh: Boolean = false,
        timeoutMs: Long = 8_000L
    ): RootDiagnostics = withContext(Dispatchers.IO) {
        if (!forceRefresh && hasActiveRootShell()) {
            val ready = RootDiagnostics(
                status = RootStatus.GRANTED,
                message = "Root (su) autorizado y listo"
            )
            _rootState.value = ready
            return@withContext ready
        }

        _rootState.value = RootDiagnostics(
            status = RootStatus.CHECKING,
            message = "Solicitando verificación su..."
        )

        ensureShellBuilderConfigured()

        val result = withTimeoutOrNull(timeoutMs) {
            runCatching {
                val shell = Shell.getShell()
                if (!shell.isRoot) {
                    RootDiagnostics(
                        status = RootStatus.DENIED,
                        message = "Permiso su denegado o dispositivo sin root"
                    )
                } else {
                    val idResult = Shell.cmd("id").exec()
                    val stdout = idResult.out.joinToString("\n")
                    if (idResult.isSuccess && stdout.contains("uid=0")) {
                        RootDiagnostics(
                            status = RootStatus.GRANTED,
                            message = "Root activo (uid=0) • Shell su verificado"
                        )
                    } else {
                        RootDiagnostics(
                            status = RootStatus.DENIED,
                            message = "Shell abierto sin privilegios uid=0"
                        )
                    }
                }
            }.getOrElse { error ->
                RootDiagnostics(
                    status = RootStatus.UNAVAILABLE,
                    message = "Binario su no disponible (${error.message ?: "sin root"})"
                )
            }
        } ?: RootDiagnostics(
            status = RootStatus.UNAVAILABLE,
            message = "Tiempo agotado esperando respuesta de Superusuario"
        )

        _rootState.value = result
        result
    }

    suspend fun executeCommand(
        command: String,
        timeoutMs: Long = 6_000L
    ): RootCommandResult = withContext(Dispatchers.IO) {
        ensureShellBuilderConfigured()
        withTimeoutOrNull(timeoutMs) {
            runCatching {
                val shell = Shell.getShell()
                if (!shell.isRoot) {
                    RootCommandResult(
                        exitCode = 1,
                        output = "",
                        error = "Shell sin permisos root"
                    )
                } else {
                    val res = Shell.cmd(command).exec()
                    RootCommandResult(
                        exitCode = res.code,
                        output = res.out.joinToString("\n"),
                        error = res.err.joinToString("\n")
                    )
                }
            }.getOrElse { error ->
                RootCommandResult(
                    exitCode = -1,
                    output = "",
                    error = error.message ?: "Error ejecutando su"
                )
            }
        } ?: RootCommandResult(
            exitCode = -1,
            output = "",
            error = "Timeout ejecutando comando su",
            timedOut = true
        )
    }

    suspend fun grantMockLocationAppOp(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val diagnostics = verifyRootAccess(forceRefresh = false)
        if (!diagnostics.isGranted) return false
        val safePkg = packageName.replace(Regex("[^A-Za-z0-9._]"), "")
        val res = executeCommand("appops set $safePkg android:mock_location allow")
        return res.isSuccess
    }
}
