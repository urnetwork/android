package com.bringyour.network

import java.io.Closeable
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong

/*
 * The VPN start path's binder calls, off the main thread: VpnService.prepare
 * (MainApplication's start and reconnect, MainActivity's consent) and the
 * tunnel's VpnService.Builder.establish (MainService). Either can wait seconds
 * on a busy system server, and on the main thread that was an ANR (Play
 * Android vitals, 60 days to 12-05: the main thread in IVpnManager.prepareVpn
 * under MainApplication.startVpnService, and in IVpnManager.establishVpn under
 * MainService.updatePfd; factury crash/android A7).
 *
 * One process-wide queue runs them one at a time, in the order they were
 * asked, so a start, a stop and a restart keep their order; each answer comes
 * back on the main thread, where the start path's state lives. Every
 * establish, the queue's and the Always-on guard's (which stays on the main
 * thread, establishOnCaller), runs under one lock, so two interfaces are never
 * established at once and the one established last is the one that holds.
 */

/**
 * The process-wide queue: [executor] runs one call at a time, in order (a
 * single thread); [postToMain] hands a call's answer to the main thread.
 */
internal class VpnStartQueue(
    private val executor: Executor,
    private val postToMain: (Runnable) -> Unit,
) {
    // every establish, on the executor or the caller's thread
    private val establishLock = Any()

    /**
     * Runs [work] on the executor, after everything asked before it, and hands
     * its answer, or what it threw, to [onAnswer] on the main thread.
     */
    fun <T> submit(work: () -> T, onAnswer: (Result<T>) -> Unit) {
        executor.execute {
            val answer = runCatching(work)
            postToMain(Runnable { onAnswer(answer) })
        }
    }

    /**
     * [establish] on the caller's thread, under the establish lock: it waits
     * for an establish the executor is running, and the executor's next one
     * waits for it. The Always-on guard establishes this way, on the main
     * thread, as it did.
     */
    fun <D> establishOnCaller(establish: () -> D): D = synchronized(establishLock) { establish() }

    internal fun execute(work: Runnable) = executor.execute(work)

    internal fun post(work: Runnable) = postToMain(work)

    internal fun <T> establishLocked(work: () -> T): T = synchronized(establishLock) { work() }
}

/**
 * One MainService's tunnel establishes on the queue. Main thread only, except
 * the work it hands to the executor.
 *
 * An establish asked with [establish] runs on the executor in its turn, and
 * its answer (the descriptor, null, or what establish threw) is handed back on
 * the main thread, in the order asked, unless something came first:
 *   - [stop] (the service stops or tears its tunnel down): an establish not
 *     yet run is skipped, and the descriptor of one in flight is closed as it
 *     returns, so no tunnel outlives the stop and none is half started;
 *   - [supersede] (the Always-on guard takes the VPN): an establish not yet
 *     run is skipped, and the descriptor of one in flight is held, with no
 *     packet flow, until the interface that replaces it is up
 *     ([closeSuperseded]): closed first, it would leave no VPN at all until
 *     then. The guard establishes under the same lock, so its interface comes
 *     after any establish that was in flight.
 * [hold] keeps a descriptor the same way (an answer for a device that is no
 * longer bound, and the interface of a packet flow that ended on its own,
 * until the next tunnel replaces it).
 */
internal class VpnTunnelEstablish<K, D : Closeable>(private val queue: VpnStartQueue) {
    // moves on each stop or supersede: an establish asked before it is not
    // answered. Read on the executor
    private val generation = AtomicLong(0)

    // every establish asked before this generation has been replaced by an
    // interface that is up (closeSuperseded): what one of them returns is
    // closed at once
    private val replacedBefore = AtomicLong(0)

    // set by stop: whatever an establish returns from then on is closed
    @Volatile
    private var stopped = false

    // descriptors held until their replacement is up, or the stop
    private val held = mutableListOf<D>()

    // the newest establish asked
    private var asks = 0L

    /** The key of the newest establish asked and not yet answered; null when none. */
    var establishing: K? = null
        private set

    /**
     * Establishes [key]'s tunnel with [establish] on the executor, in its
     * turn; [onAnswer] gets the answer on the main thread unless a stop or a
     * supersede came first.
     */
    fun establish(key: K, establish: () -> D?, onAnswer: (Result<D?>) -> Unit) {
        // a stopped service establishes nothing more
        if (stopped) return
        val asked = generation.get()
        val ask = ++asks
        establishing = key
        queue.execute(Runnable {
            // under the establish lock: a guard that superseded this establish
            // establishes after it, or this one does not run
            val answer = queue.establishLocked {
                if (generation.get() != asked) {
                    null
                } else {
                    val answer = runCatching(establish)
                    if (generation.get() != asked) {
                        answer.getOrNull()?.let { retire(it, asked) }
                        null
                    } else {
                        answer
                    }
                }
            } ?: return@Runnable
            queue.post(Runnable {
                if (generation.get() != asked) {
                    answer.getOrNull()?.let { retire(it, asked) }
                    return@Runnable
                }
                if (asks == ask) establishing = null
                onAnswer(answer)
            })
        })
    }

    /**
     * The service stops or tears its tunnel down: no establish asked so far
     * is answered, the descriptor of one in flight is closed as it returns,
     * and the held ones are closed now.
     */
    fun stop() {
        stopped = true
        generation.incrementAndGet()
        establishing = null
        closeSuperseded()
    }

    /**
     * The Always-on guard takes the VPN: no establish asked so far is
     * answered, and the descriptor of one in flight is held until
     * [closeSuperseded]. Answers whether an establish was waiting for its
     * answer, whose interface may then come after the current one.
     */
    fun supersede(): Boolean {
        val pending = establishing != null
        generation.incrementAndGet()
        establishing = null
        return pending
    }

    /** Holds [descriptor] until [closeSuperseded] or the stop. */
    fun hold(descriptor: D) = retire(descriptor, generation.get())

    /**
     * An interface is up that came after every establish asked so far (an
     * applied tunnel, the guard): the held descriptors are closed, and so is
     * whatever an establish asked before now returns later.
     */
    fun closeSuperseded() {
        replacedBefore.set(generation.get())
        val closing = synchronized(held) {
            held.toList().also { held.clear() }
        }
        closing.forEach(::closeQuietly)
    }

    private fun retire(descriptor: D, asked: Long) {
        if (stopped || asked < replacedBefore.get()) {
            closeQuietly(descriptor)
            return
        }
        synchronized(held) { held.add(descriptor) }
        // a stop or a replacement between the check and the add closes it now
        if (stopped || asked < replacedBefore.get()) {
            val closing = synchronized(held) {
                held.remove(descriptor)
            }
            if (closing) closeQuietly(descriptor)
        }
    }

    private fun closeQuietly(descriptor: D) {
        try {
            descriptor.close()
        } catch (_: Exception) {
        }
    }
}

/**
 * VpnService.prepare off the main thread for MainApplication's start and
 * reconnect: [ask] runs [prepare] on the queue and hands its answer to the
 * main thread, unless [cancel] (a stop) came first. Main thread only.
 */
internal class VpnPrepareCheck<T>(
    private val queue: VpnStartQueue,
    private val prepare: () -> T,
) {
    private var generation = 0L

    fun ask(onAnswer: (Result<T>) -> Unit) {
        val asked = generation
        queue.submit(work = prepare) { answer ->
            if (generation == asked) onAnswer(answer)
        }
    }

    /** No answer to a prepare asked so far is handed back. */
    fun cancel() {
        generation += 1
    }
}
