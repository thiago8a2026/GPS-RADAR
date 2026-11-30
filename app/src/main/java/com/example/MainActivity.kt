package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.access.AccessSessionState
import com.example.access.UserAccessRepository
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.auth.resolveDefaultWebClientId
import com.example.auth.safeCreateCredentialManager
import com.example.auth.safeGetFirebaseAuth
import com.example.auth.signOutFromGoogle
import com.example.service.LocationSpooferService
import com.example.ui.screens.AccessGateScreen
import com.example.ui.screens.AdminUsersModal
import com.example.ui.screens.GoogleSignInScreen
import com.example.ui.screens.GpsAnthiMainScreen
import com.example.ui.theme.GpsSetterTheme
import com.example.ui.viewmodel.AccessViewModel
import com.example.ui.viewmodel.GpsAnthiViewModel
import com.example.xposed.XposedStateBridge
import kotlinx.coroutines.flow.flowOf

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }

        setContent {
            GpsSetterTheme {
                GpsAnthiRoot()
            }
        }
    }
}

@Composable
private fun GpsAnthiRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { safeCreateCredentialManager(context) }
    val auth = remember(context) { safeGetFirebaseAuth(context) }
    val hasWebClientId = remember(context) { resolveDefaultWebClientId(context).isNotBlank() }

    val authFlow = remember(auth) {
        auth?.authStateFlow() ?: flowOf(null)
    }
    val currentUser by authFlow.collectAsStateWithLifecycle(
        initialValue = runCatching { auth?.currentUser }.getOrNull()
    )

    var autoSignInAttempted by remember { mutableStateOf(false) }
    var isAutoSigningIn by remember { mutableStateOf(false) }
    var authErrorMessage by remember(auth, hasWebClientId) {
        mutableStateOf(
            when {
                auth == null -> GpsAnthiApp.firebaseInitError
                    ?: "Firebase no está configurado en esta compilación (falta google-services.json)."
                !hasWebClientId -> "Falta configurar default_web_client_id en google-services.json para iniciar sesión con Google."
                else -> null
            }
        )
    }

    LaunchedEffect(currentUser, auth, hasWebClientId) {
        if (auth == null || !hasWebClientId) {
            isAutoSigningIn = false
            return@LaunchedEffect
        }
        if (currentUser == null && !autoSignInAttempted) {
            autoSignInAttempted = true
            isAutoSigningIn = true
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isAutoSigningIn = false
                    authErrorMessage = null
                },
                onUnauthenticated = {
                    isAutoSigningIn = false
                },
                scope = scope
            )
        } else if (currentUser != null) {
            isAutoSigningIn = false
            authErrorMessage = null
        }
    }

    val user = currentUser
    if (user == null) {
        GoogleSignInScreen(
            isAutoSigningIn = isAutoSigningIn,
            authErrorMessage = authErrorMessage,
            onAuthSuccess = { authErrorMessage = null },
            onAuthError = { msg -> authErrorMessage = msg },
            modifier = Modifier.fillMaxSize()
        )
    } else {
        val uid = user.uid
        val email = user.email.orEmpty()

        key(uid) {
            AuthenticatedGpsAnthiSession(
                uid = uid,
                email = email,
                onSignOut = {
                    val appContext = context.applicationContext ?: context
                    runCatching {
                        if (LocationSpooferService.serviceState.value.isRunning) {
                            LocationSpooferService.stop(appContext)
                        }
                        XposedStateBridge.clearState(appContext)
                    }
                    autoSignInAttempted = true
                    signOutFromGoogle(
                        context = appContext,
                        credentialManager = credentialManager,
                        scope = scope
                    )
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedGpsAnthiSession(
    uid: String,
    email: String,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val accessViewModel: AccessViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                AccessViewModel(
                    repository = UserAccessRepository(app),
                    userEmail = email,
                    userUid = uid,
                    onStopSpoofing = {
                        runCatching {
                            if (LocationSpooferService.serviceState.value.isRunning) {
                                LocationSpooferService.stop(app)
                            }
                            XposedStateBridge.clearState(app)
                        }
                    }
                )
            }
        }
    )
    val gpsViewModel: GpsAnthiViewModel = viewModel(key = uid)

    val accessState by accessViewModel.uiState.collectAsStateWithLifecycle()
    val adminUsersState by accessViewModel.adminUsersState.collectAsStateWithLifecycle()
    val uiState by gpsViewModel.uiState.collectAsStateWithLifecycle()

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        gpsViewModel.refreshXposedStatus()
    }

    LaunchedEffect(accessState.isAccessGranted) {
        if (accessState.isAccessGranted) {
            val requiredPermissions = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            val missing = requiredPermissions.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isNotEmpty()) {
                runCatching {
                    locationPermissionLauncher.launch(missing.toTypedArray())
                }
            }
            gpsViewModel.refreshXposedStatus()
        }
    }

    if (!accessState.isAccessGranted) {
        AccessGateScreen(
            uiState = accessState,
            onRecheckAccess = accessViewModel::recheckCurrentAccess,
            onSwitchAccount = onSignOut,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        val expiry = (accessState.session as? AccessSessionState.ClientAuthorized)?.expiresAt

        Box(modifier = Modifier.fillMaxSize()) {
            GpsAnthiMainScreen(
                uiState = uiState,
                userEmail = accessState.currentEmail,
                isAdmin = accessState.isAdmin,
                subscriptionExpiry = expiry,
                onOpenAdminPanel = accessViewModel::openAdminPanel,
                onSignOutClicked = onSignOut,
                onRefreshXposedClicked = gpsViewModel::refreshXposedStatus,
                onPlaceQueryChanged = gpsViewModel::onPlaceQueryChanged,
                onSearchPlacesClicked = gpsViewModel::onSearchPlacesClicked,
                onDismissSearchResults = gpsViewModel::onDismissSearchResults,
                onSelectSearchResult = gpsViewModel::onSelectSearchResult,
                onQuickSavePlaceClicked = gpsViewModel::onQuickSavePlaceClicked,
                onOpenQuickSaveDialog = gpsViewModel::onOpenQuickSaveDialog,
                onQuickSaveNameChanged = gpsViewModel::onQuickSaveNameInputChanged,
                onConfirmQuickSaveDialog = gpsViewModel::onConfirmQuickSaveDialog,
                onDismissQuickSaveDialog = gpsViewModel::onDismissQuickSaveDialog,
                onOpenSavedPlacesSheet = gpsViewModel::onOpenSavedPlacesSheet,
                onCloseSavedPlacesSheet = gpsViewModel::onCloseSavedPlacesSheet,
                onSavedPlacesFilterChanged = gpsViewModel::onSavedPlacesFilterChanged,
                onGoToSavedPlace = gpsViewModel::onGoToSavedPlace,
                onUseSavedPlaceAsOrigin = gpsViewModel::onUseSavedPlaceAsOrigin,
                onUseSavedPlaceAsDestination = gpsViewModel::onUseSavedPlaceAsDestination,
                onStartRenamePlace = gpsViewModel::onStartRenamePlace,
                onRenamePlaceInputChanged = gpsViewModel::onRenamePlaceInputChanged,
                onConfirmRenamePlace = gpsViewModel::onConfirmRenamePlace,
                onDismissRenameDialog = gpsViewModel::onDismissRenameDialog,
                onDeleteSavedPlace = gpsViewModel::onDeleteSavedPlace,
                onToggleManualCoordinates = gpsViewModel::onToggleManualCoordinates,
                onEngineModeSelected = gpsViewModel::onEngineModeSelected,
                onVerifyRootClicked = gpsViewModel::onVerifyRootClicked,
                onOpenDeveloperOptionsClicked = gpsViewModel::onOpenDeveloperOptionsClicked,
                onControlModeChanged = gpsViewModel::onControlModeChanged,
                onCoverageRadiusSelected = gpsViewModel::onCoverageRadiusSelected,
                onLatInputChanged = gpsViewModel::onLatInputChanged,
                onLngInputChanged = gpsViewModel::onLngInputChanged,
                onApplyCoordinatesClicked = gpsViewModel::onApplyCoordinatesClicked,
                onToggleDrawingRoute = gpsViewModel::onToggleDrawingRoute,
                onUndoDrawnRoute = gpsViewModel::onUndoDrawnRoute,
                onDrawStrokeStart = gpsViewModel::onDrawStrokeStart,
                onDrawStrokeMove = gpsViewModel::onDrawStrokeMove,
                onDrawStrokeEnd = gpsViewModel::onDrawStrokeEnd,
                onSetPointA = gpsViewModel::onSetPointAFromPin,
                onSetPointB = gpsViewModel::onSetPointBFromPin,
                onCalculateRoadRoute = gpsViewModel::onCalculateRoadRoute,
                onClearRoute = gpsViewModel::onClearRoute,
                onTraversalModeChanged = gpsViewModel::onTraversalModeChanged,
                onSpeedChanged = gpsViewModel::onSpeedChanged,
                onPinMoved = gpsViewModel::onMapPinSelected,
                onRecenterClicked = gpsViewModel::onRecenterClicked,
                onZoomInClicked = gpsViewModel::onZoomInClicked,
                onZoomOutClicked = gpsViewModel::onZoomOutClicked,
                onZoomChangedFromMap = gpsViewModel::onZoomChangedFromMap,
                onPlayClicked = gpsViewModel::onPlayClicked,
                onStopClicked = gpsViewModel::onStopClicked,
                modifier = Modifier.fillMaxSize()
            )

            if (accessState.isAdmin && accessState.isAdminPanelOpen) {
                AdminUsersModal(
                    uiState = accessState,
                    usersState = adminUsersState,
                    adminEmail = accessState.currentEmail,
                    onDismiss = accessViewModel::closeAdminPanel,
                    onSearchChanged = accessViewModel::onAdminSearchChanged,
                    onFilterChanged = accessViewModel::onAdminFilterChanged,
                    onNewEmailChanged = accessViewModel::onAdminNewEmailChanged,
                    onNewExpiryChanged = accessViewModel::onAdminNewExpiryChanged,
                    onNewStatusChanged = accessViewModel::onAdminNewStatusChanged,
                    onSaveUserClicked = accessViewModel::saveOrUpdateUserFromAdminForm,
                    onQuickUpdateUser = accessViewModel::quickUpdateUser,
                    onDeleteUser = accessViewModel::deleteUser
                )
            }
        }
    }
}
