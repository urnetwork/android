package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The vendor wakes' router over fake Sidecars, a fake handler and hand-run
 * timers: which wakes run, on which Sidecar, when a window is asked for and
 * let go, and how each ends.
 */
class SidecarWakesTest {

    private class Sidecar(val name: String)

    private data class Run(val sidecar: Sidecar, val inWindow: Boolean, val answer: (SidecarAnswer) -> Unit) {
        var stopped = false
    }

    private class Timers {
        class Timer(val delayMillis: Long, val block: () -> Unit) {
            var cancelled = false
        }

        val all = mutableListOf<Timer>()

        val schedule: SidecarSchedule = { delayMillis, block ->
            val timer = Timer(delayMillis, block)
            all.add(timer)
            SidecarTimer { timer.cancelled = true }
        }

        fun live(delayMillis: Long) = all.filter { !it.cancelled && it.delayMillis == delayMillis }

        fun fire(delayMillis: Long) {
            val timer = live(delayMillis).single()
            timer.cancelled = true
            timer.block()
        }
    }

    private class Fixture {
        val settings = SidecarPushSettings.default()
        val timers = Timers()
        val posted = ArrayDeque<() -> Unit>()
        val windows = mutableListOf<Boolean>()
        val runs = mutableListOf<Run>()
        val ends = mutableListOf<SidecarWakeEnd>()
        val wakes = SidecarWakes<Sidecar>(
            handlers = mapOf(
                WakeClass.SUPPORT to SidecarWakeHandler { sidecar, inWindow, answer ->
                    val run = Run(sidecar, inWindow, answer)
                    runs.add(run)
                    SidecarTimer { run.stopped = true }
                },
            ),
            setWindow = { windows.add(it) },
            schedule = timers.schedule,
            post = { posted.addLast(it) },
            settings = settings,
        )

        init {
            wakes.setHostRuns(true)
        }

        fun wake(data: Map<String, String>) = wakes.wake(data) { ends.add(it) }

        fun answer(answer: SidecarAnswer, run: Run = runs.last()) {
            run.answer(answer)
            runPosted()
        }

        fun runPosted() {
            while (posted.isNotEmpty()) posted.removeFirst()()
        }
    }

    private val supportWake = mapOf("t" to "support", "v" to "1734000000123")

    @Test
    fun dataOfNoWakesFormRunsNothing() {
        val fixture = Fixture()
        fixture.wake(mapOf("t" to "support"))
        fixture.wake(mapOf("t" to "support", "v" to "01"))
        fixture.wake(mapOf("t" to "evs:2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d4e5f", "v" to "1"))
        fixture.wake(mapOf("t" to "support", "v" to "1", "body" to "text"))
        assertEquals(List(4) { SidecarWakeEnd.NOT_A_WAKE }, fixture.ends)
        assertTrue(fixture.runs.isEmpty())
        assertTrue(fixture.windows.isEmpty())
    }

    @Test
    fun aClassWithNoSdkCallOpensNothing() {
        val fixture = Fixture()
        for (topicClass in listOf("mail", "team", "evs", "core")) {
            fixture.wake(mapOf("t" to topicClass, "v" to "42"))
        }
        // mail-paired-wakes and the rest wait for the sdk (AN-135)
        assertEquals(List(4) { SidecarWakeEnd.NOT_BUILT }, fixture.ends)
        assertTrue(fixture.windows.isEmpty())
        assertTrue(fixture.timers.all.isEmpty())
    }

    @Test
    fun withTheSidecarOffAWakeEndsAtOnce() {
        val fixture = Fixture()
        fixture.wakes.setHostRuns(false)
        fixture.wake(supportWake)
        assertEquals(listOf(SidecarWakeEnd.OFF), fixture.ends)
        assertTrue(fixture.windows.isEmpty())
    }

    @Test
    fun inTheForegroundTheAppsSidecarRunsItAndNoWindowOpens() {
        val fixture = Fixture()
        val app = Sidecar("app")
        fixture.wakes.setAppSidecar(app)
        fixture.wake(supportWake)
        val run = fixture.runs.single()
        assertEquals(app, run.sidecar)
        assertEquals(false, run.inWindow)
        fixture.answer(SidecarAnswer.Done("0"))
        assertEquals(listOf(SidecarWakeEnd.RAN), fixture.ends)
        assertTrue(fixture.windows.isEmpty())
        // its budget ended with it
        assertTrue(fixture.timers.live(fixture.settings.wakeBudgetMillis).isEmpty())
    }

    @Test
    fun inTheBackgroundItAsksForAWindowRunsThereAndLetsItGo() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        assertEquals(listOf(true), fixture.windows)
        assertTrue(fixture.runs.isEmpty())

        val window = Sidecar("window")
        fixture.wakes.setWindowSidecar(window)
        val run = fixture.runs.single()
        assertEquals(window, run.sidecar)
        assertEquals(true, run.inWindow)
        // opened: the open's timer is off
        assertTrue(fixture.timers.live(fixture.settings.wakeOpenTimeoutMillis).isEmpty())

        fixture.answer(SidecarAnswer.Done("1"))
        assertEquals(listOf(true, false), fixture.windows)
        assertEquals(listOf(SidecarWakeEnd.RAN), fixture.ends)
    }

    @Test
    fun aRefusalEndsTheWakeAndLetsTheWindowGo() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        fixture.wakes.setWindowSidecar(Sidecar("window"))
        fixture.answer(SidecarAnswer.Refused(code = "support_off", message = ""))
        assertEquals(listOf(SidecarWakeEnd.REFUSED), fixture.ends)
        assertEquals(listOf(true, false), fixture.windows)
    }

    @Test
    fun aWindowThatDoesNotOpenInTimeEndsTheWake() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        fixture.timers.fire(fixture.settings.wakeOpenTimeoutMillis)
        assertEquals(listOf(SidecarWakeEnd.NOT_OPENED), fixture.ends)
        assertEquals(listOf(true, false), fixture.windows)
        // a Sidecar that opens after is no wake's
        fixture.wakes.setWindowSidecar(Sidecar("late"))
        assertTrue(fixture.runs.isEmpty())
    }

    @Test
    fun theBudgetStopsARunThatDoesNotAnswer() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        fixture.wakes.setWindowSidecar(Sidecar("window"))
        val run = fixture.runs.single()
        fixture.timers.fire(fixture.settings.wakeBudgetMillis)
        assertTrue(run.stopped)
        assertEquals(listOf(SidecarWakeEnd.TIMED_OUT), fixture.ends)
        assertEquals(listOf(true, false), fixture.windows)
        // its late answer changes nothing
        fixture.answer(SidecarAnswer.Done("1"), run)
        assertEquals(listOf(SidecarWakeEnd.TIMED_OUT), fixture.ends)
    }

    @Test
    fun theOsTakingTheWindowBackStopsIt() {
        val fixture = Fixture()
        val stop = fixture.wake(supportWake)
        fixture.wakes.setWindowSidecar(Sidecar("window"))
        stop.cancel()
        assertTrue(fixture.runs.single().stopped)
        assertEquals(listOf(SidecarWakeEnd.STOPPED), fixture.ends)
        assertEquals(listOf(true, false), fixture.windows)
    }

    @Test
    fun itsSidecarClosingUnderItEndsIt() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        val window = Sidecar("window")
        fixture.wakes.setWindowSidecar(window)
        // the app came to the foreground: the window's Sidecar closed
        fixture.wakes.setWindowSidecar(null)
        assertTrue(fixture.runs.single().stopped)
        assertEquals(listOf(SidecarWakeEnd.CLOSED), fixture.ends)
    }

    @Test
    fun theAppOpeningWhileTheWindowOpensRunsItThere() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        val app = Sidecar("app")
        fixture.wakes.setAppSidecar(app)
        assertEquals(app, fixture.runs.single().sidecar)
        assertEquals(false, fixture.runs.single().inWindow)
        fixture.answer(SidecarAnswer.Done("0"))
        // the window it asked for is let go
        assertEquals(listOf(true, false), fixture.windows)
        assertEquals(listOf(SidecarWakeEnd.RAN), fixture.ends)
    }

    @Test
    fun aSecondWakeOfTheClassDuringARunReadsOnceMoreAndBothEndTogether() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        // a second message before the window opens is the same read
        fixture.wake(supportWake)
        val window = Sidecar("window")
        fixture.wakes.setWindowSidecar(window)
        assertEquals(1, fixture.runs.size)
        assertEquals(listOf(true), fixture.windows)

        // a third while the read runs: one more read after it
        fixture.wake(mapOf("t" to "support", "v" to "1734000000999"))
        fixture.answer(SidecarAnswer.Done("1"))
        assertEquals(2, fixture.runs.size)
        assertEquals(window, fixture.runs.last().sidecar)
        assertTrue(fixture.ends.isEmpty())
        // a fourth during the last round the settings allow folds in, reading no more
        fixture.wake(supportWake)
        fixture.answer(SidecarAnswer.Done("0"))
        assertEquals(2, fixture.runs.size)
        assertEquals(List(4) { SidecarWakeEnd.RAN }, fixture.ends)
        assertEquals(listOf(true, false), fixture.windows)
    }

    @Test
    fun onlyAClosedGateEndsAWakeAtOnceSinceAColdStartHasNoSignInYet() {
        assertEquals(false, sidecarWakeMayRun(SidecarHostState.Off))
        // the process a wake starts has not got its device back yet
        assertEquals(true, sidecarWakeMayRun(SidecarHostState.NotSignedIn))
        assertEquals(true, sidecarWakeMayRun(SidecarHostState.Paused))
        assertEquals(true, sidecarWakeMayRun(SidecarHostState.Online))

        // so a wake then waits for its window, which opens once the device is back
        val fixture = Fixture()
        fixture.wakes.setHostRuns(sidecarWakeMayRun(SidecarHostState.NotSignedIn))
        fixture.wake(supportWake)
        assertEquals(listOf(true), fixture.windows)
        fixture.wakes.setWindowSidecar(Sidecar("window"))
        fixture.answer(SidecarAnswer.Done("0"))
        assertEquals(listOf(SidecarWakeEnd.RAN), fixture.ends)
    }

    @Test
    fun theSidecarGoingOffEndsTheRunningWake() {
        val fixture = Fixture()
        fixture.wake(supportWake)
        fixture.wakes.setHostRuns(false)
        assertEquals(listOf(SidecarWakeEnd.OFF), fixture.ends)
        assertEquals(listOf(true, false), fixture.windows)
    }
}
