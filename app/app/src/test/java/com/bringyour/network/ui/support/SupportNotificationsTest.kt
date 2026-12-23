package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The notification of a reply: shown only while the conversation is off the
 * screen, and never one person's to another.
 */
class SupportNotificationsTest {
    private val events = mutableListOf<String>()
    private val notifications = SupportNotifications(object : SupportNotifier {
        override fun show(notification: SupportNotification) {
            events.add("${notification.entry}:${if (notification.reply) "reply" else "update"}")
        }

        override fun withdrawAll() {
            events.add("withdraw")
        }
    }).apply {
        setHost(SidecarHostState.Online)
        setOwner("a")
    }

    private val reply = SupportNotification("100171", reply = true)

    @Test
    fun aReplyShowsWhileTheConversationIsOffTheScreen() {
        notifications.take(reply)
        notifications.take(SupportNotification("100172", reply = false))
        assertEquals(listOf("100171:reply", "100172:update"), events)
    }

    @Test
    fun aConversationOnTheScreenNeedsNone() {
        notifications.take(reply)
        notifications.setShowing(true)
        notifications.take(reply)
        assertEquals(listOf("100171:reply", "withdraw"), events)
        notifications.setShowing(false)
        notifications.take(reply)
        assertEquals(listOf("100171:reply", "withdraw", "100171:reply"), events)
    }

    @Test
    fun whatWasShownGoesWithThePersonItWasFor() {
        notifications.setOwner("a")
        notifications.setHost(SidecarHostState.Paused)
        assertEquals(listOf<String>(), events)
        notifications.setOwner("b")
        assertEquals(listOf("withdraw"), events)
        notifications.setHost(SidecarHostState.NotSignedIn)
        assertEquals(listOf("withdraw", "withdraw"), events)
        // nobody is open now, so there is nothing of theirs to take away
        notifications.setHost(SidecarHostState.Off)
        assertEquals(2, events.size)
    }

    @Test
    fun theSdksNotificationNamesAnItemOrIsNone() {
        assertEquals(
            reply,
            supportNotificationOf("""{"product":"urnetwork","entry":"100171","seq":2,"kind":"reply","status":"in_progress","final":false,"unread":1}"""),
        )
        assertEquals(
            SupportNotification("100171", reply = false),
            supportNotificationOf("""{"product":"urnetwork","entry":"100171","seq":4,"kind":"status","status":"fixed","fixed_in":"2026.11.30-100","final":true}"""),
        )
        for (entry in listOf("", "0", "12345", "012345", "1234567890123", "100171 is a reply", "#100171", "-100171", "abc")) {
            assertNull(entry, supportNotificationOf("""{"entry":"$entry","kind":"reply"}"""))
        }
        assertNull(supportNotificationOf("no"))
    }
}
