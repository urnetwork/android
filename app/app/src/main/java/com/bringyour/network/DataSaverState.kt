package com.bringyour.network

/**
 * Whether Data Saver slows this app, without asking the system at every network
 * report. Kept free of Android types so it is unit testable on the JVM
 * (DataSaverStateTest).
 *
 * A network reports its capabilities many times a minute (each change of its
 * signal strength), on the main thread, and each report asked the system for
 * the Data Saver setting: a call the main thread waits for. Play Android
 * vitals, 60 days to 2026-12-03: ANRs under updateDataSaverDegraded and the
 * rest of that callback. The setting changes only with a broadcast
 * (ACTION_RESTRICT_BACKGROUND_CHANGED), which calls [restrictionChanged], so
 * its value is kept until then, and it is not asked for at all on a path that
 * is not metered, where it changes nothing.
 *
 * Its reads are binder calls too, so MainApplication asks it on the
 * system-call queue only (updateDataSaverDegraded), never on the main thread
 * (factury crash/android A19): one thread at a time. A [readRestriction] that
 * throws keeps nothing: the next report asks again.
 */
internal class DataSaverState(
    private val readRestriction: () -> BackgroundDataRestriction,
    private val readActiveNetworkMetered: () -> Boolean,
) {
    // null: not asked for since the last change
    private var restriction: BackgroundDataRestriction? = null

    /** The system's Data Saver setting has changed. */
    fun restrictionChanged() {
        restriction = null
    }

    /**
     * Whether Data Saver slows this app on its path now. [defaultNetworkMetered]
     * is the physical default's own capability: this app's active network is its
     * VPN while the ESCAPE tunnel covers it, and the VPN declares itself
     * unmetered. With no tracked physical default (null) the platform is asked.
     */
    fun degraded(defaultNetworkMetered: Boolean?): Boolean {
        val metered = defaultNetworkMetered ?: readActiveNetworkMetered()
        if (!metered) {
            return false
        }
        val current = restriction ?: readRestriction().also { restriction = it }
        return dataSaverDegradesPerformance(activeNetworkMetered = metered, restriction = current)
    }
}
