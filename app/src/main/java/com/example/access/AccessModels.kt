package com.example.access

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class SubscriptionAccessStatus(
    val firestoreValue: String,
    val displayLabel: String
) {
    ACTIVO("activo", "Activo"),
    PENDIENTE("pendiente", "Pendiente"),
    VENCIDO("vencido", "Vencido");

    companion object {
        fun fromString(raw: String?): SubscriptionAccessStatus {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)
            return when (normalized) {
                "activo", "active" -> ACTIVO
                "vencido", "expired", "expirado" -> VENCIDO
                else -> PENDIENTE
            }
        }
    }
}

object AccessDateHelper {
    private const val ISO_DATE_PATTERN = "yyyy-MM-dd"

    fun todayIsoDate(nowEpochMs: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
            isLenient = false
        }
        return formatter.format(Date(nowEpochMs))
    }

    fun addDaysIsoDate(days: Int, baseEpochMs: Long = System.currentTimeMillis()): String {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = baseEpochMs
            add(Calendar.DAY_OF_YEAR, days)
        }
        val formatter = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
            isLenient = false
        }
        return formatter.format(calendar.time)
    }

    fun isValidIsoDate(value: String?): Boolean {
        val trimmed = value?.trim().orEmpty()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) return false
        return runCatching {
            val formatter = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
                isLenient = false
            }
            formatter.parse(trimmed) != null
        }.getOrDefault(false)
    }

    /**
     * Devuelve true si [expiresAtIso] representa una fecha estrictamente anterior a [todayIso].
     */
    fun isExpiredDate(expiresAtIso: String?, todayIso: String = todayIsoDate()): Boolean {
        val cleanExpiry = expiresAtIso?.trim().orEmpty()
        if (!isValidIsoDate(cleanExpiry)) return false
        return cleanExpiry < todayIso
    }

    fun daysRemaining(expiresAtIso: String?, nowEpochMs: Long = System.currentTimeMillis()): Long? {
        val cleanExpiry = expiresAtIso?.trim().orEmpty()
        if (!isValidIsoDate(cleanExpiry)) return null
        val formatter = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
            isLenient = false
        }
        val expiryTime = runCatching { formatter.parse(cleanExpiry)?.time }.getOrNull() ?: return null
        val todayTime = runCatching { formatter.parse(todayIsoDate(nowEpochMs))?.time }.getOrNull() ?: return null
        return (expiryTime - todayTime) / 86_400_000L
    }
}

/**
 * Modelo Firestore 1:1 con la colección `usuarios/{emailId}`.
 * Incluye valores por defecto, @Keep y @IgnoreExtraProperties para deserialización segura.
 */
@Keep
@IgnoreExtraProperties
data class UsuarioFirestoreDto(
    @DocumentId val id: String = "",
    val email: String = "",
    val uid: String = "",
    val codigoAcceso: String = "",
    val estado: String = SubscriptionAccessStatus.PENDIENTE.firestoreValue,
    val fechaVencimiento: String? = null,
    val expiresAt: String? = null,
    val notas: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomainRecord(): UserAccessRecord {
        val resolvedEmail = AccessConfig.normalizeEmail(email.ifBlank { id })
        val resolvedExpiry = fechaVencimiento?.trim()?.takeIf { it.isNotEmpty() }
            ?: expiresAt?.trim()?.takeIf { it.isNotEmpty() }
        return UserAccessRecord(
            email = resolvedEmail,
            uid = uid.trim(),
            accessCode = AccessConfig.normalizeCode(codigoAcceso),
            rawStatus = SubscriptionAccessStatus.fromString(estado),
            expiresAt = resolvedExpiry,
            notes = notas.trim(),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }
}

data class UserAccessRecord(
    val email: String,
    val uid: String = "",
    val accessCode: String = "",
    val rawStatus: SubscriptionAccessStatus,
    val expiresAt: String? = null,
    val notes: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun effectiveStatus(todayIso: String = AccessDateHelper.todayIsoDate()): SubscriptionAccessStatus {
        return when (rawStatus) {
            SubscriptionAccessStatus.VENCIDO -> SubscriptionAccessStatus.VENCIDO
            SubscriptionAccessStatus.PENDIENTE -> SubscriptionAccessStatus.PENDIENTE
            SubscriptionAccessStatus.ACTIVO -> {
                if (AccessDateHelper.isExpiredDate(expiresAt, todayIso)) {
                    SubscriptionAccessStatus.VENCIDO
                } else {
                    SubscriptionAccessStatus.ACTIVO
                }
            }
        }
    }

    fun isAuthorized(todayIso: String = AccessDateHelper.todayIsoDate()): Boolean {
        return effectiveStatus(todayIso) == SubscriptionAccessStatus.ACTIVO
    }
}

sealed interface AccessSessionState {
    data object Unactivated : AccessSessionState

    data class Checking(val email: String) : AccessSessionState

    data class AdminAuthorized(
        val email: String,
        val accessCode: String = ""
    ) : AccessSessionState

    data class ClientAuthorized(
        val email: String,
        val status: SubscriptionAccessStatus,
        val expiresAt: String?,
        val accessCode: String = ""
    ) : AccessSessionState

    data class ClientBlocked(
        val email: String,
        val status: SubscriptionAccessStatus,
        val expiresAt: String?,
        val accessCode: String = "",
        val planValue: String = AccessConfig.PLAN_PRICE_VALUE,
        val whatsappNumber: String = AccessConfig.WHATSAPP_NUMBER,
        val nequiNumber: String = AccessConfig.NEQUI_NUMBER,
        val nequiHolder: String = AccessConfig.NEQUI_ACCOUNT_HOLDER,
        val errorMessage: String? = null
    ) : AccessSessionState
}
