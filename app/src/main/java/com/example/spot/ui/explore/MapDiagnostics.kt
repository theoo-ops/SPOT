package com.example.spot.ui.explore

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.spot.ui.map.MapLogTag

internal const val MapLoadTimeoutMs = 10_000L

internal fun logMapDidNotLoad() {
    Log.e(
        MapLogTag,
        "The map style didn't load within ${MapLoadTimeoutMs / 1000} s. Likely cause: no network (the map " +
            "comes from tiles.openfreemap.org). Look for 'The map didn't load' in Logcat.",
    )
}

/** True while the device has an internet-capable network. */
@Composable
internal fun rememberIsOnline(): State<Boolean> {
    val context = LocalContext.current
    val cm = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    fun isOnlineNow() = cm.getNetworkCapabilities(cm.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    val online = remember { mutableStateOf(isOnlineNow()) }
    DisposableEffect(cm) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online.value = true }
            override fun onLost(network: Network) { online.value = isOnlineNow() }
        }
        cm.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { cm.unregisterNetworkCallback(callback) }
    }
    return online
}
