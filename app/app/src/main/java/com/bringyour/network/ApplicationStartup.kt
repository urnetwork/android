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
 * steps, and the main thread waits for none of them:
 *
 * 1. [prepare], the sdk's own startup, once, on a startup thread of its own:
 *    gomobile's load, the log directory, the process memory limit, the network
 *    space manager and the bundled space. It touches no state the main thread
 *    reads before step 2 has run.
 * 2. the completion, posted to the main thread by [onPrepared]
 *    (MainApplication.completeApplicationState): the app's listeners and the
 *    active network space, then the saved session's device, built and
 *    configured off the main thread and published on it (DeviceRestore).
 *    [markReady] ends it, and WorkManager then starts on a thread of its own.
 *
 * What needs the state runs once it is ready: on the main thread through
 * [whenReady], on a worker thread after [awaitReady]. Play Android vitals, 28
 * days to 12-01: ANRs under initializeApplicationState in
 * Application.onCreate, many in processes started for a WorkManager job, a
 * widget update, the Quick Settings tile or a broadcast, whose own deadline
 * the startup used up; and 60 days to 12-04: ANRs under the device's creation
 * and configuration, which the completion still ran on the main thread, and
 * under the main thread's wait for [prepare].
 *
 * A failed [prepare] is the completion's to rethrow on the main thread
 * ([prepareFailure]), as the startup's exceptions reached Application.onCreate
 * before; [onPrepared] runs after it, failed or not.
 */
internal class ApplicationStartup(
    private val prepare: () -> Unit,
    private val runOnStartupThread: (work: () -> Unit) -> Unit,
    private val onPrepared: () -> Unit,
) {
    private val started = AtomicBoolean(false)
    private val preparedLatch = CountDownLatch(1)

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

    /** What [prepare] threw, once it has ended; else null. Any thread. */
    @Volatile
    var prepareFailure: Throwable? = null
        private set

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
