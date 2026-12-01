package com.example.access

import com.example.ui.viewmodel.AccessViewModel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccessRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `authorized admin emails bypass payment gate immediately regardless of case`() {
        val admin1 = UserAccessRepository.evaluateRecord(
            rawEmail = "  Faoj2013@gmail.com ",
            record = null,
            todayIso = "2026-11-30"
        )
        val admin2 = UserAccessRepository.evaluateRecord(
            rawEmail = "GAFAROVARGAS@GMAIL.COM",
            record = null,
            todayIso = "2026-11-30"
        )
        val nonAdmin = UserAccessRepository.evaluateRecord(
            rawEmail = "anthi.master3@gmail.com",
            record = null,
            todayIso = "2026-11-30"
        )

        assertTrue(admin1 is AccessSessionState.AdminAuthorized)
        assertEquals("faoj2013@gmail.com", (admin1 as AccessSessionState.AdminAuthorized).email)

        assertTrue(admin2 is AccessSessionState.AdminAuthorized)
        assertEquals("gafarovargas@gmail.com", (admin2 as AccessSessionState.AdminAuthorized).email)

        assertTrue(nonAdmin is AccessSessionState.ClientBlocked)
    }

    @Test
    fun `master access codes ANTHI8A2026 and GAFARO2026 grant immediate admin authorization`() = runTest {
        val anthi = AccessCodeCodec.parseAndValidate("  anthi8a2026 ", todayIso = "2026-11-30")
        val gafaro = AccessCodeCodec.parseAndValidate(" Gafaro2026  ", todayIso = "2026-11-30")
        val oldCode = AccessCodeCodec.parseAndValidate("ADMIN-FAOJ", todayIso = "2026-11-30")

        assertTrue(anthi is ParsedAccessCode.MasterAdmin)
        assertEquals("faoj2013@gmail.com", (anthi as ParsedAccessCode.MasterAdmin).adminEmail)
        assertEquals("ANTHI8A2026", anthi.canonicalCode)

        assertTrue(gafaro is ParsedAccessCode.MasterAdmin)
        assertEquals("gafarovargas@gmail.com", (gafaro as ParsedAccessCode.MasterAdmin).adminEmail)
        assertEquals("GAFARO2026", gafaro.canonicalCode)

        assertTrue(oldCode is ParsedAccessCode.Unrecognized)

        val fakeStore = InMemoryAccessStore()
        val repo = UserAccessRepository(db = null, auth = null)
        val vm = AccessViewModel(
            repository = repo,
            localStore = fakeStore,
            onStopSpoofing = {},
            todayIsoProvider = { "2026-12-01" }
        )
        vm.submitAccessCode("  gafaro2026 ")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isAccessGranted)
        assertTrue(vm.uiState.value.isAdmin)
        assertEquals("GAFARO2026", (vm.uiState.value.session as AccessSessionState.AdminAuthorized).accessCode)

        val relaunchVm = AccessViewModel(
            repository = repo,
            localStore = fakeStore,
            onStopSpoofing = {},
            todayIsoProvider = { "2030-01-01" }
        )
        assertTrue(relaunchVm.uiState.value.isAccessGranted)
        assertTrue(relaunchVm.uiState.value.isAdmin)
    }

    @Test
    fun `generated client access code validates when active and blocks when tampered or expired`() {
        val activeCode = AccessCodeCodec.generateClientCode(expiresAtIso = "2027-01-15", tag = "VIP1")
        val parsedActive = AccessCodeCodec.parseAndValidate(activeCode, todayIso = "2026-11-30")

        assertTrue(parsedActive is ParsedAccessCode.Client)
        val activeClient = parsedActive as ParsedAccessCode.Client
        assertFalse(activeClient.isExpired)
        assertEquals("2027-01-15", activeClient.expiresAtIso)

        val parsedExpired = AccessCodeCodec.parseAndValidate(activeCode, todayIso = "2027-01-16")
        assertTrue(parsedExpired is ParsedAccessCode.Client)
        assertTrue((parsedExpired as ParsedAccessCode.Client).isExpired)

        val tampered = activeCode.dropLast(1) + if (activeCode.endsWith("2")) "3" else "2"
        assertTrue(AccessCodeCodec.parseAndValidate(tampered, todayIso = "2026-11-30") is ParsedAccessCode.Unrecognized)
    }

    @Test
    fun `permanent client code validates without expiration`() {
        val permCode = AccessCodeCodec.generatePermanentClientCode(tag = "VIP9")
        assertTrue(permCode.startsWith("ANTHI-PERM-VIP9-"))

        val parsed = AccessCodeCodec.parseAndValidate(permCode, todayIso = "2035-05-01")
        assertTrue(parsed is ParsedAccessCode.Client)
        val client = parsed as ParsedAccessCode.Client
        assertTrue(client.isPermanent)
        assertFalse(client.isExpired)
        assertNull(client.expiresAtIso)
    }

    @Test
    fun `cloud codigo dto evaluates activo, permanente, vencido, and revocado properly`() {
        val activeDto = CodigoFirestoreDto(
            id = "ANTHI-20270115-VIP1-AAAA",
            codigo = "ANTHI-20270115-VIP1-AAAA",
            estado = "activo",
            duracionLabel = "1 mes",
            duracionDias = 30,
            esPermanente = false,
            fechaVencimiento = "2027-01-15"
        )
        val activeState = UserAccessRepository.evaluateCodeRecord(
            rawCode = activeDto.codigo,
            record = activeDto.toDomainRecord(),
            todayIso = "2026-12-01"
        )
        assertTrue(activeState is AccessSessionState.ClientAuthorized)
        assertEquals("2027-01-15", (activeState as AccessSessionState.ClientAuthorized).expiresAt)

        val revokedDto = activeDto.copy(estado = "revocado")
        val revokedState = UserAccessRepository.evaluateCodeRecord(
            rawCode = revokedDto.codigo,
            record = revokedDto.toDomainRecord(),
            todayIso = "2026-12-01"
        )
        assertTrue(revokedState is AccessSessionState.ClientBlocked)
        assertEquals(SubscriptionAccessStatus.REVOCADO, (revokedState as AccessSessionState.ClientBlocked).status)

        val permDto = CodigoFirestoreDto(
            id = "ANTHI-PERM-VIP1-BBBB",
            codigo = "ANTHI-PERM-VIP1-BBBB",
            estado = "activo",
            duracionLabel = "Permanente",
            duracionDias = 0,
            esPermanente = true,
            fechaVencimiento = null
        )
        val permState = UserAccessRepository.evaluateCodeRecord(
            rawCode = permDto.codigo,
            record = permDto.toDomainRecord(),
            todayIso = "2035-01-01"
        )
        assertTrue(permState is AccessSessionState.ClientAuthorized)
        assertNull((permState as AccessSessionState.ClientAuthorized).expiresAt)
    }

    @Test
    fun `access viewModel persists activation across relaunches and clears cleanly on sign out`() = runTest {
        val fakeStore = InMemoryAccessStore()
        var spoofingStoppedCount = 0
        val repo = UserAccessRepository(db = null, auth = null)

        val firstLaunchVm = AccessViewModel(
            repository = repo,
            localStore = fakeStore,
            onStopSpoofing = { spoofingStoppedCount++ },
            todayIsoProvider = { "2026-11-30" }
        )
        assertTrue(firstLaunchVm.uiState.value.session is AccessSessionState.Unactivated)
        assertFalse(firstLaunchVm.uiState.value.isAccessGranted)

        val clientCode = AccessCodeCodec.generateClientCode(expiresAtIso = "2026-12-30", tag = "C101")
        firstLaunchVm.submitAccessCode(clientCode)
        advanceUntilIdle()

        assertTrue(firstLaunchVm.uiState.value.isAccessGranted)
        assertTrue(firstLaunchVm.uiState.value.session is AccessSessionState.ClientAuthorized)

        val relaunchVm = AccessViewModel(
            repository = repo,
            localStore = fakeStore,
            onStopSpoofing = { spoofingStoppedCount++ },
            todayIsoProvider = { "2026-12-10" }
        )
        assertTrue(relaunchVm.uiState.value.isAccessGranted)
        assertTrue(relaunchVm.uiState.value.session is AccessSessionState.ClientAuthorized)

        val expiredLaunchVm = AccessViewModel(
            repository = repo,
            localStore = fakeStore,
            onStopSpoofing = { spoofingStoppedCount++ },
            todayIsoProvider = { "2027-01-05" }
        )
        assertFalse(expiredLaunchVm.uiState.value.isAccessGranted)
        assertTrue(expiredLaunchVm.uiState.value.session is AccessSessionState.ClientBlocked)
        assertEquals(
            SubscriptionAccessStatus.VENCIDO,
            (expiredLaunchVm.uiState.value.session as AccessSessionState.ClientBlocked).status
        )
        assertTrue(spoofingStoppedCount >= 1)

        expiredLaunchVm.signOutOrChangeCode()
        assertNull(fakeStore.loadSavedActivation())
        assertTrue(expiredLaunchVm.uiState.value.session is AccessSessionState.Unactivated)
    }

    @Test
    fun `active client with valid future expiry gets immediate map access`() {
        val dto = UsuarioFirestoreDto(
            id = "cliente.activo@ejemplo.com",
            email = "cliente.activo@ejemplo.com",
            uid = "uid_123",
            estado = "activo",
            fechaVencimiento = "2027-12-31"
        )
        val state = UserAccessRepository.evaluateRecord(
            rawEmail = "cliente.activo@ejemplo.com",
            record = dto.toDomainRecord(),
            todayIso = "2026-11-30"
        )

        assertTrue(state is AccessSessionState.ClientAuthorized)
        val authorized = state as AccessSessionState.ClientAuthorized
        assertEquals(SubscriptionAccessStatus.ACTIVO, authorized.status)
        assertEquals("2027-12-31", authorized.expiresAt)
    }

    @Test
    fun `active client past expiration date is automatically blocked as vencido`() {
        val record = UserAccessRecord(
            email = "expirado@ejemplo.com",
            rawStatus = SubscriptionAccessStatus.ACTIVO,
            expiresAt = "2026-11-15"
        )

        assertEquals(SubscriptionAccessStatus.VENCIDO, record.effectiveStatus("2026-11-30"))
        assertFalse(record.isAuthorized("2026-11-30"))

        val state = UserAccessRepository.evaluateRecord(
            rawEmail = "expirado@ejemplo.com",
            record = record,
            todayIso = "2026-11-30"
        )
        assertTrue(state is AccessSessionState.ClientBlocked)
        assertEquals(SubscriptionAccessStatus.VENCIDO, (state as AccessSessionState.ClientBlocked).status)
    }

    @Test
    fun `pending or missing client receives nequi paywall details`() {
        val state = UserAccessRepository.evaluateRecord(
            rawEmail = "nuevo.usuario@gmail.com",
            record = null,
            todayIso = "2026-11-30"
        )

        assertTrue(state is AccessSessionState.ClientBlocked)
        val blocked = state as AccessSessionState.ClientBlocked
        assertEquals(SubscriptionAccessStatus.PENDIENTE, blocked.status)
        assertEquals("3209217138", blocked.nequiNumber)
        assertEquals("ANDREZ LESMES", blocked.nequiHolder)
        assertEquals(AccessConfig.PLAN_PRICE_VALUE, blocked.planValue)
        assertEquals(AccessConfig.WHATSAPP_NUMBER, blocked.whatsappNumber)
    }

    private class InMemoryAccessStore : AccessPersistence {
        private var savedActivation: SavedActivation? = null
        private val entries = mutableListOf<IssuedAccessEntry>()

        override fun loadSavedActivation(): SavedActivation? = savedActivation

        override fun saveActivation(activation: SavedActivation) {
            savedActivation = activation
        }

        override fun clearActivation() {
            savedActivation = null
        }

        override fun loadIssuedEntries(): List<IssuedAccessEntry> = entries.toList()

        override fun upsertIssuedEntry(entry: IssuedAccessEntry) {
            entries.removeAll { it.id == entry.id }
            entries.add(0, entry)
        }

        override fun deleteIssuedEntry(idOrLabel: String) {
            entries.removeAll { it.id.equals(idOrLabel, ignoreCase = true) || it.label.equals(idOrLabel, ignoreCase = true) }
        }
    }
}
