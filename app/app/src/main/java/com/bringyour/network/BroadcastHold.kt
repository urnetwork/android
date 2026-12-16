package com.bringyour.network

/** The tuning of the broadcasts held for the application state (BroadcastHold). */
internal class BroadcastHoldSettings(
    /**
     * The longest a broadcast is held for its work (a receiver's pending
     * result). Under the shortest deadline the system gives a broadcast, a
     * foreground broadcast's 10 s, so the broadcast never reaches its deadline
     * whatever the startup takes. It is also about as long as the system's
     * temporary allowance to start a foreground service after a boot or
     * package broadcast, which a restore that starts the VPN service relies on.
     */
    val holdMillis: Long = 8_000L,
    /**
     * How long, from a boot or package broadcast, its restore waits for the
     * startup (MainApplication.restoreVpnServiceFromSystemEventWhenReady). Past
     * it the restore is dropped: the startup's own completion reconciles the
     * VPN service once it restores the saved session's device
     * (MainApplication.deviceInitialized), so a later restore adds nothing.
     * The same bound the worker threads wait
     * (ApplicationStartupSettings.workerReadyTimeoutMillis).
     */
    val systemEventRestoreTimeoutMillis: Long = 60_000L,
)

/**
 * The work of a broadcast receiver that needs the application state: the boot
 * and package restore (StartReceiver) and the notification's Disconnect
 * (NotificationDisconnectReceiver). It has no Android types, so the JVM unit
 * tests can run it (BroadcastHoldTest).
 *
 * The work runs once the application state is ready. The broadcast is released
 * when the work has run, or at [BroadcastHoldSettings.holdMillis], whichever
 * comes first, and the work continues after the release.
 *
 * Play Android vitals, 12-10 to 12-16 (crash cause A20): BOOT_COMPLETED ANRs,
 * all of them from 2026.12.8. The receiver held the broadcast until the whole
 * startup had ended, and on a phone that had just booted the startup outlasted
 * the broadcast's deadline, though the main thread was free.
 *
 * Main thread: [start], the [whenReady] block and the [postDelayed] work.
 */
internal class BroadcastHold(
    private val settings: BroadcastHoldSettings,
    /** Runs the block once the application state is ready: at once when it is. */
    private val whenReady: (block: () -> Unit) -> Unit,
    /** Runs the work after the delay; returns what cancels it. */
    private val postDelayed: (delayMillis: Long, work: () -> Unit) -> (() -> Unit),
) {
    /**
     * Runs [work] once the application state is ready. With a
     * [workTimeoutMillis], a state not ready within it drops the work
     * ([onDropped] instead); without one, the work runs however long the
     * startup takes. Calls [release] once: after the work, after the drop, or
     * at the broadcast's bound, whichever comes first.
     */
    fun start(
        work: () -> Unit,
        release: () -> Unit,
        workTimeoutMillis: Long? = null,
        onDropped: () -> Unit = {},
    ) {
        var released = false
        // the work ran, or was dropped
        var settled = false
        var cancelHold: () -> Unit = {}
        var cancelDrop: () -> Unit = {}
        val releaseOnce = {
            if (!released) {
                released = true
                cancelHold()
                release()
            }
        }
        // the bounds before the work, which runs at once when the state is
        // ready
        cancelHold = postDelayed(settings.holdMillis) { releaseOnce() }
        if (workTimeoutMillis != null) {
            cancelDrop = postDelayed(workTimeoutMillis) {
                if (!settled) {
                    settled = true
                    try {
                        onDropped()
                    } finally {
                        releaseOnce()
                    }
                }
            }
        }
        whenReady {
            if (!settled) {
                settled = true
                cancelDrop()
                try {
                    work()
                } finally {
                    releaseOnce()
                }
            }
        }
    }
}
