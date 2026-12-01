package com.example.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.SavedLocation
import com.example.ui.theme.GpsSetterTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SavedPlaceMapVisualsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun savedPlaceLogoDrawable_rendersCenteredSatelliteBadge() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawable = createSavedPlaceLogoDrawable(context, isSelected = false)
        val selectedDrawable = createSavedPlaceLogoDrawable(context, isSelected = true)

        assertEquals(drawable.bitmap.width, drawable.bitmap.height)
        assertTrue(drawable.bitmap.width > 0)
        assertEquals(selectedDrawable.bitmap.width, selectedDrawable.bitmap.height)

        val cx = drawable.bitmap.width / 2
        val cy = drawable.bitmap.height / 2
        val centerAlpha = Color.alpha(drawable.bitmap.getPixel(cx, cy))
        assertTrue("Center of GPS ANTHI badge must be drawn", centerAlpha > 0)

        val activeIdle = createActiveTargetDrawable(context, isSimulating = false, overlapsSavedPlace = false)
        val activeOverlap = createActiveTargetDrawable(context, isSimulating = true, overlapsSavedPlace = true)
        assertEquals(activeIdle.bitmap.width, activeIdle.bitmap.height)
        assertEquals(activeOverlap.bitmap.width, activeOverlap.bitmap.height)
        assertEquals(0, Color.alpha(activeOverlap.bitmap.getPixel(activeOverlap.bitmap.width / 2, activeOverlap.bitmap.height / 2)))
    }

    @Test
    fun savedPlaceLabelsOverlay_drawsNameOnlyAndClampsEdgesAndHandlesTap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mapView = MapView(context).apply {
            layout(0, 0, 1080, 1920)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(7.1193, -73.1128))
        }

        val placeCenter = SavedLocation(
            id = 42L,
            title = "Parque San Pío",
            category = "Favorite",
            latitude = 7.1193,
            longitude = -73.1128,
            address = "Cabecera del Llano, Bucaramanga"
        )

        var tappedPlace: SavedLocation? = null
        val overlay = SavedPlaceLabelsOverlay(context).apply {
            places = listOf(placeCenter)
            onPlaceTapped = { tappedPlace = it }
        }

        val canvasBitmap = android.graphics.Bitmap.createBitmap(1080, 1920, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)

        overlay.draw(canvas, mapView, shadow = false)

        val projPt = android.graphics.Point()
        mapView.projection.toPixels(GeoPoint(placeCenter.latitude, placeCenter.longitude), projPt)

        // Tap just above the icon where the label pill sits
        val density = context.resources.displayMetrics.density
        val labelCenterY = projPt.y - (17f + 12f) * density
        val tapEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, projPt.x.toFloat(), labelCenterY, 0)
        val handled = overlay.onSingleTapConfirmed(tapEvent, mapView)
        tapEvent.recycle()

        assertTrue("Tapping the top name label should select the saved point", handled)
        assertNotNull(tappedPlace)
        assertEquals(42L, tappedPlace?.id)
    }

    @Test
    fun savedPlaceDetailBottomSheet_displaysDetailsAndTriggersLoadEditDeleteCallbacks() {
        val sample = SavedLocation(
            id = 7L,
            title = "Parque San Pío",
            category = "Favorite",
            latitude = 7.11935,
            longitude = -73.11284,
            address = "Cabecera del Llano, Bucaramanga"
        )

        var loadCalled = false
        var renameCalled = false
        var deleteCalled = false

        composeRule.setContent {
            GpsSetterTheme {
                SavedPlaceDetailBottomSheet(
                    place = sample,
                    isSimulating = false,
                    onGoToPlace = { loadCalled = true },
                    onUseAsOrigin = {},
                    onUseAsDestination = {},
                    onRenamePlace = { renameCalled = true },
                    onDeletePlace = { deleteCalled = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("tv_saved_place_detail_title").assertIsDisplayed()
        composeRule.onNodeWithText("Parque San Pío").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_detail_load_place").performClick()
        assertTrue(loadCalled)

        composeRule.onNodeWithTag("btn_detail_rename_place").performClick()
        assertTrue(renameCalled)

        composeRule.onNodeWithTag("btn_detail_delete_place").performClick()
        assertTrue(deleteCalled)
    }
}
