package com.bringyour.network

import java.io.Closeable
import java.util.concurrent.locks.ReentrantLock

/**
 * Owns the actual cold packet-flow construction and cancellation boundary.
 * The native factory transfers its close action only when it returns. Native
 * completion may happen earlier and must not read that unpublished action.
 * Completion marks state and notifies the existing caller; native run owns its
 * deferred cancellation. Explicit close still cancels the published native loop.
 */
internal class PacketFlow(
    createIoLoop: (done: () -> Unit) -> (() -> Unit),
    private val endCallback: (PacketFlow) -> Unit,
) {
    private val stateLock = ReentrantLock()
    private var active = true

    private val closeIoLoop = createIoLoop {
        markInactive()
        endCallback(this)
    }

    private fun markInactive() {
        stateLock.lock()
        try {
            active = false
        } finally {
            stateLock.unlock()
        }
    }

    fun close() {
        markInactive()
        closeIoLoop()
    }

    fun isActive(): Boolean {
        stateLock.lock()
        try {
            return active
        } finally {
            stateLock.unlock()
        }
    }
}

/**
 * A packet flow whose interface is up beside it. An interface is up while a
 * descriptor of it is open, and the io loop owns and closes the one it reads:
 * [interfaceHold] is a second one, null when there is none.
 *   - [PacketFlow.close] closes the io loop and the hold, and the interface
 *     goes with them.
 *   - A flow that ends on its own leaves the hold open and hands it to
 *     [endCallback]. Whoever takes it keeps the interface, which still takes
 *     the apps' traffic with nothing reading it, until the next tunnel is up.
 *     A flow that was replaced meanwhile had its hold closed by its close.
 */
internal fun <D : Closeable> packetFlowBesideItsInterface(
    interfaceHold: D?,
    createIoLoop: (done: () -> Unit) -> (() -> Unit),
    endCallback: (PacketFlow, D?) -> Unit,
): PacketFlow = PacketFlow(
    createIoLoop = { done ->
        val closeIoLoop = try {
            createIoLoop(done)
        } catch (e: Throwable) {
            runCatching { interfaceHold?.close() }
            throw e
        }
        val close: () -> Unit = {
            closeIoLoop()
            runCatching { interfaceHold?.close() }
        }
        close
    },
    endCallback = { endedPacketFlow -> endCallback(endedPacketFlow, interfaceHold) },
)
