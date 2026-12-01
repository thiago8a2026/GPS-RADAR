package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.example.data.model.SavedLocation
import com.example.navigation.CoverageRadiusOption
import com.example.navigation.LatLngPoint
import com.example.navigation.OsmPlaceResult
import com.example.navigation.RouteTraversalMode
import com.example.service.SpoofEngineMode
import com.example.ui.components.BottomActionDock
import com.example.ui.components.BottomMenuPanel
import com.example.ui.components.DrawingActiveBanner
import com.example.ui.components.FixedPointsPanel
import com.example.ui.components.MapQuickControls
import com.example.ui.components.OfflineFixedGpsPill
import com.example.ui.components.OsmMapView
import com.example.ui.components.PlaceSearchResultsCard
import com.example.ui.components.QuickSavePlaceDialog
import com.example.ui.components.RenameSavedPlaceDialog
import com.example.ui.components.RoutePlannerPanel
import com.example.ui.components.SavedPlaceDetailBottomSheet
import com.example.ui.components.SavedPlacesBottomSheet
import com.example.ui.components.StatusAndModePopoverCard
import com.example.ui.components.TopCompactSearchAndModeBar
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.ControlTabMode
import com.example.ui.viewmodel.GpsAnthiUiState

@Composable
fun GpsAnthiMainScreen(
    uiState: GpsAnthiUiState,
    userEmail: String = "",
    isAdmin: Boolean = false,
    subscriptionExpiry: String? = null,
    onOpenAdminPanel: () -> Unit = {},
    onSignOutClicked: () -> Unit = {},
    onRefreshXposedClicked: () -> Unit,
    onPlaceQueryChanged: (String) -> Unit,
    onSearchPlacesClicked: () -> Unit,
    onDismissSearchResults: () -> Unit,
    onSelectSearchResult: (OsmPlaceResult, Boolean) -> Unit,
    onQuickSavePlaceClicked: () -> Unit,
    onOpenQuickSaveDialog: () -> Unit,
    onQuickSaveNameChanged: (String) -> Unit,
    onConfirmQuickSaveDialog: () -> Unit,
    onDismissQuickSaveDialog: () -> Unit,
    onOpenSavedPlacesSheet: () -> Unit,
    onCloseSavedPlacesSheet: () -> Unit,
    onSavedPlacesFilterChanged: (String) -> Unit,
    onGoToSavedPlace: (SavedLocation) -> Unit,
    onUseSavedPlaceAsOrigin: (SavedLocation) -> Unit,
    onUseSavedPlaceAsDestination: (SavedLocation) -> Unit,
    onStartRenamePlace: (SavedLocation) -> Unit,
    onRenamePlaceInputChanged: (String) -> Unit,
    onConfirmRenamePlace: () -> Unit,
    onDismissRenameDialog: () -> Unit,
    onDeleteSavedPlace: (SavedLocation) -> Unit,
    onToggleManualCoordinates: () -> Unit,
    onEngineModeSelected: (SpoofEngineMode) -> Unit,
    onVerifyRootClicked: () -> Unit,
    onOpenDeveloperOptionsClicked: () -> Unit,
    onControlModeChanged: (ControlTabMode) -> Unit,
    onCoverageRadiusSelected: (CoverageRadiusOption) -> Unit,
    onLatInputChanged: (String) -> Unit,
    onLngInputChanged: (String) -> Unit,
    onApplyCoordinatesClicked: () -> Unit,
    onToggleDrawingRoute: () -> Unit,
    onUndoDrawnRoute: () -> Unit,
    onDrawStrokeStart: (LatLngPoint) -> Unit,
    onDrawStrokeMove: (LatLngPoint) -> Unit,
    onDrawStrokeEnd: () -> Unit,
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onCalculateRoadRoute: () -> Unit,
    onClearRoute: () -> Unit,
    onTraversalModeChanged: (RouteTraversalMode) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onPinMoved: (LatLngPoint, Boolean) -> Unit,
    onRecenterClicked: () -> Unit,
    onZoomInClicked: () -> Unit,
    onZoomOutClicked: () -> Unit,
    onZoomChangedFromMap: (Double) -> Unit,
    onPlayClicked: () -> Unit,
    onStopClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var isStatusMenuOpen by rememberSaveable { mutableStateOf(false) }
    var activeBottomMenu by rememberSaveable { mutableStateOf(BottomMenuPanel.NONE) }
    var selectedMapPlaceId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedMapPlace = selectedMapPlaceId?.let { id ->
        uiState.savedPlaces.firstOrNull { it.id == id }
    }

    val showCoverageOverlay = uiState.controlMode == ControlTabMode.COVERAGE_RADIUS
    val showRouteOverlay = uiState.controlMode == ControlTabMode.ROAD_ROUTE ||
        uiState.isDrawingRoute ||
        activeBottomMenu == BottomMenuPanel.ROUTE

    val isLocalTestMode = userEmail == "Modo prueba local"
    val statusChipLabel = when {
        isLocalTestMode &&
            uiState.engineMode == SpoofEngineMode.LSPOSED_NO_SU &&
            !uiState.xposedStatus.isModuleActive &&
            !uiState.isSimulating -> "Prueba"
        uiState.engineMode == SpoofEngineMode.LSPOSED_NO_SU -> "LSPosed"
        uiState.engineMode == SpoofEngineMode.ROOT_SU -> "Root"
        else -> "Sin Root"
    }
    val statusDotColor = when {
        uiState.isSimulating -> ActiveGreen
        uiState.xposedStatus.isModuleActive -> ActiveGreen
        uiState.xposedStatus.isWorldReadableSupported -> CyberCyan
        else -> WarningAmber
    }

    BackHandler(
        enabled = selectedMapPlace != null ||
            isStatusMenuOpen ||
            activeBottomMenu != BottomMenuPanel.NONE ||
            uiState.isDrawingRoute ||
            uiState.hasSearchedPlaces
    ) {
        when {
            selectedMapPlace != null -> selectedMapPlaceId = null
            uiState.isDrawingRoute -> onToggleDrawingRoute()
            isStatusMenuOpen -> isStatusMenuOpen = false
            activeBottomMenu != BottomMenuPanel.NONE -> activeBottomMenu = BottomMenuPanel.NONE
            uiState.hasSearchedPlaces -> onDismissSearchResults()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Mapa OpenStreetMap (osmdroid) ocupando toda la pantalla
        OsmMapView(
            targetPoint = uiState.targetPoint,
            routePoints = if (showRouteOverlay) uiState.routePoints else emptyList(),
            pointA = if (showRouteOverlay) uiState.pointA else null,
            pointB = if (showRouteOverlay) uiState.pointB else null,
            coverageCenter = if (showCoverageOverlay) uiState.coverageCenter else null,
            coverageRadiusMeters = if (showCoverageOverlay) uiState.selectedCoverageRadius.meters else 0,
            zoomLevel = uiState.zoomLevel,
            recenterNonce = uiState.recenterNonce,
            isSimulating = uiState.isSimulating,
            isDrawingRoute = uiState.isDrawingRoute && uiState.controlMode == ControlTabMode.ROAD_ROUTE,
            savedPlaces = uiState.savedPlaces,
            selectedSavedPlaceId = selectedMapPlace?.id,
            isOffline = uiState.isOffline,
            onSavedPlaceMarkerClicked = { place ->
                focusManager.clearFocus()
                isStatusMenuOpen = false
                activeBottomMenu = BottomMenuPanel.NONE
                selectedMapPlaceId = place.id
            },
            onPinMoved = onPinMoved,
            onDrawStrokeStart = onDrawStrokeStart,
            onDrawStrokeMove = onDrawStrokeMove,
            onDrawStrokeEnd = onDrawStrokeEnd,
            onZoomChanged = onZoomChangedFromMap,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Barra superior compacta (solo buscador + chip desplegable de estado/modo)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopCompactSearchAndModeBar(
                query = uiState.placeQuery,
                isSearching = uiState.isSearchingPlaces,
                chipLabel = statusChipLabel,
                statusDotColor = statusDotColor,
                isStatusMenuOpen = isStatusMenuOpen,
                onQueryChanged = onPlaceQueryChanged,
                onSearchClicked = {
                    focusManager.clearFocus()
                    isStatusMenuOpen = false
                    activeBottomMenu = BottomMenuPanel.NONE
                    onSearchPlacesClicked()
                },
                onToggleStatusMenu = {
                    focusManager.clearFocus()
                    val nextOpen = !isStatusMenuOpen
                    isStatusMenuOpen = nextOpen
                    if (nextOpen) {
                        activeBottomMenu = BottomMenuPanel.NONE
                        onDismissSearchResults()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(visible = uiState.isOffline) {
                OfflineFixedGpsPill(isSimulating = uiState.isSimulating)
            }

            AnimatedVisibility(visible = isStatusMenuOpen) {
                StatusAndModePopoverCard(
                    uiState = uiState,
                    userEmail = userEmail,
                    isAdmin = isAdmin,
                    subscriptionExpiry = subscriptionExpiry,
                    onEngineModeSelected = onEngineModeSelected,
                    onVerifyRootClicked = onVerifyRootClicked,
                    onOpenDeveloperOptionsClicked = onOpenDeveloperOptionsClicked,
                    onRefreshXposedClicked = onRefreshXposedClicked,
                    onOpenAdminPanel = onOpenAdminPanel,
                    onSignOutClicked = onSignOutClicked,
                    onDismiss = { isStatusMenuOpen = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(visible = uiState.hasSearchedPlaces || uiState.isSearchingPlaces) {
                PlaceSearchResultsCard(
                    isSearching = uiState.isSearchingPlaces,
                    results = uiState.searchResults,
                    errorMessage = uiState.searchError,
                    onSelectResult = { result, save ->
                        focusManager.clearFocus()
                        onSelectSearchResult(result, save)
                    },
                    onDismiss = onDismissSearchResults,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(visible = uiState.isDrawingRoute) {
                DrawingActiveBanner(
                    canUndo = uiState.canUndoDrawnRoute,
                    hasPoints = uiState.routePoints.isNotEmpty(),
                    onUndo = onUndoDrawnRoute,
                    onClear = onClearRoute,
                    onFinish = onToggleDrawingRoute,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3. Paneles desplegables inferiores (Puntos fijos / Ruta) + barra compacta Play/Stop
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            if (!uiState.isDrawingRoute && activeBottomMenu == BottomMenuPanel.NONE) {
                MapQuickControls(
                    onZoomInClicked = onZoomInClicked,
                    onZoomOutClicked = onZoomOutClicked,
                    onRecenterClicked = onRecenterClicked
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            AnimatedVisibility(visible = activeBottomMenu == BottomMenuPanel.FIXED_POINTS) {
                FixedPointsPanel(
                    uiState = uiState,
                    onQuickSaveNameChanged = onQuickSaveNameChanged,
                    onConfirmQuickSave = {
                        focusManager.clearFocus()
                        if (uiState.controlMode == ControlTabMode.ROAD_ROUTE) {
                            onControlModeChanged(ControlTabMode.FIXED_POINT)
                        }
                        onConfirmQuickSaveDialog()
                    },
                    onGoToSavedPlace = { place ->
                        focusManager.clearFocus()
                        activeBottomMenu = BottomMenuPanel.NONE
                        onGoToSavedPlace(place)
                    },
                    onStartRenamePlace = onStartRenamePlace,
                    onDeleteSavedPlace = onDeleteSavedPlace,
                    onOpenSavedPlacesSheet = onOpenSavedPlacesSheet,
                    onControlModeChanged = onControlModeChanged,
                    onCoverageRadiusSelected = onCoverageRadiusSelected,
                    onToggleManualCoordinates = onToggleManualCoordinates,
                    onLatInputChanged = onLatInputChanged,
                    onLngInputChanged = onLngInputChanged,
                    onApplyCoordinatesClicked = {
                        focusManager.clearFocus()
                        onApplyCoordinatesClicked()
                    },
                    onClose = { activeBottomMenu = BottomMenuPanel.NONE },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                )
            }

            AnimatedVisibility(visible = activeBottomMenu == BottomMenuPanel.ROUTE) {
                RoutePlannerPanel(
                    uiState = uiState,
                    onStartDrawingOnMap = {
                        focusManager.clearFocus()
                        if (!uiState.isDrawingRoute) {
                            onToggleDrawingRoute()
                        }
                        activeBottomMenu = BottomMenuPanel.NONE
                    },
                    onUndoDrawnRoute = onUndoDrawnRoute,
                    onClearRoute = onClearRoute,
                    onTraversalModeChanged = onTraversalModeChanged,
                    onSpeedChanged = onSpeedChanged,
                    onSetPointA = onSetPointA,
                    onSetPointB = onSetPointB,
                    onOpenSavedPlacesSheet = {
                        activeBottomMenu = BottomMenuPanel.NONE
                        onOpenSavedPlacesSheet()
                    },
                    onClose = {
                        activeBottomMenu = BottomMenuPanel.NONE
                        if (uiState.isDrawingRoute) {
                            onToggleDrawingRoute()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                )
            }

            BottomActionDock(
                uiState = uiState,
                activeMenu = activeBottomMenu,
                onToggleFixedPointsMenu = {
                    focusManager.clearFocus()
                    isStatusMenuOpen = false
                    if (uiState.isDrawingRoute) {
                        onToggleDrawingRoute()
                    }
                    if (activeBottomMenu == BottomMenuPanel.FIXED_POINTS) {
                        activeBottomMenu = BottomMenuPanel.NONE
                    } else {
                        if (uiState.routePoints.isEmpty() && uiState.controlMode == ControlTabMode.ROAD_ROUTE) {
                            onControlModeChanged(ControlTabMode.FIXED_POINT)
                        }
                        activeBottomMenu = BottomMenuPanel.FIXED_POINTS
                    }
                },
                onToggleRouteMenu = {
                    focusManager.clearFocus()
                    isStatusMenuOpen = false
                    if (activeBottomMenu == BottomMenuPanel.ROUTE) {
                        activeBottomMenu = BottomMenuPanel.NONE
                        if (uiState.isDrawingRoute) {
                            onToggleDrawingRoute()
                        }
                    } else {
                        onControlModeChanged(ControlTabMode.ROAD_ROUTE)
                        activeBottomMenu = BottomMenuPanel.ROUTE
                    }
                },
                onPlayClicked = {
                    focusManager.clearFocus()
                    isStatusMenuOpen = false
                    activeBottomMenu = BottomMenuPanel.NONE
                    onPlayClicked()
                },
                onStopClicked = {
                    focusManager.clearFocus()
                    onStopClicked()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4. BottomSheet y diálogos para gestión extendida de lugares guardados
        if (uiState.isSavedPlacesSheetOpen) {
            SavedPlacesBottomSheet(
                savedPlaces = uiState.savedPlaces,
                filterQuery = uiState.savedPlacesFilter,
                isSimulating = uiState.isSimulating,
                onFilterQueryChanged = onSavedPlacesFilterChanged,
                onSaveCurrentPinClicked = {
                    onCloseSavedPlacesSheet()
                    onOpenQuickSaveDialog()
                },
                onGoToPlace = onGoToSavedPlace,
                onUseAsOrigin = onUseSavedPlaceAsOrigin,
                onUseAsDestination = onUseSavedPlaceAsDestination,
                onRenamePlace = onStartRenamePlace,
                onDeletePlace = onDeleteSavedPlace,
                onDismiss = onCloseSavedPlacesSheet
            )
        }

        if (uiState.isQuickSaveDialogOpen) {
            QuickSavePlaceDialog(
                nameInput = uiState.quickSaveNameInput,
                onNameChanged = onQuickSaveNameChanged,
                onConfirm = onConfirmQuickSaveDialog,
                onDismiss = onDismissQuickSaveDialog
            )
        }

        if (selectedMapPlace != null) {
            SavedPlaceDetailBottomSheet(
                place = selectedMapPlace,
                isSimulating = uiState.isSimulating,
                onGoToPlace = {
                    onGoToSavedPlace(selectedMapPlace)
                    selectedMapPlaceId = null
                },
                onUseAsOrigin = {
                    onUseSavedPlaceAsOrigin(selectedMapPlace)
                    selectedMapPlaceId = null
                },
                onUseAsDestination = {
                    onUseSavedPlaceAsDestination(selectedMapPlace)
                    selectedMapPlaceId = null
                },
                onRenamePlace = {
                    onStartRenamePlace(selectedMapPlace)
                    selectedMapPlaceId = null
                },
                onDeletePlace = {
                    onDeleteSavedPlace(selectedMapPlace)
                    selectedMapPlaceId = null
                },
                onDismiss = { selectedMapPlaceId = null }
            )
        }

        val renameTarget = uiState.placeToRename
        if (renameTarget != null) {
            RenameSavedPlaceDialog(
                currentTitle = renameTarget.title,
                inputValue = uiState.renamePlaceInput,
                onInputChanged = onRenamePlaceInputChanged,
                onConfirm = onConfirmRenamePlace,
                onDismiss = onDismissRenameDialog
            )
        }
    }
}
