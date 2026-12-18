package com.bringyour.network.ui.settings

import java.util.concurrent.atomic.AtomicLong

/**
 * The screen's edits that show at once, before the proxy controller's next
 * change confirms them (HotspotProxyViewModel.setNotifyOnJoin), against the
 * controller's readings made off the main thread: a reading that started
 * before an edit is not published over it, and the reading asked after the
 * edit is. Kept free of Android types so it is unit testable on the JVM
 * (HotspotProxyEditsTest).
 *
 * [edited] and [current] on the main thread; [take] on the reading's thread,
 * as the reading starts.
 */
internal class HotspotProxyEdits {
    private val edits = AtomicLong(0L)

    /** An edit shows at once: readings started before it are stale. */
    fun edited() {
        edits.incrementAndGet()
    }

    /** What the reading starting now has seen. */
    fun take(): Long = edits.get()

    /** Whether a reading that took [taken] has seen every edit, and so may be published. */
    fun current(taken: Long): Boolean = taken == edits.get()
}
