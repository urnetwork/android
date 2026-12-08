package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drives the existing notice model with a read result and a separate local listener. */
class SupportWakeFixtureTest {
    private class Grant(val member: String)

    private class FakeWakeReader(val grant: Grant) {
        private var answer: ((SidecarAnswer.Done) -> Unit)? = null

        fun wake(answer: (SidecarAnswer.Done) -> Unit) {
            check(this.answer == null)
            this.answer = answer
        }

        fun complete(raisedCount: String) {
            val callback = checkNotNull(answer)
            answer = null
            callback(SidecarAnswer.Done(raisedCount))
        }
    }

    private class FakeLocalSupport(
        val grant: Grant,
        private val listener: SupportNoticesListener,
    ) : SupportNoticesController {
        override val owner: String get() = grant.member

        val unreadRequests = ArrayDeque<(Int?) -> Unit>()
        var closed = false
            private set

        override fun unread(answer: (Int?) -> Unit) {
            unreadRequests.addLast(answer)
        }

        override fun close() {
            closed = true
        }

        fun deliver(entry: String, kind: String, unread: Int? = null) {
            val unreadField = unread?.let { ""","unread":$it""" }.orEmpty()
            val json = """{"entry":"$entry","kind":"$kind"$unreadField}"""
            listener.onNotification(checkNotNull(SupportJson.notification(json)))
        }
    }

    private class WakeCallbacks(val wake: FakeWakeReader, val local: FakeLocalSupport) {
        var completion: SidecarAnswer.Done? = null
            private set

        init {
            check(wake.grant === local.grant)
            wake.wake { completion = it }
        }
    }

    private data class Notice(val number: String, val reply: Boolean)

    private class RecordingNotifier(private val postingEnabled: Boolean) : SupportNotifier {
        val notices = mutableMapOf<String, Notice>()
        var showCalls = 0
            private set
        var posts = 0
            private set

        override fun show(notification: SupportNotification) {
            showCalls += 1
            if (postingEnabled) {
                posts += 1
                notices[notification.entry] = Notice(
                    number = supportNumber(notification.entry),
                    reply = notification.reply,
                )
            }
        }

        override fun withdrawAll() {
            notices.clear()
        }
    }

    private class Fixture(postingEnabled: Boolean = true) {
        private val posted = ArrayDeque<() -> Unit>()
        private lateinit var local: FakeLocalSupport
        val notifier = RecordingNotifier(postingEnabled)
        val model = SupportNoticesModel<Grant>(
            openController = { grant, listener ->
                FakeLocalSupport(grant, listener).also { local = it }
            },
            notifier = notifier,
            post = { posted.addLast(it) },
        )

        val badge: String get() = supportBadgeText(model.unread.value, SupportScreenSettings.default())

        fun beginGrant(member: String = "fixture-member-a", initialUnread: Int = 0): WakeCallbacks {
            val grant = Grant(member)
            model.setHost(SidecarHostState.Online)
            model.setSidecar(grant)
            val callbacks = WakeCallbacks(wake = FakeWakeReader(grant), local = local)
            answerUnread(callbacks, initialUnread)
            return callbacks
        }

        fun endGrant() {
            model.setHost(SidecarHostState.Paused)
            model.setSidecar(null)
        }

        fun answerUnread(callbacks: WakeCallbacks, unread: Int?) {
            callbacks.local.unreadRequests.removeFirst()(unread)
            runPosted()
        }

        fun runPosted() {
            while (posted.isNotEmpty()) {
                posted.removeFirst()()
            }
        }
    }

    @Test
    fun aCompletedWakeWaitsForTheIndependentLocalReplyToShowAnItem() {
        val fixture = Fixture()
        val callbacks = fixture.beginGrant(initialUnread = 1)

        callbacks.wake.complete("7")
        assertEquals(SidecarAnswer.Done("7"), callbacks.completion)
        assertEquals("1", fixture.badge)
        assertEquals(0, fixture.notifier.showCalls)

        callbacks.local.deliver(entry = "800001", kind = "reply", unread = 3)
        fixture.runPosted()
        assertEquals(mapOf("800001" to Notice(number = "#800001", reply = true)), fixture.notifier.notices)
        assertEquals("3", fixture.badge)
    }

    @Test
    fun aLocalStatusCanShowBeforeTheWakeCompletesAndRefreshItsMissingUnreadCount() {
        val fixture = Fixture()
        val callbacks = fixture.beginGrant(initialUnread = 2)

        callbacks.local.deliver(entry = "800002", kind = "status")
        fixture.runPosted()
        assertNull(callbacks.completion)
        assertEquals(mapOf("800002" to Notice(number = "#800002", reply = false)), fixture.notifier.notices)
        assertEquals("2", fixture.badge)
        assertEquals(1, callbacks.local.unreadRequests.size)

        callbacks.wake.complete("8")
        assertEquals(SidecarAnswer.Done("8"), callbacks.completion)
        assertEquals(1, fixture.notifier.posts)
        assertEquals("2", fixture.badge)
        fixture.answerUnread(callbacks, 4)
        assertEquals("4", fixture.badge)
    }

    @Test
    fun completionWithoutALocalEventLeavesTheBadgeAndNoticesAlone() {
        for (count in listOf("0", "6")) {
            val fixture = Fixture()
            val callbacks = fixture.beginGrant()
            callbacks.wake.complete(count)
            fixture.runPosted()

            assertEquals(SidecarAnswer.Done(count), callbacks.completion)
            assertEquals("", fixture.badge)
            assertEquals(0, fixture.notifier.showCalls)
            assertTrue(callbacks.local.unreadRequests.isEmpty())
        }
    }

    @Test
    fun anEndedGrantDropsLocalCallbacksOnBothSidesOfItsEnd() {
        val fixture = Fixture()
        val old = fixture.beginGrant(initialUnread = 2)
        old.local.deliver(entry = "800003", kind = "reply", unread = 5)
        fixture.endGrant()

        old.local.deliver(entry = "800004", kind = "status", unread = 6)
        old.wake.complete("4")
        fixture.runPosted()
        assertTrue(old.local.closed)
        assertEquals("2", fixture.badge)
        assertEquals(0, fixture.notifier.showCalls)

        val current = fixture.beginGrant(initialUnread = 2)
        old.local.deliver(entry = "800005", kind = "reply", unread = 7)
        current.local.deliver(entry = "800006", kind = "status", unread = 3)
        fixture.runPosted()
        assertEquals(mapOf("800006" to Notice(number = "#800006", reply = false)), fixture.notifier.notices)
        assertEquals("3", fixture.badge)
    }

    @Test
    fun aNewMemberWithdrawsThePriorNoticeAndDropsThePriorCallbacks() {
        val fixture = Fixture()
        val old = fixture.beginGrant()
        old.local.deliver(entry = "800007", kind = "reply", unread = 5)
        fixture.runPosted()
        assertEquals(1, fixture.notifier.posts)

        old.local.deliver(entry = "800008", kind = "reply", unread = 6)
        val current = fixture.beginGrant(member = "fixture-member-b", initialUnread = 1)
        old.local.deliver(entry = "800009", kind = "status", unread = 7)
        old.wake.complete("4")
        fixture.runPosted()

        assertTrue(old.local.closed)
        assertTrue(fixture.notifier.notices.isEmpty())
        assertEquals(1, fixture.notifier.posts)
        assertEquals("1", fixture.badge)

        current.local.deliver(entry = "800010", kind = "reply", unread = 2)
        fixture.runPosted()
        assertEquals(mapOf("800010" to Notice(number = "#800010", reply = true)), fixture.notifier.notices)
        assertEquals("2", fixture.badge)
    }

    @Test
    fun aVisibleConversationOrDeniedPostingStillUpdatesTheBadge() {
        for (showing in listOf(true, false)) {
            val fixture = Fixture(postingEnabled = showing)
            val callbacks = fixture.beginGrant()
            fixture.model.setShowing(showing)
            callbacks.local.deliver(entry = "800011", kind = "reply", unread = 4)
            fixture.runPosted()

            assertEquals("4", fixture.badge)
            assertEquals(if (showing) 0 else 1, fixture.notifier.showCalls)
            assertEquals(0, fixture.notifier.posts)
            assertTrue(fixture.notifier.notices.isEmpty())
        }
    }
}
