package com.bringyour.network

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The startup's tuning (ApplicationStartup). */
internal class ApplicationStartupSettings(
    /**
     * How long a worker thread waits for the startup to end before it goes on
     * without the application state (MainApplication.awaitApplicationStateReady).
     * Past the startup's slowest observed duration on a slow phone; a worker
     * that gives up does what it did when no state was open.
     */
    val workerReadyTimeoutMillis: Long = 60_000L,
)

/**
 * The order of the application's startup, kept free of Android types so it is
 * unit testable on the JVM (ApplicationStartupTest). MainApplication runs it in
 * two steps:
 *
 * 1. [prepare], the sdk's own startup, once, on a startup thread of its own:
 *    gomobile's load, the log directory, the process memory limit, the network
 *    space manager and the bundled space. It touches no state the main thread
 *    reads before step 2 has run.
 * 2. the completion, on the main thread once [prepare] has ended
 *    (MainApplication.ensureApplicationStateInitialized): the device, its
 *    callbacks and the app's listeners. [markReady] ends it.
 *
 * The main thread waits for [prepare] only where a caller needs the state at
 * once ([awaitPrepared]), as it waited for the whole startup in
 * Application.onCreate before. Play Android vitals, 28 days to 12-01: ANRs
 * under initializeApplicationState in Application.onCreate, many in processes
 * started for a WorkManager job, a widget update, the Quick Settings tile or a
 * broadcast, whose own deadline the startup used up.
 *
 * [onPrepared] runs on the startup thread after [prepare], failed or not:
 * MainApplication posts the completion to the main thread from it. A failed
 * [prepare] is rethrown to every [awaitPrepared], as the startup's exceptions
 * reached Application.onCreate before.
 */
internal class ApplicationStartup(
    private val prepare: () -> Unit,
    private val runOnStartupThread: (work: () -> Unit) -> Unit,
    private val onPrepared: () -> Unit,
) {
    private val started = AtomicBoolean(false)
    private val preparedLatch = CountDownLatch(1)
    @Volatile
    private var prepareFailure: Throwable? = null

    private val readyLatch = CountDownLatch(1)
    // main thread only
    private val readyCallbacks = mutableListOf<() -> Unit>()

    /** Starts [prepare] on the startup thread, the first time only. Any thread. */
    fun start() {
        if (!started.compareAndSet(false, true)) {
            return
        }
        runOnStartupThread {
            try {
                prepare()
            } catch (e: Throwable) {
                prepareFailure = e
            } finally {
                preparedLatch.countDown()
            }
            onPrepared()
        }
    }

    /** Whether [prepare] has ended. Any thread. */
    val isPrepared: Boolean
        get() = preparedLatch.count == 0L

    /**
     * Waits on this thread until [prepare] has ended, starting it when nothing
     * has, and rethrows its failure.
     */
    fun awaitPrepared() {
        start()
        preparedLatch.await()
        prepareFailure?.let { throw it }
    }

    /** Whether the completion has ended ([markReady]). Any thread. */
    val isReady: Boolean
        get() = readyLatch.count == 0L

    /**
     * The completion has ended: runs the blocks [whenReady] holds, in order,
     * and releases [awaitReady]. Main thread; later calls do nothing.
     */
    fun markReady() {
        if (isReady) {
            return
        }
        readyLatch.countDown()
        val callbacks = readyCallbacks.toList()
        readyCallbacks.clear()
        callbacks.forEach { it() }
    }

    /** Runs [block] once the completion has ended: at once when it has. Main thread. */
    fun whenReady(block: () -> Unit) {
        if (isReady) {
            block()
        } else {
            readyCallbacks.add(block)
        }
    }

    /**
     * Waits until the completion has ended, at most [timeoutMillis]; whether it
     * has. Never on the main thread, which runs the completion.
     */
    fun awaitReady(timeoutMillis: Long): Boolean =
        readyLatch.await(timeoutMillis, TimeUnit.MILLISECONDS)
}
