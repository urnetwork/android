package com.bringyour.network

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * The last value [read] answered, for a caller that reads it synchronously
 * ([get]) and must not make the read itself, many calls over JNI, on the main
 * thread (SessionsViewModel's controller; factury crash/android A12).
 *
 * [request] reads on [executor], off the caller's thread, one read at a time:
 * a request while a read waits to start is that read, and one made during a
 * read makes one more, so a burst costs two reads and the last change is
 * never missed. Each read that is kept calls [changed], on the executor's
 * thread. [readNow] reads on the caller's thread, for an action that lays the
 * value out before it returns. A read that started before another never
 * replaces the newer one's value. After [close] nothing more is read.
 *
 * [get], [request] and [readNow] from any thread.
 */
internal class ConflatedReadCache<T>(
    initial: T,
    private val executor: Executor,
    private val read: () -> T,
    private val changed: () -> Unit,
) {
    private val lock = Any()

    // the value kept and the ticket of the read that answered it, under lock
    private var value: T = initial
    private var valueTicket = 0L

    // each read takes the next ticket as it starts
    private val tickets = AtomicLong(0L)

    // a read is queued and has not started
    private val queued = AtomicBoolean(false)

    @Volatile
    private var closed = false

    /** The value of the newest read kept, or the initial value before any. */
    fun get(): T = synchronized(lock) { value }

    /** Reads again on the executor; [changed] follows if the read is kept. */
    fun request() {
        if (closed || !queued.compareAndSet(false, true)) {
            return
        }
        executor.execute {
            queued.set(false)
            if (closed) {
                return@execute
            }
            val ticket = tickets.incrementAndGet()
            val next = runCatching(read).getOrElse { return@execute }
            if (keep(ticket, next)) {
                changed()
            }
        }
    }

    /** Reads on the caller's thread, keeps the value, and returns the newest kept. */
    fun readNow(): T {
        if (!closed) {
            val ticket = tickets.incrementAndGet()
            keep(ticket, read())
        }
        return get()
    }

    /** Nothing is read from now on; a read under way is not kept. */
    fun close() {
        closed = true
    }

    private fun keep(ticket: Long, next: T): Boolean = synchronized(lock) {
        if (closed || ticket < valueTicket) {
            false
        } else {
            value = next
            valueTicket = ticket
            true
        }
    }
}
