package com.bringyour.network.ui.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A quick connect surface (the Quick Settings tile, a launcher shortcut, the
 * widget button) shows connecting from the tap while the sdk's start gate
 * reads a fresh balance, as the connect screen does (owner report
 * 2026-10-16). The decision is the sdk's (connect_start_gate.go, tested
 * there); this is the app's side of it. The gate here holds a start until the
 * test answers, as the sdk does until its read is back, ends the one waiting
 * when a newer start or a cancel comes, as the sdk does, and answers on the
 * same thread. Each re-render of the surfaces records what they show. Nothing
 * waits on time.
 */
class StartConnectTest {

    /** The sdk's start gate, holding a start until [decide]. */
    private class HeldGate : StartGate {
        var checks = 0
        private var pending: ((String) -> Unit)? = null

        override fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String {
            // a newer start ends the one waiting
            end()
            checks += 1
            pending = onAnswer
            return StartGateValues.WAITING
        }

        override fun cancelStartWait() {
            end()
        }

        fun decide(blocked: Boolean) {
            val onAnswer = pending
            pending = null
            onAnswer?.invoke(if (blocked) StartGateValues.BLOCKED else StartGateValues.ADMITTED)
        }

        private fun end() {
            val onAnswer = pending
            pending = null
            onAnswer?.invoke(StartGateValues.ENDED)
        }
    }

    /** The sdk's start gate with a fresh balance: it answers at once. */
    private class AtOnceGate(private val admission: String) : StartGate {
        var checks = 0

        override fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String {
            checks += 1
            return admission
        }

        override fun cancelStartWait() {}
    }

    /**
     * The surfaces and the device behind them: what each re-render showed,
     * each request the quick connect step made (connect, refused), and each
     * result a surface got.
     */
    private class Surfaces(gate: StartGate) {
        var connectEnabled = false
        val rendered = mutableListOf<QuickConnectShown>()
        val applied = mutableListOf<Pair<Boolean, Boolean>>()
        val shownWhenApplied = mutableListOf<QuickConnectShown>()
        val results = mutableListOf<String>()

        val quick = StartConnect(gate = { gate }, postMain = { it() }) { rendered.add(shown()) }

        fun shown(): QuickConnectShown = quickConnectShown(connectEnabled, quick.waiting)

        /** A tap: `connect` is what the surface asks for. */
        fun tap(connect: Boolean) {
            quick.request(
                connectEnabled = connectEnabled,
                connect = connect,
                gesture = StartGateValues.GESTURE_TRAY,
                apply = { blocked ->
                    applied.add(Pair(connect, blocked))
                    shownWhenApplied.add(shown())
                    when {
                        connect && blocked -> "upgrade"
                        else -> {
                            connectEnabled = connect
                            "applied"
                        }
                    }
                },
                ended = { "ended" },
                onResult = { results.add(it) },
            )
        }

        /** The tile and the widget button toggle what they show. */
        fun toggle() = tap(connect = shown() == QuickConnectShown.OFF)
    }

    @Test
    fun startWaitingOnItsBalanceShowsConnectingAtOnce() {
        // the reported wait: up to five seconds of the disconnected tile
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        assertEquals(QuickConnectShown.OFF, surfaces.shown())

        surfaces.toggle()
        assertEquals(1, gate.checks)
        assertEquals(listOf(QuickConnectShown.CONNECTING), surfaces.rendered)
        assertEquals(QuickConnectShown.CONNECTING, surfaces.shown())
        // nothing is asked of the sdk's device, and the surface has no result,
        // until the gate answers
        assertEquals(emptyList<Pair<Boolean, Boolean>>(), surfaces.applied)
        assertEquals(emptyList<String>(), surfaces.results)
    }

    @Test
    fun refusedStartShowsOffBeforeTheUpgradeScreen() {
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        surfaces.toggle()

        gate.decide(blocked = true)
        // a refused start still refuses: the step opens the upgrade screen,
        // after the surfaces went back to off
        assertEquals(listOf(Pair(true, true)), surfaces.applied)
        assertEquals(listOf(QuickConnectShown.OFF), surfaces.shownWhenApplied)
        assertEquals(QuickConnectShown.OFF, surfaces.rendered.last())
        assertEquals(listOf("upgrade"), surfaces.results)
        assertFalse(surfaces.connectEnabled)
    }

    @Test
    fun admittedStartConnects() {
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        surfaces.toggle()

        gate.decide(blocked = false)
        assertEquals(listOf(Pair(true, false)), surfaces.applied)
        assertEquals(listOf("applied"), surfaces.results)
        assertTrue(surfaces.connectEnabled)
        assertEquals(QuickConnectShown.ON, surfaces.rendered.last())
    }

    @Test
    fun toggleWhileTheStartWaitsEndsIt() {
        // the tile shows connecting, so a second tap is the user's disconnect:
        // it ends the start, and the gate's later answer never connects
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        surfaces.toggle()
        assertEquals(QuickConnectShown.CONNECTING, surfaces.shown())

        surfaces.toggle()
        assertEquals(QuickConnectShown.OFF, surfaces.shown())
        assertEquals(QuickConnectShown.OFF, surfaces.rendered.last())
        // the ended start is answered first, then the disconnect
        assertEquals(listOf("ended", "applied"), surfaces.results)

        gate.decide(blocked = false)
        assertEquals(listOf(Pair(false, false)), surfaces.applied)
        assertEquals(listOf("ended", "applied"), surfaces.results)
        assertFalse(surfaces.connectEnabled)
    }

    @Test
    fun endedStartAnswersTheSurfaceThatWaits() {
        // the widget button's trampoline waits on its start; a tap on the
        // connecting tile ends it. The trampoline is answered at once, so it
        // finishes instead of staying on screen over the launcher
        val gate = HeldGate()
        val trampolineResults = mutableListOf<String>()
        val tileResults = mutableListOf<String>()
        val quick = StartConnect(gate = { gate }, postMain = { it() }) {}
        quick.request(
            connectEnabled = false,
            connect = true,
            gesture = StartGateValues.GESTURE_TRAY,
            apply = { "applied" },
            ended = { "ended" },
            onResult = { trampolineResults.add(it) },
        )
        assertEquals(emptyList<String>(), trampolineResults)

        quick.request(
            connectEnabled = false,
            connect = false,
            gesture = StartGateValues.GESTURE_TRAY,
            apply = { "applied" },
            ended = { "ended" },
            onResult = { tileResults.add(it) },
        )
        assertEquals(listOf("ended"), trampolineResults)
        assertEquals(listOf("applied"), tileResults)

        // the gate's later decision answers no one again
        gate.decide(blocked = false)
        assertEquals(listOf("ended"), trampolineResults)
        assertEquals(listOf("applied"), tileResults)
    }

    @Test
    fun cancelEndsTheWaitAndAnswersIt() {
        // a sign out while a start waits: it never connects, the surfaces show
        // off, and its surface is answered
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        surfaces.quick.cancel()
        assertEquals(emptyList<String>(), surfaces.results)

        surfaces.toggle()
        surfaces.quick.cancel()
        assertEquals(QuickConnectShown.OFF, surfaces.rendered.last())
        assertEquals(listOf("ended"), surfaces.results)

        gate.decide(blocked = false)
        assertEquals(emptyList<Pair<Boolean, Boolean>>(), surfaces.applied)
        assertEquals(listOf("ended"), surfaces.results)
        assertFalse(surfaces.connectEnabled)
    }

    @Test
    fun aNewerConnectEndsTheOneWaiting() {
        // a second Connect shortcut while the first waits: the sdk ends the
        // first, whose trampoline finishes at once, and answers the second
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        surfaces.tap(connect = true)
        surfaces.tap(connect = true)
        assertEquals(2, gate.checks)
        assertEquals(listOf("ended"), surfaces.results)
        assertEquals(QuickConnectShown.CONNECTING, surfaces.shown())

        gate.decide(blocked = false)
        assertEquals(listOf(Pair(true, false)), surfaces.applied)
        assertEquals(listOf("ended", "applied"), surfaces.results)
    }

    @Test
    fun connectionAlreadyRequestedNeverWaitsOnTheGate() {
        val gate = HeldGate()
        val surfaces = Surfaces(gate)
        surfaces.connectEnabled = true

        surfaces.tap(connect = true)
        assertEquals(0, gate.checks)
        assertEquals(listOf(Pair(true, false)), surfaces.applied)
        assertEquals(listOf("applied"), surfaces.results)
        assertEquals(emptyList<QuickConnectShown>(), surfaces.rendered)
    }

    @Test
    fun aNewConnectWhileConnectedAsksTheGate() {
        // another location while connected is a new connect (owner,
        // 2026-12-08): out of balance the gate refuses it, and the connection
        // stays as it is
        val gate = AtOnceGate(StartGateValues.BLOCKED)
        val quick = StartConnect(gate = { gate }, postMain = { it() }) {}
        val results = mutableListOf<String>()
        quick.request(
            connectEnabled = true,
            connect = true,
            gesture = StartGateValues.GESTURE_LOCATION,
            apply = { blocked -> if (blocked) "upgrade" else "switched" },
            ended = { "ended" },
            onResult = { results.add(it) },
            newConnect = true,
        )
        assertEquals(1, gate.checks)
        assertEquals(listOf("upgrade"), results)
    }

    @Test
    fun decisionWithoutARead() {
        // a fresh balance or a known plan answers at once: no connecting state
        val rendered = mutableListOf<QuickConnectShown>()
        var connectEnabled = false
        val gate = AtOnceGate(StartGateValues.ADMITTED)
        lateinit var quick: StartConnect
        quick = StartConnect(gate = { gate }, postMain = { it() }) {
            rendered.add(quickConnectShown(connectEnabled, quick.waiting))
        }
        val results = mutableListOf<String>()
        quick.request(
            connectEnabled = false,
            connect = true,
            gesture = StartGateValues.GESTURE_TRAY,
            apply = { blocked ->
                assertFalse(blocked)
                connectEnabled = true
                "applied"
            },
            ended = { "ended" },
            onResult = { results.add(it) },
        )
        assertEquals(listOf("applied"), results)
        assertFalse(rendered.contains(QuickConnectShown.CONNECTING))
        assertFalse(quick.waiting)
    }

    @Test
    fun surfacesShowOnConnectingOrOff() {
        assertEquals(QuickConnectShown.OFF, quickConnectShown(connectEnabled = false, startWaiting = false))
        assertEquals(QuickConnectShown.CONNECTING, quickConnectShown(connectEnabled = false, startWaiting = true))
        assertEquals(QuickConnectShown.ON, quickConnectShown(connectEnabled = true, startWaiting = false))
        assertEquals(QuickConnectShown.ON, quickConnectShown(connectEnabled = true, startWaiting = true))
    }
}
