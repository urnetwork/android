package com.bringyour.network.ui.stats

import java.util.concurrent.atomic.AtomicLong

/**
 * Whether the current device has reported its resolver settings
 * (DnsSettingsViewModel.reported), as the readings made off the main thread
 * land: a reading marks it reported only when the device's report asked for
 * it, never for a device that changed since, and a report asked during a
 * reading is answered by the next one. Kept free of Android types so it is
 * unit testable on the JVM (DnsDeviceReportsTest).
 *
 * [deviceChanged], [reported] and [answers] on the main thread; [take] on the
 * reading's thread, as the reading starts.
 */
internal class DnsDeviceReports {
    // moves on each device change. Main thread
    private var generation = 0L

    // the generation whose report the next reading answers, or -1
    private val asked = AtomicLong(-1L)

    /** The device changed: nothing it has not reported yet counts. */
    fun deviceChanged() {
        generation += 1
        asked.set(-1L)
    }

    /** The device reported: the next reading answers its report. */
    fun reported() {
        asked.set(generation)
    }

    /** What the reading starting now answers: a generation, or -1 for none. */
    fun take(): Long = asked.getAndSet(-1L)

    /** Whether a reading that took [reportFor] marks the current device reported. */
    fun answers(reportFor: Long): Boolean = 0L <= reportFor && reportFor == generation
}
