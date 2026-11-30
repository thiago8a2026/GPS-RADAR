package com.example.navigation

import com.example.root.RootManager
import com.example.root.RootStatus
import com.example.service.SpoofEngineMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulationEngineTest {

    @Test
    fun `appendDrawnPointIfSignificant filters micro jitter below threshold`() {
        val p1 = LatLngPoint(7.062200, -73.086400)
        val tinyJitter = LatLngPoint(7.062210, -73.086410) // ~1.5 m
        val meaningfulMove = LatLngPoint(7.062450, -73.086400) // ~27.8 m

        var points = SimulationEngine.appendDrawnPointIfSignificant(emptyList(), p1, minDistanceMeters = 10.0)
        assertEquals(1, points.size)

        points = SimulationEngine.appendDrawnPointIfSignificant(points, tinyJitter, minDistanceMeters = 10.0)
        assertEquals(1, points.size)

        points = SimulationEngine.appendDrawnPointIfSignificant(points, meaningfulMove, minDistanceMeters = 10.0)
        assertEquals(2, points.size)
        assertTrue(SimulationEngine.calculateTotalDistanceMeters(points) > 20.0)
    }

    @Test
    fun `advanceAlongPolyline supports one way round trip and loop modes`() {
        val route = listOf(
            LatLngPoint(7.0600, -73.0860),
            LatLngPoint(7.0610, -73.0860) // ~111 m
        )

        val oneWay = SimulationEngine.advanceAlongPolyline(
            points = route,
            currentSegmentIndex = 0,
            distanceIntoSegmentMeters = 0.0,
            stepMeters = 200.0,
            mode = RouteTraversalMode.ONE_WAY,
            isReversing = false
        )
        assertTrue(oneWay.finishedOneWay)
        assertEquals(route.last().latitude, oneWay.position.latitude, 1e-6)

        val roundTrip = SimulationEngine.advanceAlongPolyline(
            points = route,
            currentSegmentIndex = 0,
            distanceIntoSegmentMeters = 0.0,
            stepMeters = 130.0,
            mode = RouteTraversalMode.ROUND_TRIP,
            isReversing = false
        )
        assertFalse(roundTrip.finishedOneWay)
        assertTrue(roundTrip.isReversing)

        val loop = SimulationEngine.advanceAlongPolyline(
            points = route,
            currentSegmentIndex = 0,
            distanceIntoSegmentMeters = 0.0,
            stepMeters = 200.0,
            mode = RouteTraversalMode.LOOP,
            isReversing = false
        )
        assertFalse(loop.finishedOneWay)
        assertFalse(loop.isReversing)
        assertEquals(route.first().latitude, loop.position.latitude, 1e-6)
    }

    @Test
    fun `default engine mode resolves to LSPosed without requesting root`() {
        assertEquals(SpoofEngineMode.LSPOSED_NO_SU, SpoofEngineMode.fromName(null))
        assertEquals(SpoofEngineMode.LSPOSED_NO_SU, SpoofEngineMode.fromName("UNKNOWN"))
        assertEquals(SpoofEngineMode.ROOT_SU, SpoofEngineMode.fromName("ROOT_SU"))
        assertEquals(SpoofEngineMode.STANDARD_MOCK, SpoofEngineMode.fromName("STANDARD_MOCK"))
        assertFalse(RootManager.hasActiveRootShell())
        assertEquals(RootStatus.STANDBY_NON_ROOT, RootManager.rootState.value.status)
    }
}
