package com.example.access

import java.util.Locale

/**
 * Configuración central de acceso Opción A (Firebase Auth + Cloud Firestore) para GPS ANTHI.
 *
 * DÓNDE EDITAR VALORES RÁPIDOS:
 * 1. Correos administradores ("Todopoderosos"): [ADMIN_EMAILS]
 * 2. Valor del plan ([VALOR_PLAN]): [PLAN_PRICE_VALUE]
 * 3. WhatsApp de comprobantes ([NUMERO_WHATSAPP]): [WHATSAPP_NUMBER]
 * 4. Colección Firestore de clientes: [FIRESTORE_COLLECTION_USUARIOS]
 */
object AccessConfig {

    /**
     * Canal de administradores "Todopoderoso":
     * Acceso total inmediato sin bloqueos ni pantalla de pago, con gestión de usuarios en Firestore.
     */
    val ADMIN_EMAILS: Set<String> = setOf(
        "faoj2013@gmail.com",
        "gafarovargas@gmail.com"
    )

    // Colección de Firestore (un documento por correo normalizado)
    const val FIRESTORE_COLLECTION_USUARIOS = "usuarios"

    // Datos oficiales de consignación Nequi
    const val NEQUI_NUMBER = "3209217138"
    const val NEQUI_ACCOUNT_HOLDER = "ANDREZ LESMES"

    // [VALOR_PLAN]: Cambia aquí el valor mostrado del plan mensual
    const val PLAN_PRICE_VALUE = "$25.000 COP / mes"

    // [NUMERO_WHATSAPP]: Número de WhatsApp con código de país sin '+' (ej. 573209217138)
    const val WHATSAPP_NUMBER = "573209217138"

    fun normalizeEmail(email: String): String = email.trim().lowercase(Locale.ROOT)

    fun isAdminEmail(email: String): Boolean {
        val normalized = normalizeEmail(email)
        return normalized.isNotEmpty() && ADMIN_EMAILS.contains(normalized)
    }
}
