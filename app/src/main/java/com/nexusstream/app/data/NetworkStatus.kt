package com.nexusstream.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the device has a working internet connection, for the UI: the offline bar at the top
 * of the app, and error screens that load again by themselves once the connection is back.
 * Starts as online (so nothing flashes before the first answer) and never throws.
 */
object NetworkStatus {
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    @Volatile private var registered = false
    fun init(context: Context) {
        if (registered) return
        synchronized(this) {
            if (registered) return
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            runCatching {
                _online.value = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }?.let(::hasInternet) ?: false
                cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                        // The callback follows the default network only: what it says now is the answer
                        // (the one it replaced is never reported as lost).
                        _online.value = hasInternet(caps)
                    }

                    override fun onLost(network: Network) {
                        _online.value = false
                    }
                })
                registered = true
            }.onFailure {
                // Unknown: stay "online" so screens keep trying as before.
                _online.value = true
            }
        }
    }

    private fun hasInternet(caps: NetworkCapabilities): Boolean =
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
