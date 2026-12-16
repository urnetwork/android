package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The work of a broadcast receiver that needs the application state
 * (BroadcastHold), wired to the application's startup (ApplicationStartup) as
 * MainApplication wires it. The broadcast is released when the work has run
 * or at its bound, whichever comes first, and the work continues after the
 * release: the boot and package restore up to its own bound, the
 * notification's Disconnect however long the startup takes.
 *
 * Play Android vitals, 12-10 to 12-16 (crash cause A20): BOOT_COMPLETED ANRs on
 * 2026.12.8. The receiver released the broadcast only after the restore, which
 * waited for the whole startup, and on a phone that had just booted the
 * startup outlasted the broadcast's deadline.
 *
 * Time is a manual clock; nothing waits.
 */
class BroadcastHoldTest {

    /** A startup thread the test runs by hand. */
    private class HeldThread {
        val queued = ArrayDeque<() -> Unit>()

        fun run(work: () -> Unit) {
            queued.addLast(work)
        }

        fun runAll() {
            while (queued.isNotEmpty()) {
                queued.removeFirst()()
            }
        }
    }

    /** The main thread's delayed posts, on a clock the test moves. */
    private class ManualClock {
        private class Post(val at: Long, val work: () -> Unit) {
            var cancelled = false
        }

        var now = 0L
            private set
        private val posts = mutableListOf<Post>()

        fun postDelayed(delayMillis: Long, work: () -> Unit): () -> Unit {
            val post = Post(now + delayMillis, work)
            posts.add(post)
            return { post.cancelled = true }
        }

        fun advanceTo(millis: Long) {
            while (true) {
                val next = posts.filter { !it.cancelled && it.at <= millis }.minByOrNull { it.at } ?: break
                posts.remove(next)
                now = next.at
                next.work()
            }
            now = millis
        }

        val pending: Int
            get() = posts.count { !it.cancelled }
    }

    private class Fixture {
        val settings = BroadcastHoldSettings()
        val clock = ManualClock()
        val thread = HeldThread()
        val startup = ApplicationStartup(
            prepare = {},
            runOnStartupThread = thread::run,
            onPrepared = {},
        )
        val hold = BroadcastHold(
            settings = settings,
            whenReady = startup::whenReady,
            postDelayed = clock::postDelayed,
        )
        val events = mutableListOf<String>()

        /** A boot or package broadcast's restore, with its own bound. */
        fun startRestore() {
            startup.start()
            hold.start(
                work = { events.add("work") },
                release = { events.add("release") },
                workTimeoutMillis = settings.systemEventRestoreTimeoutMillis,
                onDropped = { events.add("dropped") },
            )
        }

        /** The startup's sdk part ends, and then its completion on the main thread. */
        fun finishStartup() {
            thread.runAll()
            startup.markReady()
        }

        fun count(event: String): Int = events.count { it == event }
    }

    @Test
    fun aStartupThatOutlastsTheHoldReleasesTheBroadcastAtItsBound() {
        val fixture = Fixture()
        fixture.startRestore()
        val hold = fixture.settings.holdMillis

        fixture.clock.advanceTo(hold - 1)
        assertEquals("released before its bound", 0, fixture.count("release"))

        // the startup has not ended: the broadcast is released anyway
        fixture.clock.advanceTo(hold)
        assertEquals("the broadcast was held past its bound for the startup", 1, fixture.count("release"))
        assertEquals(0, fixture.count("work"))

        // the restore continues after the release
        fixture.finishStartup()
        assertEquals(listOf("release", "work"), fixture.events)
        fixture.clock.advanceTo(fixture.settings.systemEventRestoreTimeoutMillis * 2)
        assertEquals(listOf("release", "work"), fixture.events)
        assertEquals(0, fixture.clock.pending)
    }

    @Test
    fun aRestoreTheStartupDoesNotReachInTimeIsDropped() {
        val fixture = Fixture()
        fixture.startRestore()

        fixture.clock.advanceTo(fixture.settings.systemEventRestoreTimeoutMillis)
        assertEquals(listOf("release", "dropped"), fixture.events)

        // a startup that ends later restores nothing more: its completion
        // reconciles the VPN service itself
        fixture.finishStartup()
        assertEquals(listOf("release", "dropped"), fixture.events)
    }

    @Test
    fun workWithoutItsOwnBoundRunsHoweverLateAfterTheRelease() {
        val fixture = Fixture()
        fixture.startup.start()
        // the notification's Disconnect
        fixture.hold.start(
            work = { fixture.events.add("work") },
            release = { fixture.events.add("release") },
        )

        fixture.clock.advanceTo(fixture.settings.holdMillis)
        assertEquals(listOf("release"), fixture.events)
        fixture.clock.advanceTo(fixture.settings.systemEventRestoreTimeoutMillis * 10)
        assertEquals(listOf("release"), fixture.events)
        assertEquals(0, fixture.clock.pending)

        fixture.finishStartup()
        assertEquals(listOf("release", "work"), fixture.events)
    }

    @Test
    fun aReadyStateRunsTheWorkAndReleasesAtOnce() {
        val fixture = Fixture()
        fixture.startup.start()
        fixture.finishStartup()

        fixture.startRestore()
        assertEquals(listOf("work", "release"), fixture.events)
        assertEquals("a bound outlived the work", 0, fixture.clock.pending)
        fixture.clock.advanceTo(fixture.settings.systemEventRestoreTimeoutMillis * 2)
        assertEquals(listOf("work", "release"), fixture.events)
    }

    @Test
    fun aStartupThatEndsWithinTheHoldReleasesAfterTheWork() {
        val fixture = Fixture()
        fixture.startRestore()

        fixture.clock.advanceTo(fixture.settings.holdMillis / 2)
        fixture.finishStartup()
        assertEquals(listOf("work", "release"), fixture.events)
        assertEquals(0, fixture.clock.pending)
        fixture.clock.advanceTo(fixture.settings.systemEventRestoreTimeoutMillis * 2)
        assertEquals(listOf("work", "release"), fixture.events)
    }

    @Test
    fun workThatThrowsStillReleases() {
        val fixture = Fixture()
        fixture.startup.start()
        fixture.finishStartup()

        val failure = IllegalStateException("synthetic work failure")
        var thrown: Throwable? = null
        try {
            fixture.hold.start(
                work = { throw failure },
                release = { fixture.events.add("release") },
                workTimeoutMillis = fixture.settings.systemEventRestoreTimeoutMillis,
            )
        } catch (e: IllegalStateException) {
            thrown = e
        }
        assertEquals(failure, thrown)
        assertEquals(listOf("release"), fixture.events)
        assertEquals(0, fixture.clock.pending)
    }

    @Test
    fun theHoldIsUnderTheShortestBroadcastDeadline() {
        val settings = BroadcastHoldSettings()
        // a foreground broadcast's deadline, the shortest the system gives
        assertTrue(0 < settings.holdMillis)
        assertTrue(settings.holdMillis < 10_000L)
        assertTrue(settings.holdMillis < settings.systemEventRestoreTimeoutMillis)
    }
}
