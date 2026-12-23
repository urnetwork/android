package com.bringyour.network.sidecar

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import com.bringyour.network.hasPhysicalInternetNetwork
import com.bringyour.network.physicalInternetNetworkRequestBuilder

/**
 * Whether the phone is without any network of its own, told on each change.
 * Pure, so the JVM tests drive it.
 */
internal class SidecarPhoneNetworks<N : Any>(private val tell: (offline: Boolean) -> Unit) {
    private val connected = mutableSetOf<N>()
    private var told: Boolean? = null

    fun onAvailable(network: N) {
        connected += network
        tellNow()
    }

    fun onLost(network: N) {
        connected -= network
        tellNow()
    }

    /** The system was asked and has none, which no callback says. */
    fun onNone() = tellNow()

    private fun tellNow() {
        val offline = connected.isEmpty()
        if (offline != told) {
            told = offline
            tell(offline)
        }
    }
}

/**
 * Tells [report] on the main thread whether the phone has a network, for as
 * long as the process. This app's VPN is never counted as one. A phone that
 * refuses the callback reports nothing, and "Try again" stays the way on.
 * The system is asked here, so call it off the main thread.
 */
internal fun followPhoneNetwork(context: Context, mainHandler: Handler, report: (offline: Boolean) -> Unit) {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
    val networks = SidecarPhoneNetworks<Network>(report)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = networks.onAvailable(network)

        override fun onLost(network: Network) = networks.onLost(network)
    }
    runCatching {
        connectivity.registerNetworkCallback(physicalInternetNetworkRequestBuilder().build(), callback, mainHandler)
    }.onFailure { return }
    if (!hasPhysicalInternetNetwork(connectivity)) {
        mainHandler.post { networks.onNone() }
    }
}
