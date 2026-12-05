package com.bringyour.network

/*
 * What the user and Android change about the VPN start outside the app, as
 * MainApplication acts on it: the user's answer to Android's VPN connection
 * request (VpnConsentRequests), and the system's Always-on VPN
 * (VpnAlwaysOnState). Main thread only, but the work they hand to the VPN
 * start queue.
 */

/**
 * Whether a start that needs the VPN permission asks the user for it now.
 * A decline (MainActivity's consent launcher answered other than OK) is an
 * answer: MainApplication clears the connect it was asked for, and the starts
 * the app makes on its own (provide, the kill switch, a reconcile) do not ask
 * again; the next connect the user requests does (device checks vpn-consent:
 * before, a decline was ignored, the connect stayed requested with no VPN,
 * and the screen's next start asked again).
 */
internal class VpnConsentRequests {
    private var declined = false

    /** The user declined Android's VPN connection request. */
    fun declined() {
        declined = true
    }

    /** Whether to ask now; a connect the user requested always asks, and clears a decline. */
    fun ask(connectRequested: Boolean): Boolean {
        if (connectRequested) {
            declined = false
            return true
        }
        return !declined
    }
}

/**
 * Whether the system's Always-on VPN is this app's, as the app acts on it: set
 * when Android starts the service as Always-on, cleared when the service
 * stops, and asked of Android again, off the main thread on the VPN start
 * queue, before the app acts on it ([confirm]). Android tells the app nothing
 * when Always-on is turned off in Settings, and the service keeps running: the
 * flag stayed set until the service stopped, so a Disconnect connected again
 * as Always-on's own reconnect, and the notification's Disconnect was refused
 * (device checks always-on).
 */
internal class VpnAlwaysOnState(private val queue: VpnStartQueue) {
    /** Read on other threads; set on the main thread. */
    @Volatile
    var active = false
        private set

    // moves on each stop: an answer asked before it does not apply
    private var generation = 0L

    /** The service started; [systemAlwaysOn] when Android started it as Always-on. */
    fun started(systemAlwaysOn: Boolean) {
        if (systemAlwaysOn) active = true
    }

    /** The service stopped. */
    fun stopped() {
        active = false
        generation += 1
    }

    /**
     * Asks Android, on the queue, whether Always-on is still this app's
     * ([askAndroid]: false when it is not, null when it cannot say); not, and
     * it is cleared. [then] gets, on the main thread, whether it is on: at once
     * when it is not set.
     */
    fun confirm(askAndroid: () -> Boolean?, then: (Boolean) -> Unit) {
        if (!active) {
            then(false)
            return
        }
        val asked = generation
        queue.submit(work = askAndroid) { answer ->
            if (generation == asked && answer.getOrNull() == false) active = false
            then(active)
        }
    }
}
