package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sessions go on after the person left only as the sdk says, with the notice up as long, and their end is told once. */
class SidecarWorkWindowTest {

    private val calls = mutableListOf<String>()
    private var starts = true
    private val window = SidecarWorkWindow(
        start = { calls.add("start ${it.count}"); starts },
        stop = { calls.add("stop") },
        showRunning = { calls.add("running ${it.count}") },
        showEnd = { calls.add("end ${it.stateId} ${it.reasonId}".trim()) },
        takeEndAway = { calls.add("away") },
        begin = { calls.add("begin") },
        refused = { calls.add("refused") },
    )
    private val waiting = SidecarWork(count = 1, mayGoOn = true)
    private val running = waiting.copy(stateId = "running")

    private fun called(): List<String> = calls.toList().also { calls.clear() }

    @Test
    fun withNothingAtWorkLeavingTheAppStartsNothing() {
        window.left(SidecarWork())
        window.left(SidecarWork(count = 1))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun aSessionGoesOnUntilItHasItsAnswer() {
        window.left(waiting)
        // the sdk tells its state while the service comes up
        window.follow(waiting)
        window.started()
        assertEquals(listOf("start 1", "begin"), called())
        window.follow(running)
        window.follow(running)
        window.follow(running.copy(count = 2))
        assertEquals(listOf("running 1", "running 2"), called())
        val done = SidecarWork("done", count = 1, notify = true)
        window.follow(done)
        window.follow(done)
        assertEquals(listOf("stop", "end done"), called())
        window.returned()
        assertEquals(listOf("away"), called())
    }

    @Test
    fun anEndThatThePersonChoseIsNoNews() {
        window.left(waiting)
        window.started()
        window.follow(running)
        called()
        window.follow(SidecarWork("paused", "stopped", count = 1))
        assertEquals(listOf("stop"), called())
    }

    @Test
    fun aPhoneThatIsLowSaysSoAsThePersonLeaves() {
        window.left(SidecarWork("paused", "battery", count = 1, notify = true))
        assertEquals(listOf("end paused battery"), called())
    }

    @Test
    fun androidMayGiveNoTime() {
        starts = false
        window.left(waiting)
        assertEquals(listOf("start 1", "refused"), called())
        starts = true
        window.left(waiting)
        window.failed()
        assertEquals(listOf("start 1", "refused"), called())
    }

    /** Android ends an app that stops such a service before it came to the front. */
    @Test
    fun aServiceOnItsWayUpIsStoppedOnlyOnceItIsUp() {
        window.left(waiting)
        window.returned()
        assertEquals(listOf("start 1", "away"), called())
        window.started()
        assertEquals(listOf("stop"), called())
        window.left(waiting)
        window.returned()
        window.left(waiting)
        window.started()
        assertEquals(listOf("start 1", "away", "begin"), called())
    }

    @Test
    fun theBatteryIsReadAsAndroidSaysIt() {
        assertEquals(SidecarPowerState(batteryPercent = 50, charging = true), SidecarPowerState().withBattery(level = 100, scale = 200, plugged = 2))
        assertEquals(SidecarPowerState(), SidecarPowerState().withBattery(level = -1, scale = 100, plugged = 0))
    }
}
