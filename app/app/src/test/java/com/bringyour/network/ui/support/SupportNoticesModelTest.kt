package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Support tab's badge and the local notification of a reply, over a fake
 * controller: the count the sdk gives, read and kept; a notification only
 * while the conversation is off screen; and another person's replies never
 * shown to this one. Answers are held and posted work is run by the test.
 */
class SupportNoticesModelTest {

    private val events = mutableListOf<String>()
    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()

    private class FakeSidecar(val owner: String)

    private inner class FakeController(
        override val owner: String,
        val listener: SupportNoticesListener,
    ) : SupportNoticesController {
        val unreads = ArrayDeque<(Int?) -> Unit>()

        override fun unread(answer: (Int?) -> Unit) {
            events.add("$owner:unread")
            unreads.addLast(answer)
        }

        override fun close() {
            events.add("$owner:close")
        }
    }

    private val notifier = object : SupportNotifier {
        override fun show(notification: SupportNotification) {
            events.add("show:${notification.entry}:${if (notification.reply) "reply" else "update"}")
        }

        override fun withdrawAll() {
            events.add("withdraw")
        }
    }

    private val model = SupportNoticesModel<FakeSidecar>(
        openController = { sidecar, listener ->
            events.add("${sidecar.owner}:open")
            FakeController(sidecar.owner, listener).also { controllers.add(it) }
        },
        notifier = notifier,
        post = { posted.addLast(it) },
    )

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private val controller: FakeController get() = controllers.last()

    private fun answerUnread(count: Int?) {
        controller.unreads.removeFirst()(count)
        runPosted()
    }

    private fun notify(notification: SupportNotification) {
        controller.listener.onNotification(notification)
        runPosted()
    }

    private val reply = SupportNotification("100171", reply = true, unread = 2)

    private fun open(owner: String = "a") {
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        answerUnread(1)
        events.clear()
    }

    @Test
    fun theBadgeIsTheSdksCountReadWhereTheSidecarRuns() {
        model.setSidecar(FakeSidecar("a"))
        for (state in listOf(SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Starting, SidecarHostState.Locked)) {
            model.setHost(state)
        }
        assertEquals(listOf<String>(), events)
        assertEquals(0, model.unread.value)
        model.setHost(SidecarHostState.Online)
        assertEquals(listOf("a:open", "a:unread"), events)
        answerUnread(3)
        assertEquals(3, model.unread.value)
    }

    @Test
    fun anUpdateAndAReadOfTheConversationReadTheCountAgainOneAtATime() {
        open()
        controller.listener.onUpdate()
        runPosted()
        model.onRead()
        model.onRead()
        assertEquals(listOf("a:unread"), events)
        answerUnread(2)
        assertEquals(listOf("a:unread", "a:unread"), events)
        answerUnread(0)
        assertEquals(0, model.unread.value)
        assertEquals(listOf("a:unread", "a:unread"), events)
    }

    @Test
    fun aCountThatCouldNotBeReadKeepsTheOneBefore() {
        open()
        model.onRead()
        answerUnread(null)
        assertEquals(1, model.unread.value)
    }

    @Test
    fun aReplyIsNotifiedWhileTheConversationIsOffScreenWithItsCount() {
        open()
        notify(reply)
        assertEquals(listOf("show:100171:reply"), events)
        assertEquals(2, model.unread.value)
        notify(SupportNotification("100172", reply = false, unread = null))
        // a move is notified too, and a count not given is read
        assertEquals(listOf("show:100171:reply", "show:100172:update", "a:unread"), events)
    }

    @Test
    fun theConversationOnScreenNeedsNoNotificationAndWithdrawsThoseShown() {
        open()
        model.setShowing(true)
        assertEquals(listOf("withdraw"), events)
        notify(reply)
        assertEquals(listOf("withdraw"), events)
        assertEquals(2, model.unread.value)
        model.setShowing(false)
        notify(reply)
        assertEquals(listOf("withdraw", "show:100171:reply"), events)
    }

    @Test
    fun aBackgroundKeepsTheCountAndANotificationOfAClosedSidecarIsDropped() {
        open()
        val first = controller
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        assertEquals(listOf("a:close"), events)
        assertEquals(1, model.unread.value)
        first.listener.onNotification(reply)
        first.listener.onUpdate()
        runPosted()
        assertEquals(listOf("a:close"), events)
        // the same person's again
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("a"))
        assertEquals(listOf("a:close", "a:open", "a:unread"), events)
        assertEquals(1, model.unread.value)
    }

    @Test
    fun anotherPersonStartsFromNothingAndTheFirstsNotificationsGo() {
        open("a")
        model.setSidecar(null)
        model.setSidecar(FakeSidecar("b"))
        assertEquals(listOf("a:close", "b:open", "withdraw", "b:unread"), events)
        assertEquals(0, model.unread.value)
    }

    @Test
    fun aSignOutTakesTheCountAndTheNotifications() {
        open()
        model.setSidecar(null)
        model.setHost(SidecarHostState.NotSignedIn)
        assertEquals(listOf("a:close", "withdraw"), events)
        assertEquals(0, model.unread.value)
        // said once
        model.setHost(SidecarHostState.NotSignedIn)
        assertEquals(listOf("a:close", "withdraw"), events)
    }

    @Test
    fun aNotificationIsDroppedOnceTheMainScreenIsGone() {
        open()
        val last = controller
        model.close()
        last.listener.onNotification(reply)
        last.unreads.forEach { it(9) }
        runPosted()
        assertEquals(listOf("a:close"), events)
        assertEquals(1, model.unread.value)
        model.setSidecar(FakeSidecar("b"))
        assertTrue(events.none { it.startsWith("b:") })
    }
}
