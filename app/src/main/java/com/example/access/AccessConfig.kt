package com.example.access

import java.util.Locale

/**
 * Configuración central de acceso por Código de Acceso, administradores maestros y pagos Nequi
 * para GPS ANTHI.
 *
 * DÓNDE EDITAR VALORES RÁPIDOS:
 * 1. Correos y códigos maestros ("Todopoderosos"): [ADMIN_EMAILS] y [MASTER_ACCESS_CODES]
 * 2. Página web oficial / solicitud de acceso: [ACCESS_WEB_PAGE_URL]
 * 3. Valor del plan ([VALOR_PLAN]): [PLAN_PRICE_VALUE]
 * 4. WhatsApp de comprobantes ([NUMERO_WHATSAPP]): [WHATSAPP_NUMBER]
 * 5. Colección Firestore opcional de clientes: [FIRESTORE_COLLECTION_USUARIOS]
 */
object AccessConfig {

    /**
     * Tercer correo administrador maestro configurable.
     * Reemplaza este valor si deseas vincular un tercer correo específico.
     */
    const val MASTER_ADMIN_EMAIL_3 = "anthi.master3@gmail.com"

    /**
     * Canal de administradores "Todopoderoso":
     * Acceso total inmediato sin bloqueos, vencimiento ni pantalla de pago.
     */
    val ADMIN_EMAILS: Set<String> = setOf(
        "faoj2013@gmail.com",
        "gafarovargas@gmail.com",
        MASTER_ADMIN_EMAIL_3
    )

    /**
     * Códigos de acceso maestro vinculados a los correos administradores.
     * Cualquiera de estos códigos (o el correo maestro directo) da acceso total inmediato.
     */
    val MASTER_ACCESS_CODES: Map<String, String> = mapOf(
        "ADMIN-FAOJ" to "faoj2013@gmail.com",
        "ADMIN-GAFARO" to "gafarovargas@gmail.com",
        "ADMIN-MAESTRO3" to MASTER_ADMIN_EMAIL_3
    )

    // Página web del proyecto para solicitar acceso o descargar actualizaciones
    const val ACCESS_WEB_PAGE_URL = "https://thiago8a2026.github.io/GPS-RADAR/"

    // Colección de Firestore (opcional si Firebase está configurado en la compilación)
    const val FIRESTORE_COLLECTION_USUARIOS = "usuarios"

    // Datos oficiales de consignación Nequi
    const val NEQUI_NUMBER = "3209217138"
    const val NEQUI_ACCOUNT_HOLDER = "ANDREZ LESMES"

    // [VALOR_PLAN]: Cambia aquí el valor mostrado del plan mensual
    const val PLAN_PRICE_VALUE = "$25.000 COP / mes"

    // [NUMERO_WHATSAPP]: Número de WhatsApp con código de país sin '+' (ej. 573209217138)
    const val WHATSAPP_NUMBER = "573209217138"

    fun normalizeEmail(email: String): String = email.trim().lowercase(Locale.ROOT)

    fun normalizeCode(code: String): String =
        code.trim().uppercase(Locale.ROOT).replace(" ", "")

    fun isAdminEmail(email: String): Boolean {
        val normalized = normalizeEmail(email)
        return normalized.isNotEmpty() && ADMIN_EMAILS.contains(normalized)
    }

    /**
     * Si [rawInput] corresponde a un código maestro (ej. `ADMIN-FAOJ`) o directamente a un
     * correo administrador autorizado, devuelve el correo maestro normalizado; de lo contrario `null`.
     */
    fun resolveMasterAdminEmail(rawInput: String): String? {
        val normalizedEmail = normalizeEmail(rawInput)
        if (isAdminEmail(normalizedEmail)) {
            return normalizedEmail
        }
        val normalizedCode = normalizeCode(rawInput)
        return MASTER_ACCESS_CODES[normalizedCode]
    }

    /**
     * Devuelve el código maestro canónico asociado a [rawInput], si aplica.
     */
    fun resolveMasterCode(rawInput: String): String? {
        val normalizedCode = normalizeCode(rawInput)
        if (MASTER_ACCESS_CODES.containsKey(normalizedCode)) {
            return normalizedCode
        }
        val normalizedEmail = normalizeEmail(rawInput)
        return MASTER_ACCESS_CODES.entries.firstOrNull { it.value == normalizedEmail }?.key
    }
}
