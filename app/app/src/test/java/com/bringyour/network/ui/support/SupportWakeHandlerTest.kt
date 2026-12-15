package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarPushSettings
import com.bringyour.network.sidecar.SidecarSchedule
import com.bringyour.network.sidecar.SidecarTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Support's wake over a fake of the sdk's Support(): the listener comes before
 * the wake, only what the listener delivers is shown, and the answer waits for
 * the notifications the read raised, or the settle, in either order.
 */
class SupportWakeHandlerTest {

    private class FakeSupport : SupportWakeSurface {
        val calls = mutableListOf<String>()
        var listener: ((SupportNotification) -> Unit)? = null
        var wakeAnswer: ((SidecarAnswer) -> Unit)? = null

        override fun listen(onNotification: (SupportNotification) -> Unit) {
            calls.add("listen")
            listener = onNotification
        }

        override fun wake(answer: (SidecarAnswer) -> Unit) {
            calls.add("wake")
            wakeAnswer = answer
        }

        override fun close() {
            calls.add("close")
        }

        // the sdk's notification JSON, as SdkSupportWakeSurface reads it
        fun deliver(json: String) = listener!!(SupportJson.notification(json)!!)
    }

    private class Notices : SupportNotifier {
        val shown = mutableListOf<SupportNotification>()

        override fun show(notification: SupportNotification) {
            shown.add(notification)
        }

        override fun withdrawAll() = Unit
    }

    private class Fixture {
        val settings = SidecarPushSettings.default()
        val support = FakeSupport()
        val notices = Notices()
        val posted = ArrayDeque<() -> Unit>()
        val settles = mutableListOf<Pair<Long, () -> Unit>>()
        var settleCancelled = false
        val schedule: SidecarSchedule = { delayMillis, block ->
            settles.add(delayMillis to block)
            SidecarTimer { settleCancelled = true }
        }
        val handler = SupportWakeHandler<String>(
            surfaceOf = { support },
            notifier = notices,
            schedule = schedule,
            post = { posted.addLast(it) },
            settings = settings,
        )
        var answer: SidecarAnswer? = null

        fun run(inWindow: Boolean): SidecarTimer = handler.run("sidecar", inWindow) { answer = it }

        fun runPosted() {
            while (posted.isNotEmpty()) posted.removeFirst()()
        }
    }

    // the core's SupportNotification (support_push_topic.go) with the sdk's unread beside it
    private val reply =
        """{"product":"urnetwork","entry":"800001","seq":7,"kind":"reply","status":"open","final":false,"unread":1}"""
    private val moved = """{"product":"urnetwork","entry":"800002","seq":8,"kind":"status","status":"fixed","final":true}"""

    @Test
    fun inAWindowItListensBeforeItWakesAndShowsWhatTheReadRaised() {
        val fixture = Fixture()
        fixture.run(inWindow = true)
        assertEquals(listOf("listen", "wake"), fixture.support.calls)

        fixture.support.deliver(reply)
        fixture.runPosted()
        fixture.support.wakeAnswer!!(SidecarAnswer.Done("1"))
        fixture.runPosted()
        assertEquals(listOf("800001"), fixture.notices.shown.map { it.entry })
        assertEquals(true, fixture.notices.shown.single().reply)
        assertEquals(SidecarAnswer.Done("1"), fixture.answer)
        assertEquals(listOf("listen", "wake", "close"), fixture.support.calls)
        assertTrue(fixture.settles.isEmpty())
    }

    @Test
    fun anAnswerBeforeItsNotificationsWaitsForThem() {
        val fixture = Fixture()
        fixture.run(inWindow = true)
        fixture.support.wakeAnswer!!(SidecarAnswer.Done("2"))
        fixture.runPosted()
        assertNull(fixture.answer)
        assertEquals(fixture.settings.wakeNoticeSettleMillis, fixture.settles.single().first)

        fixture.support.deliver(reply)
        fixture.runPosted()
        assertNull(fixture.answer)
        fixture.support.deliver(moved)
        fixture.runPosted()
        assertEquals(listOf("800001", "800002"), fixture.notices.shown.map { it.entry })
        assertEquals(SidecarAnswer.Done("2"), fixture.answer)
        assertTrue(fixture.settleCancelled)
        assertEquals("close", fixture.support.calls.last())
    }

    @Test
    fun theSettleEndsAWaitForNotificationsThatDoNotCome() {
        val fixture = Fixture()
        fixture.run(inWindow = true)
        fixture.support.wakeAnswer!!(SidecarAnswer.Done("1"))
        fixture.runPosted()
        fixture.settles.single().second()
        assertEquals(SidecarAnswer.Done("1"), fixture.answer)
        assertTrue(fixture.notices.shown.isEmpty())
        // one after the window's end is not shown here
        fixture.support.deliver(reply)
        fixture.runPosted()
        assertTrue(fixture.notices.shown.isEmpty())
    }

    @Test
    fun aCountThatIsNoCountIsNotTakenForDone() {
        val fixture = Fixture()
        fixture.run(inWindow = true)
        fixture.support.wakeAnswer!!(SidecarAnswer.Done("many"))
        fixture.runPosted()
        assertEquals(SidecarAnswer.Refused(SupportWakeHandler.CODE_MALFORMED_COUNT, ""), fixture.answer)
    }

    @Test
    fun aRefusalAnswersAtOnceWithStatesReason() {
        val fixture = Fixture()
        fixture.run(inWindow = true)
        fixture.support.wakeAnswer!!(SidecarAnswer.Refused(code = "support_off", message = "support is off"))
        fixture.runPosted()
        assertEquals(SidecarAnswer.Refused(code = "support_off", message = "support is off"), fixture.answer)
        assertEquals("close", fixture.support.calls.last())
    }

    @Test
    fun inTheForegroundOnlyTheWakeRunsSinceTheTabsNoticesListen() {
        val fixture = Fixture()
        fixture.run(inWindow = false)
        assertEquals(listOf("wake"), fixture.support.calls)
        fixture.support.wakeAnswer!!(SidecarAnswer.Done("3"))
        fixture.runPosted()
        assertEquals(SidecarAnswer.Done("3"), fixture.answer)
        assertTrue(fixture.notices.shown.isEmpty())
    }

    @Test
    fun aStopEndsTheListenerAndDropsTheAnswer() {
        val fixture = Fixture()
        val stop = fixture.run(inWindow = true)
        stop.cancel()
        assertEquals("close", fixture.support.calls.last())
        fixture.support.deliver(reply)
        fixture.support.wakeAnswer!!(SidecarAnswer.Done("1"))
        fixture.runPosted()
        assertNull(fixture.answer)
        assertTrue(fixture.notices.shown.isEmpty())
    }
}
