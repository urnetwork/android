package com.bringyour.network

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads a snapshot in [readContext] and publishes it on [scope]'s thread, for a
 * read too long for the main thread: many calls over JNI. One read runs at a
 * time, and the requests made during it make one more once it is published, so
 * a burst of reports costs two reads and the last one is never missed.
 *
 * [request] from any thread; [close] on [scope]'s thread, after which nothing
 * is published.
 */
internal class ConflatedSnapshot<T>(
    scope: CoroutineScope,
    private val readContext: CoroutineContext,
    private val read: () -> T,
    private val publish: (T) -> Unit,
) {
    private val requests = Channel<Unit>(Channel.CONFLATED)

    private val job = scope.launch {
        for (request in requests) {
            publish(withContext(readContext) { read() })
        }
    }

    fun request() {
        requests.trySend(Unit)
    }

    fun close() {
        job.cancel()
    }
}

/**
 * Opens a controller's live readings (ThroughputViewModel's openLiveUpdates):
 * [subscribe] hands the controller's reports a request for a reading each,
 * [start] starts the controller, and then the opening reading is requested
 * as a report's is. Every reading, the opening one too, is read in
 * [readContext], off the main thread, and published on [scope]'s thread
 * unless the snapshot returned is closed first; until the opening one lands,
 * the screen shows what it showed. The opening reading, read on the main
 * thread as the screen opened, waited seconds there (Play Android vitals:
 * anr-cf75e2bc, anr-a2dff037 under openLiveUpdates; factury crash/android
 * A12). On [scope]'s thread.
 */
internal fun <T> openLiveReadings(
    scope: CoroutineScope,
    readContext: CoroutineContext,
    read: () -> T,
    publish: (T) -> Unit,
    subscribe: (request: () -> Unit) -> Unit,
    start: () -> Unit,
): ConflatedSnapshot<T> {
    val snapshot = ConflatedSnapshot(scope = scope, readContext = readContext, read = read, publish = publish)
    subscribe { snapshot.request() }
    start()
    snapshot.request()
    return snapshot
}
