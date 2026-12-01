package com.example.access

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

sealed interface ParsedAccessCode {
    data class MasterAdmin(
        val adminEmail: String,
        val canonicalCode: String
    ) : ParsedAccessCode

    data class Client(
        val canonicalCode: String,
        val expiresAtIso: String?,
        val isExpired: Boolean
    ) : ParsedAccessCode {
        val isPermanent: Boolean get() = expiresAtIso == null
    }

    data object Unrecognized : ParsedAccessCode
}

/**
 * Generador y validador determinístico de Códigos de Acceso de cliente para GPS ANTHI.
 *
 * Formatos soportados (compatibles 1:1 entre la página web y la APK):
 * - Maestros: `ADMIN-FAOJ`, `ADMIN-GAFARO`, `ADMIN-MAESTRO3` (o su correo vinculado directo).
 * - Cliente con vigencia: `ANTHI-YYYYMMDD-TAG4-CHK4` (15 días, 1 mes, 2 meses, 1 año, etc.).
 * - Cliente permanente: `ANTHI-PERM-TAG4-CHK4`.
 * - Cliente compacto: `ANTHI-YYYYMMDD-CHK4`.
 *
 * Funciona 100 % tanto con Firestore como sin conexión, garantizando verificación instantánea.
 */
object AccessCodeCodec {

    private const val CODE_PREFIX = "ANTHI"
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val CLIENT_SIGNATURE_CONTEXT = "GPS-ANTHI-ACCESS-V1::"

    private val TAGGED_REGEX = Regex("^ANTHI-(\\d{8})-([A-Z0-9]{2,6})-([A-Z2-9]{4})$")
    private val COMPACT_REGEX = Regex("^ANTHI-(\\d{8})-([A-Z2-9]{4})$")
    private val PERMANENT_REGEX = Regex("^ANTHI-PERM-([A-Z0-9]{2,6})-([A-Z2-9]{4})$")
    private val secureRandom = SecureRandom()

    fun randomTag(length: Int = 4): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)])
        }
        return sb.toString()
    }

    /**
     * Genera un código de cliente válido hasta [expiresAtIso] (`YYYY-MM-DD`).
     */
    fun generateClientCode(
        expiresAtIso: String,
        tag: String? = randomTag()
    ): String {
        val cleanExpiry = expiresAtIso.trim()
        require(AccessDateHelper.isValidIsoDate(cleanExpiry)) {
            "Fecha de vencimiento inválida ($expiresAtIso). Usa YYYY-MM-DD."
        }
        val compactDate = cleanExpiry.replace("-", "")
        val cleanTag = tag?.trim()?.uppercase(Locale.ROOT)
            ?.filter { it.isLetterOrDigit() }
            ?.takeIf { it.length in 2..6 }

        return if (cleanTag != null) {
            val payload = "$compactDate-$cleanTag"
            val checksum = computeChecksum(payload)
            "$CODE_PREFIX-$compactDate-$cleanTag-$checksum"
        } else {
            val checksum = computeChecksum(compactDate)
            "$CODE_PREFIX-$compactDate-$checksum"
        }
    }

    /**
     * Genera un código de cliente permanente (sin fecha de vencimiento).
     */
    fun generatePermanentClientCode(tag: String? = randomTag()): String {
        val cleanTag = tag?.trim()?.uppercase(Locale.ROOT)
            ?.filter { it.isLetterOrDigit() }
            ?.takeIf { it.length in 2..6 }
            ?: randomTag()
        val checksum = computeChecksum("PERM-$cleanTag")
        return "$CODE_PREFIX-PERM-$cleanTag-$checksum"
    }

    fun generateClientCodeForDays(
        daysValid: Int,
        baseEpochMs: Long = System.currentTimeMillis(),
        tag: String? = randomTag()
    ): Pair<String, String> {
        val expiryIso = AccessDateHelper.addDaysIsoDate(daysValid, baseEpochMs)
        val code = generateClientCode(expiryIso, tag)
        return code to expiryIso
    }

    fun parseAndValidate(
        rawInput: String,
        todayIso: String = AccessDateHelper.todayIsoDate()
    ): ParsedAccessCode {
        val masterEmail = AccessConfig.resolveMasterAdminEmail(rawInput)
        if (masterEmail != null) {
            val masterCode = AccessConfig.resolveMasterCode(rawInput) ?: masterEmail
            return ParsedAccessCode.MasterAdmin(
                adminEmail = masterEmail,
                canonicalCode = masterCode
            )
        }

        val normalized = AccessConfig.normalizeCode(rawInput)

        val permanentMatch = PERMANENT_REGEX.matchEntire(normalized)
        if (permanentMatch != null) {
            val tag = permanentMatch.groupValues[1]
            val providedChk = permanentMatch.groupValues[2]
            val expectedChk = computeChecksum("PERM-$tag")
            if (providedChk != expectedChk) {
                return ParsedAccessCode.Unrecognized
            }
            return ParsedAccessCode.Client(
                canonicalCode = normalized,
                expiresAtIso = null,
                isExpired = false
            )
        }

        val taggedMatch = TAGGED_REGEX.matchEntire(normalized)
        if (taggedMatch != null) {
            val compactDate = taggedMatch.groupValues[1]
            val tag = taggedMatch.groupValues[2]
            val providedChk = taggedMatch.groupValues[3]
            val isoDate = toIsoDateOrNull(compactDate) ?: return ParsedAccessCode.Unrecognized
            val expectedChk = computeChecksum("$compactDate-$tag")
            if (providedChk != expectedChk) {
                return ParsedAccessCode.Unrecognized
            }
            return ParsedAccessCode.Client(
                canonicalCode = normalized,
                expiresAtIso = isoDate,
                isExpired = AccessDateHelper.isExpiredDate(isoDate, todayIso)
            )
        }

        val compactMatch = COMPACT_REGEX.matchEntire(normalized)
        if (compactMatch != null) {
            val compactDate = compactMatch.groupValues[1]
            val providedChk = compactMatch.groupValues[2]
            val isoDate = toIsoDateOrNull(compactDate) ?: return ParsedAccessCode.Unrecognized
            val expectedChk = computeChecksum(compactDate)
            if (providedChk != expectedChk) {
                return ParsedAccessCode.Unrecognized
            }
            return ParsedAccessCode.Client(
                canonicalCode = normalized,
                expiresAtIso = isoDate,
                isExpired = AccessDateHelper.isExpiredDate(isoDate, todayIso)
            )
        }

        return ParsedAccessCode.Unrecognized
    }

    private fun toIsoDateOrNull(compactDate: String): String? {
        if (compactDate.length != 8) return null
        val iso = "${compactDate.substring(0, 4)}-${compactDate.substring(4, 6)}-${compactDate.substring(6, 8)}"
        return iso.takeIf { AccessDateHelper.isValidIsoDate(it) }
    }

    private fun computeChecksum(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((CLIENT_SIGNATURE_CONTEXT + payload).toByteArray(Charsets.UTF_8))
        return buildString(4) {
            for (index in 0 until 4) {
                val byteVal = digest[index].toInt() and 0xFF
                append(CODE_ALPHABET[byteVal % CODE_ALPHABET.length])
            }
        }
    }
}
