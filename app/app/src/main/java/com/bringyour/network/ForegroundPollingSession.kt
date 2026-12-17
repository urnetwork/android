package com.bringyour.network

internal enum class ForegroundPollingResume {
    INACTIVE,
    ACTIVE,
    EXPIRED,
}

/**
 * Keeps the logical state and time budget of a bounded polling session separate
 * from the foreground-owned coroutine that executes it. Backgrounding pauses
 * work without silently discarding an in-progress payment confirmation.
 *
 * The budget counts only time in the foreground, as the sdk's purchase
 * confirmation does (SubscriptionBalanceViewController.SetForeground): [pause]
 * stops its clock and [resume] starts it again, so time spent paying in a
 * browser or a wallet app does not use it up. A session starts with its clock
 * running; the owner pauses one it starts in the background.
 */
internal class ForegroundPollingSession(
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private var budgetMillis = 0L
    // foreground time used before the clock last paused
    private var usedMillis = 0L
    // when the clock last started, or null while paused
    private var runningSinceMillis: Long? = null

    var active = false
        private set

    fun start(maxDurationMillis: Long) {
        require(maxDurationMillis >= 0)
        budgetMillis = maxDurationMillis
        usedMillis = 0L
        runningSinceMillis = nowMillis()
        active = true
    }

    fun pause() {
        // The foreground owner cancels the physical job. Logical state stays
        // armed so resume can continue or perform one final expired refresh.
        usedMillis = elapsedMillis()
        runningSinceMillis = null
    }

    fun resume(): ForegroundPollingResume {
        if (!active) {
            return ForegroundPollingResume.INACTIVE
        }
        if (runningSinceMillis == null) {
            runningSinceMillis = nowMillis()
        }
        return if (hasExpired()) {
            ForegroundPollingResume.EXPIRED
        } else {
            ForegroundPollingResume.ACTIVE
        }
    }

    fun hasExpired(): Boolean {
        return active && budgetMillis <= elapsedMillis()
    }

    /** Foreground time since start; 0 when inactive. */
    fun elapsedMillis(): Long {
        if (!active) {
            return 0L
        }
        // a clock set back adds nothing
        val runningMillis = runningSinceMillis?.let { (nowMillis() - it).coerceAtLeast(0L) } ?: 0L
        return usedMillis + runningMillis
    }

    fun stop() {
        active = false
        budgetMillis = 0L
        usedMillis = 0L
        runningSinceMillis = null
    }
}
