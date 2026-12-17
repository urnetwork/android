package com.bringyour.network

import android.content.Context
import androidx.core.content.edit
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.VpnSystemStop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val VPN_SYSTEM_STOP_PREFERENCES = "vpn_system_stop"
internal const val VPN_SYSTEM_STOPPED_KEY = "system_stopped"

/**
 * A system stop, as the app keeps it (owner decision 2026-12-17, "System stop
 * always wins"; sdk vpn_system_stop.go, monitor alerts 221 and 209): Android
 * revoked the VPN (MainService.onRevoke), because the user turned it off in
 * Android's VPN settings or another VPN app took the slot. Until the user
 * connects again the VPN service stays stopped: the kill switch and provide
 * hold nothing (Sdk.vpnServiceRequired), no reconcile, service restart or boot
 * starts it, and the connect screen says why it is off (the sdk's system stop
 * notice). The kill switch and provide mode keep their values.
 *
 * The sdk's VpnSystemStop decides the stop and its clear; this keeps it in
 * credential storage across process restarts, so a boot or a restart after a
 * stop starts nothing either, and publishes it for the connect screen. Safe
 * from any thread: the sdk object is, and the first read loads it once. Read
 * only once credential storage is unlocked: the sdk object and these
 * preferences are both behind it.
 */
internal class VpnSystemStopState(private val context: Context) {
    private val preferences by lazy {
        context.getSharedPreferences(VPN_SYSTEM_STOP_PREFERENCES, Context.MODE_PRIVATE)
    }

    // the sdk's stop, loaded from the persisted value at the first read, and
    // replaced by a sign-out ([signedOut])
    @Volatile
    private var loadedStop: VpnSystemStop? = null

    private val stop: VpnSystemStop
        get() = loadedStop ?: synchronized(this) {
            loadedStop ?: Sdk.newVpnSystemStop(preferences.getBoolean(VPN_SYSTEM_STOPPED_KEY, false)).also {
                loadedStop = it
                _stopped.value = it.stopped()
            }
        }

    private val _stopped = MutableStateFlow(false)

    /**
     * Each change of the stop, for the connect screen, which reads [stopped]
     * at each: it starts false until the first read loads the persisted stop.
     */
    val stoppedFlow: StateFlow<Boolean> = _stopped.asStateFlow()

    /** Whether a system stop holds. */
    val stopped: Boolean
        get() = stop.stopped()

    /** Android stopped the VPN: the stop holds until the user connects again. */
    fun stop() {
        if (stop.stop()) {
            changed()
        }
    }

    /**
     * The connect request at each reconcile (the queue's, so a disconnect asked
     * and not yet run counts): a connect after the stop's own disconnect
     * clears it.
     */
    fun connectChanged(connectRequested: Boolean) {
        if (stop.connectChanged(connectRequested)) {
            changed()
        }
    }

    /**
     * The account signed out: a stop belonged to its session, so the next
     * account starts with none, and its kill switch and provide hold the VPN
     * service as they say.
     */
    fun signedOut() {
        synchronized(this) {
            loadedStop = Sdk.newVpnSystemStop(false)
        }
        changed()
    }

    private fun changed() {
        val stopped = stop.stopped()
        // written through: a revoke can be followed at once by the process
        // ending, and a stop the next start does not see would be undone
        preferences.edit(commit = true) {
            putBoolean(VPN_SYSTEM_STOPPED_KEY, stopped)
        }
        _stopped.value = stopped
    }
}
