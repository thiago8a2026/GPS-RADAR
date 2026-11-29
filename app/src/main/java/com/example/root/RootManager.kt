package com.example.root

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RootStatus {
    DISABLED_XPOSED_MODE
}

data class RootDiagnostics(
    val status: RootStatus = RootStatus.DISABLED_XPOSED_MODE,
    val message: String = "Modo módulo Xposed / LSPosed activo (no requiere su)"
) {
    val isGranted: Boolean
        get() = false
}

data class RootCommandResult(
    val exitCode: Int,
    val output: String,
    val error: String,
    val timedOut: Boolean = false
) {
    val isSuccess: Boolean
        get() = false
}

/**
 * Gestor root desactivado intencionalmente.
 * GPS ANTHI opera como módulo nativo Xposed / LSPosed sin solicitar ni ejecutar comandos `su`.
 */
object RootManager {

    private val _rootState = MutableStateFlow(RootDiagnostics())
    val rootState: StateFlow<RootDiagnostics> = _rootState.asStateFlow()

    fun hasActiveRootShell(): Boolean = false

    @Suppress("UNUSED_PARAMETER")
    suspend fun verifyRootAccess(
        forceRefresh: Boolean = false,
        timeoutMs: Long = 0L
    ): RootDiagnostics = _rootState.value

    @Suppress("UNUSED_PARAMETER")
    suspend fun executeCommand(
        command: String,
        timeoutMs: Long = 0L
    ): RootCommandResult = RootCommandResult(
        exitCode = -1,
        output = "",
        error = "Ejecución su desactivada; usando modo módulo Xposed/LSPosed"
    )
}
