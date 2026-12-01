package com.example.access

import android.content.Context
import com.example.GpsAnthiApp
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Repositorio de Cloud Firestore para validar códigos de licencia (`codigos/{codeId}`) y
 * sincronizar suscripciones Nequi (`usuarios/{emailId}`) cuando Firebase está disponible.
 *
 * Si Firebase no está configurado o el dispositivo está sin conexión, degrada de forma segura
 * permitiendo códigos maestros y códigos determinísticos sin bloquear ni provocar cierres.
 */
class UserAccessRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = null
) {
    constructor(context: Context) : this(
        db = safeCreateFirestore(context),
        auth = safeResolveAuth(context)
    )

    private fun resolveAuth(): FirebaseAuth? =
        auth ?: runCatching { Firebase.auth }.getOrNull()

    fun isCloudSyncAvailable(): Boolean {
        return db != null && resolveAuth()?.currentUser?.uid?.isNotBlank() == true
    }

    /**
     * Permite consultar la colección sin PII `codigos/{codeId}` directamente desde la APK
     * siempre que Cloud Firestore esté configurado en la compilación.
     */
    fun isCodeCloudLookupAvailable(): Boolean = db != null

    private fun requireFirestore(): FirebaseFirestore {
        return db ?: throw IllegalStateException(
            "Cloud Firestore no está configurado en esta compilación."
        )
    }

    private fun requireUserId(): String {
        return resolveAuth()?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Sesión en la nube no activa; operando con validación local.")
    }

    /**
     * Consulta en Firestore el documento puntual `codigos/{codeId}` para validar códigos
     * emitidos o revocados desde el panel administrador web.
     */
    suspend fun fetchCodeRecordFromCloud(
        rawCode: String,
        forceServerRefresh: Boolean = true,
        todayIso: String = AccessDateHelper.todayIsoDate()
    ): Result<AccessSessionState> {
        AccessConfig.resolveMasterAdminEmail(rawCode)?.let { adminEmail ->
            return Result.success(
                AccessSessionState.AdminAuthorized(
                    email = adminEmail,
                    accessCode = AccessConfig.resolveMasterCode(rawCode) ?: adminEmail
                )
            )
        }

        val cleanCode = AccessConfig.normalizeCode(rawCode)
        val docPath = "${COLLECTION_CODIGOS}/$cleanCode"
        return try {
            val firestore = requireFirestore()
            val source = if (forceServerRefresh) Source.SERVER else Source.DEFAULT
            val snapshot = firestore.collection(COLLECTION_CODIGOS)
                .document(cleanCode)
                .get(source)
                .await()

            if (!snapshot.exists()) {
                return Result.failure(NoSuchElementException("Código no registrado en Firestore."))
            }

            val record = snapshot.toObject(
                CodigoFirestoreDto::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.toDomainRecord()
                ?: return Result.failure(IllegalStateException("Formato de licencia inválido en Firestore."))

            Result.success(evaluateCodeRecord(cleanCode, record, todayIso))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is NoSuchElementException) {
                handleFirestoreError(e, OperationType.GET, docPath)
            }
            Result.failure(e)
        }
    }

    /**
     * Registra/sincroniza de forma segura en Firestore la activación de un código maestro
     * (`ANTHI8A2026` o `GAFARO2026`) cuando el dispositivo tiene conexión y sesión activa.
     * Nunca bloquea la entrada al mapa si Firebase está sin conexión o sin sesión Auth.
     */
    suspend fun syncMasterAdminActivationIfConnected(
        adminEmail: String,
        masterCode: String
    ): Result<Unit> {
        val cleanEmail = AccessConfig.normalizeEmail(adminEmail)
        val cleanCode = AccessConfig.normalizeCode(masterCode)
        val firestore = db ?: return Result.success(Unit)
        return try {
            if (isCloudSyncAvailable()) {
                val userRef = firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                    .document(cleanEmail)
                val existingUser = userRef.get().await()
                if (!existingUser.exists()) {
                    userRef.set(
                        mapOf(
                            "email" to cleanEmail,
                            "codigoAcceso" to cleanCode,
                            "estado" to SubscriptionAccessStatus.ACTIVO.firestoreValue,
                            "esPermanente" to true,
                            "notas" to "Superadministrador maestro permanente",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    userRef.update(
                        mapOf(
                            "codigoAcceso" to cleanCode,
                            "estado" to SubscriptionAccessStatus.ACTIVO.firestoreValue,
                            "esPermanente" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }

                val codeRef = firestore.collection(COLLECTION_CODIGOS).document(cleanCode)
                if (!codeRef.get().await().exists()) {
                    codeRef.set(
                        mapOf(
                            "codigo" to cleanCode,
                            "estado" to SubscriptionAccessStatus.ACTIVO.firestoreValue,
                            "duracionLabel" to "Maestro Permanente",
                            "duracionDias" to 0,
                            "esPermanente" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                // Verifica disponibilidad de lectura del código maestro sin exigir Auth en la APK
                firestore.collection(COLLECTION_CODIGOS)
                    .document(cleanCode)
                    .get(Source.SERVER)
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$COLLECTION_CODIGOS/$cleanCode")
            Result.failure(e)
        }
    }

    suspend fun fetchClientRecordByIdentifier(
        rawIdentifier: String,
        forceServerRefresh: Boolean = false,
        todayIso: String = AccessDateHelper.todayIsoDate()
    ): Result<AccessSessionState> {
        val cleanEmail = AccessConfig.normalizeEmail(rawIdentifier)
        val docPath = "${AccessConfig.FIRESTORE_COLLECTION_USUARIOS}/$cleanEmail"
        return try {
            AccessConfig.resolveMasterAdminEmail(rawIdentifier)?.let { adminEmail ->
                return Result.success(
                    AccessSessionState.AdminAuthorized(
                        email = adminEmail,
                        accessCode = AccessConfig.resolveMasterCode(rawIdentifier) ?: adminEmail
                    )
                )
            }

            requireUserId()
            val firestore = requireFirestore()
            val source = if (forceServerRefresh) Source.SERVER else Source.DEFAULT

            val snapshot = firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                .document(cleanEmail)
                .get(source)
                .await()

            val record = if (snapshot.exists()) {
                snapshot.toObject(
                    UsuarioFirestoreDto::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDomainRecord()
            } else {
                null
            }

            if (record == null) {
                return Result.failure(IllegalArgumentException("Código o registro no encontrado en Firestore."))
            }

            Result.success(evaluateRecord(cleanEmail, record, todayIso))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    fun observeAllUsers(): Flow<List<UserAccessRecord>> {
        if (!isCloudSyncAvailable()) {
            return flowOf(emptyList())
        }
        return flow {
            val uid = requireUserId()
            val firestore = requireFirestore()
            val path = AccessConfig.FIRESTORE_COLLECTION_USUARIOS

            emitAll(
                firestore.collection(path)
                    .snapshots()
                    .map { querySnapshot ->
                        querySnapshot.documents
                            .mapNotNull { doc ->
                                doc.toObject(
                                    UsuarioFirestoreDto::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )?.toDomainRecord()
                            }
                            .sortedWith(
                                compareBy<UserAccessRecord> { it.effectiveStatus().ordinal }
                                    .thenBy { it.email }
                            )
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && resolveAuth()?.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                        }
                        emit(emptyList())
                    }
            )
        }
    }

    suspend fun adminUpsertUser(
        rawEmail: String,
        status: SubscriptionAccessStatus,
        expiresAt: String?,
        notes: String = "",
        accessCode: String = "",
        isPermanent: Boolean = false
    ): Result<Unit> {
        val cleanEmail = AccessConfig.normalizeEmail(rawEmail)
        var docPath = "${AccessConfig.FIRESTORE_COLLECTION_USUARIOS}/$cleanEmail"
        return try {
            requireUserId()
            val firestore = requireFirestore()
            require(cleanEmail.isNotBlank() && cleanEmail.length <= 254) {
                "Correo electrónico inválido."
            }
            val cleanExpiry = if (isPermanent) null else expiresAt?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanExpiry != null) {
                require(AccessDateHelper.isValidIsoDate(cleanExpiry)) {
                    "La fecha de vencimiento debe tener formato YYYY-MM-DD."
                }
            }
            val cleanNotes = notes.trim().take(300)
            val cleanCode = AccessConfig.normalizeCode(accessCode)
            val mappedStatus = if (status == SubscriptionAccessStatus.REVOCADO) {
                SubscriptionAccessStatus.VENCIDO
            } else {
                status
            }

            val docRef = firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                .document(cleanEmail)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                val updatePayload = mutableMapOf<String, Any>(
                    "estado" to mappedStatus.firestoreValue,
                    "esPermanente" to isPermanent,
                    "notas" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanCode.isNotEmpty()) {
                    updatePayload["codigoAcceso"] = cleanCode
                }
                if (cleanExpiry != null) {
                    updatePayload["fechaVencimiento"] = cleanExpiry
                } else {
                    updatePayload["fechaVencimiento"] = FieldValue.delete()
                }
                docRef.update(updatePayload).await()
            } else {
                @Suppress("UNCHECKED_CAST")
                val createPayload = mapOf(
                    "email" to cleanEmail,
                    "codigoAcceso" to cleanCode.ifEmpty { null },
                    "estado" to mappedStatus.firestoreValue,
                    "fechaVencimiento" to cleanExpiry,
                    "esPermanente" to isPermanent,
                    "notas" to cleanNotes.ifEmpty { null },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(createPayload).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteUser(rawEmail: String): Result<Unit> {
        val cleanEmail = AccessConfig.normalizeEmail(rawEmail)
        var docPath = "${AccessConfig.FIRESTORE_COLLECTION_USUARIOS}/$cleanEmail"
        return try {
            requireUserId()
            val firestore = requireFirestore()
            require(cleanEmail.isNotBlank()) { "El identificador no puede estar vacío." }
            val docRef = firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                .document(cleanEmail)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val COLLECTION_CODIGOS = "codigos"

        fun safeCreateFirestore(context: Context): FirebaseFirestore? {
            if (!GpsAnthiApp.ensureFirebaseInitializedSafely(context)) {
                return null
            }
            return runCatching {
                val appCtx = context.applicationContext ?: context
                val databaseId = runCatching {
                    appCtx.getString(R.string.firestore_database_id).trim()
                }.getOrDefault("")
                if (databaseId.isNotEmpty()) {
                    FirebaseFirestore.getInstance(databaseId)
                } else {
                    FirebaseFirestore.getInstance()
                }
            }.getOrNull()
        }

        private fun safeResolveAuth(context: Context): FirebaseAuth? {
            if (!GpsAnthiApp.ensureFirebaseInitializedSafely(context)) {
                return null
            }
            return runCatching { Firebase.auth }.getOrNull()
        }

        fun evaluateCodeRecord(
            rawCode: String,
            record: UserAccessRecord,
            todayIso: String = AccessDateHelper.todayIsoDate()
        ): AccessSessionState {
            val cleanCode = AccessConfig.normalizeCode(rawCode)
            val effective = record.effectiveStatus(todayIso)
            return when (effective) {
                SubscriptionAccessStatus.ACTIVO -> AccessSessionState.ClientAuthorized(
                    email = cleanCode,
                    status = SubscriptionAccessStatus.ACTIVO,
                    expiresAt = if (record.permanent) null else record.expiresAt,
                    accessCode = cleanCode
                )

                SubscriptionAccessStatus.REVOCADO -> AccessSessionState.ClientBlocked(
                    email = cleanCode,
                    status = SubscriptionAccessStatus.REVOCADO,
                    expiresAt = record.expiresAt,
                    accessCode = cleanCode,
                    errorMessage = "Este código fue revocado por el administrador. Solicita uno nuevo por Nequi o en la web."
                )

                SubscriptionAccessStatus.VENCIDO -> AccessSessionState.ClientBlocked(
                    email = cleanCode,
                    status = SubscriptionAccessStatus.VENCIDO,
                    expiresAt = record.expiresAt,
                    accessCode = cleanCode,
                    errorMessage = record.expiresAt?.let { exp ->
                        "Tu código venció el $exp. Renueva por Nequi o ingresa un nuevo código."
                    } ?: "Este código ya venció. Renueva tu plan por Nequi."
                )

                SubscriptionAccessStatus.PENDIENTE -> AccessSessionState.ClientBlocked(
                    email = cleanCode,
                    status = SubscriptionAccessStatus.PENDIENTE,
                    expiresAt = record.expiresAt,
                    accessCode = cleanCode,
                    errorMessage = "Este código aún está pendiente de activación."
                )
            }
        }

        fun evaluateRecord(
            rawEmail: String,
            record: UserAccessRecord?,
            todayIso: String = AccessDateHelper.todayIsoDate()
        ): AccessSessionState {
            val normalizedEmail = AccessConfig.normalizeEmail(rawEmail)
            if (AccessConfig.isAdminEmail(normalizedEmail)) {
                return AccessSessionState.AdminAuthorized(
                    email = normalizedEmail,
                    accessCode = AccessConfig.resolveMasterCode(normalizedEmail) ?: normalizedEmail
                )
            }

            if (record != null && record.isAuthorized(todayIso)) {
                return AccessSessionState.ClientAuthorized(
                    email = normalizedEmail,
                    status = SubscriptionAccessStatus.ACTIVO,
                    expiresAt = if (record.permanent) null else record.expiresAt,
                    accessCode = record.accessCode
                )
            }

            return AccessSessionState.ClientBlocked(
                email = normalizedEmail,
                status = record?.effectiveStatus(todayIso) ?: SubscriptionAccessStatus.PENDIENTE,
                expiresAt = record?.expiresAt,
                accessCode = record?.accessCode.orEmpty(),
                planValue = AccessConfig.PLAN_PRICE_VALUE,
                whatsappNumber = AccessConfig.WHATSAPP_NUMBER,
                nequiNumber = AccessConfig.NEQUI_NUMBER,
                nequiHolder = AccessConfig.NEQUI_ACCOUNT_HOLDER
            )
        }
    }
}
