package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.GpsAnthiApp
import com.example.MainActivity
import com.example.R
import com.example.navigation.CoverageRadiusEngine
import com.example.navigation.CoverageRadiusOption
import com.example.navigation.CoverageWalkState
import com.example.navigation.LatLngPoint
import com.example.navigation.RouteTraversalMode
import com.example.navigation.SimulationEngine
import com.example.root.RootManager
import com.example.xposed.XposedHookStatus
import com.example.xposed.XposedSpoofSnapshot
import com.example.xposed.XposedStateBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

data class SpoofServiceState(
    val isRunning: Boolean = false,
    val isRouteActive: Boolean = false,
    val isCoverageRadiusActive: Boolean = false,
    val isGhostModeActive: Boolean = false,
    val engineMode: SpoofEngineMode = SpoofEngineMode.LSPOSED_NO_SU,
    val requiresMockAppSelection: Boolean = false,
    val hasArrivedRouteDestination: Boolean = false,
    val activePoint: LatLngPoint = LatLngPoint(7.0622, -73.0864),
    val coverageCenter: LatLngPoint? = null,
    val coverageRadiusMeters: Int = 500,
    val distanceFromCenterMeters: Double = 0.0,
    val currentAccuracyMeters: Float = 4.2f,
    val currentBearingDegrees: Float = 0f,
    val currentSpeedKmh: Float = 0f,
    val lastError: String? = null
)

class LocationSpooferService : Service() {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private var simulationJob: Job? = null
    private var providersRegistered = false
    private var ghostModeSession = false

    @Volatile
    private var isExplicitStop = false

    @Volatile
    private var currentEngineMode: SpoofEngineMode = SpoofEngineMode.LSPOSED_NO_SU

    @Volatile
    private var currentTarget = LatLngPoint(7.0622, -73.0864)

    @Volatile
    private var currentAltitudeMeters = DEFAULT_ALTITUDE_METERS

    @Volatile
    private var currentBearingDegrees = 0f

    @Volatile
    private var currentSpeedKmh = 0f

    @Volatile
    private var currentAccuracyMeters = 4.2f

    @Volatile
    private var useMicroJitter = true

    @Volatile
    private var activeRoutePoints: List<LatLngPoint> = emptyList()

    @Volatile
    private var traversalMode: RouteTraversalMode = RouteTraversalMode.ROUND_TRIP

    @Volatile
    private var activeCoverageCenter: LatLngPoint? = null

    @Volatile
    private var activeCoverageRadiusOption: CoverageRadiusOption = CoverageRadiusOption.RADIUS_500M

    inner class LocalBinder : Binder() {
        fun getService(): LocationSpooferService = this@LocationSpooferService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_RESUME_PERSISTED) {
            val persisted = OfflineSpoofStateStore.loadState(this)
            if (persisted != null && persisted.isMockingActive) {
                isExplicitStop = false
                currentAltitudeMeters = persisted.lastAltitude
                startSpoofing(
                    target = LatLngPoint(persisted.lastLat, persisted.lastLng),
                    routePoints = emptyList(),
                    speedKmh = persisted.lastSpeed * 3.6f,
                    mode = RouteTraversalMode.ROUND_TRIP,
                    jitterEnabled = persisted.jitterEnabled,
                    engineMode = persisted.engineMode,
                    initialAltitude = persisted.lastAltitude,
                    initialBearing = persisted.lastBearing
                )
                return START_STICKY
            } else {
                if (intent?.action == ACTION_RESUME_PERSISTED) {
                    promoteToForeground(currentTarget, isRoute = false, isCoverageRadius = false)
                }
                stopForegroundCleanly()
                return START_NOT_STICKY
            }
        }

        val intentMode = intent.getStringExtra(EXTRA_ENGINE_MODE)
            ?.let { SpoofEngineMode.fromName(it) }
            ?: SpoofEngineMode.loadSaved(this)

        when (intent.action) {
            ACTION_START -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
                if (lat.isNaN() || lng.isNaN()) {
                    stopForegroundCleanly()
                    return START_NOT_STICKY
                }
                isExplicitStop = false
                currentEngineMode = intentMode
                val jitter = intent.getBooleanExtra(EXTRA_JITTER_ENABLED, true)
                val speed = intent.getFloatExtra(EXTRA_SPEED_KMH, 35f)
                val modeName = intent.getStringExtra(EXTRA_TRAVERSAL_MODE)
                val mode = RouteTraversalMode.entries.firstOrNull { it.name == modeName }
                    ?: RouteTraversalMode.ROUND_TRIP
                val route = pendingRouteSnapshot.ifEmpty { emptyList() }
                startSpoofing(
                    target = LatLngPoint(lat, lng),
                    routePoints = route,
                    speedKmh = speed,
                    mode = mode,
                    jitterEnabled = jitter,
                    engineMode = intentMode
                )
                return START_STICKY
            }

            ACTION_START_COVERAGE_RADIUS -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
                if (lat.isNaN() || lng.isNaN()) {
                    stopForegroundCleanly()
                    return START_NOT_STICKY
                }
                isExplicitStop = false
                currentEngineMode = intentMode
                val radiusMeters = intent.getIntExtra(
                    EXTRA_COVERAGE_RADIUS_METERS,
                    CoverageRadiusOption.RADIUS_500M.meters
                )
                startCoverageRadiusSpoofing(
                    center = LatLngPoint(lat, lng),
                    radiusOption = CoverageRadiusOption.fromMeters(radiusMeters),
                    engineMode = intentMode
                )
                return START_STICKY
            }

            ACTION_UPDATE_COVERAGE_RADIUS -> {
                isExplicitStop = false
                val radiusMeters = intent.getIntExtra(
                    EXTRA_COVERAGE_RADIUS_METERS,
                    activeCoverageRadiusOption.meters
                )
                val updatedOption = CoverageRadiusOption.fromMeters(radiusMeters)
                activeCoverageRadiusOption = updatedOption
                _serviceState.value = _serviceState.value.copy(
                    coverageRadiusMeters = updatedOption.meters,
                    currentSpeedKmh = updatedOption.speedMetersPerSecond * 3.6f
                )
                return START_STICKY
            }

            ACTION_UPDATE_COORDS -> {
                isExplicitStop = false
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
                if (!lat.isNaN() && !lng.isNaN()) {
                    updateCoordinates(LatLngPoint(lat, lng))
                }
                return START_STICKY
            }

            ACTION_UPDATE_SPEED -> {
                isExplicitStop = false
                val speed = intent.getFloatExtra(EXTRA_SPEED_KMH, currentSpeedKmh)
                currentSpeedKmh = speed.coerceIn(1f, 120f)
                _serviceState.value = _serviceState.value.copy(currentSpeedKmh = currentSpeedKmh)
                return START_STICKY
            }

            ACTION_STOP -> {
                isExplicitStop = true
                OfflineSpoofStateStore.setMockingActive(this, false)
                stopSpoofingAndRestore()
                return START_NOT_STICKY
            }
        }
        return if (OfflineSpoofStateStore.isMockingActive(this)) START_STICKY else START_NOT_STICKY
    }

    private fun startSpoofing(
        target: LatLngPoint,
        routePoints: List<LatLngPoint>,
        speedKmh: Float,
        mode: RouteTraversalMode,
        jitterEnabled: Boolean,
        engineMode: SpoofEngineMode,
        initialAltitude: Double = DEFAULT_ALTITUDE_METERS,
        initialBearing: Float = 0f
    ) {
        val isRoute = routePoints.size >= 2
        isExplicitStop = false
        currentEngineMode = engineMode
        activeCoverageCenter = null
        currentTarget = if (isRoute) routePoints.first() else target
        currentAltitudeMeters = initialAltitude
        activeRoutePoints = if (isRoute) routePoints else emptyList()
        traversalMode = mode
        currentSpeedKmh = if (isRoute) speedKmh.coerceIn(1f, 120f) else 0f
        currentBearingDegrees = if (isRoute) {
            SimulationEngine.calculateBearingDegrees(routePoints[0], routePoints[1])
        } else {
            initialBearing
        }
        currentAccuracyMeters = 3.8f
        useMicroJitter = jitterEnabled
        ghostModeSession = engineMode == SpoofEngineMode.LSPOSED_NO_SU &&
            (XposedHookStatus.isModuleActive() || XposedHookStatus.isWorldReadableSupported(this))

        OfflineSpoofStateStore.saveActiveState(
            context = this,
            latitude = currentTarget.latitude,
            longitude = currentTarget.longitude,
            altitude = currentAltitudeMeters,
            bearing = currentBearingDegrees,
            speed = currentSpeedKmh / 3.6f,
            isMockingActive = true,
            engineMode = engineMode,
            activeMode = if (isRoute) OfflineSpoofStateStore.MODE_ROUTE else OfflineSpoofStateStore.MODE_FIXED,
            jitterEnabled = jitterEnabled,
            immediate = true
        )

        promoteToForeground(currentTarget, isRoute = isRoute, isCoverageRadius = false)
        _serviceState.value = SpoofServiceState(
            isRunning = true,
            isRouteActive = isRoute,
            isCoverageRadiusActive = false,
            isGhostModeActive = ghostModeSession,
            engineMode = engineMode,
            requiresMockAppSelection = false,
            hasArrivedRouteDestination = false,
            activePoint = currentTarget,
            coverageCenter = null,
            coverageRadiusMeters = activeCoverageRadiusOption.meters,
            distanceFromCenterMeters = 0.0,
            currentAccuracyMeters = currentAccuracyMeters,
            currentBearingDegrees = currentBearingDegrees,
            currentSpeedKmh = currentSpeedKmh,
            lastError = null
        )

        simulationJob?.cancel()
        simulationJob = serviceScope.launch {
            val engineReady = runCatching { prepareEngineForMode(engineMode) }.getOrDefault(false)
            if (!engineReady && engineMode == SpoofEngineMode.STANDARD_MOCK) {
                stopSpoofingWithError(
                    error = "Selecciona GPS ANTHI en Opciones de desarrollador -> Aplicación de ubicación simulada.",
                    requiresMockApp = true
                )
                return@launch
            }

            syncXposedBridgeIfEnabled(
                point = currentTarget,
                bearingDegrees = currentBearingDegrees,
                speedMetersPerSec = (currentSpeedKmh / 3.6f),
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = useMicroJitter
            )

            if (isRoute) {
                runRouteLoop()
            } else {
                runStaticLoop()
            }
        }
    }

    private fun startCoverageRadiusSpoofing(
        center: LatLngPoint,
        radiusOption: CoverageRadiusOption,
        engineMode: SpoofEngineMode
    ) {
        currentEngineMode = engineMode
        activeRoutePoints = emptyList()
        activeCoverageCenter = center
        activeCoverageRadiusOption = radiusOption
        useMicroJitter = false
        ghostModeSession = engineMode == SpoofEngineMode.LSPOSED_NO_SU &&
            (XposedHookStatus.isModuleActive() || XposedHookStatus.isWorldReadableSupported(this))

        val initialWalk = CoverageRadiusEngine.createInitialState(center, radiusOption)
        isExplicitStop = false
        currentTarget = initialWalk.currentPosition
        currentAltitudeMeters = DEFAULT_ALTITUDE_METERS
        currentBearingDegrees = initialWalk.headingDegrees.toFloat()
        currentSpeedKmh = radiusOption.speedMetersPerSecond * 3.6f
        currentAccuracyMeters = initialWalk.accuracyMeters

        OfflineSpoofStateStore.saveActiveState(
            context = this,
            latitude = currentTarget.latitude,
            longitude = currentTarget.longitude,
            altitude = currentAltitudeMeters,
            bearing = currentBearingDegrees,
            speed = radiusOption.speedMetersPerSecond,
            isMockingActive = true,
            engineMode = engineMode,
            activeMode = OfflineSpoofStateStore.MODE_COVERAGE_RADIUS,
            coverageRadiusMeters = radiusOption.meters,
            jitterEnabled = false,
            immediate = true
        )

        promoteToForeground(currentTarget, isRoute = false, isCoverageRadius = true)
        _serviceState.value = SpoofServiceState(
            isRunning = true,
            isRouteActive = false,
            isCoverageRadiusActive = true,
            isGhostModeActive = ghostModeSession,
            engineMode = engineMode,
            requiresMockAppSelection = false,
            hasArrivedRouteDestination = false,
            activePoint = currentTarget,
            coverageCenter = center,
            coverageRadiusMeters = radiusOption.meters,
            distanceFromCenterMeters = 0.0,
            currentAccuracyMeters = currentAccuracyMeters,
            currentBearingDegrees = currentBearingDegrees,
            currentSpeedKmh = currentSpeedKmh,
            lastError = null
        )

        simulationJob?.cancel()
        simulationJob = serviceScope.launch {
            val engineReady = runCatching { prepareEngineForMode(engineMode) }.getOrDefault(false)
            if (!engineReady && engineMode == SpoofEngineMode.STANDARD_MOCK) {
                stopSpoofingWithError(
                    error = "Selecciona GPS ANTHI en Opciones de desarrollador -> Aplicación de ubicación simulada.",
                    requiresMockApp = true
                )
                return@launch
            }

            syncXposedBridgeIfEnabled(
                point = initialWalk.currentPosition,
                bearingDegrees = currentBearingDegrees,
                speedMetersPerSec = radiusOption.speedMetersPerSecond,
                accuracyMeters = initialWalk.accuracyMeters,
                jitterEnabled = false
            )

            runCoverageRadiusLoop(initialWalk)
        }
    }

    /**
     * Prepara el motor elegido por el usuario:
     * - LSPOSED_NO_SU: nunca invoca `su`; usa puente XSharedPreferences.
     * - ROOT_SU: verifica `su` con libsu y otorga `appops` mock si está disponible.
     * - STANDARD_MOCK: registra proveedores de prueba estándar de Android (sin `su`).
     */
    private suspend fun prepareEngineForMode(mode: SpoofEngineMode): Boolean {
        return when (mode) {
            SpoofEngineMode.LSPOSED_NO_SU -> {
                if (providersRegistered) {
                    restoreRealGpsProviders()
                }
                true
            }

            SpoofEngineMode.ROOT_SU -> {
                val rootDiag = RootManager.verifyRootAccess(forceRefresh = false)
                if (rootDiag.isGranted) {
                    RootManager.grantMockLocationAppOp(packageName)
                    val ok = setupTestProviders()
                    if (!ok) {
                        _serviceState.value = _serviceState.value.copy(
                            lastError = "Root activo • Publicando puente Xposed/LSPosed"
                        )
                    }
                    true
                } else {
                    _serviceState.value = _serviceState.value.copy(
                        lastError = "${rootDiag.message}. Puedes cambiar a LSPosed o Sin Root."
                    )
                    false
                }
            }

            SpoofEngineMode.STANDARD_MOCK -> {
                setupTestProviders()
            }
        }
    }

    private suspend fun runStaticLoop() {
        while (serviceScope.isActive && simulationJob?.isActive == true) {
            runCatching {
                publishLocationSnapshot(
                    point = currentTarget,
                    bearingDegrees = currentBearingDegrees,
                    speedMetersPerSec = 0f,
                    accuracyMeters = currentAccuracyMeters,
                    jitterEnabled = useMicroJitter
                )
            }
            delay(STATIC_INTERVAL_MS)
        }
    }

    private suspend fun runCoverageRadiusLoop(initialState: CoverageWalkState) {
        var walkState = initialState
        var tickCount = 0

        while (serviceScope.isActive && simulationJob?.isActive == true) {
            val activeOption = activeCoverageRadiusOption
            if (walkState.radiusOption != activeOption) {
                walkState = walkState.copy(radiusOption = activeOption)
            }

            val tickMs = activeOption.tickIntervalMs
            val step = CoverageRadiusEngine.advanceInsideRadius(
                state = walkState,
                deltaTimeSeconds = tickMs / 1000.0
            )
            walkState = step.nextState
            currentTarget = walkState.currentPosition
            currentBearingDegrees = step.bearingDegrees
            currentSpeedKmh = step.speedMetersPerSecond * 3.6f
            currentAccuracyMeters = step.accuracyMeters

            OfflineSpoofStateStore.saveActiveState(
                context = this,
                latitude = walkState.currentPosition.latitude,
                longitude = walkState.currentPosition.longitude,
                altitude = currentAltitudeMeters,
                bearing = step.bearingDegrees,
                speed = step.speedMetersPerSecond,
                isMockingActive = true,
                engineMode = currentEngineMode,
                activeMode = OfflineSpoofStateStore.MODE_COVERAGE_RADIUS,
                coverageRadiusMeters = activeOption.meters,
                jitterEnabled = false,
                immediate = false
            )

            _serviceState.value = _serviceState.value.copy(
                isRunning = true,
                isRouteActive = false,
                isCoverageRadiusActive = true,
                isGhostModeActive = ghostModeSession,
                engineMode = currentEngineMode,
                activePoint = walkState.currentPosition,
                coverageCenter = walkState.center,
                coverageRadiusMeters = activeOption.meters,
                distanceFromCenterMeters = step.distanceFromCenterMeters,
                currentAccuracyMeters = step.accuracyMeters,
                currentBearingDegrees = step.bearingDegrees,
                currentSpeedKmh = currentSpeedKmh
            )

            tickCount++
            if (tickCount % 3 == 0) {
                updateNotification(
                    point = walkState.currentPosition,
                    isRoute = false,
                    isCoverageRadius = true
                )
            }

            var elapsedMs = 0L
            while (elapsedMs < tickMs && serviceScope.isActive && simulationJob?.isActive == true) {
                runCatching {
                    publishLocationSnapshot(
                        point = walkState.currentPosition,
                        bearingDegrees = step.bearingDegrees,
                        speedMetersPerSec = step.speedMetersPerSecond,
                        accuracyMeters = step.accuracyMeters,
                        jitterEnabled = false
                    )
                }
                val slice = minOf(STATIC_INTERVAL_MS, tickMs - elapsedMs)
                delay(slice)
                elapsedMs += slice
            }
        }
    }

    private suspend fun runRouteLoop() {
        var segIndex = 0
        var distIntoSeg = 0.0
        var reversing = false
        var tickCount = 0
        var arrivedOneWay = false

        while (serviceScope.isActive && simulationJob?.isActive == true) {
            if (arrivedOneWay) {
                runCatching {
                    publishLocationSnapshot(
                        point = currentTarget,
                        bearingDegrees = currentBearingDegrees,
                        speedMetersPerSec = 0f,
                        accuracyMeters = currentAccuracyMeters,
                        jitterEnabled = false
                    )
                }
                delay(STATIC_INTERVAL_MS)
                continue
            }

            val route = activeRoutePoints
            if (route.size < 2) break

            val speedMs = (currentSpeedKmh * 1000.0) / 3600.0
            val stepMeters = speedMs * (ROUTE_INTERVAL_MS / 1000.0)

            val step = SimulationEngine.advanceAlongPolyline(
                points = route,
                currentSegmentIndex = segIndex,
                distanceIntoSegmentMeters = distIntoSeg,
                stepMeters = stepMeters,
                mode = traversalMode,
                isReversing = reversing
            )

            segIndex = step.segmentIndex
            distIntoSeg = step.distanceIntoSegmentMeters
            reversing = step.isReversing
            currentTarget = step.position
            currentBearingDegrees = step.bearingDegrees
            arrivedOneWay = step.finishedOneWay

            val effectiveSpeedMs = if (arrivedOneWay) 0f else speedMs.toFloat()

            OfflineSpoofStateStore.saveActiveState(
                context = this,
                latitude = step.position.latitude,
                longitude = step.position.longitude,
                altitude = currentAltitudeMeters,
                bearing = step.bearingDegrees,
                speed = effectiveSpeedMs,
                isMockingActive = true,
                engineMode = currentEngineMode,
                activeMode = if (arrivedOneWay) {
                    OfflineSpoofStateStore.MODE_FIXED
                } else {
                    OfflineSpoofStateStore.MODE_ROUTE
                },
                jitterEnabled = useMicroJitter && !arrivedOneWay,
                immediate = false
            )

            runCatching {
                publishLocationSnapshot(
                    point = step.position,
                    bearingDegrees = step.bearingDegrees,
                    speedMetersPerSec = effectiveSpeedMs,
                    accuracyMeters = currentAccuracyMeters,
                    jitterEnabled = useMicroJitter && !arrivedOneWay
                )
            }

            _serviceState.value = _serviceState.value.copy(
                isRunning = true,
                isRouteActive = !arrivedOneWay,
                isCoverageRadiusActive = false,
                isGhostModeActive = ghostModeSession,
                engineMode = currentEngineMode,
                hasArrivedRouteDestination = arrivedOneWay,
                activePoint = step.position,
                currentBearingDegrees = step.bearingDegrees,
                currentSpeedKmh = if (arrivedOneWay) 0f else currentSpeedKmh
            )

            tickCount++
            if (arrivedOneWay || tickCount % 6 == 0) {
                updateNotification(step.position, isRoute = !arrivedOneWay, isCoverageRadius = false)
            }

            delay(if (arrivedOneWay) STATIC_INTERVAL_MS else ROUTE_INTERVAL_MS)
        }
    }

    fun updateCoordinates(newPoint: LatLngPoint) {
        isExplicitStop = false
        activeRoutePoints = emptyList()
        activeCoverageCenter = null
        currentTarget = newPoint
        currentBearingDegrees = 0f
        currentSpeedKmh = 0f

        OfflineSpoofStateStore.saveActiveState(
            context = this,
            latitude = newPoint.latitude,
            longitude = newPoint.longitude,
            altitude = currentAltitudeMeters,
            bearing = 0f,
            speed = 0f,
            isMockingActive = true,
            engineMode = currentEngineMode,
            activeMode = OfflineSpoofStateStore.MODE_FIXED,
            jitterEnabled = useMicroJitter,
            immediate = true
        )

        _serviceState.value = _serviceState.value.copy(
            isRunning = true,
            isRouteActive = false,
            isCoverageRadiusActive = false,
            hasArrivedRouteDestination = false,
            coverageCenter = null,
            distanceFromCenterMeters = 0.0,
            activePoint = newPoint,
            currentBearingDegrees = 0f,
            currentSpeedKmh = 0f
        )
        updateNotification(newPoint, isRoute = false, isCoverageRadius = false)
        serviceScope.launch {
            runCatching {
                publishLocationSnapshot(
                    point = newPoint,
                    bearingDegrees = 0f,
                    speedMetersPerSec = 0f,
                    accuracyMeters = currentAccuracyMeters,
                    jitterEnabled = useMicroJitter
                )
            }
        }
    }

    private fun stopSpoofingWithError(error: String, requiresMockApp: Boolean) {
        isExplicitStop = true
        OfflineSpoofStateStore.setMockingActive(this, false)
        simulationJob?.cancel()
        simulationJob = null
        activeRoutePoints = emptyList()
        pendingRouteSnapshot = emptyList()
        activeCoverageCenter = null
        clearLocationSnapshot()
        _serviceState.value = SpoofServiceState(
            isRunning = false,
            isRouteActive = false,
            isCoverageRadiusActive = false,
            isGhostModeActive = false,
            engineMode = currentEngineMode,
            requiresMockAppSelection = requiresMockApp,
            hasArrivedRouteDestination = false,
            activePoint = currentTarget,
            coverageCenter = null,
            coverageRadiusMeters = activeCoverageRadiusOption.meters,
            distanceFromCenterMeters = 0.0,
            currentAccuracyMeters = currentAccuracyMeters,
            currentBearingDegrees = 0f,
            currentSpeedKmh = 0f,
            lastError = error
        )
        stopForegroundCleanly()
    }

    private fun stopSpoofingAndRestore() {
        isExplicitStop = true
        OfflineSpoofStateStore.setMockingActive(this, false)
        simulationJob?.cancel()
        simulationJob = null
        activeRoutePoints = emptyList()
        pendingRouteSnapshot = emptyList()
        activeCoverageCenter = null

        serviceScope.launch {
            clearLocationSnapshot()
            _serviceState.value = SpoofServiceState(
                isRunning = false,
                isRouteActive = false,
                isCoverageRadiusActive = false,
                isGhostModeActive = false,
                engineMode = currentEngineMode,
                requiresMockAppSelection = false,
                hasArrivedRouteDestination = false,
                activePoint = currentTarget,
                coverageCenter = null,
                coverageRadiusMeters = activeCoverageRadiusOption.meters,
                distanceFromCenterMeters = 0.0,
                currentAccuracyMeters = currentAccuracyMeters,
                currentBearingDegrees = 0f,
                currentSpeedKmh = 0f,
                lastError = null
            )
            stopForegroundCleanly()
        }
    }

    private fun publishLocationSnapshot(
        point: LatLngPoint,
        bearingDegrees: Float,
        speedMetersPerSec: Float,
        accuracyMeters: Float = currentAccuracyMeters,
        jitterEnabled: Boolean = useMicroJitter
    ) {
        syncXposedBridgeIfEnabled(
            point = point,
            bearingDegrees = bearingDegrees,
            speedMetersPerSec = speedMetersPerSec,
            accuracyMeters = accuracyMeters,
            jitterEnabled = jitterEnabled
        )

        if (providersRegistered && currentEngineMode != SpoofEngineMode.LSPOSED_NO_SU) {
            val providerPoint = if (jitterEnabled && speedMetersPerSec <= 0.1f) {
                SimulationEngine.applyJitter(point, intensityMeters = 0.8)
            } else {
                point
            }
            pushLocationToProviders(providerPoint, bearingDegrees, speedMetersPerSec, accuracyMeters)
        }
    }

    private fun syncXposedBridgeIfEnabled(
        point: LatLngPoint,
        bearingDegrees: Float,
        speedMetersPerSec: Float,
        accuracyMeters: Float = currentAccuracyMeters,
        jitterEnabled: Boolean = useMicroJitter
    ) {
        if (currentEngineMode == SpoofEngineMode.STANDARD_MOCK) return
        XposedStateBridge.writeState(
            context = this,
            snapshot = XposedSpoofSnapshot(
                isActive = true,
                latitude = point.latitude,
                longitude = point.longitude,
                altitude = currentAltitudeMeters,
                bearing = bearingDegrees,
                speedMps = speedMetersPerSec,
                accuracy = accuracyMeters,
                jitterEnabled = jitterEnabled
            )
        )
    }

    private fun clearLocationSnapshot() {
        XposedStateBridge.clearState(this)
        if (providersRegistered) {
            restoreRealGpsProviders()
        }
        ghostModeSession = false
    }

    private fun targetProviderNames(): List<String> = buildList {
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(LocationManager.FUSED_PROVIDER)
        }
    }

    private fun setupTestProviders(): Boolean {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        var atLeastOneReady = false

        for (provider in targetProviderNames()) {
            runCatching { locationManager.removeTestProvider(provider) }

            val added = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val properties = ProviderProperties.Builder()
                        .setHasNetworkRequirement(false)
                        .setHasSatelliteRequirement(false)
                        .setHasCellRequirement(false)
                        .setHasMonetaryCost(false)
                        .setHasAltitudeSupport(true)
                        .setHasSpeedSupport(true)
                        .setHasBearingSupport(true)
                        .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                        .setAccuracy(ProviderProperties.ACCURACY_FINE)
                        .build()
                    locationManager.addTestProvider(provider, properties)
                } else {
                    @Suppress("DEPRECATION")
                    locationManager.addTestProvider(
                        provider,
                        false,
                        false,
                        false,
                        false,
                        true,
                        true,
                        true,
                        Criteria.POWER_LOW,
                        Criteria.ACCURACY_FINE
                    )
                }
                locationManager.setTestProviderEnabled(provider, true)
                true
            }.getOrDefault(false)

            if (added) {
                atLeastOneReady = true
            }
        }

        providersRegistered = atLeastOneReady
        return atLeastOneReady
    }

    private fun pushLocationToProviders(
        point: LatLngPoint,
        bearingDegrees: Float,
        speedMetersPerSec: Float,
        accuracyMeters: Float
    ) {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val nowMillis = System.currentTimeMillis()
        val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()

        for (provider in targetProviderNames()) {
            runCatching {
                val mockLocation = Location(provider).apply {
                    latitude = point.latitude
                    longitude = point.longitude
                    altitude = currentAltitudeMeters
                    accuracy = accuracyMeters.coerceAtLeast(1.5f)
                    bearing = bearingDegrees
                    speed = speedMetersPerSec
                    time = nowMillis
                    elapsedRealtimeNanos = nowElapsedNanos
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        verticalAccuracyMeters = (accuracyMeters * 0.85f).coerceAtLeast(2.0f)
                        speedAccuracyMetersPerSecond = 0.45f
                        bearingAccuracyDegrees = 5.0f
                    }
                }
                locationManager.setTestProviderLocation(provider, mockLocation)
            }.onFailure { error ->
                Log.d(TAG, "Proveedor opcional $provider no disponible: ${error.message}")
            }
        }
    }

    private fun restoreRealGpsProviders() {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        for (provider in targetProviderNames()) {
            runCatching { locationManager.setTestProviderEnabled(provider, false) }
            runCatching { locationManager.removeTestProvider(provider) }
        }
        providersRegistered = false
    }

    private fun promoteToForeground(
        point: LatLngPoint,
        isRoute: Boolean,
        isCoverageRadius: Boolean
    ) {
        val notification = buildNotification(point, isRoute, isCoverageRadius)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun updateNotification(
        point: LatLngPoint,
        isRoute: Boolean,
        isCoverageRadius: Boolean
    ) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(point, isRoute, isCoverageRadius))
    }

    private fun buildNotification(
        point: LatLngPoint,
        isRoute: Boolean,
        isCoverageRadius: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            createStopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val coordsText = String.format(
            Locale.US,
            "%.6f, %.6f",
            point.latitude,
            point.longitude
        )
        val engineTag = when (currentEngineMode) {
            SpoofEngineMode.LSPOSED_NO_SU -> if (ghostModeSession) "LSPosed Fantasma" else "Puente Xposed"
            SpoofEngineMode.ROOT_SU -> "Root (su)"
            SpoofEngineMode.STANDARD_MOCK -> "Mock estándar"
        }
        val modeInfo = when {
            isCoverageRadius ->
                "$engineTag • Radio ${activeCoverageRadiusOption.label}: $coordsText"
            isRoute ->
                "$engineTag • Ruta (${currentSpeedKmh.toInt()} km/h): $coordsText"
            else ->
                "$engineTag • Fijo: $coordsText"
        }

        return NotificationCompat.Builder(this, GpsAnthiApp.SPOOF_CHANNEL_ID)
            .setContentTitle("GPS ANTHI activo")
            .setContentText(modeInfo)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Detener",
                stopPendingIntent
            )
            .build()
    }

    private fun stopForegroundCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val keepRunning = _serviceState.value.isRunning || OfflineSpoofStateStore.isMockingActive(this)
        if (!keepRunning) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val shouldKeepPersisted = !isExplicitStop && OfflineSpoofStateStore.isMockingActive(this)
        simulationJob?.cancel()
        simulationJob = null
        activeRoutePoints = emptyList()
        pendingRouteSnapshot = emptyList()
        activeCoverageCenter = null
        if (!shouldKeepPersisted) {
            XposedStateBridge.clearState(this)
            if (providersRegistered) {
                restoreRealGpsProviders()
            }
            _serviceState.value = _serviceState.value.copy(
                isRunning = false,
                isRouteActive = false,
                isCoverageRadiusActive = false,
                isGhostModeActive = false,
                hasArrivedRouteDestination = false
            )
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LocationSpooferService"
        private const val NOTIFICATION_ID = 1001
        private const val STATIC_INTERVAL_MS = 350L
        private const val ROUTE_INTERVAL_MS = 350L
        private const val DEFAULT_ALTITUDE_METERS = 960.0

        const val ACTION_START = "com.example.service.ACTION_START"
        const val ACTION_START_COVERAGE_RADIUS = "com.example.service.ACTION_START_COVERAGE_RADIUS"
        const val ACTION_UPDATE_COVERAGE_RADIUS = "com.example.service.ACTION_UPDATE_COVERAGE_RADIUS"
        const val ACTION_UPDATE_COORDS = "com.example.service.ACTION_UPDATE_COORDS"
        const val ACTION_UPDATE_SPEED = "com.example.service.ACTION_UPDATE_SPEED"
        const val ACTION_RESUME_PERSISTED = "com.example.service.ACTION_RESUME_PERSISTED"
        const val ACTION_STOP = "com.example.service.ACTION_STOP"

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_JITTER_ENABLED = "extra_jitter_enabled"
        const val EXTRA_SPEED_KMH = "extra_speed_kmh"
        const val EXTRA_TRAVERSAL_MODE = "extra_traversal_mode"
        const val EXTRA_COVERAGE_RADIUS_METERS = "extra_coverage_radius_meters"
        const val EXTRA_ENGINE_MODE = "extra_engine_mode"

        @Volatile
        private var pendingRouteSnapshot: List<LatLngPoint> = emptyList()

        private val _serviceState = MutableStateFlow(SpoofServiceState())
        val serviceState: StateFlow<SpoofServiceState> = _serviceState.asStateFlow()

        fun createStartIntent(
            context: Context,
            latitude: Double,
            longitude: Double,
            jitterEnabled: Boolean = true,
            speedKmh: Float = 35f,
            traversalMode: RouteTraversalMode = RouteTraversalMode.ROUND_TRIP,
            engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context)
        ): Intent = Intent(context, LocationSpooferService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_LATITUDE, latitude)
            putExtra(EXTRA_LONGITUDE, longitude)
            putExtra(EXTRA_JITTER_ENABLED, jitterEnabled)
            putExtra(EXTRA_SPEED_KMH, speedKmh)
            putExtra(EXTRA_TRAVERSAL_MODE, traversalMode.name)
            putExtra(EXTRA_ENGINE_MODE, engineMode.name)
        }

        fun createStartCoverageRadiusIntent(
            context: Context,
            centerLatitude: Double,
            centerLongitude: Double,
            radiusMeters: Int,
            engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context)
        ): Intent = Intent(context, LocationSpooferService::class.java).apply {
            action = ACTION_START_COVERAGE_RADIUS
            putExtra(EXTRA_LATITUDE, centerLatitude)
            putExtra(EXTRA_LONGITUDE, centerLongitude)
            putExtra(EXTRA_COVERAGE_RADIUS_METERS, radiusMeters)
            putExtra(EXTRA_ENGINE_MODE, engineMode.name)
        }

        fun createUpdateIntent(
            context: Context,
            latitude: Double,
            longitude: Double
        ): Intent = Intent(context, LocationSpooferService::class.java).apply {
            action = ACTION_UPDATE_COORDS
            putExtra(EXTRA_LATITUDE, latitude)
            putExtra(EXTRA_LONGITUDE, longitude)
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, LocationSpooferService::class.java).apply {
                action = ACTION_STOP
            }

        fun start(
            context: Context,
            latitude: Double,
            longitude: Double,
            jitterEnabled: Boolean = true,
            engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context)
        ) {
            pendingRouteSnapshot = emptyList()
            ContextCompat.startForegroundService(
                context,
                createStartIntent(
                    context = context,
                    latitude = latitude,
                    longitude = longitude,
                    jitterEnabled = jitterEnabled,
                    engineMode = engineMode
                )
            )
        }

        fun startCoverageRadius(
            context: Context,
            center: LatLngPoint,
            radiusOption: CoverageRadiusOption,
            engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context)
        ) {
            pendingRouteSnapshot = emptyList()
            ContextCompat.startForegroundService(
                context,
                createStartCoverageRadiusIntent(
                    context = context,
                    centerLatitude = center.latitude,
                    centerLongitude = center.longitude,
                    radiusMeters = radiusOption.meters,
                    engineMode = engineMode
                )
            )
        }

        fun updateCoverageRadius(context: Context, radiusOption: CoverageRadiusOption) {
            context.startService(
                Intent(context, LocationSpooferService::class.java).apply {
                    action = ACTION_UPDATE_COVERAGE_RADIUS
                    putExtra(EXTRA_COVERAGE_RADIUS_METERS, radiusOption.meters)
                }
            )
        }

        fun startRoute(
            context: Context,
            routePoints: List<LatLngPoint>,
            speedKmh: Float,
            traversalMode: RouteTraversalMode,
            jitterEnabled: Boolean = true,
            engineMode: SpoofEngineMode = SpoofEngineMode.loadSaved(context)
        ) {
            if (routePoints.isEmpty()) return
            pendingRouteSnapshot = routePoints.toList()
            val first = routePoints.first()
            ContextCompat.startForegroundService(
                context,
                createStartIntent(
                    context = context,
                    latitude = first.latitude,
                    longitude = first.longitude,
                    jitterEnabled = jitterEnabled,
                    speedKmh = speedKmh,
                    traversalMode = traversalMode,
                    engineMode = engineMode
                )
            )
        }

        fun updateSpeed(context: Context, speedKmh: Float) {
            context.startService(
                Intent(context, LocationSpooferService::class.java).apply {
                    action = ACTION_UPDATE_SPEED
                    putExtra(EXTRA_SPEED_KMH, speedKmh)
                }
            )
        }

        fun resumeIfPersistedActive(context: Context): Boolean {
            val persisted = OfflineSpoofStateStore.loadState(context) ?: return false
            if (!persisted.isMockingActive) return false
            val appCtx = context.applicationContext ?: context
            return runCatching {
                ContextCompat.startForegroundService(
                    appCtx,
                    Intent(appCtx, LocationSpooferService::class.java).apply {
                        action = ACTION_RESUME_PERSISTED
                    }
                )
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            OfflineSpoofStateStore.setMockingActive(context, false)
            runCatching {
                context.startService(createStopIntent(context))
            }
        }
    }
}
