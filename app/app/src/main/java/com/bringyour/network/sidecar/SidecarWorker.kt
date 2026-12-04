package com.bringyour.network.sidecar

import com.bringyour.sdk.Sub
import java.util.concurrent.ExecutorService

/**
 * The sdk subscriptions a screen's controller holds. A subscription that
 * could not be made is left out, and one made after the close is closed at
 * once.
 */
internal class SidecarSubs {
    private val subs = mutableListOf<Sub>()
    private var closed = false

    fun add(subscribe: () -> Sub?) {
        val sub = runCatching { subscribe() }.getOrNull() ?: return
        val held = synchronized(subs) {
            if (!closed) {
                subs.add(sub)
            }
            !closed
        }
        if (!held) {
            runCatching { sub.close() }
        }
    }

    fun close() {
        val held = synchronized(subs) {
            closed = true
            subs.toList().also { subs.clear() }
        }
        held.forEach { runCatching { it.close() } }
    }
}

/** Runs [block] on the pool, or drops it where the pool has been shut down with its screen. */
internal fun ExecutorService.executeOrDrop(block: () -> Unit) {
    runCatching { execute(block) }
}
