package com.bringyour.network.ui.bot.leftopen

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.ui.bot.BOT_NOTICE_CHANNEL
import com.bringyour.network.ui.bot.systemNoticeOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The week's notice of open work as the system's notification: two counts, a tap that opens the list, and told only once it is shown. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LeftOpenNoticeTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)

    private fun shown(): List<Notification> = manager.activeNotifications.map { it.notification }

    private fun Notification.text(key: String) = extras.getCharSequence(key)?.toString()

    @Test
    fun oneNotificationSaysTheCounts() {
        assertTrue(postLeftOpenNotice(app, LeftOpenNotice("week 1", newCount = 3, waitingCount = 2), "owner"))
        val notification = shown().single()
        assertEquals("Weekly digest of what’s left open", notification.text(Notification.EXTRA_TITLE))
        assertEquals("3 new · 2 waiting for over a week", notification.text(Notification.EXTRA_TEXT))
        val opens = shadowOf(notification.contentIntent).savedIntent
        assertEquals(QuickConnectActivity::class.java.name, opens.component?.className)
        assertEquals(QuickConnectActivity.ROUTE_LEFT_OPEN, opens.getStringExtra(QuickConnectActivity.EXTRA_ROUTE))

        // the next week's takes its place, and a count of 0 is left out
        assertTrue(postLeftOpenNotice(app, LeftOpenNotice("week 2", newCount = 0, waitingCount = 1), "owner"))
        assertEquals("1 waiting for over a week", shown().single().text(Notification.EXTRA_TEXT))
    }

    // the Bot's own row tells it then
    @Test
    fun nothingIsToldWhereTheSystemDoesNotShowIt() {
        shadowOf(manager).setNotificationsEnabled(false)
        assertFalse(postLeftOpenNotice(app, LeftOpenNotice("week", newCount = 1, waitingCount = 0), "owner"))
        shadowOf(manager).setNotificationsEnabled(true)
        manager.createNotificationChannel(NotificationChannel(BOT_NOTICE_CHANNEL, "Programs", NotificationManager.IMPORTANCE_NONE))
        assertFalse(postLeftOpenNotice(app, LeftOpenNotice("week", newCount = 1, waitingCount = 0), "owner"))
        assertEquals(listOf<Notification>(), shown())
    }

    @Test
    fun itGoesAsAnotherMemberIsFollowed() {
        val owner = systemNoticeOwner(app, 7_505)
        owner.member("network", "a")
        assertTrue(postLeftOpenNotice(app, LeftOpenNotice("week", newCount = 1, waitingCount = 0), owner.id))
        owner.member("network", "a")
        assertEquals(1, shown().size)
        owner.member("network", "b")
        assertEquals(listOf<Notification>(), shown())
    }
}
