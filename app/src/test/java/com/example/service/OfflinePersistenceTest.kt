package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.access.AccessCodeCodec
import com.example.access.AccessRole
import com.example.access.AccessSessionState
import com.example.access.SavedActivation
import com.example.access.SharedPreferencesAccessStore
import com.example.access.SubscriptionAccessStatus
import com.example.access.UserAccessRepository
import com.example.ui.components.OfflineFixedGpsPill
import com.example.ui.theme.GpsSetterTheme
import com.example.ui.viewmodel.AccessViewModel
import com.example.xposed.XposedStateBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfflinePersistenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        OfflineSpoofStateStore.clearCacheForTesting()
        context.getSharedPreferences(OfflineSpoofStateStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        XposedStateBridge.clearState(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun offlineSpoofStateStore_persistsRequiredKeysAndSurvivesCacheClear() {
        OfflineSpoofStateStore.saveActiveState(
            context = context,
            latitude = 7.11935,
            longitude = -73.11284,
            altitude = 985.5,
            bearing = 142.5f,
            speed = 8.4f,
            isMockingActive = true,
            isActivated = true,
            engineMode = SpoofEngineMode.LSPOSED_NO_SU,
            activeMode = OfflineSpoofStateStore.MODE_ROUTE,
            jitterEnabled = true,
            immediate = true
        )

        val rawPrefs = context.getSharedPreferences(OfflineSpoofStateStore.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals("7.11935", rawPrefs.getString("last_lat", null))
        assertEquals("-73.11284", rawPrefs.getString("last_lng", null))
        assertEquals("985.5", rawPrefs.getString("last_altitude", null))
        assertEquals(142.5f, rawPrefs.getFloat("last_bearing", -1f), 0.01f)
        assertEquals(8.4f, rawPrefs.getFloat("last_speed", -1f), 0.01f)
        assertTrue(rawPrefs.getBoolean("is_mocking_active", false))
        assertTrue(rawPrefs.getBoolean("is_activated", false))

        // Simula reapertura de proceso limpiando la caché en memoria
        OfflineSpoofStateStore.clearCacheForTesting()

        val reloaded = OfflineSpoofStateStore.loadState(context)
        assertNotNull(reloaded)
        assertEquals(7.11935, reloaded!!.lastLat, 1e-6)
        assertEquals(-73.11284, reloaded.lastLng, 1e-6)
        assertEquals(985.5, reloaded.lastAltitude, 1e-3)
        assertEquals(142.5f, reloaded.lastBearing, 0.01f)
        assertEquals(8.4f, reloaded.lastSpeed, 0.01f)
        assertTrue(reloaded.isMockingActive)
        assertTrue(reloaded.isActivated)

        // Al detener manualmente solo cambia is_mocking_active, sin borrar coordenadas ni activación
        OfflineSpoofStateStore.setMockingActive(context, false)
        OfflineSpoofStateStore.clearCacheForTesting()
        val afterStop = OfflineSpoofStateStore.loadState(context)
        assertNotNull(afterStop)
        assertFalse(afterStop!!.isMockingActive)
        assertTrue(afterStop.isActivated)
        assertEquals(7.11935, afterStop.lastLat, 1e-6)
        assertEquals(-73.11284, afterStop.lastLng, 1e-6)
    }

    @Test
    fun locationSpooferService_resumesOnNullIntentAndPreservesBridgeOnNonExplicitDestroy() {
        OfflineSpoofStateStore.saveActiveState(
            context = context,
            latitude = 7.1193,
            longitude = -73.1128,
            altitude = 1012.0,
            bearing = 45f,
            speed = 0f,
            isMockingActive = true,
            isActivated = true,
            engineMode = SpoofEngineMode.LSPOSED_NO_SU,
            immediate = true
        )

        val controller = Robolectric.buildService(LocationSpooferService::class.java).create()
        val service = controller.get()

        // Simula reinicio START_STICKY por el sistema (intent == null) sin internet
        val stickyResult = service.onStartCommand(null, 0, 1)
        assertEquals(Service.START_STICKY, stickyResult)

        val state = LocationSpooferService.serviceState.value
        assertTrue(state.isRunning)
        assertEquals(7.1193, state.activePoint.latitude, 1e-6)
        assertEquals(-73.1128, state.activePoint.longitude, 1e-6)

        // Verifica que el puente LSPosed quedó activo con la última coordenada guardada
        var xposedBeforeDestroy = XposedStateBridge.readLocalState(context)
        val deadlineMs = System.currentTimeMillis() + 1_500L
        while ((xposedBeforeDestroy == null || !xposedBeforeDestroy.isActive) &&
            System.currentTimeMillis() < deadlineMs
        ) {
            Thread.sleep(20L)
            xposedBeforeDestroy = XposedStateBridge.readLocalState(context)
        }
        assertNotNull(xposedBeforeDestroy)
        assertTrue(xposedBeforeDestroy!!.isActive)
        assertEquals(7.1193, xposedBeforeDestroy.latitude, 1e-6)
        assertEquals(-73.1128, xposedBeforeDestroy.longitude, 1e-6)
        assertEquals(1012.0, xposedBeforeDestroy.altitude, 1e-3)

        // Si Android destruye el servicio sin ACTION_STOP, no limpia el estado persistido ni LSPosed
        controller.destroy()
        assertTrue(OfflineSpoofStateStore.isMockingActive(context))
        val xposedAfterSystemDestroy = XposedStateBridge.readLocalState(context)
        assertNotNull(xposedAfterSystemDestroy)
        assertTrue(xposedAfterSystemDestroy!!.isActive)

        // Solo ACTION_STOP detiene el servicio y desactiva is_mocking_active
        val stopController = Robolectric.buildService(LocationSpooferService::class.java).create()
        val stopResult = stopController.get().onStartCommand(
            Intent(context, LocationSpooferService::class.java).apply {
                action = LocationSpooferService.ACTION_STOP
            },
            0,
            2
        )
        assertEquals(Service.START_NOT_STICKY, stopResult)
        assertFalse(OfflineSpoofStateStore.isMockingActive(context))
        stopController.destroy()
        assertFalse(XposedStateBridge.readLocalState(context)?.isActive ?: true)
    }

    @Test
    fun accessViewModel_keepsActivationAliveOfflineForMasterClientAndCloudCodes() = runTest {
        val prefsStore = SharedPreferencesAccessStore(context)
        prefsStore.clearActivation()
        val offlineRepo = UserAccessRepository(db = null, auth = null)

        // 1. Código maestro offline
        val adminVm = AccessViewModel(
            repository = offlineRepo,
            localStore = prefsStore,
            onStopSpoofing = {},
            todayIsoProvider = { "2026-12-01" }
        )
        adminVm.submitAccessCode("ANTHI8A2026")
        advanceUntilIdle()
        assertTrue(adminVm.uiState.value.isAccessGranted)
        assertTrue(OfflineSpoofStateStore.isActivated(context))

        // 2. Código cliente emitido por la nube (Unrecognized localmente pero ya validado ACTIVO)
        prefsStore.saveActivation(
            SavedActivation(
                accessCode = "CLOUD-CUSTOM-9988",
                displayIdentifier = "CLOUD-CUSTOM-9988",
                role = AccessRole.CLIENT,
                status = SubscriptionAccessStatus.ACTIVO,
                expiresAt = "2027-06-30"
            )
        )
        assertTrue(OfflineSpoofStateStore.isActivated(context))

        val clientVm = AccessViewModel(
            repository = offlineRepo,
            localStore = prefsStore,
            onStopSpoofing = {},
            todayIsoProvider = { "2026-12-01" }
        )
        assertTrue(clientVm.uiState.value.isAccessGranted)
        assertTrue(clientVm.uiState.value.session is AccessSessionState.ClientAuthorized)

        clientVm.recheckCurrentAccess()
        advanceUntilIdle()
        assertTrue(clientVm.uiState.value.isAccessGranted)
        assertTrue(clientVm.uiState.value.session is AccessSessionState.ClientAuthorized)

        // 3. Código determinístico sigue funcionando sin internet
        val validCode = AccessCodeCodec.generateClientCode(expiresAtIso = "2027-01-20", tag = "OFF1")
        clientVm.submitAccessCode(validCode)
        advanceUntilIdle()
        assertTrue(clientVm.uiState.value.isAccessGranted)
        assertTrue(OfflineSpoofStateStore.isActivated(context))
    }

    @Test
    fun offlineFixedGpsPill_displaysDiscreetOfflineIndicatorWithoutBlockingModal() {
        composeRule.setContent {
            GpsSetterTheme {
                OfflineFixedGpsPill(isSimulating = true)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("badge_offline_gps_fixed").assertIsDisplayed()
        composeRule.onNodeWithText("Modo Offline - GPS Fijo").assertIsDisplayed()
    }
}
