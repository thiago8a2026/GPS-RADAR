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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.access.AccessSessionState
import com.example.access.SharedPreferencesAccessStore
import com.example.access.UserAccessRepository
import com.example.service.LocationSpooferService
import com.example.service.OfflineSpoofStateStore
import com.example.ui.screens.AccessGateScreen
import com.example.ui.screens.AdminUsersModal
import com.example.ui.screens.GpsAnthiMainScreen
import com.example.ui.theme.GpsSetterTheme
import com.example.ui.viewmodel.AccessViewModel
import com.example.ui.viewmodel.GpsAnthiViewModel
import com.example.xposed.XposedStateBridge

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

    val accessViewModel: AccessViewModel = viewModel(
        key = "gps_anthi_access_root",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                AccessViewModel(
                    repository = UserAccessRepository(app),
                    localStore = SharedPreferencesAccessStore(app),
                    onStopSpoofing = {
                        runCatching {
                            OfflineSpoofStateStore.setMockingActive(app, false)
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

    val gpsViewModel: GpsAnthiViewModel = viewModel(key = "gps_anthi_workspace")
    val accessState by accessViewModel.uiState.collectAsStateWithLifecycle()
    val adminUsersState by accessViewModel.adminUsersState.collectAsStateWithLifecycle()

    LocationPermissionEffect(
        enabled = accessState.isAccessGranted,
        gpsViewModel = gpsViewModel
    )

    if (!accessState.isAccessGranted) {
        AccessGateScreen(
            uiState = accessState,
            onAccessCodeInputChanged = accessViewModel::onAccessCodeInputChanged,
            onSubmitAccessCode = { accessViewModel.submitAccessCode() },
            onRecheckAccess = accessViewModel::recheckCurrentAccess,
            onSwitchCode = {
                val appContext = context.applicationContext ?: context
                runCatching {
                    OfflineSpoofStateStore.setMockingActive(appContext, false)
                    if (LocationSpooferService.serviceState.value.isRunning) {
                        LocationSpooferService.stop(appContext)
                    }
                    XposedStateBridge.clearState(appContext)
                }
                accessViewModel.signOutOrChangeCode()
            },
            modifier = Modifier.fillMaxSize()
        )
    } else {
        val expiry = (accessState.session as? AccessSessionState.ClientAuthorized)?.expiresAt

        Box(modifier = Modifier.fillMaxSize()) {
            GpsAnthiWorkspaceContent(
                gpsViewModel = gpsViewModel,
                userEmail = accessState.currentEmail,
                isAdmin = accessState.isAdmin,
                subscriptionExpiry = expiry,
                onOpenAdminPanel = accessViewModel::openAdminPanel,
                onSignOutClicked = {
                    val appContext = context.applicationContext ?: context
                    runCatching {
                        OfflineSpoofStateStore.setMockingActive(appContext, false)
                        if (LocationSpooferService.serviceState.value.isRunning) {
                            LocationSpooferService.stop(appContext)
                        }
                        XposedStateBridge.clearState(appContext)
                    }
                    accessViewModel.signOutOrChangeCode()
                },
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
                    onQuickGenerateDays = accessViewModel::generateQuickClientCode,
                    onSaveUserClicked = { accessViewModel.saveOrUpdateUserFromAdminForm() },
                    onQuickUpdateUser = accessViewModel::quickUpdateUser,
                    onDeleteUser = accessViewModel::deleteUser
                )
            }
        }
    }
}

@Composable
private fun LocationPermissionEffect(
    enabled: Boolean,
    gpsViewModel: GpsAnthiViewModel
) {
    val context = LocalContext.current
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        gpsViewModel.refreshXposedStatus()
    }

    LaunchedEffect(enabled) {
        if (enabled) {
            val appContext = context.applicationContext ?: context
            OfflineSpoofStateStore.setActivated(appContext, true)
            gpsViewModel.resumePersistedSpoofingIfNeeded()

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
}

@Composable
private fun GpsAnthiWorkspaceContent(
    gpsViewModel: GpsAnthiViewModel,
    userEmail: String,
    isAdmin: Boolean,
    subscriptionExpiry: String?,
    onOpenAdminPanel: () -> Unit,
    onSignOutClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by gpsViewModel.uiState.collectAsStateWithLifecycle()

    GpsAnthiMainScreen(
        uiState = uiState,
        userEmail = userEmail,
        isAdmin = isAdmin,
        subscriptionExpiry = subscriptionExpiry,
        onOpenAdminPanel = onOpenAdminPanel,
        onSignOutClicked = onSignOutClicked,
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
        modifier = modifier
    )
}
