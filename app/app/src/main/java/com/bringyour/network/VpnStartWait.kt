package com.bringyour.network

/*
 * The VPN the user asked for, while it cannot start until they open the app.
 *
 * Android starts a VPN's foreground service only while the app is in front,
 * but for a few exceptions, and the app does not try again in the background
 * (vpnServiceStartRetryEligible): the start waits for the main screen's next
 * start. Android may refuse a start made in the background, with an exception
 * or by never delivering the service, and it may stop the running service,
 * as for an app the user restricts in the background. Nothing said so: the
 * connect stayed requested and the user found out when they opened the app.
 *
 * MainApplication says it with one quiet notification (VpnStartWaitNotice)
 * where the wait begins: a start that did not happen (vpnServiceDidNotStart),
 * a retry that finds no main screen (scheduleVpnStartRetry), which is also
 * where a stopped service ends up, and a start that needs Android's VPN
 * connection request with no main screen to show it. Main thread only.
 */

/**
 * A start that may still go on by itself is checked this much later: a tap on
 * the tile opens the app for the connection request, Android starts an
 * Always-on service again, a main screen is recreated.
 */
internal const val VPN_START_WAIT_CHECK_DELAY_MILLIS = 5_000L

internal data class VpnStartWaitFacts(
    /** the last start failed, or the service stopped, and a start is still asked for */
    val retryRequested: Boolean,
    /** the user asked for a connection; provide or the kill switch alone is not one */
    val connectRequested: Boolean,
    /** the system starts this VPN itself, app open or not */
    val systemAlwaysOn: Boolean,
    val serviceActive: Boolean,
    val startPending: Boolean,
    /** a main screen is started: the start is retried there */
    val mainScreenStarted: Boolean,
)

/** Whether the user's VPN is down and stays down until they open the app. */
internal fun vpnStartWaitsForTheApp(facts: VpnStartWaitFacts): Boolean =
    facts.retryRequested &&
        facts.connectRequested &&
        !facts.systemAlwaysOn &&
        !facts.serviceActive &&
        !facts.startPending &&
        !facts.mainScreenStarted

/**
 * One notice for each wait: [show] when it begins, however many starts fail in
 * it, and [withdraw] when it is over. A notice can outlast the process that
 * showed it, so the first [over] of a process withdraws too.
 */
internal class VpnStartWaitNotice(
    private val show: () -> Unit,
    private val withdraw: () -> Unit,
) {
    private enum class State { UNKNOWN, SHOWN, NONE }

    private var state = State.UNKNOWN

    /** A start did not happen, or its retry found no main screen. */
    fun check(facts: VpnStartWaitFacts) {
        if (state == State.SHOWN || !vpnStartWaitsForTheApp(facts)) return
        state = State.SHOWN
        show()
    }

    /** The service runs, a main screen is started, or the VPN is not wanted any more. */
    fun over() {
        if (state == State.NONE) return
        state = State.NONE
        withdraw()
    }
}
