package com.example.spot.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

enum class NetworkStatus { Online, Offline }

/**
 * Whether the phone has a network. A HINT, not proof of internet: "Online" only means a network
 * that claims internet access (a café Wi-Fi login page counts). Firestore's own fromCache flag says
 * whether data actually reached the server.
 */
interface NetworkMonitor {
    val status: StateFlow<NetworkStatus>
}

/** ConnectivityManager's default-network callback: follows Wi-Fi ⇄ mobile data ⇄ airplane mode. */
class ConnectivityNetworkMonitor(context: Context, scope: CoroutineScope) : NetworkMonitor {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    override val status: StateFlow<NetworkStatus> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null

            override fun onAvailable(network: Network) {
                current = network
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                current = network
                trySend(capabilities.toStatus())
            }

            override fun onLost(network: Network) {
                // When the default switches (Wi-Fi to mobile data), the old network can be lost after
                // the new one arrived: only the loss of the current default means offline.
                if (network == current) {
                    current = null
                    trySend(NetworkStatus.Offline)
                }
            }
        }
        trySend(currentStatus())
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged().stateIn(scope, SharingStarted.WhileSubscribed(5_000), currentStatus())

    private fun currentStatus(): NetworkStatus =
        connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)?.toStatus() ?: NetworkStatus.Offline

    private fun NetworkCapabilities.toStatus() =
        if (hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) NetworkStatus.Online else NetworkStatus.Offline
}

/** Previews and tests. */
class FakeNetworkMonitor(initial: NetworkStatus = NetworkStatus.Online) : NetworkMonitor {
    override val status = MutableStateFlow(initial)
}
