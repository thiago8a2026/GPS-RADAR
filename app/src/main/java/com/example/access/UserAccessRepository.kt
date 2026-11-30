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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Repositorio Cloud Firestore para gestión de suscripciones Nequi en la colección `usuarios`.
 * Siempre utiliza la base de datos configurada en `R.string.firestore_database_id` de forma segura.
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

    private fun requireFirestore(): FirebaseFirestore {
        return db ?: throw IllegalStateException(
            "Cloud Firestore no está inicializado en esta compilación."
        )
    }

    private fun requireUserId(): String {
        return resolveAuth()?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("El usuario debe iniciar sesión con Google antes de acceder a Firestore.")
    }

    suspend fun ensureAndFetchClientAccess(
        rawEmail: String,
        uid: String,
        forceServerRefresh: Boolean = false,
        todayIso: String = AccessDateHelper.todayIsoDate()
    ): Result<AccessSessionState> {
        val normalizedEmail = AccessConfig.normalizeEmail(rawEmail)
        val docPath = "${AccessConfig.FIRESTORE_COLLECTION_USUARIOS}/$normalizedEmail"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "La sesión de usuario cambió; se cancela la consulta." }
            require(normalizedEmail.isNotBlank()) { "El correo autenticado no puede estar vacío." }

            if (AccessConfig.isAdminEmail(normalizedEmail)) {
                return Result.success(AccessSessionState.AdminAuthorized(email = normalizedEmail))
            }

            val firestore = requireFirestore()
            val docRef = firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                .document(normalizedEmail)
            val source = if (forceServerRefresh) Source.SERVER else Source.DEFAULT
            val snapshot = docRef.get(source).await()

            val record = if (!snapshot.exists()) {
                val createPayload = mapOf(
                    "email" to normalizedEmail,
                    "uid" to activeUid,
                    "estado" to SubscriptionAccessStatus.PENDIENTE.firestoreValue,
                    "notas" to "Registro automático Google",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
                UserAccessRecord(
                    email = normalizedEmail,
                    uid = activeUid,
                    rawStatus = SubscriptionAccessStatus.PENDIENTE,
                    expiresAt = null,
                    notes = "Registro automático Google"
                )
            } else {
                snapshot.toObject(
                    UsuarioFirestoreDto::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDomainRecord() ?: UserAccessRecord(
                    email = normalizedEmail,
                    uid = activeUid,
                    rawStatus = SubscriptionAccessStatus.PENDIENTE
                )
            }

            Result.success(evaluateRecord(normalizedEmail, record, todayIso))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    fun observeClientRecord(rawEmail: String): Flow<UserAccessRecord?> = flow {
        val uid = requireUserId()
        val firestore = requireFirestore()
        val normalizedEmail = AccessConfig.normalizeEmail(rawEmail)
        val docPath = "${AccessConfig.FIRESTORE_COLLECTION_USUARIOS}/$normalizedEmail"

        emitAll(
            firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                .document(normalizedEmail)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        null
                    } else {
                        snapshot.toObject(
                            UsuarioFirestoreDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.toDomainRecord()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && resolveAuth()?.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docPath)
                    }
                    throw error
                }
        )
    }

    fun observeAllUsers(): Flow<List<UserAccessRecord>> = flow {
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
                    throw error
                }
        )
    }

    suspend fun adminUpsertUser(
        rawEmail: String,
        status: SubscriptionAccessStatus,
        expiresAt: String?,
        notes: String = ""
    ): Result<Unit> {
        val cleanEmail = AccessConfig.normalizeEmail(rawEmail)
        var docPath = "${AccessConfig.FIRESTORE_COLLECTION_USUARIOS}/$cleanEmail"
        return try {
            requireUserId()
            val firestore = requireFirestore()
            require(cleanEmail.isNotBlank() && cleanEmail.length <= 254) {
                "Correo electrónico inválido."
            }
            val cleanExpiry = expiresAt?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanExpiry != null) {
                require(AccessDateHelper.isValidIsoDate(cleanExpiry)) {
                    "La fecha de vencimiento debe tener formato YYYY-MM-DD."
                }
            }
            val cleanNotes = notes.trim().take(300)

            val docRef = firestore.collection(AccessConfig.FIRESTORE_COLLECTION_USUARIOS)
                .document(cleanEmail)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                val updatePayload = mutableMapOf<String, Any>(
                    "estado" to status.firestoreValue,
                    "notas" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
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
                    "estado" to status.firestoreValue,
                    "fechaVencimiento" to cleanExpiry,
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
            require(cleanEmail.isNotBlank()) { "El correo no puede estar vacío." }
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

        fun evaluateRecord(
            rawEmail: String,
            record: UserAccessRecord?,
            todayIso: String = AccessDateHelper.todayIsoDate()
        ): AccessSessionState {
            val normalizedEmail = AccessConfig.normalizeEmail(rawEmail)
            if (AccessConfig.isAdminEmail(normalizedEmail)) {
                return AccessSessionState.AdminAuthorized(email = normalizedEmail)
            }

            if (record != null && record.isAuthorized(todayIso)) {
                return AccessSessionState.ClientAuthorized(
                    email = normalizedEmail,
                    status = SubscriptionAccessStatus.ACTIVO,
                    expiresAt = record.expiresAt
                )
            }

            return AccessSessionState.ClientBlocked(
                email = normalizedEmail,
                status = record?.effectiveStatus(todayIso) ?: SubscriptionAccessStatus.PENDIENTE,
                expiresAt = record?.expiresAt,
                planValue = AccessConfig.PLAN_PRICE_VALUE,
                whatsappNumber = AccessConfig.WHATSAPP_NUMBER,
                nequiNumber = AccessConfig.NEQUI_NUMBER,
                nequiHolder = AccessConfig.NEQUI_ACCOUNT_HOLDER
            )
        }
    }
}
