package com.example.ui.components

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.GpsAnthiApp
import com.example.data.model.SavedLocation
import com.example.navigation.LatLngPoint
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun OsmMapView(
    targetPoint: LatLngPoint,
    routePoints: List<LatLngPoint>,
    pointA: LatLngPoint?,
    pointB: LatLngPoint?,
    coverageCenter: LatLngPoint?,
    coverageRadiusMeters: Int,
    zoomLevel: Double,
    recenterNonce: Int,
    isSimulating: Boolean,
    isDrawingRoute: Boolean,
    onPinMoved: (LatLngPoint, Boolean) -> Unit,
    onDrawStrokeStart: (LatLngPoint) -> Unit,
    onDrawStrokeMove: (LatLngPoint) -> Unit,
    onDrawStrokeEnd: () -> Unit,
    onZoomChanged: (Double) -> Unit,
    modifier: Modifier = Modifier,
    savedPlaces: List<SavedLocation> = emptyList(),
    selectedSavedPlaceId: Long? = null,
    isOffline: Boolean = false,
    onSavedPlaceMarkerClicked: (SavedLocation) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnPinMoved by rememberUpdatedState(onPinMoved)
    val currentOnDrawStart by rememberUpdatedState(onDrawStrokeStart)
    val currentOnDrawMove by rememberUpdatedState(onDrawStrokeMove)
    val currentOnDrawEnd by rememberUpdatedState(onDrawStrokeEnd)
    val currentOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val currentIsDrawing by rememberUpdatedState(isDrawingRoute)
    val currentSavedPlaces by rememberUpdatedState(savedPlaces)
    val currentOnSavedPlaceClicked by rememberUpdatedState(onSavedPlaceMarkerClicked)

    var lastHandledRecenterNonce by remember { mutableIntStateOf(recenterNonce) }
    var lastHandledZoom by remember { mutableIntStateOf((zoomLevel * 10).toInt()) }
    var lastDrawnCircleKey by remember { mutableIntStateOf(0) }
    var lastRouteSignature by remember { mutableIntStateOf(0) }
    var lastRenderedPlaces by remember { mutableStateOf<List<SavedLocation>?>(null) }
    var lastRenderedSelectedId by remember { mutableStateOf<Long?>(null) }

    val mapView = remember {
        GpsAnthiApp.ensureOsmdroidConfigured(context.applicationContext)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            maxZoomLevel = 20.0
            controller.setZoom(zoomLevel)
            controller.setCenter(GeoPoint(targetPoint.latitude, targetPoint.longitude))
        }
    }

    val savedLogoDrawable = remember(mapView) {
        createSavedPlaceLogoDrawable(context, isSelected = false)
    }
    val selectedSavedLogoDrawable = remember(mapView) {
        createSavedPlaceLogoDrawable(context, isSelected = true)
    }
    val activeTargetIdleDrawable = remember(mapView) {
        createActiveTargetDrawable(context, isSimulating = false, overlapsSavedPlace = false)
    }
    val activeTargetSimDrawable = remember(mapView) {
        createActiveTargetDrawable(context, isSimulating = true, overlapsSavedPlace = false)
    }
    val activeRingIdleDrawable = remember(mapView) {
        createActiveTargetDrawable(context, isSimulating = false, overlapsSavedPlace = true)
    }
    val activeRingSimDrawable = remember(mapView) {
        createActiveTargetDrawable(context, isSimulating = true, overlapsSavedPlace = true)
    }
    val markerAIcon = remember(mapView) {
        createWaypointBadgeDrawable(context, label = "A", accentColor = Color.parseColor("#00F0FF"))
    }
    val markerBIcon = remember(mapView) {
        createWaypointBadgeDrawable(context, label = "B", accentColor = Color.parseColor("#00E676"))
    }
    val coverageCenterIcon = remember(mapView) {
        createWaypointBadgeDrawable(context, label = "", accentColor = Color.parseColor("#00F0FF"))
    }

    val routePolyline = remember(mapView) {
        Polyline(mapView, true).apply {
            outlinePaint.color = Color.parseColor("#00F0FF")
            outlinePaint.strokeWidth = 10f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
    }

    val coverageCircle = remember(mapView) {
        Polygon(mapView).apply {
            fillPaint.color = Color.argb(42, 0, 240, 255)
            outlinePaint.color = Color.parseColor("#00F0FF")
            outlinePaint.strokeWidth = 4.5f
            outlinePaint.isAntiAlias = true
            isVisible = false
        }
    }

    val coverageCenterMarker = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = coverageCenterIcon
            infoWindow = null
            title = "Centro de cobertura"
            alpha = 0.85f
            isEnabled = false
        }
    }

    val markerA = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = markerAIcon
            infoWindow = null
            title = "Punto A (Inicio)"
            alpha = 0.92f
        }
    }

    val markerB = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = markerBIcon
            infoWindow = null
            title = "Punto B (Destino)"
            alpha = 0.92f
        }
    }

    val savedPlaceMarkers = remember(mapView) { mutableListOf<Marker>() }

    val savedPlaceLabelsOverlay = remember(mapView) {
        SavedPlaceLabelsOverlay(context).apply {
            onPlaceTapped = { place ->
                if (!currentIsDrawing) {
                    currentOnSavedPlaceClicked(place)
                }
            }
        }
    }

    val marker = remember(mapView) {
        val hitThresholdPx = 24f * context.resources.displayMetrics.density
        val markerScreenPt = Point()
        val placeScreenPt = Point()
        Marker(mapView).apply {
            position = GeoPoint(targetPoint.latitude, targetPoint.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = activeTargetIdleDrawable
            infoWindow = null
            isDraggable = true
            title = "Pin GPS ANTHI"
            setOnMarkerClickListener { clickedMarker, map ->
                if (currentIsDrawing) return@setOnMarkerClickListener true
                map.projection.toPixels(clickedMarker.position, markerScreenPt)
                val matchingPlace = currentSavedPlaces.minByOrNull { place ->
                    map.projection.toPixels(GeoPoint(place.latitude, place.longitude), placeScreenPt)
                    hypot(
                        (placeScreenPt.x - markerScreenPt.x).toDouble(),
                        (placeScreenPt.y - markerScreenPt.y).toDouble()
                    )
                }?.takeIf { candidate ->
                    map.projection.toPixels(GeoPoint(candidate.latitude, candidate.longitude), placeScreenPt)
                    hypot(
                        (placeScreenPt.x - markerScreenPt.x).toDouble(),
                        (placeScreenPt.y - markerScreenPt.y).toDouble()
                    ) <= hitThresholdPx
                }
                if (matchingPlace != null) {
                    currentOnSavedPlaceClicked(matchingPlace)
                }
                true
            }
            setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                override fun onMarkerDrag(marker: Marker) = Unit

                override fun onMarkerDragEnd(marker: Marker) {
                    val pos = marker.position
                    currentOnPinMoved(LatLngPoint(pos.latitude, pos.longitude), false)
                }

                override fun onMarkerDragStart(marker: Marker) = Unit
            })
        }
    }

    // Overlay superior para dibujar rutas a mano alzada con el dedo bloqueando desplazamiento/zoom
    val freehandDrawOverlay = remember(mapView) {
        object : Overlay() {
            override fun onTouchEvent(event: MotionEvent, mapView: MapView): Boolean {
                if (!currentIsDrawing) return false

                mapView.parent?.requestDisallowInterceptTouchEvent(true)
                val projected = mapView.projection.fromPixels(event.x.toInt(), event.y.toInt())
                val point = LatLngPoint(projected.latitude, projected.longitude)

                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> currentOnDrawStart(point)
                    MotionEvent.ACTION_MOVE -> currentOnDrawMove(point)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> currentOnDrawEnd()
                }
                return true
            }
        }
    }

    DisposableEffect(mapView) {
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (currentIsDrawing) return true
                p?.let {
                    currentOnPinMoved(LatLngPoint(it.latitude, it.longitude), false)
                }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (currentIsDrawing) return true
                p?.let {
                    currentOnPinMoved(LatLngPoint(it.latitude, it.longitude), true)
                }
                return true
            }
        })

        val mapListener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean = false

            override fun onZoom(event: ZoomEvent?): Boolean {
                val z = event?.zoomLevel ?: mapView.zoomLevelDouble
                lastHandledZoom = (z * 10).toInt()
                currentOnZoomChanged(z)
                return false
            }
        }

        if (!mapView.overlays.contains(eventsOverlay)) {
            mapView.overlays.add(0, eventsOverlay)
        }
        if (!mapView.overlays.contains(coverageCircle)) {
            mapView.overlays.add(coverageCircle)
        }
        if (!mapView.overlays.contains(routePolyline)) {
            mapView.overlays.add(routePolyline)
        }
        if (!mapView.overlays.contains(coverageCenterMarker)) {
            mapView.overlays.add(coverageCenterMarker)
        }
        if (!mapView.overlays.contains(markerA)) {
            mapView.overlays.add(markerA)
        }
        if (!mapView.overlays.contains(markerB)) {
            mapView.overlays.add(markerB)
        }
        if (!mapView.overlays.contains(marker)) {
            mapView.overlays.add(marker)
        }
        if (!mapView.overlays.contains(savedPlaceLabelsOverlay)) {
            mapView.overlays.add(savedPlaceLabelsOverlay)
        }
        if (!mapView.overlays.contains(freehandDrawOverlay)) {
            mapView.overlays.add(freehandDrawOverlay)
        }
        mapView.addMapListener(mapListener)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.removeMapListener(mapListener)
            runCatching { mapView.tileProvider.clearTileCache() }
            savedPlaceMarkers.clear()
            mapView.overlays.clear()
            mapView.onDetach()
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.testTag("osm_map_view"),
        update = { view ->
            runCatching { view.setUseDataConnection(!isOffline) }
            view.setMultiTouchControls(!isDrawingRoute)
            marker.isDraggable = !isDrawingRoute

            // 1. Círculo de Radio de Cobertura (osmdroid Polygon)
            if (coverageCenter != null && coverageRadiusMeters > 0) {
                val centerGeo = GeoPoint(coverageCenter.latitude, coverageCenter.longitude)
                val circleKey = (coverageCenter.latitude * 1_000_000).toInt() xor
                    (coverageCenter.longitude * 1_000_000).toInt() xor
                    (coverageRadiusMeters * 31) xor
                    (if (isSimulating) 1 else 0)

                coverageCircle.isVisible = true
                if (circleKey != lastDrawnCircleKey) {
                    lastDrawnCircleKey = circleKey
                    coverageCircle.points = Polygon.pointsAsCircle(centerGeo, coverageRadiusMeters.toDouble())
                    coverageCircle.fillPaint.color = if (isSimulating) {
                        Color.argb(46, 0, 230, 118)
                    } else {
                        Color.argb(40, 0, 240, 255)
                    }
                    coverageCircle.outlinePaint.color = if (isSimulating) {
                        Color.parseColor("#00E676")
                    } else {
                        Color.parseColor("#00F0FF")
                    }
                }
                coverageCenterMarker.isEnabled = true
                coverageCenterMarker.position = centerGeo
            } else {
                if (coverageCircle.isVisible) {
                    coverageCircle.isVisible = false
                    coverageCircle.points = emptyList()
                    lastDrawnCircleKey = 0
                }
                coverageCenterMarker.isEnabled = false
            }

            // 2. Polilínea de ruta (vial OSRM o dibujada a mano con el dedo)
            val routeSig = routePoints.hashCode()
            if (routeSig != lastRouteSignature) {
                lastRouteSignature = routeSig
                if (routePoints.size >= 2) {
                    routePolyline.isVisible = true
                    routePolyline.setPoints(routePoints.map { GeoPoint(it.latitude, it.longitude) })
                } else {
                    routePolyline.isVisible = false
                    routePolyline.setPoints(emptyList())
                }
            }

            // 3. Marcadores A / B
            if (pointA != null) {
                markerA.isEnabled = true
                markerA.position = GeoPoint(pointA.latitude, pointA.longitude)
            } else {
                markerA.isEnabled = false
            }

            if (pointB != null) {
                markerB.isEnabled = true
                markerB.position = GeoPoint(pointB.latitude, pointB.longitude)
            } else {
                markerB.isEnabled = false
            }

            // 4. Puntos guardados con el logotipo oficial GPS ANTHI y etiqueta superior limpia (solo nombre)
            if (savedPlaces != lastRenderedPlaces || selectedSavedPlaceId != lastRenderedSelectedId) {
                lastRenderedPlaces = savedPlaces
                lastRenderedSelectedId = selectedSavedPlaceId

                if (savedPlaceMarkers.isNotEmpty()) {
                    view.overlays.removeAll(savedPlaceMarkers)
                    savedPlaceMarkers.clear()
                }

                val activeMarkerIdx = view.overlays.indexOf(marker)
                var insertIdx = if (activeMarkerIdx >= 0) activeMarkerIdx else view.overlays.size

                for (place in savedPlaces) {
                    val savedMarker = Marker(view).apply {
                        position = GeoPoint(place.latitude, place.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = if (place.id == selectedSavedPlaceId) {
                            selectedSavedLogoDrawable
                        } else {
                            savedLogoDrawable
                        }
                        isDraggable = false
                        infoWindow = null
                        setOnMarkerClickListener { _, _ ->
                            if (!currentIsDrawing) {
                                currentOnSavedPlaceClicked(place)
                            }
                            true
                        }
                    }
                    savedPlaceMarkers.add(savedMarker)
                    view.overlays.add(insertIdx, savedMarker)
                    insertIdx++
                }

                savedPlaceLabelsOverlay.places = savedPlaces
                savedPlaceLabelsOverlay.selectedPlaceId = selectedSavedPlaceId
            }

            // 5. Pin principal activo (sin marcador de lágrima)
            val geoPoint = GeoPoint(targetPoint.latitude, targetPoint.longitude)
            if (marker.position.latitude != geoPoint.latitude ||
                marker.position.longitude != geoPoint.longitude
            ) {
                marker.position = geoPoint
            }
            val overlapsSaved = savedPlaces.any { place ->
                abs(place.latitude - targetPoint.latitude) < 1e-4 &&
                    abs(place.longitude - targetPoint.longitude) < 1e-4
            }
            marker.icon = when {
                overlapsSaved && isSimulating -> activeRingSimDrawable
                overlapsSaved -> activeRingIdleDrawable
                isSimulating -> activeTargetSimDrawable
                else -> activeTargetIdleDrawable
            }

            val targetZoomInt = (zoomLevel * 10).toInt()
            if (targetZoomInt != lastHandledZoom) {
                lastHandledZoom = targetZoomInt
                view.controller.setZoom(zoomLevel)
            }

            if (recenterNonce != lastHandledRecenterNonce) {
                lastHandledRecenterNonce = recenterNonce
                view.controller.animateTo(geoPoint)
            }

            view.invalidate()
        }
    )
}
