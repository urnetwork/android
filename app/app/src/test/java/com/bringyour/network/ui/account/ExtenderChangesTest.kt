package com.bringyour.network.ui.account

import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The changes of the extenders held in the sdk, which waits in each for the
 * space's extender network to end: the main thread goes on, no other change
 * starts meanwhile, on this screen or another, and the end is told also when
 * the screen has gone.
 *
 * The main thread here is one thread, the changes' scope; every ordering is
 * forced with latches.
 */
class ExtenderChangesTest {
    private val before = ExtenderSettingsUi(
        dnsName = "extender.example",
        dnsNameDefault = false,
        gossipUrl = "wss://gossip.example",
        gossipUrlDefault = false,
        hosts = listOf("192.0.2.1"),
        networkHost = "network.example",
    )
    private val after = before.copy(dnsName = "extender.network.example", dnsNameDefault = true, hosts = listOf())
    private val privateAfter = ExtenderPrivateUi(ip = "192.0.2.7", secret = "secret")
    private val imported = ExtenderImportUi(ok = true, importedCount = 3)

    private lateinit var main: ExecutorService
    private lateinit var mainDispatcher: ExecutorCoroutineDispatcher
    private lateinit var mainThread: Thread
    private lateinit var sdkDispatcher: ExecutorCoroutineDispatcher
    private lateinit var scope: CoroutineScope
    private lateinit var changes: ExtenderChanges

    /**
     * The sdk's side: each change waits in it until released, then leaves its
     * values. On the main thread, where it must not be, it doesn't wait, so
     * that the test can say so.
     */
    private inner class HeldSpace : ExtenderFormSource {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val callCount = AtomicInteger()

        @Volatile
        var thread: Thread? = null

        @Volatile
        var settings: ExtenderSettingsUi? = before

        @Volatile
        var privateExtender = ExtenderPrivateUi()

        private fun hold() {
            thread = Thread.currentThread()
            callCount.incrementAndGet()
            started.countDown()
            if (thread !== mainThread) {
                awaitLatch(release)
            }
        }

        override fun readSettings(): ExtenderSettingsUi? = settings

        override fun readPrivateExtender(): ExtenderPrivateUi = privateExtender

        override fun resetExtenders(): ExtenderSettingsUi? {
            hold()
            settings = settings?.let { after }
            return settings
        }

        override fun saveSettings(dnsName: String, gossipUrl: String, hosts: List<String>): ExtenderSettingsUi? {
            hold()
            settings = settings?.let { after }
            return settings
        }

        override fun savePrivateExtender(ip: String, secret: String): Boolean {
            hold()
            privateExtender = ExtenderPrivateUi(ip, secret)
            return settings != null
        }

        override fun importShare(text: String, useSettings: Boolean): ExtenderImportUi? {
            hold()
            settings = settings?.let { after }
            return settings?.let { imported }
        }
    }

    // the change as its button makes it, and what its end tells
    private fun tap(change: ExtenderChange, form: ExtenderFormModel, onEnd: (Any?) -> Unit) {
        when (change) {
            ExtenderChange.SETTINGS -> form.saveSettings("", "wss://gossip.example", listOf(), onEnd)
            ExtenderChange.PRIVATE_EXTENDER -> form.savePrivateExtender("192.0.2.7", "secret", onEnd)
            ExtenderChange.IMPORT -> form.importShare("share", true, onEnd)
            ExtenderChange.RESET -> form.reset(onEnd)
        }
    }

    private fun awaitLatch(latch: CountDownLatch) {
        assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
    }

    private fun <T> onMain(block: () -> T): T = main.submit(Callable { block() }).get(10, TimeUnit.SECONDS)

    /** The end of a change: what it told, on which thread. */
    private inner class End : (Any?) -> Unit {
        private val ended = CountDownLatch(1)
        val answers: MutableList<Any?> = Collections.synchronizedList(mutableListOf())

        override fun invoke(answer: Any?) {
            assertEquals(mainThread, Thread.currentThread())
            answers.add(answer)
            ended.countDown()
        }

        fun await() = awaitLatch(ended)
    }

    private fun openOn(space: HeldSpace) = ExtenderFormModel(space, changes).apply { reload() }

    @Before
    fun setUp() {
        main = Executors.newSingleThreadExecutor()
        mainThread = main.submit(Callable { Thread.currentThread() }).get()
        mainDispatcher = main.asCoroutineDispatcher()
        sdkDispatcher = Executors.newCachedThreadPool().asCoroutineDispatcher()
        scope = CoroutineScope(SupervisorJob() + mainDispatcher)
        changes = ExtenderChanges(scope, sdkDispatcher)
    }

    @After
    fun tearDown() {
        scope.cancel()
        sdkDispatcher.close()
        mainDispatcher.close()
    }

    @Test
    fun eachChangeHeldInTheSdkLeavesTheMainThreadFreeAndRunsAlone() {
        for (change in ExtenderChange.values()) {
            val space = HeldSpace()
            val form = onMain { openOn(space) }
            val end = End()

            onMain { tap(change, form, end) }
            awaitLatch(space.started)
            assertNotSame("$change runs on the main thread", mainThread, space.thread)

            // the main thread takes the next work: every button again, which
            // does nothing while this change runs
            val others = End()
            onMain {
                assertEquals(change, changes.running)
                ExtenderChange.values().forEach { tap(it, form, others) }
            }
            assertEquals(listOf<Any?>(), end.answers)

            space.release.countDown()
            end.await()
            onMain {
                assertNull(changes.running)
                assertEquals(space.settings, form.settings)
                assertEquals(space.privateExtender, form.privateExtender)
            }
            assertEquals("$change", 1, space.callCount.get())
            assertEquals(listOf<Any?>(), others.answers)
            assertEquals(listOf(if (change == ExtenderChange.IMPORT) imported else true), end.answers)
        }
    }

    @Test
    fun aChangeThatOutlivesItsScreenEndsAndTheNextScreenFindsIt() {
        val space = HeldSpace()
        val left = onMain { openOn(space) }
        val end = End()
        onMain { left.savePrivateExtender("192.0.2.7", "secret", end) }
        awaitLatch(space.started)

        // the section opens again, with a form of its own
        val others = End()
        val next = onMain {
            openOn(space).also { next ->
                assertEquals(ExtenderChange.PRIVATE_EXTENDER, changes.running)
                assertEquals(ExtenderPrivateUi(), next.privateExtender)
                next.savePrivateExtender("", "", others)
            }
        }

        space.release.countDown()
        end.await()
        assertEquals(listOf<Any?>(true), end.answers)
        assertEquals(listOf<Any?>(), others.answers)
        onMain {
            assertNull(changes.running)
            // as the screen does once no change runs
            next.reload()
            assertEquals(privateAfter, next.privateExtender)
        }
    }

    @Test
    fun aChangeWithNothingToChangeTellsItFailed() {
        for (change in ExtenderChange.values()) {
            val space = HeldSpace().apply {
                settings = null
                release.countDown()
            }
            val form = onMain { ExtenderFormModel(space, changes).apply { showSettings(before) } }
            val end = End()

            onMain { tap(change, form, end) }
            end.await()

            assertEquals(listOf(if (change == ExtenderChange.IMPORT) null else false), end.answers)
            onMain {
                assertNull(changes.running)
                assertEquals(before, form.settings)
            }
        }
    }
}
