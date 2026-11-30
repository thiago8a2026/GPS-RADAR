package com.example.access

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessRepositoryTest {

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

        assertTrue(admin1 is AccessSessionState.AdminAuthorized)
        assertEquals("faoj2013@gmail.com", (admin1 as AccessSessionState.AdminAuthorized).email)

        assertTrue(admin2 is AccessSessionState.AdminAuthorized)
        assertEquals("gafarovargas@gmail.com", (admin2 as AccessSessionState.AdminAuthorized).email)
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
}
