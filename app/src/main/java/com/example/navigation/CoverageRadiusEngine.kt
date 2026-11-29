package com.example.navigation

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Opciones predefinidas de Radio de Cobertura para GPS ANTHI.
 */
enum class CoverageRadiusOption(
    val meters: Int,
    val label: String,
    val speedMetersPerSecond: Float,
    val tickIntervalMs: Long,
    val minAccuracyMeters: Float,
    val maxAccuracyMeters: Float
) {
    RADIUS_500M(
        meters = 500,
        label = "500 m",
        speedMetersPerSecond = 1.45f, // ~5.2 km/h (caminata ligera)
        tickIntervalMs = 2_000L,      // ~2.9 m por paso
        minAccuracyMeters = 3.2f,
        maxAccuracyMeters = 6.2f
    ),
    RADIUS_800M(
        meters = 800,
        label = "800 m",
        speedMetersPerSecond = 2.25f, // ~8.1 km/h (trote suave / movilidad urbana baja)
        tickIntervalMs = 2_000L,      // ~4.5 m por paso
        minAccuracyMeters = 3.6f,
        maxAccuracyMeters = 7.2f
    ),
    RADIUS_1200M(
        meters = 1200,
        label = "1200 m",
        speedMetersPerSecond = 3.20f, // ~11.5 km/h (desplazamiento urbano moderado)
        tickIntervalMs = 2_000L,      // ~6.4 m por paso
        minAccuracyMeters = 4.0f,
        maxAccuracyMeters = 8.4f
    );

    companion object {
        fun fromMeters(meters: Int): CoverageRadiusOption =
            entries.firstOrNull { it.meters == meters } ?: RADIUS_500M
    }
}

/**
 * Estado inmutable del caminante continuo dentro del círculo de cobertura.
 */
data class CoverageWalkState(
    val center: LatLngPoint,
    val currentPosition: LatLngPoint,
    val radiusOption: CoverageRadiusOption,
    val headingDegrees: Double,
    val accuracyMeters: Float,
    val distanceFromCenterMeters: Double
)

/**
 * Resultado de un tick de desplazamiento suave dentro del radio máximo.
 */
data class CoverageStepResult(
    val nextState: CoverageWalkState,
    val bearingDegrees: Float,
    val speedMetersPerSecond: Float,
    val accuracyMeters: Float,
    val distanceFromCenterMeters: Double
)

/**
 * Motor matemático puro (sin dependencias de Android) para movimiento continuo,
 * orgánico y estrictamente acotado dentro de un radio geográfico en metros.
 */
object CoverageRadiusEngine {

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val SOFT_BOUNDARY_RATIO = 0.80
    private const val BORDER_SAFETY_MARGIN_METERS = 1.5
    private const val MAX_TURN_PER_TICK_DEGREES = 18.0

    fun createInitialState(
        center: LatLngPoint,
        radiusOption: CoverageRadiusOption,
        random: Random = Random.Default
    ): CoverageWalkState {
        val initialHeading = random.nextDouble(0.0, 360.0)
        val initialAccuracy = nextRealisticAccuracy(radiusOption, previousAccuracy = null, random = random)
        return CoverageWalkState(
            center = center,
            currentPosition = center,
            radiusOption = radiusOption,
            headingDegrees = initialHeading,
            accuracyMeters = initialAccuracy,
            distanceFromCenterMeters = 0.0
        )
    }

    /**
     * Avanza suavemente la posición dentro del radio permitido sin saltos bruscos
     * ni teletransportación. Si se acerca al borde, gira gradualmente hacia el interior.
     */
    fun advanceInsideRadius(
        state: CoverageWalkState,
        deltaTimeSeconds: Double = state.radiusOption.tickIntervalMs / 1000.0,
        random: Random = Random.Default
    ): CoverageStepResult {
        val maxRadius = state.radiusOption.meters.toDouble()
        val safeMaxRadius = (maxRadius - BORDER_SAFETY_MARGIN_METERS).coerceAtLeast(1.0)
        val stepMeters = (state.radiusOption.speedMetersPerSecond * deltaTimeSeconds.coerceAtLeast(0.2))
            .coerceAtMost(safeMaxRadius * 0.25)

        val currentDistance = SimulationEngine.calculateDistanceMeters(state.center, state.currentPosition)
        var adjustedHeading = normalizeDegrees(
            state.headingDegrees + random.nextDouble(-MAX_TURN_PER_TICK_DEGREES, MAX_TURN_PER_TICK_DEGREES)
        )

        // Zona de giro suave: al superar el 80% del radio, redirige gradualmente hacia el centro
        val softLimit = safeMaxRadius * SOFT_BOUNDARY_RATIO
        if (currentDistance > softLimit && currentDistance > 0.5) {
            val inwardBearing = SimulationEngine.calculateBearingDegrees(
                state.currentPosition,
                state.center
            ).toDouble()
            val pressure = ((currentDistance - softLimit) / (safeMaxRadius - softLimit).coerceAtLeast(1.0))
                .coerceIn(0.0, 1.0)
            val turnFraction = 0.25 + 0.55 * pressure
            adjustedHeading = lerpAngleDegrees(adjustedHeading, inwardBearing, turnFraction)
        }

        // Proyección geodésica del siguiente punto con paso gradual
        var candidate = offsetByMeters(state.currentPosition, stepMeters, adjustedHeading)
        var candidateDistance = SimulationEngine.calculateDistanceMeters(state.center, candidate)

        // Garantía dura: jamás superar el radio máximo configurado
        if (candidateDistance > safeMaxRadius) {
            val bearingFromCenter = SimulationEngine.calculateBearingDegrees(
                state.center,
                candidate
            ).toDouble()
            candidate = offsetByMeters(state.center, safeMaxRadius, bearingFromCenter)
            candidateDistance = SimulationEngine.calculateDistanceMeters(state.center, candidate)
            if (candidateDistance > maxRadius) {
                candidate = offsetByMeters(state.center, (safeMaxRadius - 1.0).coerceAtLeast(0.5), bearingFromCenter)
                candidateDistance = SimulationEngine.calculateDistanceMeters(state.center, candidate)
            }
            // Rebote angular suave hacia el interior del perímetro para el siguiente tick
            val inward = SimulationEngine.calculateBearingDegrees(candidate, state.center).toDouble()
            adjustedHeading = normalizeDegrees(inward + random.nextDouble(-35.0, 35.0))
        }

        val actualBearing = if (candidate == state.currentPosition) {
            adjustedHeading.toFloat()
        } else {
            SimulationEngine.calculateBearingDegrees(state.currentPosition, candidate)
        }

        val movedMeters = SimulationEngine.calculateDistanceMeters(state.currentPosition, candidate)
        val actualSpeedMps = (movedMeters / deltaTimeSeconds.coerceAtLeast(0.2)).toFloat()
        val accuracy = nextRealisticAccuracy(
            option = state.radiusOption,
            previousAccuracy = state.accuracyMeters,
            random = random
        )

        val nextState = state.copy(
            currentPosition = candidate,
            headingDegrees = adjustedHeading,
            accuracyMeters = accuracy,
            distanceFromCenterMeters = candidateDistance
        )

        return CoverageStepResult(
            nextState = nextState,
            bearingDegrees = actualBearing,
            speedMetersPerSecond = actualSpeedMps,
            accuracyMeters = accuracy,
            distanceFromCenterMeters = candidateDistance
        )
    }

    /**
     * Desplaza una coordenada una distancia en metros siguiendo un rumbo en grados [0..360).
     */
    fun offsetByMeters(
        origin: LatLngPoint,
        distanceMeters: Double,
        bearingDegrees: Double
    ): LatLngPoint {
        if (distanceMeters == 0.0) return origin
        val angularDistance = distanceMeters / EARTH_RADIUS_METERS
        val bearingRad = Math.toRadians(bearingDegrees)
        val lat1 = Math.toRadians(origin.latitude)
        val lon1 = Math.toRadians(origin.longitude)

        val sinLat1 = sin(lat1)
        val cosLat1 = cos(lat1)
        val sinAng = sin(angularDistance)
        val cosAng = cos(angularDistance)

        val lat2 = kotlin.math.asin(
            (sinLat1 * cosAng + cosLat1 * sinAng * cos(bearingRad)).coerceIn(-1.0, 1.0)
        )
        val lon2 = lon1 + atan2(
            sin(bearingRad) * sinAng * cosLat1,
            cosAng - sinLat1 * sin(lat2)
        )

        val lonDeg = ((Math.toDegrees(lon2) + 540.0) % 360.0) - 180.0
        return LatLngPoint(
            latitude = Math.toDegrees(lat2).coerceIn(-90.0, 90.0),
            longitude = lonDeg
        )
    }

    private fun nextRealisticAccuracy(
        option: CoverageRadiusOption,
        previousAccuracy: Float?,
        random: Random
    ): Float {
        val min = option.minAccuracyMeters
        val max = option.maxAccuracyMeters
        if (previousAccuracy == null) {
            return (min + random.nextFloat() * (max - min))
        }
        val delta = (random.nextFloat() - 0.5f) * 0.9f
        return (previousAccuracy + delta).coerceIn(min, max)
    }

    private fun normalizeDegrees(angle: Double): Double {
        val mod = angle % 360.0
        return if (mod < 0.0) mod + 360.0 else mod
    }

    private fun lerpAngleDegrees(fromDeg: Double, toDeg: Double, fraction: Double): Double {
        val diff = ((toDeg - fromDeg + 540.0) % 360.0) - 180.0
        return normalizeDegrees(fromDeg + diff * fraction.coerceIn(0.0, 1.0))
    }
}
