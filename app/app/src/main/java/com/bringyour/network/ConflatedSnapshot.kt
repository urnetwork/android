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
