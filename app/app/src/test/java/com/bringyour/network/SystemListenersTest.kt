package com.bringyour.network

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The device's system listeners' binder calls (SystemListeners), as
 * MainApplication makes them for its network callbacks, receivers, telephony
 * callback, thermal listener and their reads: on the system-call queue, never
 * on the caller's thread, the main thread (Play Android vitals, 60 days to
 * 12-08: ANRs with the main thread waiting in a binder transaction under
 * MainApplication's addNetworkPolicyReceiver, addDefaultNetworkTelephonyCallback
 * and the other registrations, anr-51f433b6, anr-8d05ee14, anr-b7a8330b;
 * factury crash/android A19). The queue and the main thread are run by hand,
 * so each call's thread and order are known.
 */
class SystemListenersTest {
    /** The system-call queue and the main thread, each run by hand. */
    private class Threads {
        private val queued = ArrayDeque<Runnable>()
        private val posted = ArrayDeque<Runnable>()

        /** Where the code running now runs. */
        var on = "main"
            private set

        val queue = VpnStartQueue(
            executor = Executor { queued.addLast(it) },
            postToMain = { posted.addLast(it) },
        )

        fun runQueue() {
            on = "queue"
            while (queued.isNotEmpty()) queued.removeFirst().run()
            on = "main"
        }

        fun runMain() {
            while (posted.isNotEmpty()) posted.removeFirst().run()
        }

        val postedCount: Int
            get() = posted.size
    }

    @Test
    fun theBinderCallsWaitForTheQueue() {
        val threads = Threads()
        val listeners = SystemListeners(threads.queue)
        val calls = mutableListOf<String>()

        listeners.register({ calls.add("register on ${threads.on}") }) { calls.add("refused") }
        listeners.read({ calls.add("read on ${threads.on}") }) { calls.add("answer on ${threads.on}") }
        listeners.unregister { calls.add("unregister on ${threads.on}") }
        // the caller's thread, the main thread, made none of them
        assertEquals(listOf<String>(), calls)

        threads.runQueue()
        assertEquals(listOf("register on queue", "read on queue", "unregister on queue"), calls)
        threads.runMain()
        assertEquals(listOf("register on queue", "read on queue", "unregister on queue", "answer on main"), calls)
    }

    @Test
    fun anUnregistrationAskedAfterARegistrationRunsAfterIt() {
        val threads = Threads()
        val listeners = SystemListeners(threads.queue)
        val calls = mutableListOf<String>()

        // a device's stop, then the next device's publication: the old
        // listener's removal before the new one's registration, each after
        // its own registration
        listeners.register({ calls.add("register a") }) {}
        listeners.unregister { calls.add("unregister a") }
        listeners.register({ calls.add("register b") }) {}
        listeners.read({ calls.add("read b") }) {}
        listeners.unregister { calls.add("unregister b") }

        threads.runQueue()
        assertEquals(listOf("register a", "unregister a", "register b", "read b", "unregister b"), calls)
    }

    @Test
    fun aRefusedRegistrationIsReportedOnTheMainThread() {
        val threads = Threads()
        val listeners = SystemListeners(threads.queue)
        val refusal = SecurityException("refused on this Android 11 build")
        var refused: Throwable? = null
        var refusedOn = ""
        val calls = mutableListOf<String>()

        listeners.register({ throw refusal }) {
            refused = it
            refusedOn = threads.on
        }
        listeners.unregister { calls.add("unregister") }

        threads.runQueue()
        // the queue went on, and the refusal waits for the main thread
        assertEquals(listOf("unregister"), calls)
        assertEquals(null, refused)
        threads.runMain()
        assertSame(refusal, refused)
        assertEquals("main", refusedOn)
    }

    @Test
    fun aRefusedUnregistrationIsDropped() {
        val threads = Threads()
        val listeners = SystemListeners(threads.queue)
        val calls = mutableListOf<String>()

        // a listener whose registration was refused is not registered
        listeners.unregister { throw IllegalArgumentException("not registered") }
        listeners.register({ calls.add("register") }) { calls.add("refused") }

        threads.runQueue()
        // what the unregistration threw went nowhere: only the registration
        // answers on the main thread
        assertEquals(1, threads.postedCount)
        threads.runMain()
        assertEquals(listOf("register"), calls)
    }

    @Test
    fun theReadsAnswerOnTheMainThreadInTheOrderAsked() {
        val threads = Threads()
        val listeners = SystemListeners(threads.queue)
        val answers = mutableListOf<String>()

        listeners.read({ 1 }) { answers.add("${it.getOrNull()} on ${threads.on}") }
        listeners.read<Int>({ throw IllegalStateException("no battery") }) {
            answers.add("${it.exceptionOrNull()?.message} on ${threads.on}")
        }
        listeners.read({ 3 }) { answers.add("${it.getOrNull()} on ${threads.on}") }

        threads.runQueue()
        assertTrue(answers.isEmpty())
        threads.runMain()
        assertEquals(listOf("1 on main", "no battery on main", "3 on main"), answers)
    }
}
