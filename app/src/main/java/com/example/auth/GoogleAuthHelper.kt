package com.example.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.GpsAnthiApp
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "Auth"
private const val WEB_CLIENT_ID_RESOURCE_NAME = "default_web_client_id"
private const val FALLBACK_WEB_CLIENT_ID_RESOURCE_NAME = "fallback_web_client_id"

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    try {
        addAuthStateListener(listener)
    } catch (t: Throwable) {
        Log.w(AUTH_TAG, "No se pudo registrar AuthStateListener: ${t.message}")
        trySend(null)
    }
    awaitClose {
        runCatching { removeAuthStateListener(listener) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun safeCreateCredentialManager(context: Context): CredentialManager? {
    return try {
        CredentialManager.create(context)
    } catch (t: Throwable) {
        Log.w(AUTH_TAG, "CredentialManager no disponible: ${t.message}")
        null
    }
}

fun safeGetFirebaseAuth(context: Context): FirebaseAuth? {
    val ready = GpsAnthiApp.ensureFirebaseInitializedSafely(context)
    if (!ready) return null
    return try {
        Firebase.auth
    } catch (t: Throwable) {
        Log.w(AUTH_TAG, "FirebaseAuth no disponible: ${t.message}")
        null
    }
}

/**
 * Resuelve `default_web_client_id` en tiempo de ejecución para que el proyecto compile
 * y arranque sin cierres incluso cuando `google-services.json` no está configurado aún.
 */
@SuppressLint("DiscouragedApi")
internal fun resolveDefaultWebClientId(context: Context): String {
    val appContext = context.applicationContext ?: context
    val resources = appContext.resources
    val packageName = appContext.packageName

    val candidates = listOf(
        WEB_CLIENT_ID_RESOURCE_NAME,
        FALLBACK_WEB_CLIENT_ID_RESOURCE_NAME
    )

    for (resName in candidates) {
        val resId = try {
            resources.getIdentifier(resName, "string", packageName)
        } catch (_: Throwable) {
            0
        }
        if (resId != 0) {
            val value = try {
                resources.getString(resId).trim()
            } catch (_: Throwable) {
                ""
            }
            if (value.isNotEmpty()) {
                return value
            }
        }
    }
    return ""
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager?,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val firebaseAuth = safeGetFirebaseAuth(context)
    if (firebaseAuth == null) {
        onUnauthenticated()
        return
    }
    if (firebaseAuth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val manager = credentialManager ?: safeCreateCredentialManager(context)
    if (manager == null) {
        onUnauthenticated()
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId.isBlank()) {
        onUnauthenticated()
        return
    }

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val activityContext = context.findActivity() ?: context
            val credential = manager.getCredential(activityContext, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager?,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val firebaseAuth = safeGetFirebaseAuth(context)
    if (firebaseAuth == null) {
        val reason = GpsAnthiApp.firebaseInitError
            ?: "Firebase no está configurado en esta compilación (falta google-services.json)."
        onAuthError(reason)
        return
    }

    val clientId = resolveDefaultWebClientId(context)
    if (clientId.isBlank()) {
        onAuthError(
            "Configuración de Google Sign-In faltante: agrega google-services.json o el recurso default_web_client_id."
        )
        return
    }

    val manager = credentialManager ?: safeCreateCredentialManager(context)
    if (manager == null) {
        onAuthError("Servicios de Google Credential Manager no disponibles en este dispositivo.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activityContext = context.findActivity() ?: context
            val credential = manager.getCredential(activityContext, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Tipo de credencial inesperado al iniciar sesión con Google.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w(AUTH_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (t: Throwable) {
            Log.e(AUTH_TAG, "Google Sign-In failed", t)
            onAuthError(t.localizedMessage ?: "No se pudo completar el inicio de sesión con Google.")
        }
    }
}

fun signOutFromGoogle(
    context: Context,
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (t: Throwable) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${t.message}")
            } finally {
                runCatching { safeGetFirebaseAuth(context)?.signOut() }
                onSignOutComplete()
            }
        }
    }
}
