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

    init {
        val currentSession = _uiState.value.session
        if (currentSession is AccessSessionState.ClientAuthorized &&
            currentSession.accessCode.isNotBlank() &&
            repository.isCodeCloudLookupAvailable()
        ) {
            verifyCodeStatusWithCloudInBackground(currentSession.accessCode)
        }
    }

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

        val parsed = AccessCodeCodec.parseAndValidate(saved.accessCode, todayIso)
        if (parsed is ParsedAccessCode.Client) {
            if (saved.status == SubscriptionAccessStatus.REVOCADO) {
                onStopSpoofing()
                return AccessUiState(
                    currentEmail = parsed.canonicalCode,
                    session = AccessSessionState.ClientBlocked(
                        email = parsed.canonicalCode,
                        status = SubscriptionAccessStatus.REVOCADO,
                        expiresAt = parsed.expiresAtIso,
                        accessCode = parsed.canonicalCode,
                        errorMessage = "Este código fue revocado por el administrador. Solicita uno nuevo por Nequi o en la web."
                    )
                )
            }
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
                        errorMessage = parsed.expiresAtIso?.let { exp ->
                            "Tu código venció el $exp. Renueva por Nequi o ingresa un nuevo código."
                        } ?: "Tu código ya no está activo."
                    )
                )
            }
        }

        val effectiveStatus = when {
            saved.status == SubscriptionAccessStatus.REVOCADO -> SubscriptionAccessStatus.REVOCADO
            saved.status == SubscriptionAccessStatus.ACTIVO &&
                !AccessDateHelper.isExpiredDate(saved.expiresAt, todayIso) ->
                SubscriptionAccessStatus.ACTIVO
            AccessDateHelper.isExpiredDate(saved.expiresAt, todayIso) ->
                SubscriptionAccessStatus.VENCIDO
            else -> saved.status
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
                if (repository.isCodeCloudLookupAvailable()) {
                    viewModelScope.launch {
                        repository.syncMasterAdminActivationIfConnected(
                            adminEmail = parsed.adminEmail,
                            masterCode = parsed.canonicalCode
                        )
                    }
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
                                errorMessage = parsed.expiresAtIso?.let { exp ->
                                    "Este código venció el $exp. Realiza el pago Nequi o ingresa un nuevo código."
                                } ?: "Este código ya no está activo."
                            ),
                            codeErrorMessage = parsed.expiresAtIso?.let { exp -> "Código vencido ($exp)." }
                                ?: "Código vencido.",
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

                    if (repository.isCodeCloudLookupAvailable()) {
                        verifyCodeStatusWithCloudInBackground(parsed.canonicalCode)
                    }
                }
            }

            ParsedAccessCode.Unrecognized -> {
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

                if (repository.isCodeCloudLookupAvailable() || repository.isCloudSyncAvailable()) {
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

    /**
     * Verifica silenciosamente en Firestore (`codigos/{codeId}`) si un código determinístico
     * fue revocado o vencido desde el panel web. Si no existe o no hay red, mantiene el acceso local.
     */
    private fun verifyCodeStatusWithCloudInBackground(canonicalCode: String) {
        viewModelScope.launch {
            val todayIso = todayIsoProvider()
            val cloudResult = repository.fetchCodeRecordFromCloud(
                rawCode = canonicalCode,
                forceServerRefresh = true,
                todayIso = todayIso
            )
            cloudResult.onSuccess { evaluated ->
                if (evaluated is AccessSessionState.ClientBlocked) {
                    onStopSpoofing()
                    localStore.saveActivation(
                        SavedActivation(
                            accessCode = canonicalCode,
                            displayIdentifier = canonicalCode,
                            role = AccessRole.CLIENT,
                            status = evaluated.status,
                            expiresAt = evaluated.expiresAt
                        )
                    )
                    _uiState.update { state ->
                        val activeCode = (state.session as? AccessSessionState.ClientAuthorized)?.accessCode
                        if (activeCode.equals(canonicalCode, ignoreCase = true)) {
                            state.copy(
                                currentEmail = evaluated.email,
                                session = evaluated,
                                isRefreshingAccess = false
                            )
                        } else {
                            state
                        }
                    }
                } else if (evaluated is AccessSessionState.ClientAuthorized) {
                    localStore.saveActivation(
                        SavedActivation(
                            accessCode = canonicalCode,
                            displayIdentifier = canonicalCode,
                            role = AccessRole.CLIENT,
                            status = SubscriptionAccessStatus.ACTIVO,
                            expiresAt = evaluated.expiresAt
                        )
                    )
                }
            }
        }
    }

    private fun verifyCodeWithCloudFallback(rawInput: String, todayIso: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isActivatingCode = true, codeErrorMessage = null) }

            val cloudCodeResult = if (repository.isCodeCloudLookupAvailable()) {
                repository.fetchCodeRecordFromCloud(
                    rawCode = rawInput,
                    forceServerRefresh = true,
                    todayIso = todayIso
                )
            } else {
                Result.failure(IllegalStateException("Firestore no disponible"))
            }

            val finalResult = if (cloudCodeResult.isSuccess) {
                cloudCodeResult
            } else if (repository.isCloudSyncAvailable()) {
                repository.fetchClientRecordByIdentifier(
                    rawIdentifier = rawInput,
                    forceServerRefresh = true,
                    todayIso = todayIso
                )
            } else {
                cloudCodeResult
            }

            finalResult.fold(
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
                            isRefreshingAccess = false,
                            codeErrorMessage = null
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isActivatingCode = false,
                            isRefreshingAccess = false,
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
        if (parsed is ParsedAccessCode.MasterAdmin) {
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
            return
        }

        if (repository.isCodeCloudLookupAvailable() && saved.accessCode.isNotBlank()) {
            viewModelScope.launch {
                _uiState.update { it.copy(isRefreshingAccess = true) }
                val cloudResult = repository.fetchCodeRecordFromCloud(
                    rawCode = saved.accessCode,
                    forceServerRefresh = true,
                    todayIso = todayIso
                )
                cloudResult.fold(
                    onSuccess = { evaluated ->
                        when (evaluated) {
                            is AccessSessionState.ClientAuthorized -> {
                                localStore.saveActivation(
                                    saved.copy(
                                        status = SubscriptionAccessStatus.ACTIVO,
                                        expiresAt = evaluated.expiresAt
                                    )
                                )
                                _uiState.update {
                                    it.copy(
                                        currentEmail = evaluated.email,
                                        session = evaluated,
                                        isRefreshingAccess = false
                                    )
                                }
                            }

                            is AccessSessionState.ClientBlocked -> {
                                onStopSpoofing()
                                localStore.saveActivation(
                                    saved.copy(
                                        status = evaluated.status,
                                        expiresAt = evaluated.expiresAt
                                    )
                                )
                                _uiState.update {
                                    it.copy(
                                        currentEmail = evaluated.email,
                                        session = evaluated,
                                        isRefreshingAccess = false
                                    )
                                }
                            }

                            else -> applyLocalClientRecheck(saved, parsed, todayIso)
                        }
                    },
                    onFailure = {
                        applyLocalClientRecheck(saved, parsed, todayIso)
                    }
                )
            }
            return
        }

        applyLocalClientRecheck(saved, parsed, todayIso)
    }

    private fun applyLocalClientRecheck(
        saved: SavedActivation,
        parsed: ParsedAccessCode,
        todayIso: String
    ) {
        when (parsed) {
            is ParsedAccessCode.Client -> {
                if (!parsed.isExpired && saved.status != SubscriptionAccessStatus.REVOCADO) {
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
                    val blockedStatus = if (saved.status == SubscriptionAccessStatus.REVOCADO) {
                        SubscriptionAccessStatus.REVOCADO
                    } else {
                        SubscriptionAccessStatus.VENCIDO
                    }
                    _uiState.update {
                        it.copy(
                            isRefreshingAccess = false,
                            session = AccessSessionState.ClientBlocked(
                                email = parsed.canonicalCode,
                                status = blockedStatus,
                                expiresAt = parsed.expiresAtIso,
                                accessCode = parsed.canonicalCode,
                                errorMessage = if (blockedStatus == SubscriptionAccessStatus.REVOCADO) {
                                    "Este código fue revocado por el administrador."
                                } else {
                                    parsed.expiresAtIso?.let { exp ->
                                        "Tu código venció el $exp. Ingresa un código nuevo tras renovar."
                                    } ?: "Tu código venció. Ingresa un código nuevo."
                                }
                            )
                        )
                    }
                }
            }

            is ParsedAccessCode.MasterAdmin -> Unit

            ParsedAccessCode.Unrecognized -> {
                val stillLocallyActive = saved.status == SubscriptionAccessStatus.ACTIVO &&
                    !AccessDateHelper.isExpiredDate(saved.expiresAt, todayIso)
                if (stillLocallyActive) {
                    _uiState.update {
                        it.copy(
                            currentEmail = saved.displayIdentifier,
                            session = AccessSessionState.ClientAuthorized(
                                email = saved.displayIdentifier,
                                status = SubscriptionAccessStatus.ACTIVO,
                                expiresAt = saved.expiresAt,
                                accessCode = saved.accessCode
                            ),
                            isRefreshingAccess = false
                        )
                    }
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
        if (daysValid <= 0) {
            generatePermanentClientCodeFromAdmin()
            return
        }
        val expiryIso = AccessDateHelper.addDaysIsoDate(daysValid)
        _uiState.update { it.copy(adminNewExpiry = expiryIso, adminNewStatus = SubscriptionAccessStatus.ACTIVO) }
        saveOrUpdateUserFromAdminForm(forceGenerateCode = true)
    }

    fun generatePermanentClientCodeFromAdmin() {
        if (!_uiState.value.isAdmin) return
        val state = _uiState.value
        val rawLabel = state.adminNewEmail.trim()
        val generatedCode = AccessCodeCodec.generatePermanentClientCode()
        val entryLabel = rawLabel.ifEmpty { generatedCode }
        val entry = IssuedAccessEntry(
            id = entryLabel.lowercase(),
            label = entryLabel,
            accessCode = generatedCode,
            status = SubscriptionAccessStatus.ACTIVO,
            expiresAt = null,
            notes = "Permanente • Generado por Admin (${state.currentEmail})"
        )

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAdminChange = true, adminFeedback = null) }
            localStore.upsertIssuedEntry(entry)
            localIssuedEntries.value = localStore.loadIssuedEntries()

            if (repository.isCloudSyncAvailable() && entryLabel.contains("@")) {
                repository.adminUpsertUser(
                    rawEmail = entryLabel,
                    status = SubscriptionAccessStatus.ACTIVO,
                    expiresAt = null,
                    notes = entry.notes,
                    accessCode = generatedCode,
                    isPermanent = true
                )
            }

            _uiState.update {
                it.copy(
                    isSavingAdminChange = false,
                    adminNewEmail = "",
                    lastGeneratedClientCode = generatedCode,
                    lastGeneratedClientExpiry = "Permanente",
                    lastGeneratedClientLabel = entryLabel,
                    adminFeedback = "Código permanente generado para $entryLabel."
                )
            }
        }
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
                    !user.permanent &&
                    AccessDateHelper.isExpiredDate(user.expiresAt, todayIsoProvider()) ->
                    AccessDateHelper.addDaysIsoDate(30)
                else -> user.expiresAt
            }
            val updatedCode = when {
                newStatus == SubscriptionAccessStatus.ACTIVO && user.permanent ->
                    user.accessCode.ifBlank { AccessCodeCodec.generatePermanentClientCode() }
                newStatus == SubscriptionAccessStatus.ACTIVO && !updatedExpiry.isNullOrBlank() ->
                    AccessCodeCodec.generateClientCode(updatedExpiry)
                else -> user.accessCode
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
                    accessCode = updatedCode,
                    isPermanent = user.permanent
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
                    lastGeneratedClientExpiry = updatedExpiry ?: if (user.permanent) "Permanente" else it.lastGeneratedClientExpiry,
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
