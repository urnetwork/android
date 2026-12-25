package com.bringyour.network.sidecar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.bringyour.network.physicalDefaultNetworkRequestBuilder

/**
 * Whether the phone's own network is unmetered, from the callbacks of the one
 * network the app's sockets leave on. Pure, so the JVM tests drive it.
 *
 * Unmetered is said only of the network the callbacks name as the current
 * one, once its capabilities came: a new network counts as metered until they
 * do, and so does none.
 */
internal class SidecarUnmeteredTracker<N : Any> {
    private var current: N? = null
    private var unmetered = false

    /** Whether the current network is unmetered. */
    val value: Boolean get() = current != null && unmetered

    fun onAvailable(network: N) {
        if (current != network) {
            current = network
            unmetered = false
        }
    }

    fun onCapabilities(network: N, notMetered: Boolean) {
        if (current == null) {
            current = network
        }
        if (current == network) {
            unmetered = notMetered
        }
    }

    fun onLost(network: N) {
        if (current == network) {
            current = null
            unmetered = false
        }
    }
}

/** Follows the one network of the phone's own that the app's sockets leave on, never this app's VPN. */
internal fun ConnectivityManager.registerPhoneDefault(callback: ConnectivityManager.NetworkCallback, handler: Handler) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        registerBestMatchingNetworkCallback(physicalDefaultNetworkRequestBuilder().build(), callback, handler)
    } else {
        registerDefaultNetworkCallback(callback, handler)
    }
}

/**
 * The phone's conditions on Android (§18.7's conditions row), read while a
 * Sidecar is open and told on each change, on the main thread:
 *
 * - unmetered: NET_CAPABILITY_NOT_METERED of the physical network the app's
 *   own sockets leave on, never of this app's VPN, which says it is unmetered
 *   whatever carries it. From Android 12 that is the best match for the
 *   physical request; before, the default network, which is never a VPN
 *   there (as MainApplication's default network callback reads it).
 * - charging: BatteryManager.isCharging, read again at each charging,
 *   discharging and power broadcast.
 * - low power: PowerManager.isPowerSaveMode, read again as it changes.
 *
 * A callback the platform refuses leaves that condition at its safe side:
 * metered, not charging, or in power-saving mode.
 */
internal class AndroidSearchConditions(
    private val context: Context,
    private val handler: Handler,
) : SidecarSearchConditionsSource {
    private var changed: ((SidecarSearchConditions) -> Unit)? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var receiver: BroadcastReceiver? = null
    private var tracker = SidecarUnmeteredTracker<Network>()
    private var told: SidecarSearchConditions? = null

    override fun start(changed: (SidecarSearchConditions) -> Unit) {
        stop()
        this.changed = changed
        tracker = SidecarUnmeteredTracker()
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (callback === this) {
                    tracker.onAvailable(network)
                    tell()
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (callback === this) {
                    tracker.onCapabilities(network, capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
                    tell()
                }
            }

            override fun onLost(network: Network) {
                if (callback === this) {
                    tracker.onLost(network)
                    tell()
                }
            }
        }
        callback = networkCallback
        runCatching {
            val connectivity = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
            connectivity.registerPhoneDefault(networkCallback, handler)
        }.onFailure { callback = null }
        val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                handler.post {
                    if (receiver === this) {
                        tell()
                    }
                }
            }
        }
        receiver = powerReceiver
        runCatching {
            ContextCompat.registerReceiver(
                context,
                powerReceiver,
                IntentFilter().apply {
                    addAction(BatteryManager.ACTION_CHARGING)
                    addAction(BatteryManager.ACTION_DISCHARGING)
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                },
                // protected system broadcasts, registered as the application's
                // own power receiver is (MainApplication.addPowerSaveReceiver)
                ContextCompat.RECEIVER_EXPORTED,
            )
        }.onFailure { receiver = null }
        tell()
    }

    override fun stop() {
        callback?.let { registered ->
            runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(registered) }
        }
        callback = null
        receiver?.let { registered -> runCatching { context.unregisterReceiver(registered) } }
        receiver = null
        changed = null
        told = null
    }

    // tells the conditions as they are now, where they changed
    private fun tell() {
        val listener = changed ?: return
        val now = SidecarSearchConditions(
            unmetered = tracker.value,
            charging = receiver != null &&
                runCatching { context.getSystemService(BatteryManager::class.java)?.isCharging }.getOrNull() == true,
            lowPower = receiver == null ||
                runCatching { context.getSystemService(PowerManager::class.java)?.isPowerSaveMode }.getOrNull() != false,
        )
        if (now != told) {
            told = now
            listener(now)
        }
    }
}
