package com.example.navigation

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoverageRadiusEngineTest {

    @Test
    fun `movement stays strictly within 500m 800m and 1200m without teleport jumps`() {
        val center = LatLngPoint(7.0622, -73.0864)
        val rng = Random(seed = 20261129)

        CoverageRadiusOption.entries.forEach { option ->
            var walkState = CoverageRadiusEngine.createInitialState(center, option, rng)
            val maxAllowedStep = option.speedMetersPerSecond * (option.tickIntervalMs / 1000.0) + 1.5

            repeat(500) {
                val previousPos = walkState.currentPosition
                val step = CoverageRadiusEngine.advanceInsideRadius(
                    state = walkState,
                    deltaTimeSeconds = option.tickIntervalMs / 1000.0,
                    random = rng
                )
                walkState = step.nextState

                val distFromCenter = SimulationEngine.calculateDistanceMeters(
                    center,
                    walkState.currentPosition
                )
                val stepDistance = SimulationEngine.calculateDistanceMeters(
                    previousPos,
                    walkState.currentPosition
                )

                assertTrue(
                    "El punto excedió el radio ${option.meters}m: $distFromCenter",
                    distFromCenter <= option.meters.toDouble()
                )
                assertTrue(
                    "Salto brusco detectado (${stepDistance}m > ${maxAllowedStep}m) en ${option.label}",
                    stepDistance <= maxAllowedStep
                )
                assertTrue(
                    "Accuracy fuera de rango realista: ${step.accuracyMeters}",
                    step.accuracyMeters in option.minAccuracyMeters..option.maxAccuracyMeters
                )
            }
        }
    }
}
