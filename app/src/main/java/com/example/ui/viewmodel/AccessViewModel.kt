package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.access.AccessCodeCodec
import com.example.access.AccessConfig
import com.example.access.AccessDateHelper
import com.example.access.AccessPersistence
import com.example.access.AccessRole
import com.example.access.AccessSessionState
import com.example.access.IssuedAccessEntry
import com.example.access.ParsedAccessCode
import com.example.access.SavedActivation
import com.example.access.SubscriptionAccessStatus
import com.example.access.UserAccessRecord
import com.example.access.UserAccessRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
    val currentEmail: String = "",
    val session: AccessSessionState = AccessSessionState.Unactivated,
    val accessCodeInput: String = "",
    val codeErrorMessage: String? = null,
    val isActivatingCode: Boolean = false,
    val isRefreshingAccess: Boolean = false,
    val isAdminPanelOpen: Boolean = false,
    val adminSearchQuery: String = "",
    val adminFilter: AdminUserFilter = AdminUserFilter.ALL,
    val adminNewEmail: String = "",
    val adminNewExpiry: String = AccessDateHelper.addDaysIsoDate(30),
    val adminNewStatus: SubscriptionAccessStatus = SubscriptionAccessStatus.ACTIVO,
    val lastGeneratedClientCode: String? = null,
    val lastGeneratedClientExpiry: String? = null,
    val lastGeneratedClientLabel: String? = null,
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
    private val localStore: AccessPersistence,
    private val onStopSpoofing: () -> Unit,
    private val todayIsoProvider: () -> String = { AccessDateHelper.todayIsoDate() }
) : ViewModel() {

    private val localIssuedEntries = MutableStateFlow(localStore.loadIssuedEntries())

    private val _uiState = MutableStateFlow(resolveInitialUiState())
    val uiState: StateFlow<AccessUiState> = _uiState.asStateFlow()

    val adminUsersState: StateFlow<AdminUsersUiState> = combine(
        localIssuedEntries,
        repository.observeAllUsers()
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error opcional observando Firestore usuarios", firestoreError ?: error)
                emit(emptyList())
            }
    ) { localEntries, cloudUsers ->
        val mergedByKey = LinkedHashMap<String, UserAccessRecord>()
        cloudUsers.forEach { cloud ->
            val key = cloud.email.ifBlank { cloud.accessCode }.lowercase()
            mergedByKey[key] = cloud
        }
        localEntries.forEach { local ->
            val key = local.label.ifBlank { local.accessCode }.lowercase()
            val existing = mergedByKey[key]
            if (existing == null) {
                mergedByKey[key] = local.toUserAccessRecord()
            } else if (existing.accessCode.isBlank() && local.accessCode.isNotBlank()) {
                mergedByKey[key] = existing.copy(accessCode = local.accessCode)
            }
        }
        val sorted = mergedByKey.values.sortedWith(
            compareBy<UserAccessRecord> { it.effectiveStatus(todayIsoProvider()).ordinal }
                .thenBy { it.email }
        )
        AdminUsersUiState.Success(sorted) as AdminUsersUiState
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = AdminUsersUiState.Success(
            localIssuedEntries.value.map { it.toUserAccessRecord() }
        )
    )

    private fun resolveInitialUiState(): AccessUiState {
        val saved = localStore.loadSavedActivation() ?: return AccessUiState(
            session = AccessSessionState.Unactivated
        )

        val todayIso = todayIsoProvider()
        val masterEmail = AccessConfig.resolveMasterAdminEmail(saved.accessCode)
            ?: AccessConfig.resolveMasterAdminEmail(saved.displayIdentifier)

        if (saved.role == AccessRole.ADMIN || masterEmail != null) {
            val resolvedEmail = masterEmail ?: saved.displayIdentifier
            val resolvedCode = AccessConfig.resolveMasterCode(saved.accessCode) ?: saved.accessCode
            return AccessUiState(
                currentEmail = resolvedEmail,
                session = AccessSessionState.AdminAuthorized(
                    email = resolvedEmail,
                    accessCode = resolvedCode
                )
            )
        }

        // Revalidar localmente cualquier código cliente guardado al abrir la app
        val parsed = AccessCodeCodec.parseAndValidate(saved.accessCode, todayIso)
        if (parsed is ParsedAccessCode.Client) {
            return if (!parsed.isExpired && saved.status == SubscriptionAccessStatus.ACTIVO) {
                AccessUiState(
                    currentEmail = parsed.canonicalCode,
                    session = AccessSessionState.ClientAuthorized(
                        email = parsed.canonicalCode,
                        status = SubscriptionAccessStatus.ACTIVO,
                        expiresAt = parsed.expiresAtIso,
                        accessCode = parsed.canonicalCode
                    )
                )
            } else {
                onStopSpoofing()
                AccessUiState(
                    currentEmail = parsed.canonicalCode,
                    session = AccessSessionState.ClientBlocked(
                        email = parsed.canonicalCode,
                        status = SubscriptionAccessStatus.VENCIDO,
                        expiresAt = parsed.expiresAtIso,
                        accessCode = parsed.canonicalCode,
                        errorMessage = "Tu código venció el ${parsed.expiresAtIso}. Renueva por Nequi o ingresa un nuevo código."
                    )
                )
            }
        }

        val effectiveStatus = if (saved.status == SubscriptionAccessStatus.ACTIVO &&
            !AccessDateHelper.isExpiredDate(saved.expiresAt, todayIso)
        ) {
            SubscriptionAccessStatus.ACTIVO
        } else if (AccessDateHelper.isExpiredDate(saved.expiresAt, todayIso)) {
            SubscriptionAccessStatus.VENCIDO
        } else {
            saved.status
        }

        return if (effectiveStatus == SubscriptionAccessStatus.ACTIVO) {
            AccessUiState(
                currentEmail = saved.displayIdentifier,
                session = AccessSessionState.ClientAuthorized(
                    email = saved.displayIdentifier,
                    status = SubscriptionAccessStatus.ACTIVO,
                    expiresAt = saved.expiresAt,
                    accessCode = saved.accessCode
                )
            )
        } else {
            onStopSpoofing()
            AccessUiState(
                currentEmail = saved.displayIdentifier,
                session = AccessSessionState.ClientBlocked(
                    email = saved.displayIdentifier,
                    status = effectiveStatus,
                    expiresAt = saved.expiresAt,
                    accessCode = saved.accessCode
                )
            )
        }
    }

    fun onAccessCodeInputChanged(value: String) {
        _uiState.update {
            it.copy(
                accessCodeInput = value,
                codeErrorMessage = null
            )
        }
    }

    fun submitAccessCode(rawOverride: String? = null) {
        val rawInput = (rawOverride ?: _uiState.value.accessCodeInput).trim()
        if (rawInput.isEmpty()) {
            _uiState.update {
                it.copy(codeErrorMessage = "Ingresa tu código de acceso para continuar.")
            }
            return
        }

        val todayIso = todayIsoProvider()
        when (val parsed = AccessCodeCodec.parseAndValidate(rawInput, todayIso)) {
            is ParsedAccessCode.MasterAdmin -> {
                val activation = SavedActivation(
                    accessCode = parsed.canonicalCode,
                    displayIdentifier = parsed.adminEmail,
                    role = AccessRole.ADMIN,
                    status = SubscriptionAccessStatus.ACTIVO,
                    expiresAt = null
                )
                localStore.saveActivation(activation)
                _uiState.update {
                    it.copy(
                        currentEmail = parsed.adminEmail,
                        session = AccessSessionState.AdminAuthorized(
                            email = parsed.adminEmail,
                            accessCode = parsed.canonicalCode
                        ),
                        accessCodeInput = "",
                        codeErrorMessage = null,
                        isActivatingCode = false,
                        isRefreshingAccess = false
                    )
                }
            }

            is ParsedAccessCode.Client -> {
                if (parsed.isExpired) {
                    onStopSpoofing()
                    val expiredActivation = SavedActivation(
                        accessCode = parsed.canonicalCode,
                        displayIdentifier = parsed.canonicalCode,
                        role = AccessRole.CLIENT,
                        status = SubscriptionAccessStatus.VENCIDO,
                        expiresAt = parsed.expiresAtIso
                    )
                    localStore.saveActivation(expiredActivation)
                    _uiState.update {
                        it.copy(
                            currentEmail = parsed.canonicalCode,
                            session = AccessSessionState.ClientBlocked(
                                email = parsed.canonicalCode,
                                status = SubscriptionAccessStatus.VENCIDO,
                                expiresAt = parsed.expiresAtIso,
                                accessCode = parsed.canonicalCode,
                                errorMessage = "Este código venció el ${parsed.expiresAtIso}. Realiza el pago Nequi o ingresa un nuevo código."
                            ),
                            codeErrorMessage = "Código vencido (${parsed.expiresAtIso}).",
                            isActivatingCode = false,
                            isRefreshingAccess = false
                        )
                    }
                } else {
                    val activeActivation = SavedActivation(
                        accessCode = parsed.canonicalCode,
                        displayIdentifier = parsed.canonicalCode,
                        role = AccessRole.CLIENT,
                        status = SubscriptionAccessStatus.ACTIVO,
                        expiresAt = parsed.expiresAtIso
                    )
                    localStore.saveActivation(activeActivation)
                    _uiState.update {
                        it.copy(
                            currentEmail = parsed.canonicalCode,
                            session = AccessSessionState.ClientAuthorized(
                                email = parsed.canonicalCode,
                                status = SubscriptionAccessStatus.ACTIVO,
                                expiresAt = parsed.expiresAtIso,
                                accessCode = parsed.canonicalCode
                            ),
                            accessCodeInput = "",
                            codeErrorMessage = null,
                            isActivatingCode = false,
                            isRefreshingAccess = false
                        )
                    }
                }
            }

            ParsedAccessCode.Unrecognized -> {
                // Buscar también en el registro local emitido o en Firestore si está disponible
                val normalized = AccessConfig.normalizeCode(rawInput)
                val localMatch = localIssuedEntries.value.firstOrNull {
                    it.accessCode.equals(normalized, ignoreCase = true) ||
                        it.label.equals(rawInput.trim(), ignoreCase = true)
                }
                if (localMatch != null) {
                    val isExpired = localMatch.status != SubscriptionAccessStatus.ACTIVO ||
                        AccessDateHelper.isExpiredDate(localMatch.expiresAt, todayIso)
                    if (!isExpired) {
                        val activation = SavedActivation(
                            accessCode = localMatch.accessCode.ifBlank { localMatch.label },
                            displayIdentifier = localMatch.label,
                            role = AccessRole.CLIENT,
                            status = SubscriptionAccessStatus.ACTIVO,
                            expiresAt = localMatch.expiresAt
                        )
                        localStore.saveActivation(activation)
                        _uiState.update {
                            it.copy(
                                currentEmail = localMatch.label,
                                session = AccessSessionState.ClientAuthorized(
                                    email = localMatch.label,
                                    status = SubscriptionAccessStatus.ACTIVO,
                                    expiresAt = localMatch.expiresAt,
                                    accessCode = localMatch.accessCode
                                ),
                                accessCodeInput = "",
                                codeErrorMessage = null,
                                isActivatingCode = false
                            )
                        }
                        return
                    }
                }

                if (repository.isCloudSyncAvailable()) {
                    verifyCodeWithCloudFallback(rawInput, todayIso)
                } else {
                    _uiState.update {
                        it.copy(
                            codeErrorMessage = "Código de acceso inválido. Verifica el texto o solicita un código por Nequi / página web.",
                            isActivatingCode = false
                        )
                    }
                }
            }
        }
    }

    private fun verifyCodeWithCloudFallback(rawInput: String, todayIso: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isActivatingCode = true, codeErrorMessage = null) }
            val result = repository.fetchClientRecordByIdentifier(
                rawIdentifier = rawInput,
                forceServerRefresh = true,
                todayIso = todayIso
            )
            result.fold(
                onSuccess = { evaluated ->
                    when (evaluated) {
                        is AccessSessionState.AdminAuthorized -> {
                            localStore.saveActivation(
                                SavedActivation(
                                    accessCode = evaluated.accessCode.ifBlank { evaluated.email },
                                    displayIdentifier = evaluated.email,
                                    role = AccessRole.ADMIN,
                                    status = SubscriptionAccessStatus.ACTIVO,
                                    expiresAt = null
                                )
                            )
                        }

                        is AccessSessionState.ClientAuthorized -> {
                            localStore.saveActivation(
                                SavedActivation(
                                    accessCode = evaluated.accessCode.ifBlank { evaluated.email },
                                    displayIdentifier = evaluated.email,
                                    role = AccessRole.CLIENT,
                                    status = SubscriptionAccessStatus.ACTIVO,
                                    expiresAt = evaluated.expiresAt
                                )
                            )
                        }

                        is AccessSessionState.ClientBlocked -> {
                            onStopSpoofing()
                            localStore.saveActivation(
                                SavedActivation(
                                    accessCode = evaluated.accessCode.ifBlank { evaluated.email },
                                    displayIdentifier = evaluated.email,
                                    role = AccessRole.CLIENT,
                                    status = evaluated.status,
                                    expiresAt = evaluated.expiresAt
                                )
                            )
                        }

                        AccessSessionState.Unactivated,
                        is AccessSessionState.Checking -> Unit
                    }
                    _uiState.update {
                        it.copy(
                            currentEmail = (evaluated as? AccessSessionState.ClientAuthorized)?.email
                                ?: (evaluated as? AccessSessionState.ClientBlocked)?.email
                                ?: (evaluated as? AccessSessionState.AdminAuthorized)?.email
                                ?: it.currentEmail,
                            session = evaluated,
                            accessCodeInput = "",
                            isActivatingCode = false,
                            codeErrorMessage = null
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isActivatingCode = false,
                            codeErrorMessage = "Código de acceso inválido o no encontrado. Solicita acceso por Nequi o en la web."
                        )
                    }
                }
            )
        }
    }

    fun recheckCurrentAccess() {
        val saved = localStore.loadSavedActivation()
        if (saved == null) {
            _uiState.update {
                it.copy(
                    session = AccessSessionState.Unactivated,
                    isRefreshingAccess = false
                )
            }
            return
        }

        val todayIso = todayIsoProvider()
        val parsed = AccessCodeCodec.parseAndValidate(saved.accessCode, todayIso)
        when (parsed) {
            is ParsedAccessCode.MasterAdmin -> {
                _uiState.update {
                    it.copy(
                        currentEmail = parsed.adminEmail,
                        session = AccessSessionState.AdminAuthorized(
                            email = parsed.adminEmail,
                            accessCode = parsed.canonicalCode
                        ),
                        isRefreshingAccess = false
                    )
                }
            }

            is ParsedAccessCode.Client -> {
                if (!parsed.isExpired) {
                    val updated = saved.copy(
                        status = SubscriptionAccessStatus.ACTIVO,
                        expiresAt = parsed.expiresAtIso
                    )
                    localStore.saveActivation(updated)
                    _uiState.update {
                        it.copy(
                            currentEmail = parsed.canonicalCode,
                            session = AccessSessionState.ClientAuthorized(
                                email = parsed.canonicalCode,
                                status = SubscriptionAccessStatus.ACTIVO,
                                expiresAt = parsed.expiresAtIso,
                                accessCode = parsed.canonicalCode
                            ),
                            isRefreshingAccess = false
                        )
                    }
                } else {
                    onStopSpoofing()
                    _uiState.update {
                        it.copy(
                            isRefreshingAccess = false,
                            session = AccessSessionState.ClientBlocked(
                                email = parsed.canonicalCode,
                                status = SubscriptionAccessStatus.VENCIDO,
                                expiresAt = parsed.expiresAtIso,
                                accessCode = parsed.canonicalCode,
                                errorMessage = "Tu código venció el ${parsed.expiresAtIso}. Ingresa un código nuevo tras renovar."
                            )
                        )
                    }
                }
            }

            ParsedAccessCode.Unrecognized -> {
                if (repository.isCloudSyncAvailable()) {
                    verifyCodeWithCloudFallback(saved.displayIdentifier, todayIso)
                } else {
                    _uiState.update { state ->
                        val blocked = state.session as? AccessSessionState.ClientBlocked
                        state.copy(
                            isRefreshingAccess = false,
                            session = blocked?.copy(
                                errorMessage = "Ingresa el nuevo código de acceso enviado por el administrador."
                            ) ?: AccessSessionState.Unactivated
                        )
                    }
                }
            }
        }
    }

    fun signOutOrChangeCode() {
        onStopSpoofing()
        localStore.clearActivation()
        _uiState.update {
            AccessUiState(
                session = AccessSessionState.Unactivated,
                adminNewExpiry = AccessDateHelper.addDaysIsoDate(30, System.currentTimeMillis())
            )
        }
    }

    fun openAdminPanel() {
        if (!_uiState.value.isAdmin) return
        localIssuedEntries.value = localStore.loadIssuedEntries()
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

    fun generateQuickClientCode(daysValid: Int) {
        if (!_uiState.value.isAdmin) return
        val expiryIso = AccessDateHelper.addDaysIsoDate(daysValid)
        _uiState.update { it.copy(adminNewExpiry = expiryIso, adminNewStatus = SubscriptionAccessStatus.ACTIVO) }
        saveOrUpdateUserFromAdminForm(forceGenerateCode = true)
    }

    fun saveOrUpdateUserFromAdminForm(forceGenerateCode: Boolean = true) {
        if (!_uiState.value.isAdmin) return
        val state = _uiState.value
        val rawLabel = state.adminNewEmail.trim()
        val cleanExpiry = state.adminNewExpiry.trim()
        if (cleanExpiry.isNotEmpty() && !AccessDateHelper.isValidIsoDate(cleanExpiry)) {
            _uiState.update {
                it.copy(adminFeedback = "Usa fecha válida YYYY-MM-DD (ej. 2026-12-31).")
            }
            return
        }

        val targetExpiry = cleanExpiry.ifEmpty { AccessDateHelper.addDaysIsoDate(30) }
        val generatedCode = if (state.adminNewStatus == SubscriptionAccessStatus.ACTIVO || forceGenerateCode) {
            AccessCodeCodec.generateClientCode(targetExpiry)
        } else {
            ""
        }

        val entryLabel = rawLabel.ifEmpty {
            generatedCode.ifEmpty { "Cliente-${System.currentTimeMillis() % 10_000}" }
        }
        val entry = IssuedAccessEntry(
            id = entryLabel.lowercase(),
            label = entryLabel,
            accessCode = generatedCode,
            status = state.adminNewStatus,
            expiresAt = targetExpiry,
            notes = "Generado por Admin (${state.currentEmail})"
        )

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            localStore.upsertIssuedEntry(entry)
            localIssuedEntries.value = localStore.loadIssuedEntries()

            if (repository.isCloudSyncAvailable() && entryLabel.contains("@")) {
                repository.adminUpsertUser(
                    rawEmail = entryLabel,
                    status = state.adminNewStatus,
                    expiresAt = targetExpiry,
                    notes = entry.notes,
                    accessCode = generatedCode
                )
            }

            _uiState.update {
                it.copy(
                    isSavingAdminChange = false,
                    adminNewEmail = "",
                    lastGeneratedClientCode = generatedCode.ifEmpty { it.lastGeneratedClientCode },
                    lastGeneratedClientExpiry = targetExpiry,
                    lastGeneratedClientLabel = entryLabel,
                    adminFeedback = if (generatedCode.isNotEmpty()) {
                        "Código generado para $entryLabel (vence $targetExpiry)."
                    } else {
                        "Registro actualizado para $entryLabel."
                    }
                )
            }
        }
    }

    fun quickUpdateUser(
        user: UserAccessRecord,
        newStatus: SubscriptionAccessStatus,
        daysFromToday: Int? = null
    ) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            val updatedExpiry = when {
                daysFromToday != null -> AccessDateHelper.addDaysIsoDate(daysFromToday)
                newStatus == SubscriptionAccessStatus.ACTIVO &&
                    AccessDateHelper.isExpiredDate(user.expiresAt, todayIsoProvider()) ->
                    AccessDateHelper.addDaysIsoDate(30)
                else -> user.expiresAt
            }
            val updatedCode = if (newStatus == SubscriptionAccessStatus.ACTIVO && !updatedExpiry.isNullOrBlank()) {
                AccessCodeCodec.generateClientCode(updatedExpiry)
            } else {
                user.accessCode
            }

            val updatedEntry = IssuedAccessEntry(
                id = user.email.ifBlank { updatedCode }.lowercase(),
                label = user.email.ifBlank { updatedCode },
                accessCode = updatedCode,
                status = newStatus,
                expiresAt = updatedExpiry,
                notes = user.notes.ifEmpty { "Actualizado por Admin (${_uiState.value.currentEmail})" }
            )
            localStore.upsertIssuedEntry(updatedEntry)
            localIssuedEntries.value = localStore.loadIssuedEntries()

            if (repository.isCloudSyncAvailable() && user.email.contains("@")) {
                repository.adminUpsertUser(
                    rawEmail = user.email,
                    status = newStatus,
                    expiresAt = updatedExpiry,
                    notes = updatedEntry.notes,
                    accessCode = updatedCode
                )
            }

            _uiState.update {
                it.copy(
                    isSavingAdminChange = false,
                    lastGeneratedClientCode = if (newStatus == SubscriptionAccessStatus.ACTIVO && updatedCode.isNotBlank()) {
                        updatedCode
                    } else {
                        it.lastGeneratedClientCode
                    },
                    lastGeneratedClientExpiry = updatedExpiry ?: it.lastGeneratedClientExpiry,
                    lastGeneratedClientLabel = updatedEntry.label,
                    adminFeedback = "${updatedEntry.label} -> ${newStatus.displayLabel}" +
                        (updatedExpiry?.let { exp -> " (vence $exp)" } ?: "")
                )
            }
        }
    }

    fun deleteUser(identifier: String) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            localStore.deleteIssuedEntry(identifier)
            localIssuedEntries.value = localStore.loadIssuedEntries()

            if (repository.isCloudSyncAvailable() && identifier.contains("@")) {
                repository.adminDeleteUser(identifier)
            }

            _uiState.update {
                it.copy(
                    isSavingAdminChange = false,
                    adminFeedback = "Registro $identifier eliminado."
                )
            }
        }
    }

    private companion object {
        const val TAG = "AccessVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
