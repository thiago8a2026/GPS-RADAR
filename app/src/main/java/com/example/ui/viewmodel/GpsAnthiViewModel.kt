package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.model.SavedLocation
import com.example.data.repository.SavedPlacesRepository
import com.example.navigation.CoverageRadiusOption
import com.example.navigation.LatLngPoint
import com.example.navigation.OsmPlaceResult
import com.example.navigation.OsmPlaceSearchService
import com.example.navigation.OsrmRoutingService
import com.example.navigation.RouteTraversalMode
import com.example.navigation.SimulationEngine
import com.example.network.NetworkConnectivityMonitor
import com.example.root.RootDiagnostics
import com.example.root.RootManager
import com.example.service.GpsAlignmentHelper
import com.example.service.LocationSpooferService
import com.example.service.OfflineSpoofStateStore
import com.example.service.SpoofEngineMode
import com.example.service.SystemGpsAlignmentStatus
import com.example.xposed.XposedDiagnosticState
import com.example.xposed.XposedHookStatus
import com.example.xposed.XposedSpoofSnapshot
import com.example.xposed.XposedStateBridge
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class ControlTabMode {
    FIXED_POINT,
    COVERAGE_RADIUS,
    ROAD_ROUTE
}

data class GpsAnthiUiState(
    val controlMode: ControlTabMode = ControlTabMode.FIXED_POINT,
    val engineMode: SpoofEngineMode = SpoofEngineMode.LSPOSED_NO_SU,
    val rootDiagnostics: RootDiagnostics = RootDiagnostics(),
    val requiresMockAppSelection: Boolean = false,
    val targetPoint: LatLngPoint = LatLngPoint(7.0622, -73.0864),
    val activePlaceName: String? = null,
    val activePlaceSubtitle: String = "",
    val latInput: String = "7.0622",
    val lngInput: String = "-73.0864",
    val coordinateError: String? = null,
    val showManualCoordinates: Boolean = false,
    val placeQuery: String = "",
    val isSearchingPlaces: Boolean = false,
    val hasSearchedPlaces: Boolean = false,
    val searchResults: List<OsmPlaceResult> = emptyList(),
    val searchError: String? = null,
    val savedPlaces: List<SavedLocation> = emptyList(),
    val isSavedPlacesSheetOpen: Boolean = false,
    val savedPlacesFilter: String = "",
    val isQuickSaveDialogOpen: Boolean = false,
    val quickSaveNameInput: String = "",
    val placeToRename: SavedLocation? = null,
    val renamePlaceInput: String = "",
    val coverageCenter: LatLngPoint = LatLngPoint(7.0622, -73.0864),
    val selectedCoverageRadius: CoverageRadiusOption = CoverageRadiusOption.RADIUS_500M,
    val distanceFromCenterMeters: Double = 0.0,
    val currentAccuracyMeters: Float = 4.2f,
    val isGhostModeActive: Boolean = false,
    val pointA: LatLngPoint? = LatLngPoint(7.0622, -73.0864),
    val pointAName: String? = null,
    val pointB: LatLngPoint? = null,
    val pointBName: String? = null,
    val routePoints: List<LatLngPoint> = emptyList(),
    val routeDistanceMeters: Double = 0.0,
    val routeSourceLabel: String? = null,
    val isCalculatingRoute: Boolean = false,
    val isDrawingRoute: Boolean = false,
    val canUndoDrawnRoute: Boolean = false,
    val hasArrivedRouteDestination: Boolean = false,
    val traversalMode: RouteTraversalMode = RouteTraversalMode.ROUND_TRIP,
    val speedKmh: Float = 35f,
    val isSimulating: Boolean = false,
    val zoomLevel: Double = 16.0,
    val recenterNonce: Int = 0,
    val xposedStatus: XposedDiagnosticState = XposedDiagnosticState(
        isModuleActive = false,
        isWorldReadableSupported = false,
        frameworkLabel = "Modo Xposed / LSPosed (sin su)"
    ),
    val gpsAlignment: SystemGpsAlignmentStatus? = null,
    val isOffline: Boolean = false,
    val feedbackMessage: String? = null
) {
    val activeEngineLabel: String
        get() = when (engineMode) {
            SpoofEngineMode.LSPOSED_NO_SU -> when {
                !isSimulating && xposedStatus.isModuleActive ->
                    "Motor: LSPosed Fantasma listo (sin su)"
                !isSimulating ->
                    "Motor: Puente Xposed / LSPosed (sin su)"
                isGhostModeActive ->
                    "Servicio: Activo (LSPosed Fantasma)"
                else ->
                    "Servicio: Activo (Puente Xposed sin su)"
            }

            SpoofEngineMode.ROOT_SU -> if (isSimulating) {
                "Servicio: Activo (Modo Root su)"
            } else {
                "Motor: Root (su) • ${rootDiagnostics.message}"
            }

            SpoofEngineMode.STANDARD_MOCK -> if (isSimulating) {
                "Servicio: Activo (Sin Root • Mock estándar)"
            } else {
                "Motor: Sin Root (Ubicación simulada estándar)"
            }
        }

    val spoofStatusText: String
        get() = if (isSimulating) {
            when (controlMode) {
                ControlTabMode.COVERAGE_RADIUS -> {
                    val placeTag = activePlaceName?.let { " • $it" }.orEmpty()
                    "Radio ${selectedCoverageRadius.label}$placeTag (${distanceFromCenterMeters.toInt()}/${selectedCoverageRadius.meters} m • ±${
                        String.format(Locale.US, "%.1f", currentAccuracyMeters)
                    } m)"
                }

                ControlTabMode.ROAD_ROUTE -> if (hasArrivedRouteDestination) {
                    "Destino alcanzado (Solo ida)"
                } else {
                    "Ruta (${speedKmh.toInt()} km/h • ${traversalMode.label})"
                }

                ControlTabMode.FIXED_POINT ->
                    "Simulando • ${activePlaceName ?: "Pin activo en el mapa"}"
            }
        } else {
            if (controlMode == ControlTabMode.COVERAGE_RADIUS) {
                val placeTag = activePlaceName?.let { " • $it" }.orEmpty()
                "Inactivo • Radio listo: ${selectedCoverageRadius.label}$placeTag"
            } else {
                "Estado: Inactivo • ${activePlaceName ?: "Busca un lugar o mueve el pin"}"
            }
        }
}

class GpsAnthiViewModel(application: Application) : AndroidViewModel(application) {

    private val savedPlacesRepository = SavedPlacesRepository(
        AppDatabase.getInstance(application).locationDao()
    )

    private val _uiState = MutableStateFlow(
        GpsAnthiUiState(engineMode = SpoofEngineMode.loadSaved(application))
    )
    val uiState: StateFlow<GpsAnthiUiState> = _uiState.asStateFlow()

    private val drawnStrokeStartIndices = ArrayDeque<Int>()
    private var searchJob: Job? = null

    init {
        restoreLastBridgeCoordinatesIfAvailable()

        viewModelScope.launch {
            savedPlacesRepository.savedPlaces.collect { places ->
                _uiState.update { it.copy(savedPlaces = places) }
            }
        }

        viewModelScope.launch {
            NetworkConnectivityMonitor.observeIsOnline(getApplication()).collect { isOnline ->
                _uiState.update { it.copy(isOffline = !isOnline) }
            }
        }

        viewModelScope.launch {
            LocationSpooferService.serviceState.collect { serviceState ->
                _uiState.update { current ->
                    val persistedActive = OfflineSpoofStateStore.isMockingActive(getApplication())
                    val effectiveRunning = serviceState.isRunning || persistedActive
                    val isMovingSession = serviceState.isRunning &&
                        (serviceState.isRouteActive || serviceState.isCoverageRadiusActive || serviceState.hasArrivedRouteDestination)
                    val syncedTarget = if (isMovingSession) {
                        serviceState.activePoint
                    } else {
                        current.targetPoint
                    }
                    current.copy(
                        isSimulating = effectiveRunning,
                        isGhostModeActive = if (serviceState.isRunning) {
                            serviceState.isGhostModeActive
                        } else {
                            current.isGhostModeActive
                        },
                        requiresMockAppSelection = serviceState.requiresMockAppSelection,
                        hasArrivedRouteDestination = serviceState.hasArrivedRouteDestination,
                        targetPoint = syncedTarget,
                        coverageCenter = serviceState.coverageCenter ?: current.coverageCenter,
                        distanceFromCenterMeters = serviceState.distanceFromCenterMeters,
                        currentAccuracyMeters = serviceState.currentAccuracyMeters,
                        latInput = if (isMovingSession && current.controlMode != ControlTabMode.COVERAGE_RADIUS) {
                            "%.6f".format(Locale.US, syncedTarget.latitude)
                        } else {
                            current.latInput
                        },
                        lngInput = if (isMovingSession && current.controlMode != ControlTabMode.COVERAGE_RADIUS) {
                            "%.6f".format(Locale.US, syncedTarget.longitude)
                        } else {
                            current.lngInput
                        },
                        feedbackMessage = serviceState.lastError ?: current.feedbackMessage
                    )
                }
            }
        }

        viewModelScope.launch {
            RootManager.rootState.collect { diag ->
                _uiState.update { it.copy(rootDiagnostics = diag) }
            }
        }

        refreshXposedStatus()
    }

    private fun restoreLastBridgeCoordinatesIfAvailable() {
        val app = getApplication<Application>()
        val persisted = OfflineSpoofStateStore.loadState(app)
        val snapshot = XposedStateBridge.readLocalState(app)

        val restored = when {
            persisted != null -> LatLngPoint(persisted.lastLat, persisted.lastLng)
            snapshot != null -> LatLngPoint(snapshot.latitude, snapshot.longitude)
            else -> return
        }

        val shouldBeActive = persisted?.isMockingActive == true || snapshot?.isActive == true
        val restoredMode = persisted?.engineMode ?: _uiState.value.engineMode
        _uiState.update {
            it.copy(
                engineMode = restoredMode,
                targetPoint = restored,
                coverageCenter = restored,
                pointA = restored,
                latInput = "%.6f".format(Locale.US, restored.latitude),
                lngInput = "%.6f".format(Locale.US, restored.longitude),
                isSimulating = shouldBeActive || it.isSimulating,
                isOffline = !NetworkConnectivityMonitor.isOnlineNow(app),
                recenterNonce = it.recenterNonce + 1
            )
        }

        if (persisted?.isMockingActive == true &&
            persisted.isActivated &&
            !LocationSpooferService.serviceState.value.isRunning
        ) {
            LocationSpooferService.resumeIfPersistedActive(app)
        }
    }

    fun resumePersistedSpoofingIfNeeded() {
        val app = getApplication<Application>()
        val persisted = OfflineSpoofStateStore.loadState(app) ?: return
        if (persisted.isMockingActive && !LocationSpooferService.serviceState.value.isRunning) {
            LocationSpooferService.resumeIfPersistedActive(app)
        }
    }

    fun refreshXposedStatus() {
        viewModelScope.launch {
            val status = GpsAlignmentHelper.inspectAlignment(getApplication())
            val xposed = XposedHookStatus.inspect(getApplication())
            _uiState.update { it.copy(gpsAlignment = status, xposedStatus = xposed) }
        }
    }

    // --- Búsqueda y lugares guardados por nombre ---

    fun onPlaceQueryChanged(query: String) {
        _uiState.update { current ->
            current.copy(
                placeQuery = query,
                searchError = null,
                hasSearchedPlaces = if (query.isBlank()) false else current.hasSearchedPlaces,
                searchResults = if (query.isBlank()) emptyList() else current.searchResults,
                feedbackMessage = null
            )
        }
    }

    fun onSearchPlacesClicked() {
        val query = _uiState.value.placeQuery.trim()
        if (query.length < 2) {
            _uiState.update {
                it.copy(
                    searchError = "Escribe el nombre de un lugar (ej. Parque San Pío).",
                    hasSearchedPlaces = true,
                    searchResults = emptyList()
                )
            }
            return
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSearchingPlaces = true,
                    hasSearchedPlaces = true,
                    searchError = null,
                    feedbackMessage = null
                )
            }
            val response = OsmPlaceSearchService.searchPlaces(getApplication(), query)
            _uiState.update {
                it.copy(
                    isSearchingPlaces = false,
                    searchResults = response.results,
                    searchError = response.errorMessage
                )
            }
        }
    }

    fun onDismissSearchResults() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchingPlaces = false,
                hasSearchedPlaces = false,
                searchResults = emptyList(),
                searchError = null
            )
        }
    }

    fun onSelectSearchResult(result: OsmPlaceResult, alsoSave: Boolean = false) {
        val state = _uiState.value
        val canMoveCenter = !(state.isSimulating && state.controlMode == ControlTabMode.COVERAGE_RADIUS)

        if (!canMoveCenter) {
            _uiState.update {
                it.copy(
                    hasSearchedPlaces = false,
                    searchResults = emptyList(),
                    feedbackMessage = "Detén el modo Radio para reubicar el punto central."
                )
            }
            return
        }

        moveActivePinToPlace(
            point = result.point,
            placeName = result.title,
            subtitle = result.subtitle,
            updateQuery = true
        )

        if (alsoSave) {
            viewModelScope.launch {
                savedPlacesRepository.savePlace(
                    name = result.title,
                    point = result.point,
                    subtitle = result.subtitle
                )
                _uiState.update {
                    it.copy(feedbackMessage = "Pin ubicado y guardado como \"${result.title}\".")
                }
            }
        } else {
            _uiState.update {
                it.copy(feedbackMessage = "Pin movido a \"${result.title}\".")
            }
        }
    }

    fun onQuickSavePlaceClicked() {
        val state = _uiState.value
        val typedName = state.placeQuery.trim()
        if (typedName.isNotEmpty()) {
            saveCurrentPinWithName(typedName, state.activePlaceSubtitle)
        } else {
            _uiState.update {
                it.copy(
                    isQuickSaveDialogOpen = true,
                    quickSaveNameInput = state.activePlaceName.orEmpty(),
                    feedbackMessage = null
                )
            }
        }
    }

    fun onOpenQuickSaveDialog() {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                isQuickSaveDialogOpen = true,
                quickSaveNameInput = state.placeQuery.trim().ifEmpty { state.activePlaceName.orEmpty() }
            )
        }
    }

    fun onQuickSaveNameInputChanged(value: String) {
        _uiState.update { it.copy(quickSaveNameInput = value) }
    }

    fun onConfirmQuickSaveDialog() {
        val name = _uiState.value.quickSaveNameInput.trim()
        if (name.isEmpty()) return
        saveCurrentPinWithName(name, _uiState.value.activePlaceSubtitle)
    }

    fun onDismissQuickSaveDialog() {
        _uiState.update { it.copy(isQuickSaveDialogOpen = false) }
    }

    private fun saveCurrentPinWithName(name: String, subtitle: String) {
        val state = _uiState.value
        val pointToSave = if (state.controlMode == ControlTabMode.COVERAGE_RADIUS) {
            state.coverageCenter
        } else {
            state.targetPoint
        }
        viewModelScope.launch {
            savedPlacesRepository.savePlace(
                name = name,
                point = pointToSave,
                subtitle = subtitle
            )
            _uiState.update {
                it.copy(
                    activePlaceName = name,
                    isQuickSaveDialogOpen = false,
                    quickSaveNameInput = "",
                    hasSearchedPlaces = false,
                    searchResults = emptyList(),
                    feedbackMessage = "Guardado como \"$name\"."
                )
            }
        }
    }

    fun onOpenSavedPlacesSheet() {
        _uiState.update {
            it.copy(
                isSavedPlacesSheetOpen = true,
                hasSearchedPlaces = false,
                searchResults = emptyList()
            )
        }
    }

    fun onCloseSavedPlacesSheet() {
        _uiState.update {
            it.copy(
                isSavedPlacesSheetOpen = false,
                savedPlacesFilter = ""
            )
        }
    }

    fun onSavedPlacesFilterChanged(query: String) {
        _uiState.update { it.copy(savedPlacesFilter = query) }
    }

    fun onGoToSavedPlace(place: SavedLocation) {
        val state = _uiState.value
        if (state.isSimulating && state.controlMode == ControlTabMode.COVERAGE_RADIUS) {
            _uiState.update {
                it.copy(
                    isSavedPlacesSheetOpen = false,
                    feedbackMessage = "Detén el modo Radio para ir a \"${place.title}\"."
                )
            }
            return
        }

        val point = LatLngPoint(place.latitude, place.longitude)
        if (state.controlMode == ControlTabMode.ROAD_ROUTE) {
            _uiState.update { it.copy(controlMode = ControlTabMode.FIXED_POINT) }
        }
        moveActivePinToPlace(
            point = point,
            placeName = place.title,
            subtitle = place.address,
            updateQuery = false
        )
        _uiState.update {
            it.copy(
                isSavedPlacesSheetOpen = false,
                feedbackMessage = "Pin fijado en \"${place.title}\"."
            )
        }
    }

    fun onUseSavedPlaceAsOrigin(place: SavedLocation) {
        val state = _uiState.value
        if (state.isSimulating) {
            _uiState.update {
                it.copy(
                    isSavedPlacesSheetOpen = false,
                    feedbackMessage = "Detén la simulación antes de cambiar el origen (A)."
                )
            }
            return
        }

        val point = LatLngPoint(place.latitude, place.longitude)
        drawnStrokeStartIndices.clear()
        val hasB = state.pointB != null

        _uiState.update {
            it.copy(
                controlMode = ControlTabMode.ROAD_ROUTE,
                isDrawingRoute = false,
                isSavedPlacesSheetOpen = false,
                pointA = point,
                pointAName = place.title,
                targetPoint = point,
                activePlaceName = place.title,
                activePlaceSubtitle = place.address,
                latInput = "%.6f".format(Locale.US, point.latitude),
                lngInput = "%.6f".format(Locale.US, point.longitude),
                routePoints = if (hasB) it.routePoints else emptyList(),
                routeDistanceMeters = if (hasB) it.routeDistanceMeters else 0.0,
                routeSourceLabel = if (hasB) it.routeSourceLabel else null,
                canUndoDrawnRoute = false,
                recenterNonce = it.recenterNonce + 1,
                zoomLevel = maxOf(it.zoomLevel, 15.5),
                feedbackMessage = if (!hasB) {
                    "Origen (A): \"${place.title}\". Ahora elige un destino (B)."
                } else {
                    null
                }
            )
        }

        if (hasB) {
            onCalculateRoadRoute()
        }
    }

    fun onUseSavedPlaceAsDestination(place: SavedLocation) {
        val state = _uiState.value
        if (state.isSimulating) {
            _uiState.update {
                it.copy(
                    isSavedPlacesSheetOpen = false,
                    feedbackMessage = "Detén la simulación antes de cambiar el destino (B)."
                )
            }
            return
        }

        val point = LatLngPoint(place.latitude, place.longitude)
        drawnStrokeStartIndices.clear()
        val existingA = state.pointA ?: state.targetPoint

        _uiState.update {
            it.copy(
                controlMode = ControlTabMode.ROAD_ROUTE,
                isDrawingRoute = false,
                isSavedPlacesSheetOpen = false,
                pointA = existingA,
                pointAName = it.pointAName ?: it.activePlaceName ?: "Pin actual",
                pointB = point,
                pointBName = place.title,
                canUndoDrawnRoute = false,
                recenterNonce = it.recenterNonce + 1,
                feedbackMessage = null
            )
        }
        onCalculateRoadRoute()
    }

    fun onStartRenamePlace(place: SavedLocation) {
        _uiState.update {
            it.copy(
                placeToRename = place,
                renamePlaceInput = place.title
            )
        }
    }

    fun onRenamePlaceInputChanged(value: String) {
        _uiState.update { it.copy(renamePlaceInput = value) }
    }

    fun onConfirmRenamePlace() {
        val target = _uiState.value.placeToRename ?: return
        val newTitle = _uiState.value.renamePlaceInput.trim()
        if (newTitle.isEmpty()) return

        viewModelScope.launch {
            savedPlacesRepository.renamePlace(target.id, newTitle)
            _uiState.update { current ->
                current.copy(
                    placeToRename = null,
                    renamePlaceInput = "",
                    activePlaceName = if (current.activePlaceName == target.title) {
                        newTitle
                    } else {
                        current.activePlaceName
                    },
                    pointAName = if (current.pointAName == target.title) newTitle else current.pointAName,
                    pointBName = if (current.pointBName == target.title) newTitle else current.pointBName,
                    feedbackMessage = "Lugar renombrado a \"$newTitle\"."
                )
            }
        }
    }

    fun onDismissRenameDialog() {
        _uiState.update {
            it.copy(
                placeToRename = null,
                renamePlaceInput = ""
            )
        }
    }

    fun onDeleteSavedPlace(place: SavedLocation) {
        viewModelScope.launch {
            savedPlacesRepository.deletePlace(place)
            _uiState.update {
                it.copy(feedbackMessage = "Eliminado de guardados: \"${place.title}\".")
            }
        }
    }

    fun onToggleManualCoordinates() {
        _uiState.update { it.copy(showManualCoordinates = !it.showManualCoordinates) }
    }

    private fun moveActivePinToPlace(
        point: LatLngPoint,
        placeName: String,
        subtitle: String,
        updateQuery: Boolean
    ) {
        val clampedLat = point.latitude.coerceIn(-90.0, 90.0)
        val clampedLng = point.longitude.coerceIn(-180.0, 180.0)
        val clampedPoint = LatLngPoint(clampedLat, clampedLng)
        val state = _uiState.value

        _uiState.update { current ->
            current.copy(
                targetPoint = clampedPoint,
                coverageCenter = if (current.controlMode == ControlTabMode.COVERAGE_RADIUS || !current.isSimulating) {
                    clampedPoint
                } else {
                    current.coverageCenter
                },
                activePlaceName = placeName,
                activePlaceSubtitle = subtitle,
                placeQuery = if (updateQuery) placeName else current.placeQuery,
                latInput = "%.6f".format(Locale.US, clampedLat),
                lngInput = "%.6f".format(Locale.US, clampedLng),
                coordinateError = null,
                hasSearchedPlaces = false,
                searchResults = emptyList(),
                searchError = null,
                zoomLevel = if (current.controlMode == ControlTabMode.COVERAGE_RADIUS) {
                    recommendedZoomForRadius(current.selectedCoverageRadius)
                } else {
                    maxOf(current.zoomLevel, 16.0)
                },
                recenterNonce = current.recenterNonce + 1
            )
        }

        OfflineSpoofStateStore.saveSelectedPoint(
            context = getApplication(),
            latitude = clampedLat,
            longitude = clampedLng,
            altitude = DEFAULT_ALTITUDE_METERS,
            engineMode = state.engineMode
        )

        if (state.isSimulating && state.controlMode == ControlTabMode.FIXED_POINT) {
            pushLivePointUpdate(clampedLat, clampedLng, state)
        }
    }

    private fun pushLivePointUpdate(lat: Double, lng: Double, state: GpsAnthiUiState) {
        val context = getApplication<Application>()
        OfflineSpoofStateStore.saveActiveState(
            context = context,
            latitude = lat,
            longitude = lng,
            altitude = DEFAULT_ALTITUDE_METERS,
            bearing = 0f,
            speed = 0f,
            isMockingActive = true,
            engineMode = state.engineMode,
            activeMode = OfflineSpoofStateStore.MODE_FIXED,
            jitterEnabled = true,
            immediate = true
        )
        if (state.engineMode != SpoofEngineMode.STANDARD_MOCK) {
            XposedStateBridge.writeState(
                context = context,
                snapshot = XposedSpoofSnapshot(
                    isActive = true,
                    latitude = lat,
                    longitude = lng,
                    altitude = DEFAULT_ALTITUDE_METERS,
                    bearing = 0f,
                    speedMps = 0f,
                    accuracy = state.currentAccuracyMeters,
                    jitterEnabled = true
                )
            )
        }
        context.startService(
            LocationSpooferService.createUpdateIntent(context, lat, lng)
        )
    }

    // --- Motores y modos de simulación ---

    fun onEngineModeSelected(mode: SpoofEngineMode) {
        val context = getApplication<Application>()
        SpoofEngineMode.save(context, mode)

        if (_uiState.value.isSimulating) {
            onStopClicked()
        }

        when (mode) {
            SpoofEngineMode.LSPOSED_NO_SU -> {
                RootManager.resetToStandby("LSPosed sin su")
                _uiState.update {
                    it.copy(
                        engineMode = mode,
                        requiresMockAppSelection = false,
                        feedbackMessage = "Modo LSPosed / Xposed activo (no requiere permiso su)."
                    )
                }
            }

            SpoofEngineMode.ROOT_SU -> {
                _uiState.update {
                    it.copy(
                        engineMode = mode,
                        requiresMockAppSelection = false,
                        feedbackMessage = "Verificando permiso Root (su)…"
                    )
                }
                onVerifyRootClicked()
            }

            SpoofEngineMode.STANDARD_MOCK -> {
                RootManager.resetToStandby("Sin Root estándar")
                _uiState.update {
                    it.copy(
                        engineMode = mode,
                        requiresMockAppSelection = false,
                        feedbackMessage = "Modo Sin Root activo. Elige GPS ANTHI como app de ubicación simulada si aún no lo haces."
                    )
                }
            }
        }
    }

    fun onVerifyRootClicked() {
        if (_uiState.value.engineMode != SpoofEngineMode.ROOT_SU) return
        viewModelScope.launch {
            val diag = RootManager.verifyRootAccess(forceRefresh = true)
            _uiState.update {
                it.copy(
                    rootDiagnostics = diag,
                    feedbackMessage = diag.message
                )
            }
        }
    }

    fun onOpenDeveloperOptionsClicked() {
        val opened = SpoofEngineMode.openDeveloperOptions(getApplication())
        if (!opened) {
            _uiState.update {
                it.copy(feedbackMessage = "Abre Ajustes > Sistema > Opciones de desarrollador manualmente.")
            }
        }
    }

    fun onControlModeChanged(mode: ControlTabMode) {
        _uiState.update { current ->
            val updatedCenter = if (!current.isSimulating && mode == ControlTabMode.COVERAGE_RADIUS) {
                current.targetPoint
            } else {
                current.coverageCenter
            }
            val suggestedZoom = if (mode == ControlTabMode.COVERAGE_RADIUS && current.zoomLevel > 15.5) {
                recommendedZoomForRadius(current.selectedCoverageRadius)
            } else {
                current.zoomLevel
            }
            current.copy(
                controlMode = mode,
                coverageCenter = updatedCenter,
                zoomLevel = suggestedZoom,
                isDrawingRoute = if (mode == ControlTabMode.ROAD_ROUTE) current.isDrawingRoute else false,
                feedbackMessage = null
            )
        }
    }

    fun onCoverageRadiusSelected(option: CoverageRadiusOption) {
        val wasRunningRadius = _uiState.value.isSimulating &&
            _uiState.value.controlMode == ControlTabMode.COVERAGE_RADIUS

        _uiState.update {
            it.copy(
                selectedCoverageRadius = option,
                zoomLevel = recommendedZoomForRadius(option),
                recenterNonce = it.recenterNonce + 1,
                feedbackMessage = null
            )
        }

        if (wasRunningRadius) {
            LocationSpooferService.updateCoverageRadius(getApplication(), option)
        }
    }

    private fun recommendedZoomForRadius(option: CoverageRadiusOption): Double = when (option) {
        CoverageRadiusOption.RADIUS_500M -> 15.2
        CoverageRadiusOption.RADIUS_800M -> 14.5
        CoverageRadiusOption.RADIUS_1200M -> 13.9
    }

    fun onLatInputChanged(value: String) {
        _uiState.update {
            it.copy(
                latInput = value,
                coordinateError = null,
                feedbackMessage = null
            )
        }
    }

    fun onLngInputChanged(value: String) {
        _uiState.update {
            it.copy(
                lngInput = value,
                coordinateError = null,
                feedbackMessage = null
            )
        }
    }

    fun onMapPinSelected(point: LatLngPoint, centerMap: Boolean = false) {
        if (_uiState.value.isDrawingRoute) return

        val clampedLat = point.latitude.coerceIn(-90.0, 90.0)
        val clampedLng = point.longitude.coerceIn(-180.0, 180.0)
        val newPoint = LatLngPoint(clampedLat, clampedLng)
        val state = _uiState.value

        if (state.isSimulating && state.controlMode == ControlTabMode.COVERAGE_RADIUS) {
            _uiState.update {
                it.copy(feedbackMessage = "Detén el modo Radio para reubicar el punto central.")
            }
            return
        }

        _uiState.update {
            it.copy(
                targetPoint = newPoint,
                coverageCenter = if (it.controlMode == ControlTabMode.COVERAGE_RADIUS) newPoint else it.coverageCenter,
                activePlaceName = null,
                activePlaceSubtitle = "",
                latInput = "%.6f".format(Locale.US, clampedLat),
                lngInput = "%.6f".format(Locale.US, clampedLng),
                coordinateError = null,
                hasSearchedPlaces = false,
                searchResults = emptyList(),
                recenterNonce = if (centerMap) it.recenterNonce + 1 else it.recenterNonce,
                feedbackMessage = null
            )
        }

        OfflineSpoofStateStore.saveSelectedPoint(
            context = getApplication(),
            latitude = clampedLat,
            longitude = clampedLng,
            altitude = DEFAULT_ALTITUDE_METERS,
            engineMode = state.engineMode
        )

        if (state.isSimulating && state.controlMode == ControlTabMode.FIXED_POINT) {
            pushLivePointUpdate(clampedLat, clampedLng, state)
        }
    }

    fun onApplyCoordinatesClicked(): Boolean {
        val state = _uiState.value
        val parsedLat = state.latInput.trim().replace(',', '.').toDoubleOrNull()
        val parsedLng = state.lngInput.trim().replace(',', '.').toDoubleOrNull()

        if (parsedLat == null || parsedLat !in -90.0..90.0) {
            _uiState.update {
                it.copy(coordinateError = "Latitud inválida (rango permitido: -90 a 90)")
            }
            return false
        }
        if (parsedLng == null || parsedLng !in -180.0..180.0) {
            _uiState.update {
                it.copy(coordinateError = "Longitud inválida (rango permitido: -180 a 180)")
            }
            return false
        }

        val updatedPoint = LatLngPoint(parsedLat, parsedLng)
        val wasSimulating = _uiState.value.isSimulating
        val coordsChangedSignificantly = kotlin.math.abs(updatedPoint.latitude - state.targetPoint.latitude) > 0.0001 ||
            kotlin.math.abs(updatedPoint.longitude - state.targetPoint.longitude) > 0.0001

        _uiState.update {
            it.copy(
                targetPoint = if (wasSimulating && it.controlMode == ControlTabMode.COVERAGE_RADIUS) {
                    it.targetPoint
                } else {
                    updatedPoint
                },
                coverageCenter = if (it.controlMode == ControlTabMode.COVERAGE_RADIUS) {
                    updatedPoint
                } else {
                    it.coverageCenter
                },
                activePlaceName = if (coordsChangedSignificantly) null else it.activePlaceName,
                latInput = "%.6f".format(Locale.US, parsedLat),
                lngInput = "%.6f".format(Locale.US, parsedLng),
                coordinateError = null,
                recenterNonce = it.recenterNonce + 1,
                feedbackMessage = null
            )
        }

        OfflineSpoofStateStore.saveSelectedPoint(
            context = getApplication(),
            latitude = parsedLat,
            longitude = parsedLng,
            altitude = DEFAULT_ALTITUDE_METERS,
            engineMode = state.engineMode
        )

        if (wasSimulating && state.controlMode == ControlTabMode.FIXED_POINT) {
            pushLivePointUpdate(parsedLat, parsedLng, state)
        } else if (wasSimulating && state.controlMode == ControlTabMode.COVERAGE_RADIUS) {
            LocationSpooferService.startCoverageRadius(
                context = getApplication(),
                center = updatedPoint,
                radiusOption = state.selectedCoverageRadius,
                engineMode = state.engineMode
            )
        }
        return true
    }

    // --- Dibujo libre con el dedo en Ruta ---

    fun onToggleDrawingRoute() {
        val current = _uiState.value
        if (current.isSimulating) return
        val nextDrawing = !current.isDrawingRoute
        _uiState.update {
            it.copy(
                controlMode = ControlTabMode.ROAD_ROUTE,
                isDrawingRoute = nextDrawing,
                feedbackMessage = if (nextDrawing) {
                    "Modo dibujo activo: desliza tu dedo sobre el mapa para trazar la ruta."
                } else {
                    null
                }
            )
        }
    }

    fun onDrawStrokeStart(point: LatLngPoint) {
        val current = _uiState.value
        if (!current.isDrawingRoute || current.isSimulating) return

        val clamped = LatLngPoint(
            point.latitude.coerceIn(-90.0, 90.0),
            point.longitude.coerceIn(-180.0, 180.0)
        )
        drawnStrokeStartIndices.addLast(current.routePoints.size)
        val updated = if (current.routePoints.isEmpty()) {
            listOf(clamped)
        } else {
            SimulationEngine.appendDrawnPointIfSignificant(
                points = current.routePoints,
                candidate = clamped,
                minDistanceMeters = DRAW_MIN_VERTEX_DISTANCE_METERS
            )
        }
        val dist = SimulationEngine.calculateTotalDistanceMeters(updated)
        _uiState.update {
            it.copy(
                routePoints = updated,
                pointA = updated.firstOrNull(),
                pointAName = "Inicio trazado",
                pointB = updated.lastOrNull(),
                pointBName = "Fin trazado",
                routeDistanceMeters = dist,
                routeSourceLabel = "Ruta dibujada a mano",
                canUndoDrawnRoute = updated.isNotEmpty(),
                hasArrivedRouteDestination = false,
                feedbackMessage = null
            )
        }
    }

    fun onDrawStrokeMove(point: LatLngPoint) {
        val current = _uiState.value
        if (!current.isDrawingRoute || current.isSimulating) return

        val clamped = LatLngPoint(
            point.latitude.coerceIn(-90.0, 90.0),
            point.longitude.coerceIn(-180.0, 180.0)
        )
        val updated = SimulationEngine.appendDrawnPointIfSignificant(
            points = current.routePoints,
            candidate = clamped,
            minDistanceMeters = DRAW_MIN_VERTEX_DISTANCE_METERS
        )
        if (updated.size != current.routePoints.size) {
            val dist = SimulationEngine.calculateTotalDistanceMeters(updated)
            _uiState.update {
                it.copy(
                    routePoints = updated,
                    pointA = updated.firstOrNull(),
                    pointB = updated.lastOrNull(),
                    routeDistanceMeters = dist,
                    routeSourceLabel = "Ruta dibujada a mano",
                    canUndoDrawnRoute = updated.isNotEmpty()
                )
            }
        }
    }

    fun onDrawStrokeEnd() {
        val current = _uiState.value
        if (!current.isDrawingRoute) return
        val dist = SimulationEngine.calculateTotalDistanceMeters(current.routePoints)
        _uiState.update {
            it.copy(
                routeDistanceMeters = dist,
                pointA = current.routePoints.firstOrNull(),
                pointB = current.routePoints.lastOrNull(),
                canUndoDrawnRoute = current.routePoints.isNotEmpty()
            )
        }
    }

    fun onUndoDrawnRoute() {
        val current = _uiState.value
        if (current.isSimulating || current.routePoints.isEmpty()) return

        val targetCount = if (drawnStrokeStartIndices.isNotEmpty()) {
            drawnStrokeStartIndices.removeLast().coerceIn(0, current.routePoints.size)
        } else {
            (current.routePoints.size - 8).coerceAtLeast(0)
        }

        val updated = current.routePoints.take(targetCount)
        val dist = SimulationEngine.calculateTotalDistanceMeters(updated)
        _uiState.update {
            it.copy(
                routePoints = updated,
                pointA = updated.firstOrNull() ?: it.targetPoint,
                pointB = if (updated.size >= 2) updated.lastOrNull() else null,
                routeDistanceMeters = dist,
                routeSourceLabel = if (updated.size >= 2) "Ruta dibujada a mano" else null,
                canUndoDrawnRoute = updated.isNotEmpty(),
                feedbackMessage = if (updated.isEmpty()) "Trazo deshecho." else null
            )
        }
    }

    fun onSetPointAFromPin() {
        val currentState = _uiState.value
        val current = currentState.targetPoint
        drawnStrokeStartIndices.clear()
        _uiState.update {
            it.copy(
                isDrawingRoute = false,
                pointA = current,
                pointAName = currentState.activePlaceName ?: "Pin en mapa",
                routePoints = emptyList(),
                routeDistanceMeters = 0.0,
                routeSourceLabel = null,
                canUndoDrawnRoute = false,
                feedbackMessage = "Origen (A) fijado. Busca otro lugar o mueve el pin para elegir el Destino (B)."
            )
        }
    }

    fun onSetPointBFromPin() {
        val currentState = _uiState.value
        val current = currentState.targetPoint
        drawnStrokeStartIndices.clear()
        _uiState.update {
            it.copy(
                isDrawingRoute = false,
                pointB = current,
                pointBName = currentState.activePlaceName ?: "Pin en mapa",
                canUndoDrawnRoute = false,
                feedbackMessage = null
            )
        }
        onCalculateRoadRoute()
    }

    fun onCalculateRoadRoute() {
        val pointA = _uiState.value.pointA
        val pointB = _uiState.value.pointB
        if (pointA == null || pointB == null) {
            _uiState.update {
                it.copy(feedbackMessage = "Fija Origen (A) y Destino (B) o elige lugares guardados.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCalculatingRoute = true,
                    isDrawingRoute = false,
                    feedbackMessage = null
                )
            }
            val result = OsrmRoutingService.calculateRoadRoute(
                waypoints = listOf(pointA, pointB),
                speedKmh = _uiState.value.speedKmh
            )
            drawnStrokeStartIndices.clear()
            _uiState.update {
                it.copy(
                    isCalculatingRoute = false,
                    routePoints = result.points,
                    routeDistanceMeters = result.distanceMeters,
                    routeSourceLabel = result.sourceLabel,
                    canUndoDrawnRoute = false,
                    hasArrivedRouteDestination = false,
                    feedbackMessage = if (!result.isRoadSnapped) result.sourceLabel else null
                )
            }
        }
    }

    fun onClearRoute() {
        drawnStrokeStartIndices.clear()
        _uiState.update {
            it.copy(
                pointB = null,
                pointBName = null,
                routePoints = emptyList(),
                routeDistanceMeters = 0.0,
                routeSourceLabel = null,
                canUndoDrawnRoute = false,
                hasArrivedRouteDestination = false,
                feedbackMessage = null
            )
        }
    }

    fun onTraversalModeChanged(mode: RouteTraversalMode) {
        _uiState.update { it.copy(traversalMode = mode) }
    }

    fun onSpeedChanged(speedKmh: Float) {
        val clamped = speedKmh.coerceIn(5f, 80f)
        _uiState.update { it.copy(speedKmh = clamped) }
        if (_uiState.value.isSimulating && _uiState.value.controlMode == ControlTabMode.ROAD_ROUTE) {
            LocationSpooferService.updateSpeed(getApplication(), clamped)
        }
    }

    fun onRecenterClicked() {
        _uiState.update { it.copy(recenterNonce = it.recenterNonce + 1) }
    }

    fun onZoomInClicked() {
        _uiState.update { it.copy(zoomLevel = (it.zoomLevel + 1.0).coerceAtMost(20.0)) }
    }

    fun onZoomOutClicked() {
        _uiState.update { it.copy(zoomLevel = (it.zoomLevel - 1.0).coerceAtLeast(3.0)) }
    }

    fun onZoomChangedFromMap(newZoom: Double) {
        _uiState.update { it.copy(zoomLevel = newZoom.coerceIn(3.0, 20.0)) }
    }

    fun onPlayClicked() {
        val state = _uiState.value
        if ((state.controlMode == ControlTabMode.FIXED_POINT ||
                state.controlMode == ControlTabMode.COVERAGE_RADIUS) &&
            !onApplyCoordinatesClicked()
        ) {
            return
        }
        if (state.controlMode == ControlTabMode.ROAD_ROUTE && state.routePoints.size < 2) {
            _uiState.update {
                it.copy(feedbackMessage = "Dibuja una ruta con el dedo o fija Origen (A) y Destino (B) antes de iniciar.")
            }
            return
        }

        _uiState.update { it.copy(isDrawingRoute = false, hasArrivedRouteDestination = false) }

        val latest = _uiState.value
        val context = getApplication<Application>()

        when (latest.controlMode) {
            ControlTabMode.COVERAGE_RADIUS -> {
                OfflineSpoofStateStore.saveActiveState(
                    context = context,
                    latitude = latest.coverageCenter.latitude,
                    longitude = latest.coverageCenter.longitude,
                    altitude = DEFAULT_ALTITUDE_METERS,
                    bearing = 0f,
                    speed = latest.selectedCoverageRadius.speedMetersPerSecond,
                    isMockingActive = true,
                    engineMode = latest.engineMode,
                    activeMode = OfflineSpoofStateStore.MODE_COVERAGE_RADIUS,
                    coverageRadiusMeters = latest.selectedCoverageRadius.meters,
                    jitterEnabled = false,
                    immediate = true
                )
                if (latest.engineMode != SpoofEngineMode.STANDARD_MOCK) {
                    XposedStateBridge.writeState(
                        context = context,
                        snapshot = XposedSpoofSnapshot(
                            isActive = true,
                            latitude = latest.coverageCenter.latitude,
                            longitude = latest.coverageCenter.longitude,
                            altitude = DEFAULT_ALTITUDE_METERS,
                            bearing = 0f,
                            speedMps = latest.selectedCoverageRadius.speedMetersPerSecond,
                            accuracy = latest.currentAccuracyMeters,
                            jitterEnabled = false
                        )
                    )
                }
                LocationSpooferService.startCoverageRadius(
                    context = context,
                    center = latest.coverageCenter,
                    radiusOption = latest.selectedCoverageRadius,
                    engineMode = latest.engineMode
                )
            }

            ControlTabMode.ROAD_ROUTE -> {
                val first = latest.routePoints[0]
                val second = latest.routePoints[1]
                val initialBearing = SimulationEngine.calculateBearingDegrees(first, second)
                val initialSpeedMps = latest.speedKmh / 3.6f
                OfflineSpoofStateStore.saveActiveState(
                    context = context,
                    latitude = first.latitude,
                    longitude = first.longitude,
                    altitude = DEFAULT_ALTITUDE_METERS,
                    bearing = initialBearing,
                    speed = initialSpeedMps,
                    isMockingActive = true,
                    engineMode = latest.engineMode,
                    activeMode = OfflineSpoofStateStore.MODE_ROUTE,
                    jitterEnabled = true,
                    immediate = true
                )
                if (latest.engineMode != SpoofEngineMode.STANDARD_MOCK) {
                    XposedStateBridge.writeState(
                        context = context,
                        snapshot = XposedSpoofSnapshot(
                            isActive = true,
                            latitude = first.latitude,
                            longitude = first.longitude,
                            altitude = DEFAULT_ALTITUDE_METERS,
                            bearing = initialBearing,
                            speedMps = initialSpeedMps,
                            accuracy = 3.8f,
                            jitterEnabled = true
                        )
                    )
                }
                LocationSpooferService.startRoute(
                    context = context,
                    routePoints = latest.routePoints,
                    speedKmh = latest.speedKmh,
                    traversalMode = latest.traversalMode,
                    engineMode = latest.engineMode
                )
            }

            ControlTabMode.FIXED_POINT -> {
                OfflineSpoofStateStore.saveActiveState(
                    context = context,
                    latitude = latest.targetPoint.latitude,
                    longitude = latest.targetPoint.longitude,
                    altitude = DEFAULT_ALTITUDE_METERS,
                    bearing = 0f,
                    speed = 0f,
                    isMockingActive = true,
                    engineMode = latest.engineMode,
                    activeMode = OfflineSpoofStateStore.MODE_FIXED,
                    jitterEnabled = true,
                    immediate = true
                )
                if (latest.engineMode != SpoofEngineMode.STANDARD_MOCK) {
                    XposedStateBridge.writeState(
                        context = context,
                        snapshot = XposedSpoofSnapshot(
                            isActive = true,
                            latitude = latest.targetPoint.latitude,
                            longitude = latest.targetPoint.longitude,
                            altitude = DEFAULT_ALTITUDE_METERS,
                            bearing = 0f,
                            speedMps = 0f,
                            accuracy = 3.8f,
                            jitterEnabled = true
                        )
                    )
                }
                LocationSpooferService.start(
                    context = context,
                    latitude = latest.targetPoint.latitude,
                    longitude = latest.targetPoint.longitude,
                    engineMode = latest.engineMode
                )
            }
        }

        _uiState.update {
            it.copy(
                isSimulating = true,
                isGhostModeActive = latest.engineMode == SpoofEngineMode.LSPOSED_NO_SU &&
                    (XposedHookStatus.isModuleActive() || XposedHookStatus.isWorldReadableSupported(context)),
                requiresMockAppSelection = false,
                feedbackMessage = null
            )
        }
        refreshXposedStatus()
    }

    fun onStopClicked() {
        val context = getApplication<Application>()
        OfflineSpoofStateStore.setMockingActive(context, false)
        XposedStateBridge.clearState(context)
        LocationSpooferService.stop(context)
        _uiState.update {
            it.copy(
                isSimulating = false,
                isDrawingRoute = false,
                hasArrivedRouteDestination = false,
                feedbackMessage = null
            )
        }
        refreshXposedStatus()
    }

    private companion object {
        const val DEFAULT_ALTITUDE_METERS = 960.0
        const val DRAW_MIN_VERTEX_DISTANCE_METERS = 10.0
    }
}
