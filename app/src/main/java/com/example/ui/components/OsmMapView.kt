package com.example.ui.components

import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnPinMoved by rememberUpdatedState(onPinMoved)
    val currentOnDrawStart by rememberUpdatedState(onDrawStrokeStart)
    val currentOnDrawMove by rememberUpdatedState(onDrawStrokeMove)
    val currentOnDrawEnd by rememberUpdatedState(onDrawStrokeEnd)
    val currentOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val currentIsDrawing by rememberUpdatedState(isDrawingRoute)

    var lastHandledRecenterNonce by remember { mutableIntStateOf(recenterNonce) }
    var lastHandledZoom by remember { mutableIntStateOf((zoomLevel * 10).toInt()) }
    var lastDrawnCircleKey by remember { mutableIntStateOf(0) }
    var lastRouteSignature by remember { mutableIntStateOf(0) }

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
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Centro de cobertura"
            alpha = 0.78f
            isEnabled = false
        }
    }

    val markerA = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Punto A (Inicio)"
            alpha = 0.85f
        }
    }

    val markerB = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Punto B (Destino)"
            alpha = 0.85f
        }
    }

    val marker = remember(mapView) {
        Marker(mapView).apply {
            position = GeoPoint(targetPoint.latitude, targetPoint.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            isDraggable = true
            title = "Pin GPS ANTHI"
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
            mapView.overlays.clear()
            mapView.onDetach()
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.testTag("osm_map_view"),
        update = { view ->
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
                coverageCenterMarker.snippet = "Centro • Radio ${coverageRadiusMeters} m"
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

            // 4. Pin principal activo
            val geoPoint = GeoPoint(targetPoint.latitude, targetPoint.longitude)
            if (marker.position.latitude != geoPoint.latitude ||
                marker.position.longitude != geoPoint.longitude
            ) {
                marker.position = geoPoint
            }
            marker.snippet = when {
                isDrawingRoute -> "Desliza tu dedo para dibujar la ruta"
                isSimulating -> "Simulando ubicación activa"
                else -> "Toca el mapa o arrastra el pin"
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
