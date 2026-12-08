package com.bringyour.network

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The read cache SessionsViewModel's controller answers from
 * (ConflatedReadCache, factury crash/android A12): the controller's snapshot,
 * many calls over JNI, is read on the cache's executor, not the caller's
 * thread, one read at a time with the requests made meanwhile conflated; an
 * action's read on its own thread is kept; a read that started earlier never
 * replaces a newer one; and nothing is read once it is closed. The executor
 * is run by hand.
 */
class ConflatedReadCacheTest {
    private class Fixture {
        val queued = ArrayDeque<Runnable>()
        var on = "caller"
        var source = 0
        val reads = mutableListOf<String>()
        var changes = 0
        val cache = ConflatedReadCache(
            initial = -1,
            executor = Executor { queued.addLast(it) },
            read = {
                reads.add("read $source on $on")
                source
            },
            changed = { changes += 1 },
        )

        fun runOne() {
            on = "executor"
            queued.removeFirst().run()
            on = "caller"
        }

        fun runAll() {
            while (queued.isNotEmpty()) runOne()
        }
    }

    @Test
    fun aRequestReadsOnTheExecutorNotTheCallersThread() {
        val fixture = Fixture()
        fixture.source = 1
        fixture.cache.request()
        // nothing read on the caller's thread: the copy is the initial value
        assertEquals(listOf<String>(), fixture.reads)
        assertEquals(-1, fixture.cache.get())
        fixture.runAll()
        assertEquals(listOf("read 1 on executor"), fixture.reads)
        assertEquals(1, fixture.cache.get())
        assertEquals(1, fixture.changes)
    }

    @Test
    fun aBurstOfRequestsIsOneReadAndOneMoreAfterAReadStarts() {
        val fixture = Fixture()
        repeat(5) { fixture.cache.request() }
        assertEquals(1, fixture.queued.size)
        fixture.source = 2
        fixture.runAll()
        assertEquals(listOf("read 2 on executor"), fixture.reads)
        // a request once the read started makes one more
        fixture.cache.request()
        fixture.source = 3
        fixture.runAll()
        assertEquals(3, fixture.cache.get())
        assertEquals(2, fixture.changes)
    }

    @Test
    fun anActionsReadOnItsThreadIsKept() {
        val fixture = Fixture()
        fixture.source = 5
        // the controller laid the rows out: the action reads them on its own thread
        assertEquals(5, fixture.cache.readNow())
        assertEquals(listOf("read 5 on caller"), fixture.reads)
        assertEquals(0, fixture.changes)
        // a read asked after it starts later, and is kept
        fixture.cache.request()
        fixture.source = 6
        fixture.runAll()
        assertEquals(6, fixture.cache.get())
        assertEquals(1, fixture.changes)
    }

    @Test
    fun aReadThatStartedBeforeANewerOneIsNotKept() {
        val queued = ArrayDeque<Runnable>()
        var value = 7
        var cache: ConflatedReadCache<Int>? = null
        var changes = 0
        cache = ConflatedReadCache(
            initial = 0,
            executor = Executor { queued.addLast(it) },
            read = {
                val read = value
                // an action reads the newer value while this read is under way
                if (read == 7) {
                    value = 8
                    cache!!.readNow()
                }
                read
            },
            changed = { changes += 1 },
        )
        cache.request()
        queued.removeFirst().run()
        // the action's 8 stays; the slower read's 7, which started first, is dropped
        assertEquals(8, cache.get())
        assertEquals(0, changes)
    }

    @Test
    fun nothingIsReadOnceClosed() {
        val fixture = Fixture()
        fixture.cache.request()
        fixture.cache.close()
        fixture.runAll()
        fixture.cache.request()
        assertEquals(-1, fixture.cache.readNow())
        assertEquals(listOf<String>(), fixture.reads)
        assertEquals(0, fixture.changes)
        assertEquals(0, fixture.queued.size)
    }
}
