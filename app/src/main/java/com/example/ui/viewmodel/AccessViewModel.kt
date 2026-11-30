package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.access.AccessConfig
import com.example.access.AccessDateHelper
import com.example.access.AccessSessionState
import com.example.access.SubscriptionAccessStatus
import com.example.access.UserAccessRecord
import com.example.access.UserAccessRepository
import com.example.auth.AuthInputValidator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AdminUserFilter(val label: String) {
    ALL("Todos"),
    ACTIVE("Activos"),
    PENDING("Pendientes"),
    EXPIRED("Vencidos")
}

sealed interface AdminUsersUiState {
    data object Loading : AdminUsersUiState
    data class Success(val users: List<UserAccessRecord>) : AdminUsersUiState
    data class Error(val message: String) : AdminUsersUiState
}

data class AccessUiState(
    val currentEmail: String,
    val session: AccessSessionState,
    val isRefreshingAccess: Boolean = false,
    val isAdminPanelOpen: Boolean = false,
    val adminSearchQuery: String = "",
    val adminFilter: AdminUserFilter = AdminUserFilter.ALL,
    val adminNewEmail: String = "",
    val adminNewExpiry: String = AccessDateHelper.addDaysIsoDate(30),
    val adminNewStatus: SubscriptionAccessStatus = SubscriptionAccessStatus.ACTIVO,
    val adminFeedback: String? = null,
    val isSavingAdminChange: Boolean = false
) {
    val isAccessGranted: Boolean
        get() = session is AccessSessionState.AdminAuthorized ||
            session is AccessSessionState.ClientAuthorized

    val isAdmin: Boolean
        get() = session is AccessSessionState.AdminAuthorized
}

class AccessViewModel(
    private val repository: UserAccessRepository,
    userEmail: String,
    private val userUid: String,
    private val onStopSpoofing: () -> Unit
) : ViewModel() {

    private val normalizedEmail = AccessConfig.normalizeEmail(userEmail)
    private val isAdminUser = AccessConfig.isAdminEmail(normalizedEmail)

    private val _uiState = MutableStateFlow(
        AccessUiState(
            currentEmail = normalizedEmail,
            session = if (isAdminUser) {
                AccessSessionState.AdminAuthorized(email = normalizedEmail)
            } else {
                AccessSessionState.Checking(email = normalizedEmail)
            }
        )
    )
    val uiState: StateFlow<AccessUiState> = _uiState.asStateFlow()

    val adminUsersState: StateFlow<AdminUsersUiState> = if (isAdminUser) {
        repository.observeAllUsers()
            .map<List<UserAccessRecord>, AdminUsersUiState> { AdminUsersUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing usuarios collection", rootError)
                emit(AdminUsersUiState.Error(rootError.localizedMessage ?: "No se pudieron cargar los usuarios de Firestore."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = AdminUsersUiState.Loading
            )
    } else {
        flowOf(AdminUsersUiState.Success(emptyList())).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = AdminUsersUiState.Success(emptyList())
        )
    }

    init {
        if (!isAdminUser) {
            verifyAndObserveClientAccess(forceServerRefresh = false)
        }
    }

    private fun verifyAndObserveClientAccess(forceServerRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingAccess = true) }

            val initialResult = repository.ensureAndFetchClientAccess(
                rawEmail = normalizedEmail,
                uid = userUid,
                forceServerRefresh = forceServerRefresh
            )

            initialResult.fold(
                onSuccess = { evaluated ->
                    if (evaluated is AccessSessionState.ClientBlocked) {
                        onStopSpoofing()
                    }
                    _uiState.update {
                        it.copy(
                            session = evaluated,
                            isRefreshingAccess = false
                        )
                    }
                },
                onFailure = { error ->
                    onStopSpoofing()
                    _uiState.update {
                        it.copy(
                            isRefreshingAccess = false,
                            session = AccessSessionState.ClientBlocked(
                                email = normalizedEmail,
                                status = SubscriptionAccessStatus.PENDIENTE,
                                expiresAt = null,
                                errorMessage = error.localizedMessage
                                    ?: "No se pudo consultar tu suscripción en Firestore. Verifica tu conexión."
                            )
                        )
                    }
                }
            )

            // Observación en tiempo real: desbloquea automáticamente si el admin activa al cliente
            repository.observeClientRecord(normalizedEmail)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing client doc $normalizedEmail", rootError)
                    val current = _uiState.value.session
                    if (current is AccessSessionState.Checking) {
                        onStopSpoofing()
                        _uiState.update {
                            it.copy(
                                isRefreshingAccess = false,
                                session = AccessSessionState.ClientBlocked(
                                    email = normalizedEmail,
                                    status = SubscriptionAccessStatus.PENDIENTE,
                                    expiresAt = null,
                                    errorMessage = rootError.localizedMessage
                                )
                            )
                        }
                    }
                }
                .collect { record ->
                    if (record != null) {
                        val updatedSession = UserAccessRepository.evaluateRecord(normalizedEmail, record)
                        if (updatedSession is AccessSessionState.ClientBlocked) {
                            onStopSpoofing()
                        }
                        _uiState.update {
                            it.copy(
                                session = updatedSession,
                                isRefreshingAccess = false
                            )
                        }
                    }
                }
        }
    }

    fun recheckCurrentAccess() {
        if (isAdminUser) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingAccess = true) }
            val result = repository.ensureAndFetchClientAccess(
                rawEmail = normalizedEmail,
                uid = userUid,
                forceServerRefresh = true
            )
            result.fold(
                onSuccess = { evaluated ->
                    if (evaluated is AccessSessionState.ClientBlocked) {
                        onStopSpoofing()
                    }
                    _uiState.update {
                        it.copy(
                            session = evaluated,
                            isRefreshingAccess = false
                        )
                    }
                },
                onFailure = { error ->
                    onStopSpoofing()
                    val previous = _uiState.value.session as? AccessSessionState.ClientBlocked
                    _uiState.update {
                        it.copy(
                            isRefreshingAccess = false,
                            session = (previous ?: AccessSessionState.ClientBlocked(
                                email = normalizedEmail,
                                status = SubscriptionAccessStatus.PENDIENTE,
                                expiresAt = null
                            )).copy(
                                errorMessage = error.localizedMessage
                                    ?: "No se pudo verificar el acceso en Firestore. Intenta de nuevo."
                            )
                        )
                    }
                }
            )
        }
    }

    fun openAdminPanel() {
        if (!isAdminUser) return
        _uiState.update {
            it.copy(
                isAdminPanelOpen = true,
                adminFeedback = null
            )
        }
    }

    fun closeAdminPanel() {
        _uiState.update {
            it.copy(
                isAdminPanelOpen = false,
                adminFeedback = null
            )
        }
    }

    fun onAdminSearchChanged(query: String) {
        _uiState.update { it.copy(adminSearchQuery = query) }
    }

    fun onAdminFilterChanged(filter: AdminUserFilter) {
        _uiState.update { it.copy(adminFilter = filter) }
    }

    fun onAdminNewEmailChanged(value: String) {
        _uiState.update { it.copy(adminNewEmail = value, adminFeedback = null) }
    }

    fun onAdminNewExpiryChanged(value: String) {
        _uiState.update { it.copy(adminNewExpiry = value, adminFeedback = null) }
    }

    fun onAdminNewStatusChanged(status: SubscriptionAccessStatus) {
        _uiState.update { it.copy(adminNewStatus = status, adminFeedback = null) }
    }

    fun saveOrUpdateUserFromAdminForm() {
        if (!isAdminUser) return
        val state = _uiState.value
        val emailError = AuthInputValidator.validateEmail(state.adminNewEmail)
        if (emailError != null) {
            _uiState.update { it.copy(adminFeedback = emailError) }
            return
        }
        val cleanExpiry = state.adminNewExpiry.trim()
        if (cleanExpiry.isNotEmpty() && !AccessDateHelper.isValidIsoDate(cleanExpiry)) {
            _uiState.update {
                it.copy(adminFeedback = "Usa fecha válida YYYY-MM-DD (ej. 2026-12-31).")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            val result = repository.adminUpsertUser(
                rawEmail = state.adminNewEmail,
                status = state.adminNewStatus,
                expiresAt = cleanExpiry.ifEmpty { null },
                notes = "Actualizado por Admin ($normalizedEmail)"
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSavingAdminChange = false,
                            adminNewEmail = "",
                            adminFeedback = "Cliente guardado en Firestore (${state.adminNewStatus.displayLabel})."
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSavingAdminChange = false,
                            adminFeedback = error.localizedMessage ?: "Error guardando usuario en Firestore."
                        )
                    }
                }
            )
        }
    }

    fun quickUpdateUser(
        user: UserAccessRecord,
        newStatus: SubscriptionAccessStatus,
        daysFromToday: Int? = null
    ) {
        if (!isAdminUser) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            val updatedExpiry = when {
                daysFromToday != null -> AccessDateHelper.addDaysIsoDate(daysFromToday)
                newStatus == SubscriptionAccessStatus.ACTIVO &&
                    AccessDateHelper.isExpiredDate(user.expiresAt) -> AccessDateHelper.addDaysIsoDate(30)
                else -> user.expiresAt
            }
            val result = repository.adminUpsertUser(
                rawEmail = user.email,
                status = newStatus,
                expiresAt = updatedExpiry,
                notes = user.notes.ifEmpty { "Actualizado por Admin ($normalizedEmail)" }
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSavingAdminChange = false,
                            adminFeedback = "${user.email} -> ${newStatus.displayLabel}" +
                                (updatedExpiry?.let { exp -> " (vence $exp)" } ?: "")
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSavingAdminChange = false,
                            adminFeedback = error.localizedMessage ?: "No se pudo actualizar ${user.email}."
                        )
                    }
                }
            )
        }
    }

    fun deleteUser(email: String) {
        if (!isAdminUser) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            val result = repository.adminDeleteUser(email)
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSavingAdminChange = false,
                            adminFeedback = "Usuario $email eliminado de Firestore."
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSavingAdminChange = false,
                            adminFeedback = error.localizedMessage ?: "No se pudo eliminar $email."
                        )
                    }
                }
            )
        }
    }

    private companion object {
        const val TAG = "AccessVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
