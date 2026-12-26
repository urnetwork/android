package com.bringyour.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * What the user and Android change about the VPN start outside the app, as
 * MainApplication acts on it: the user's answer to Android's VPN connection
 * request (VpnConsentRequests), the request while it is up (VpnConsentLaunch,
 * askVpnConsent), and the system's Always-on VPN (VpnAlwaysOnState). Main
 * thread only, but the work they hand to the VPN start queue.
 */

/**
 * Whether a start that needs the VPN permission asks the user for it now.
 * A decline (MainActivity's consent launcher answered other than OK) is an
 * answer: MainApplication clears the connect it was asked for, and the starts
 * the app makes on its own (provide, the kill switch, a reconcile) do not ask
 * again; the next connect the user requests does (device checks vpn-consent:
 * before, a decline was ignored, the connect stayed requested with no VPN,
 * and the screen's next start asked again).
 *
 * Android also declines on its own, without showing the request: another app
 * is the Always-on VPN, or the device's policy allows none. The user saw
 * nothing and answered nothing, and the connect only went back to
 * Disconnected, so they tapped Connect again and again. [blockedByAndroid]
 * tells them why.
 */
internal class VpnConsentRequests {
    private var declined = false
    private val blockedByAndroidState = MutableStateFlow(false)

    /**
     * Whether to tell the user that Android declined the last request itself:
     * until they close the notice or connect again.
     */
    val blockedByAndroid: StateFlow<Boolean> = blockedByAndroidState

    /**
     * Android's VPN connection request was declined: by the user, or
     * [byAndroid], before they could see it (VpnConsentLaunch.answered).
     */
    fun declined(byAndroid: Boolean) {
        declined = true
        blockedByAndroidState.value = byAndroid
    }

    /** Whether to ask now; a connect the user requested always asks, and clears a decline. */
    fun ask(connectRequested: Boolean): Boolean {
        if (connectRequested) {
            declined = false
            blockedByAndroidState.value = false
            return true
        }
        return !declined
    }

    /** The user closed the notice. */
    fun blockedNoticeClosed() {
        blockedByAndroidState.value = false
    }
}

/**
 * An answer sooner than this after the launch is Android's own: the request
 * closed itself as it opened, and no one can have read it and answered.
 */
internal const val VPN_CONSENT_UNSEEN_MILLIS = 1_000L

/**
 * Android's VPN connection request while it is up: launched by a main screen
 * (MainActivity's consent launcher) and not answered yet. One per process, in
 * MainApplication, so it holds across a recreation of the screen, whose new
 * launcher still gets the answer (the activity result registry's saved state).
 *
 * Every start the app decides while the request is up asks for it again: the
 * reconcile of each later state change (startVpnService), the screen's next
 * start with vpnRequestStart still set, the start retry, the drawer's
 * Reconnect. The screen stays started under the request, a dialog over it, so
 * its listener and its started check let each through, and Android's request
 * is an activity of the standard launch mode: each launch was another request
 * over the one before (two after Connect on a fresh install; the device runs
 * granted the consent before they connected, so they never saw one).
 *
 * [nowMillis] is a clock that only runs forward.
 */
internal class VpnConsentLaunch(
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var up = false
    private var launchedAtMillis = 0L

    /**
     * Launches [consentIntent] with [launch] unless a request is up already;
     * true when it launched. A launch that throws (nothing on the device shows
     * the request) leaves none up, and the throw reaches the caller.
     */
    fun <T> show(consentIntent: T, launch: (T) -> Unit): Boolean {
        if (up) return false
        up = true
        launchedAtMillis = nowMillis()
        try {
            launch(consentIntent)
        } catch (e: Throwable) {
            up = false
            throw e
        }
        return true
    }

    /**
     * The request was answered, OK or not, or its answer can no longer come:
     * the screen that launched it finished. True when the answer came too soon
     * to be the user's ([VPN_CONSENT_UNSEEN_MILLIS]).
     */
    fun answered(): Boolean {
        val unseen = up && nowMillis() - launchedAtMillis < VPN_CONSENT_UNSEEN_MILLIS
        up = false
        return unseen
    }
}

/**
 * A main screen's ask for Android's VPN connection request
 * (MainActivity.prepareVpnService): [prepare], VpnService.prepare, on the VPN
 * start queue ([queue]), and with its answer on the main thread while the
 * screen is [started]: no consent needed, the start ([start]); else the
 * consent intent launched ([launch]) while the app still [wanted] the request
 * (MainApplication.vpnRequestStart) and none is up ([consentLaunch]). An
 * answer to the request can come between the ask and its answer, when the
 * request hid the screen and the screen's start asked again: a Cancel clears
 * vpnRequestStart, and the request is not shown again for it. A prepare or a
 * launch that throws goes to [onFailure].
 *
 * Main thread only, but the prepare.
 */
internal fun <T : Any> askVpnConsent(
    queue: VpnStartQueue,
    prepare: () -> T?,
    started: () -> Boolean,
    wanted: () -> Boolean,
    consentLaunch: VpnConsentLaunch,
    launch: (T) -> Unit,
    start: () -> Unit,
    onFailure: (Throwable) -> Unit,
) {
    queue.submit(work = prepare) { answer ->
        // stopped meanwhile: the next start asks again (vpnRequestStart)
        if (!started()) return@submit
        answer.fold(
            onSuccess = { consentIntent ->
                if (consentIntent == null) {
                    start()
                } else if (wanted()) {
                    try {
                        consentLaunch.show(consentIntent, launch)
                    } catch (e: Exception) {
                        onFailure(e)
                    }
                }
            },
            onFailure = onFailure,
        )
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
