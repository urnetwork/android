package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the app does with a wake for an approval or a mail, as SidecarPushHost
 * wires it: what it tells the sdk's host, which notices it shows and takes
 * away, and what it counts as shown. What waits and who may see it are the
 * sdk's rules (sidecar_app_host_wake_test.go).
 */
class SidecarNoticeWakesTest {

    private class Ask(
        val classId: String, val version: String, val allowed: SidecarNoticesAllowed, val budgetMillis: Long,
        val ended: (SidecarWakeAnswer) -> Unit,
    ) {
        var stopped = false
    }

    // the sdk's host
    private class Core : SidecarWakeCore {
        val asks = mutableListOf<Ask>()
        var refused = emptySet<String>()
        val shown = mutableListOf<String>()

        override fun wake(
            classId: String, version: String, allowed: SidecarNoticesAllowed, budgetMillis: Long, ended: (SidecarWakeAnswer) -> Unit,
        ): SidecarTimer {
            val ask = Ask(classId, version, allowed, budgetMillis, ended)
            asks.add(ask)
            return SidecarTimer { ask.stopped = true }
        }

        override fun mayShowNotice(key: String) = key !in refused

        override fun noticeShown(key: String) {
            shown.add(key)
        }
    }

    // what the system shows, with whose each is
    private class Shade : SidecarNoticeShade {
        var allowed = noticesAllowed(approvals = true, mail = true)
        val standing = linkedMapOf<String, String>()

        override fun allowed() = allowed

        override fun show(notice: SidecarNotice, ownerId: String): Boolean {
            if (!allowed.approvals) return false
            standing[notice.key] = ownerId
            return true
        }

        override fun takeAway(keys: List<String>) = keys.forEach(standing::remove)

        override fun withdraw(keep: (ownerId: String) -> Boolean) {
            standing.values.removeAll { !keep(it) }
        }
    }

    private class App {
        val core = Core()
        val shade = Shade()
        val queue = ArrayDeque<() -> Unit>()
        val ends = mutableListOf<SidecarWakeEnd>()
        val wakes = SidecarNoticeWakes(core, shade, work = { queue.addLast(it) }, post = { queue.addLast(it) }, budgetMillis = 45_000)

        fun run() {
            while (queue.isNotEmpty()) queue.removeFirst()()
        }

        // the app as a push starts it: the stored sign-in, then the host's states
        fun starts() {
            wakes.host(SidecarHostState.Off, forgets = true)
            wakes.member(null)
            wakes.member(SidecarNoticeMember("network", "alice"))
            wakes.host(SidecarHostState.NotSignedIn, forgets = true)
            wakes.host(SidecarHostState.Paused, forgets = false)
            run()
        }

        fun wake(): SidecarTimer = wakes.wake(Sdk.SidecarWakeClassEvs, "7") { ends.add(it) }.also { run() }

        fun answers(answer: SidecarWakeAnswer) {
            core.asks.last().ended(answer)
            run()
        }
    }

    private fun approval(id: String) = SidecarNotice("approval-$id", Sdk.SidecarWakeNoticeApproval, "approval:$id")

    private fun read(vararg notices: SidecarNotice, ended: List<String> = emptyList()) =
        SidecarWakeAnswer(Sdk.SidecarWakeEndRead, notices.toList(), ended)

    @Test
    fun aClosedAppShowsWhatWaitsAndSaysSo() {
        val app = App()
        app.starts()
        app.shade.allowed = noticesAllowed(approvals = true, mail = false)
        app.wake()
        val ask = app.core.asks.single()
        assertEquals("evs", ask.classId)
        assertEquals("7", ask.version)
        // the host of an app that no screen started hears from the wake what it may show
        assertEquals(noticesAllowed(approvals = true, mail = false), ask.allowed)
        assertEquals(45_000L, ask.budgetMillis)
        // the phone may stop the app once the wake has ended, so that comes after the notices
        assertTrue(app.ends.isEmpty())
        app.answers(read(approval("one"), approval("two")))
        assertEquals(setOf("approval-one", "approval-two"), app.shade.standing.keys)
        assertEquals(listOf("approval-one", "approval-two"), app.core.shown)
        assertEquals(listOf(SidecarWakeEnd.RAN), app.ends)

        // one was answered on another device
        app.wake()
        app.answers(read(ended = listOf("approval-one")))
        assertEquals(setOf("approval-two"), app.shade.standing.keys)
        assertEquals(2, app.core.shown.size)
    }

    @Test
    fun aNoticeThatDoesNotStandIsNotCountedAsShown() {
        val refused = App()
        refused.starts()
        refused.wake()
        // the person signed out as the answer came
        refused.core.refused = setOf("approval-one")
        refused.answers(read(approval("one")))
        assertTrue(refused.shade.standing.isEmpty())
        assertTrue(refused.core.shown.isEmpty())

        val off = App()
        off.starts()
        off.shade.allowed = noticesAllowed(approvals = false, mail = false)
        off.wake()
        off.answers(read(approval("one")))
        assertTrue(off.core.shown.isEmpty())

        // nobody's, so nothing would take it away with them
        val nobody = App()
        nobody.wake()
        nobody.answers(read(approval("one")))
        assertTrue(nobody.shade.standing.isEmpty())
        assertTrue(nobody.core.shown.isEmpty())
    }

    @Test
    fun whatAWakeShowsAsTheAppOpensOrThePersonLeavesIsTakenAwayAfterIt() {
        val app = App()
        app.starts()
        app.wake()
        // the answer is being shown while the app opens
        app.core.asks.last().ended(read(approval("one")))
        app.wakes.clear()
        app.run()
        assertTrue(app.shade.standing.isEmpty())

        app.wake()
        app.answers(read(approval("two")))
        app.wakes.host(SidecarHostState.NotSignedIn, forgets = true)
        app.run()
        assertTrue(app.shade.standing.isEmpty())
        // whoever the host doesn't know is shown nothing
        app.wake()
        app.answers(read(approval("three")))
        assertTrue(app.shade.standing.isEmpty())
    }

    @Test
    fun aWakeUnderWayAsThePersonSignsOutShowsNothing() {
        val app = App()
        app.starts()
        app.wake()
        app.answers(read(approval("one")))
        app.wake()
        // the host still has the account, and would let it show
        app.wakes.leave()
        app.answers(read(approval("two")))
        assertTrue(app.shade.standing.isEmpty())
        assertEquals(listOf("approval-one"), app.core.shown)

        // the same person signs in again
        app.wakes.member(null)
        app.starts()
        app.wake()
        app.answers(read(approval("three")))
        assertEquals(setOf("approval-three"), app.shade.standing.keys)
    }

    @Test
    fun aNoticeStaysOverTheStartsOfTheAppAndGoesForAnotherPerson() {
        val app = App()
        app.starts()
        app.wake()
        app.answers(read(approval("one")))
        val next = App()
        next.shade.standing.putAll(app.shade.standing)
        next.starts()
        assertEquals(setOf("approval-one"), next.shade.standing.keys)
        next.wakes.member(SidecarNoticeMember("network", "bob"))
        next.run()
        assertTrue(next.shade.standing.isEmpty())
    }

    @Test
    fun thePersonIsKnownAgainOnceTheHostIs() {
        val app = App()
        app.starts()
        // the host couldn't say whose the sidecar is, and then could
        app.wakes.host(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN), forgets = true)
        app.wakes.host(SidecarHostState.Paused, forgets = false)
        app.run()
        app.wake()
        app.answers(read(approval("one")))
        assertEquals(setOf("approval-one"), app.shade.standing.keys)
    }

    @Test
    fun thePhoneTakingItsTimeBackStopsTheWake() {
        val app = App()
        app.starts()
        val early = app.wakes.wake(Sdk.SidecarWakeClassEvs, "7") { app.ends.add(it) }
        early.cancel()
        app.run()
        assertTrue(app.core.asks.isEmpty())
        assertEquals(listOf(SidecarWakeEnd.STOPPED), app.ends)

        app.wake().cancel()
        assertTrue(app.core.asks.single().stopped)
        app.answers(SidecarWakeAnswer(Sdk.SidecarWakeEndStopped))
        assertEquals(listOf(SidecarWakeEnd.STOPPED, SidecarWakeEnd.STOPPED), app.ends)
    }

    @Test
    fun eachClassAndEachEndHasItsName() {
        assertEquals(
            mapOf(WakeClass.MAIL to "mail", WakeClass.TEAM to "team", WakeClass.EVS to "evs", WakeClass.CORE to "core", WakeClass.SUPPORT to null),
            WakeClass.entries.associateWith(::sidecarWakeClassId),
        )
        assertEquals(
            mapOf(
                "read" to SidecarWakeEnd.RAN, "front" to SidecarWakeEnd.RAN, "late" to SidecarWakeEnd.TIMED_OUT, "locked" to SidecarWakeEnd.LOCKED,
                "nobody" to SidecarWakeEnd.OFF, "stopped" to SidecarWakeEnd.STOPPED, "unknown" to SidecarWakeEnd.NOT_BUILT,
            ),
            listOf("read", "front", "late", "locked", "nobody", "stopped", "unknown").associateWith(::sidecarWakeEndOf),
        )
    }

    @Test
    fun anAppThatNoPushWakesLooksEachHourWhereItMayShowSomething() {
        val nothing = noticesAllowed()
        val mail = noticesAllowed(mail = true)
        val none = SidecarPushStatus.ForegroundOnly(NoSidecarPushTokens.REASON_NO_PUSH_SERVICE)
        for (one in listOf(mail, noticesAllowed(approvals = true), nothing.copy(finishes = true), nothing.copy(security = true))) {
            assertEquals(one.toString(), Sdk.SidecarAppLookUnpushedMillis, sidecarLookMillis(none, one))
        }
        assertEquals(Sdk.SidecarAppLookPushedMillis, sidecarLookMillis(none, nothing))
        assertEquals(Sdk.SidecarAppLookPushedMillis, sidecarLookMillis(SidecarPushStatus.Registered, mail))
    }
}

private fun noticesAllowed(approvals: Boolean = false, mail: Boolean = false) =
    SidecarNoticesAllowed(approvals, mail, finishes = false, security = false)
