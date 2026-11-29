package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.navigation.CoverageRadiusOption
import com.example.navigation.LatLngPoint
import com.example.navigation.OsrmRoutingService
import com.example.navigation.RouteTraversalMode
import com.example.root.RootDiagnostics
import com.example.root.RootManager
import com.example.root.RootStatus
import com.example.service.GpsAlignmentHelper
import com.example.service.LocationSpooferService
import com.example.service.SystemGpsAlignmentStatus
import com.example.xposed.XposedDiagnosticState
import com.example.xposed.XposedHookStatus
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
    val targetPoint: LatLngPoint = LatLngPoint(7.0622, -73.0864),
    val latInput: String = "7.0622",
    val lngInput: String = "-73.0864",
    val coordinateError: String? = null,
    val coverageCenter: LatLngPoint = LatLngPoint(7.0622, -73.0864),
    val selectedCoverageRadius: CoverageRadiusOption = CoverageRadiusOption.RADIUS_500M,
    val distanceFromCenterMeters: Double = 0.0,
    val currentAccuracyMeters: Float = 4.2f,
    val isGhostModeActive: Boolean = false,
    val pointA: LatLngPoint? = LatLngPoint(7.0622, -73.0864),
    val pointB: LatLngPoint? = null,
    val routePoints: List<LatLngPoint> = emptyList(),
    val routeDistanceMeters: Double = 0.0,
    val routeSourceLabel: String? = null,
    val isCalculatingRoute: Boolean = false,
    val traversalMode: RouteTraversalMode = RouteTraversalMode.ROUND_TRIP,
    val speedKmh: Float = 35f,
    val isSimulating: Boolean = false,
    val zoomLevel: Double = 16.0,
    val recenterNonce: Int = 0,
    val rootDiagnostics: RootDiagnostics = RootDiagnostics(),
    val xposedStatus: XposedDiagnosticState = XposedDiagnosticState(
        isModuleActive = false,
        isWorldReadableSupported = false,
        frameworkLabel = "LSPosed: Inactivo"
    ),
    val gpsAlignment: SystemGpsAlignmentStatus? = null,
    val feedbackMessage: String? = null
) {
    val activeEngineLabel: String
        get() = when {
            !isSimulating -> "Servicio: Inactivo"
            isGhostModeActive -> "Servicio: Activo (Fantasma LSPosed)"
            else -> "Servicio: Activo (Root Mock)"
        }

    val spoofStatusText: String
        get() = if (isSimulating) {
            when (controlMode) {
                ControlTabMode.COVERAGE_RADIUS ->
                    "Radio ${selectedCoverageRadius.label} (${distanceFromCenterMeters.toInt()}/${selectedCoverageRadius.meters} m • ±${
                        String.format(Locale.US, "%.1f", currentAccuracyMeters)
                    } m) • %.6f, %.6f".format(
                        Locale.US,
                        targetPoint.latitude,
                        targetPoint.longitude
                    )

                ControlTabMode.ROAD_ROUTE ->
                    "Ruta (${speedKmh.toInt()} km/h) • %.6f, %.6f".format(
                        Locale.US,
                        targetPoint.latitude,
                        targetPoint.longitude
                    )

                ControlTabMode.FIXED_POINT ->
                    "Simulando • %.6f, %.6f".format(
                        Locale.US,
                        targetPoint.latitude,
                        targetPoint.longitude
                    )
            }
        } else {
            if (controlMode == ControlTabMode.COVERAGE_RADIUS) {
                "Inactivo • Radio listo: ${selectedCoverageRadius.label}"
            } else {
                "Estado: Inactivo"
            }
        }

    val rootStatusLabel: String
        get() = when (rootDiagnostics.status) {
            RootStatus.CHECKING -> "Root: Verificando..."
            RootStatus.GRANTED -> "Root: Concedido"
            RootStatus.DENIED -> "Root: Denegado"
            RootStatus.NOT_ROOTED -> "Sin Root"
            RootStatus.TIMEOUT -> "Root: Timeout"
        }

    val canRetryRootPermission: Boolean
        get() = rootDiagnostics.status != RootStatus.GRANTED &&
            rootDiagnostics.status != RootStatus.CHECKING
}

class GpsAnthiViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(GpsAnthiUiState())
    val uiState: StateFlow<GpsAnthiUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            RootManager.rootState.collect { diagnostics ->
                _uiState.update { current ->
                    current.copy(
                        rootDiagnostics = diagnostics,
                        feedbackMessage = if (diagnostics.status == RootStatus.GRANTED &&
                            current.feedbackMessage?.contains("root", ignoreCase = true) == true
                        ) {
                            null
                        } else {
                            current.feedbackMessage
                        }
                    )
                }
                if (diagnostics.status == RootStatus.GRANTED) {
                    refreshGpsAlignment()
                }
            }
        }
        viewModelScope.launch {
            LocationSpooferService.serviceState.collect { serviceState ->
                _uiState.update { current ->
                    val isMovingSession = serviceState.isRunning &&
                        (serviceState.isRouteActive || serviceState.isCoverageRadiusActive)
                    val syncedTarget = if (isMovingSession) {
                        serviceState.activePoint
                    } else {
                        current.targetPoint
                    }
                    current.copy(
                        isSimulating = serviceState.isRunning,
                        isGhostModeActive = serviceState.isGhostModeActive,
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
        refreshGpsAlignment()
    }

    fun refreshGpsAlignment() {
        viewModelScope.launch {
            val status = GpsAlignmentHelper.inspectAlignment(getApplication())
            val xposed = XposedHookStatus.inspect(getApplication())
            _uiState.update { it.copy(gpsAlignment = status, xposedStatus = xposed) }
        }
    }

    fun onVerifyRootClicked() {
        onRetryRootPermissionClicked()
    }

    fun onRetryRootPermissionClicked() {
        viewModelScope.launch {
            _uiState.update { it.copy(feedbackMessage = null) }
            val diagnostics = RootManager.verifyRootAccess(forceRefresh = true)
            refreshGpsAlignment()
            if (diagnostics.status != RootStatus.GRANTED && !XposedHookStatus.isModuleActive()) {
                _uiState.update {
                    it.copy(
                        feedbackMessage = "${diagnostics.message}. Verifica Magisk (Superusuario / DenyList) y vuelve a intentar."
                    )
                }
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
                latInput = "%.6f".format(Locale.US, clampedLat),
                lngInput = "%.6f".format(Locale.US, clampedLng),
                coordinateError = null,
                recenterNonce = if (centerMap) it.recenterNonce + 1 else it.recenterNonce,
                feedbackMessage = null
            )
        }

        if (state.isSimulating && state.controlMode == ControlTabMode.FIXED_POINT) {
            val context = getApplication<Application>()
            context.startService(
                LocationSpooferService.createUpdateIntent(context, clampedLat, clampedLng)
            )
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
                latInput = "%.6f".format(Locale.US, parsedLat),
                lngInput = "%.6f".format(Locale.US, parsedLng),
                coordinateError = null,
                recenterNonce = it.recenterNonce + 1,
                feedbackMessage = null
            )
        }

        if (wasSimulating && state.controlMode == ControlTabMode.FIXED_POINT) {
            val context = getApplication<Application>()
            context.startService(
                LocationSpooferService.createUpdateIntent(context, parsedLat, parsedLng)
            )
        } else if (wasSimulating && state.controlMode == ControlTabMode.COVERAGE_RADIUS) {
            LocationSpooferService.startCoverageRadius(
                context = getApplication(),
                center = updatedPoint,
                radiusOption = state.selectedCoverageRadius
            )
        }
        return true
    }

    fun onSetPointAFromPin() {
        val current = _uiState.value.targetPoint
        _uiState.update {
            it.copy(
                pointA = current,
                routePoints = emptyList(),
                routeSourceLabel = null,
                feedbackMessage = "Punto A fijado. Mueve el pin para elegir el Punto B."
            )
        }
    }

    fun onSetPointBFromPin() {
        val current = _uiState.value.targetPoint
        _uiState.update {
            it.copy(
                pointB = current,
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
                it.copy(feedbackMessage = "Fija Punto A y Punto B para calcular la ruta vial.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCalculatingRoute = true, feedbackMessage = null) }
            val result = OsrmRoutingService.calculateRoadRoute(
                waypoints = listOf(pointA, pointB),
                speedKmh = _uiState.value.speedKmh
            )
            _uiState.update {
                it.copy(
                    isCalculatingRoute = false,
                    routePoints = result.points,
                    routeDistanceMeters = result.distanceMeters,
                    routeSourceLabel = result.sourceLabel,
                    feedbackMessage = if (!result.isRoadSnapped) result.sourceLabel else null
                )
            }
        }
    }

    fun onClearRoute() {
        _uiState.update {
            it.copy(
                pointB = null,
                routePoints = emptyList(),
                routeDistanceMeters = 0.0,
                routeSourceLabel = null,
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
                it.copy(feedbackMessage = "Define Punto A, Punto B y traza la ruta vial antes de iniciar.")
            }
            return
        }

        viewModelScope.launch {
            // Fuerza Shell.getShell { ... } + comando "id" si aún no hay shell root activa
            val diagnostics = RootManager.verifyRootAccess(
                forceRefresh = !RootManager.hasActiveRootShell()
            )
            refreshGpsAlignment()
            val lsposedReady = XposedHookStatus.isModuleActive()
            if (diagnostics.status != RootStatus.GRANTED && !lsposedReady) {
                _uiState.update {
                    it.copy(
                        isSimulating = false,
                        feedbackMessage = "Se requiere acceso root (su / Magisk) o LSPosed activo. (${diagnostics.message})"
                    )
                }
                return@launch
            }

            val latest = _uiState.value
            val context = getApplication<Application>()
            when (latest.controlMode) {
                ControlTabMode.COVERAGE_RADIUS -> {
                    LocationSpooferService.startCoverageRadius(
                        context = context,
                        center = latest.coverageCenter,
                        radiusOption = latest.selectedCoverageRadius
                    )
                }

                ControlTabMode.ROAD_ROUTE -> {
                    LocationSpooferService.startRoute(
                        context = context,
                        routePoints = latest.routePoints,
                        speedKmh = latest.speedKmh,
                        traversalMode = latest.traversalMode
                    )
                }

                ControlTabMode.FIXED_POINT -> {
                    LocationSpooferService.start(
                        context = context,
                        latitude = latest.targetPoint.latitude,
                        longitude = latest.targetPoint.longitude
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isSimulating = true,
                    feedbackMessage = null
                )
            }
        }
    }

    fun onStopClicked() {
        LocationSpooferService.stop(getApplication())
        _uiState.update {
            it.copy(
                isSimulating = false,
                feedbackMessage = null
            )
        }
        refreshGpsAlignment()
    }
}
