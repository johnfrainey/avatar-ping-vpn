package com.avatarping.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/** Tracks physical networks without treating a second available network as a switch. */
class NetworkChangeMonitor(context: Context, private val onNetworkSwitched: () -> Unit) {
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val networks = linkedSetOf<Network>()
    private var selected: Network? = null
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            synchronized(this@NetworkChangeMonitor) {
                if (!registered) return
                networks.add(network)
                if (selected == null) {
                    selected = connectivityManager.activeNetwork?.takeIf { it in networks } ?: network
                }
            }
        }

        override fun onLost(network: Network) {
            val switched = synchronized(this@NetworkChangeMonitor) {
                if (!registered) return
                networks.remove(network)
                if (selected != network) false else {
                    selected = connectivityManager.activeNetwork?.takeIf { it in networks }
                        ?: networks.firstOrNull {
                            connectivityManager.getNetworkCapabilities(it)
                                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                        } ?: networks.firstOrNull()
                    true
                }
            }
            if (switched) onNetworkSwitched()
        }
    }

    @Synchronized
    fun start() {
        if (registered) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        registered = true
        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (error: RuntimeException) {
            registered = false
            networks.clear()
            selected = null
        }
    }

    @Synchronized
    fun stop() {
        if (registered) {
            registered = false
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
        networks.clear()
        selected = null
    }
}
