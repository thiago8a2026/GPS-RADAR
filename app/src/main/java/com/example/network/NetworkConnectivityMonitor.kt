package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Monitor reactivo y seguro de conectividad a internet.
 * Nunca lanza excepciones ni bloquea el hilo principal o el motor de ubicación.
 */
object NetworkConnectivityMonitor {

    fun isOnlineNow(context: Context): Boolean {
        return runCatching {
            val appCtx = context.applicationContext ?: context
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            checkConnectivity(cm)
        }.getOrDefault(true)
    }

    fun observeIsOnline(context: Context): Flow<Boolean> = callbackFlow {
        val appCtx = context.applicationContext ?: context
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(true)
            awaitClose { }
            return@callbackFlow
        }

        trySend(runCatching { checkConnectivity(cm) }.getOrDefault(true))

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(runCatching { checkConnectivity(cm) }.getOrDefault(true))
            }

            override fun onLost(network: Network) {
                trySend(runCatching { checkConnectivity(cm) }.getOrDefault(false))
            }

            override fun onUnavailable() {
                trySend(false)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val validated = isCapabilitiesOnline(networkCapabilities)
                val anyOnline = runCatching { checkConnectivity(cm) }.getOrDefault(validated)
                trySend(validated || anyOnline)
            }
        }

        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
            }
            true
        }.getOrDefault(false)

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()

    private fun checkConnectivity(cm: ConnectivityManager): Boolean {
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return isCapabilitiesOnline(capabilities)
    }

    private fun isCapabilitiesOnline(capabilities: NetworkCapabilities): Boolean {
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } else {
            true
        }
    }
}
