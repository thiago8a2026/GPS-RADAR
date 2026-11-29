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
    private var currentTarget = LatLngPoint(7.0622, -73.0864)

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
        when (intent?.action) {
            ACTION_START -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
                if (lat.isNaN() || lng.isNaN()) {
                    stopForegroundCleanly()
                    return START_NOT_STICKY
                }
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
                    jitterEnabled = jitter
                )
            }

            ACTION_START_COVERAGE_RADIUS -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
                if (lat.isNaN() || lng.isNaN()) {
                    stopForegroundCleanly()
                    return START_NOT_STICKY
                }
                val radiusMeters = intent.getIntExtra(
                    EXTRA_COVERAGE_RADIUS_METERS,
                    CoverageRadiusOption.RADIUS_500M.meters
                )
                startCoverageRadiusSpoofing(
                    center = LatLngPoint(lat, lng),
                    radiusOption = CoverageRadiusOption.fromMeters(radiusMeters)
                )
            }

            ACTION_UPDATE_COVERAGE_RADIUS -> {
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
            }

            ACTION_UPDATE_COORDS -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
                if (!lat.isNaN() && !lng.isNaN()) {
                    updateCoordinates(LatLngPoint(lat, lng))
                }
            }

            ACTION_UPDATE_SPEED -> {
                val speed = intent.getFloatExtra(EXTRA_SPEED_KMH, currentSpeedKmh)
                currentSpeedKmh = speed.coerceIn(1f, 120f)
                _serviceState.value = _serviceState.value.copy(currentSpeedKmh = currentSpeedKmh)
            }

            ACTION_STOP -> {
                stopSpoofingAndRestore()
            }
        }
        return START_NOT_STICKY
    }

    private fun startSpoofing(
        target: LatLngPoint,
        routePoints: List<LatLngPoint>,
        speedKmh: Float,
        mode: RouteTraversalMode,
        jitterEnabled: Boolean
    ) {
        val isRoute = routePoints.size >= 2
        activeCoverageCenter = null
        currentTarget = if (isRoute) routePoints.first() else target
        activeRoutePoints = if (isRoute) routePoints else emptyList()
        traversalMode = mode
        currentSpeedKmh = if (isRoute) speedKmh.coerceIn(1f, 120f) else 0f
        currentBearingDegrees = if (isRoute) {
            SimulationEngine.calculateBearingDegrees(routePoints[0], routePoints[1])
        } else {
            0f
        }
        currentAccuracyMeters = 3.8f
        useMicroJitter = jitterEnabled
        ghostModeSession = XposedHookStatus.isModuleActive()

        promoteToForeground(currentTarget, isRoute = isRoute, isCoverageRadius = false)
        _serviceState.value = SpoofServiceState(
            isRunning = true,
            isRouteActive = isRoute,
            isCoverageRadiusActive = false,
            isGhostModeActive = ghostModeSession,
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
            syncXposedBridge(
                point = currentTarget,
                bearingDegrees = currentBearingDegrees,
                speedMetersPerSec = (currentSpeedKmh / 3.6f),
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = useMicroJitter
            )

            if (!ensureInjectionEnvironmentReady()) {
                return@launch
            }

            if (isRoute) {
                runRouteLoop()
            } else {
                runStaticLoop()
            }
        }
    }

    private fun startCoverageRadiusSpoofing(
        center: LatLngPoint,
        radiusOption: CoverageRadiusOption
    ) {
        activeRoutePoints = emptyList()
        activeCoverageCenter = center
        activeCoverageRadiusOption = radiusOption
        useMicroJitter = false
        ghostModeSession = XposedHookStatus.isModuleActive()

        val initialWalk = CoverageRadiusEngine.createInitialState(center, radiusOption)
        currentTarget = initialWalk.currentPosition
        currentBearingDegrees = initialWalk.headingDegrees.toFloat()
        currentSpeedKmh = radiusOption.speedMetersPerSecond * 3.6f
        currentAccuracyMeters = initialWalk.accuracyMeters

        promoteToForeground(currentTarget, isRoute = false, isCoverageRadius = true)
        _serviceState.value = SpoofServiceState(
            isRunning = true,
            isRouteActive = false,
            isCoverageRadiusActive = true,
            isGhostModeActive = ghostModeSession,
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
            syncXposedBridge(
                point = initialWalk.currentPosition,
                bearingDegrees = currentBearingDegrees,
                speedMetersPerSec = radiusOption.speedMetersPerSecond,
                accuracyMeters = initialWalk.accuracyMeters,
                jitterEnabled = false
            )

            if (!ensureInjectionEnvironmentReady()) {
                return@launch
            }

            runCoverageRadiusLoop(initialWalk)
        }
    }

    private suspend fun ensureInjectionEnvironmentReady(): Boolean {
        if (ghostModeSession) return true

        val aligned = GpsAlignmentHelper.prepareRootLocationEnvironment(packageName)
        if (!aligned) {
            Log.w(TAG, "AppOps mock_location no confirmó por root; intentando proveedores")
        }

        val registered = setupTestProviders()
        if (!registered) {
            XposedStateBridge.clearState(this@LocationSpooferService)
            _serviceState.value = SpoofServiceState(
                isRunning = false,
                isRouteActive = false,
                isCoverageRadiusActive = false,
                isGhostModeActive = false,
                activePoint = currentTarget,
                coverageCenter = activeCoverageCenter,
                coverageRadiusMeters = activeCoverageRadiusOption.meters,
                lastError = "Activa el módulo en LSPosed (Modo Fantasma) o autoriza root/mock_location."
            )
            stopForegroundCleanly()
            return false
        }
        return true
    }

    private suspend fun runStaticLoop() {
        while (serviceScope.isActive && simulationJob?.isActive == true) {
            val pointToInject = if (useMicroJitter && !ghostModeSession) {
                SimulationEngine.applyJitter(currentTarget, intensityMeters = 0.8)
            } else {
                currentTarget
            }
            applyMockLocationCommand(
                point = pointToInject,
                bearingDegrees = 0f,
                speedMetersPerSec = 0f,
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = useMicroJitter
            )
            delay(STATIC_INTERVAL_MS)
        }
    }

    private suspend fun runCoverageRadiusLoop(initialState: com.example.navigation.CoverageWalkState) {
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

            applyMockLocationCommand(
                point = walkState.currentPosition,
                bearingDegrees = step.bearingDegrees,
                speedMetersPerSec = step.speedMetersPerSecond,
                accuracyMeters = step.accuracyMeters,
                jitterEnabled = false
            )

            _serviceState.value = _serviceState.value.copy(
                isRunning = true,
                isRouteActive = false,
                isCoverageRadiusActive = true,
                isGhostModeActive = ghostModeSession,
                activePoint = walkState.currentPosition,
                coverageCenter = walkState.center,
                coverageRadiusMeters = activeOption.meters,
                distanceFromCenterMeters = step.distanceFromCenterMeters,
                currentAccuracyMeters = step.accuracyMeters,
                currentBearingDegrees = step.bearingDegrees,
                currentSpeedKmh = currentSpeedKmh
            )

            tickCount++
            if (tickCount % 2 == 0) {
                updateNotification(
                    point = walkState.currentPosition,
                    isRoute = false,
                    isCoverageRadius = true
                )
            }

            delay(tickMs)
        }
    }

    private suspend fun runRouteLoop() {
        var segIndex = 0
        var distIntoSeg = 0.0
        var reversing = false
        var tickCount = 0

        while (serviceScope.isActive && simulationJob?.isActive == true) {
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

            val effectiveSpeedMs = if (step.finishedOneWay) 0f else speedMs.toFloat()
            val pointToInject = if (useMicroJitter && !step.finishedOneWay && !ghostModeSession) {
                SimulationEngine.applyJitter(step.position, intensityMeters = 0.6)
            } else {
                step.position
            }

            applyMockLocationCommand(
                point = pointToInject,
                bearingDegrees = step.bearingDegrees,
                speedMetersPerSec = effectiveSpeedMs,
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = useMicroJitter
            )

            _serviceState.value = _serviceState.value.copy(
                isRunning = true,
                isRouteActive = true,
                isCoverageRadiusActive = false,
                isGhostModeActive = ghostModeSession,
                activePoint = step.position,
                currentBearingDegrees = step.bearingDegrees,
                currentSpeedKmh = if (step.finishedOneWay) 0f else currentSpeedKmh
            )

            tickCount++
            if (tickCount % 3 == 0) {
                updateNotification(step.position, isRoute = true, isCoverageRadius = false)
            }

            delay(ROUTE_INTERVAL_MS)
        }
    }

    fun updateCoordinates(newPoint: LatLngPoint) {
        activeRoutePoints = emptyList()
        activeCoverageCenter = null
        currentTarget = newPoint
        currentSpeedKmh = 0f
        _serviceState.value = _serviceState.value.copy(
            isRouteActive = false,
            isCoverageRadiusActive = false,
            coverageCenter = null,
            distanceFromCenterMeters = 0.0,
            activePoint = newPoint,
            currentSpeedKmh = 0f
        )
        updateNotification(newPoint, isRoute = false, isCoverageRadius = false)
        serviceScope.launch {
            applyMockLocationCommand(
                point = newPoint,
                bearingDegrees = 0f,
                speedMetersPerSec = 0f,
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = useMicroJitter
            )
        }
    }

    private fun stopSpoofingAndRestore() {
        simulationJob?.cancel()
        simulationJob = null
        activeRoutePoints = emptyList()
        pendingRouteSnapshot = emptyList()
        activeCoverageCenter = null

        serviceScope.launch {
            clearMockLocationCommand()
            _serviceState.value = SpoofServiceState(
                isRunning = false,
                isRouteActive = false,
                isCoverageRadiusActive = false,
                isGhostModeActive = false,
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

    private suspend fun applyMockLocationCommand(
        point: LatLngPoint,
        bearingDegrees: Float,
        speedMetersPerSec: Float,
        accuracyMeters: Float = currentAccuracyMeters,
        jitterEnabled: Boolean = useMicroJitter
    ) {
        syncXposedBridge(
            point = point,
            bearingDegrees = bearingDegrees,
            speedMetersPerSec = speedMetersPerSec,
            accuracyMeters = accuracyMeters,
            jitterEnabled = jitterEnabled
        )

        if (!ghostModeSession) {
            pushLocationToProviders(point, bearingDegrees, speedMetersPerSec, accuracyMeters)
            if (!providersRegistered) {
                val latStr = String.format(Locale.US, "%.6f", point.latitude)
                val lngStr = String.format(Locale.US, "%.6f", point.longitude)
                RootManager.executeCommand(
                    "cmd location providers set-test-provider-location gps --location $latStr,$lngStr 2>/dev/null || true",
                    timeoutMs = 2_000L
                )
            }
        }
    }

    private fun syncXposedBridge(
        point: LatLngPoint,
        bearingDegrees: Float,
        speedMetersPerSec: Float,
        accuracyMeters: Float = currentAccuracyMeters,
        jitterEnabled: Boolean = useMicroJitter
    ) {
        XposedStateBridge.writeState(
            context = this,
            snapshot = XposedSpoofSnapshot(
                isActive = true,
                latitude = point.latitude,
                longitude = point.longitude,
                altitude = 960.0,
                bearing = bearingDegrees,
                speedMps = speedMetersPerSec,
                accuracy = accuracyMeters,
                jitterEnabled = jitterEnabled
            )
        )
    }

    private suspend fun clearMockLocationCommand() {
        XposedStateBridge.clearState(this)
        if (providersRegistered) {
            restoreRealGpsProviders()
        }
        if (!ghostModeSession) {
            GpsAlignmentHelper.restoreRootLocationEnvironment(packageName)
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
            }.onFailure { error ->
                Log.w(TAG, "No se pudo registrar proveedor $provider: ${error.message}")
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
                    altitude = 960.0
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
                Log.w(TAG, "Error inyectando ubicación en $provider: ${error.message}")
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
        Log.d(TAG, "Proveedores de prueba removidos.")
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
        val engineTag = if (ghostModeSession) "Fantasma LSPosed" else "Root Mock"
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

    override fun onDestroy() {
        simulationJob?.cancel()
        XposedStateBridge.clearState(this)
        if (providersRegistered) {
            restoreRealGpsProviders()
        }
        _serviceState.value = _serviceState.value.copy(
            isRunning = false,
            isRouteActive = false,
            isCoverageRadiusActive = false,
            isGhostModeActive = false
        )
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LocationSpooferService"
        private const val NOTIFICATION_ID = 1001
        private const val STATIC_INTERVAL_MS = 1_000L
        private const val ROUTE_INTERVAL_MS = 600L

        const val ACTION_START = "com.example.service.ACTION_START"
        const val ACTION_START_COVERAGE_RADIUS = "com.example.service.ACTION_START_COVERAGE_RADIUS"
        const val ACTION_UPDATE_COVERAGE_RADIUS = "com.example.service.ACTION_UPDATE_COVERAGE_RADIUS"
        const val ACTION_UPDATE_COORDS = "com.example.service.ACTION_UPDATE_COORDS"
        const val ACTION_UPDATE_SPEED = "com.example.service.ACTION_UPDATE_SPEED"
        const val ACTION_STOP = "com.example.service.ACTION_STOP"

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_JITTER_ENABLED = "extra_jitter_enabled"
        const val EXTRA_SPEED_KMH = "extra_speed_kmh"
        const val EXTRA_TRAVERSAL_MODE = "extra_traversal_mode"
        const val EXTRA_COVERAGE_RADIUS_METERS = "extra_coverage_radius_meters"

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
            traversalMode: RouteTraversalMode = RouteTraversalMode.ROUND_TRIP
        ): Intent = Intent(context, LocationSpooferService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_LATITUDE, latitude)
            putExtra(EXTRA_LONGITUDE, longitude)
            putExtra(EXTRA_JITTER_ENABLED, jitterEnabled)
            putExtra(EXTRA_SPEED_KMH, speedKmh)
            putExtra(EXTRA_TRAVERSAL_MODE, traversalMode.name)
        }

        fun createStartCoverageRadiusIntent(
            context: Context,
            centerLatitude: Double,
            centerLongitude: Double,
            radiusMeters: Int
        ): Intent = Intent(context, LocationSpooferService::class.java).apply {
            action = ACTION_START_COVERAGE_RADIUS
            putExtra(EXTRA_LATITUDE, centerLatitude)
            putExtra(EXTRA_LONGITUDE, centerLongitude)
            putExtra(EXTRA_COVERAGE_RADIUS_METERS, radiusMeters)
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
            jitterEnabled: Boolean = true
        ) {
            pendingRouteSnapshot = emptyList()
            ContextCompat.startForegroundService(
                context,
                createStartIntent(context, latitude, longitude, jitterEnabled)
            )
        }

        fun startCoverageRadius(
            context: Context,
            center: LatLngPoint,
            radiusOption: CoverageRadiusOption
        ) {
            pendingRouteSnapshot = emptyList()
            ContextCompat.startForegroundService(
                context,
                createStartCoverageRadiusIntent(
                    context = context,
                    centerLatitude = center.latitude,
                    centerLongitude = center.longitude,
                    radiusMeters = radiusOption.meters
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
            jitterEnabled: Boolean = true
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
                    traversalMode = traversalMode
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

        fun stop(context: Context) {
            context.startService(createStopIntent(context))
        }
    }
}
