package com.bringyour.network.sidecar

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The notices of what waits as Android has them: their words, their channels, whose they are and what a tap opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, instrumentedPackages = ["go.", "com.bringyour.sdk."])
class SidecarNoticesTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val notices = SidecarNotices(app)

    private val approval = SidecarNotice("approval-1f", Sdk.SidecarWakeNoticeApproval, "01890a5d-ac96-774b-bcce-b302099a8057")
    private val answer = SidecarNotice("answer-3d", Sdk.SidecarWakeNoticeAnswer, "01890a5d-ac96-774b-bcce-b302099a8058")
    private val mail = SidecarNotice("mail-2e", Sdk.SidecarWakeNoticeMail, "202612/01890a5d-ac96-774b-bcce-b302099a8057")

    @Before
    fun allow() = shadowOf(manager).setNotificationsEnabled(true)

    @Test
    fun aNoticeSaysOnlyThatSomethingWaitsAndOpensIt() {
        for ((notice, text, route) in listOf(
            Triple(approval, "An approval waits for you", "approval:01890a5d-ac96-774b-bcce-b302099a8057"),
            Triple(answer, "Your request was answered", "answer:01890a5d-ac96-774b-bcce-b302099a8058"),
            Triple(mail, "New mail in Burner", "mail:202612/01890a5d-ac96-774b-bcce-b302099a8057"),
        )) {
            assertTrue(notices.show(notice, "alice"))
            val shown = manager.activeNotifications.single { it.tag == notice.key }.notification
            assertEquals(text, shown.extras.getString(Notification.EXTRA_TEXT))
            assertEquals(app.getString(R.string.app_name), shown.extras.getString(Notification.EXTRA_TITLE))
            // the same words on a locked phone
            assertEquals(Notification.VISIBILITY_PUBLIC, shown.visibility)
            // it has no button: a tap opens the app and decides nothing
            assertEquals(0, shown.actions.orEmpty().size)
            assertFalse(shown.extras.toString().contains(notice.targetId))
            val tap = shadowOf(shown.contentIntent).savedIntent
            assertEquals(QuickConnectActivity.ACTION_OPEN, tap.action)
            assertEquals(route, tap.getStringExtra(QuickConnectActivity.EXTRA_ROUTE))
        }
        // the same request again is the same notice
        assertTrue(notices.show(approval, "alice"))
        assertEquals(3, manager.activeNotifications.size)
    }

    @Test
    fun eachKindIsTurnedOffByItself() {
        assertEquals(SidecarNoticesAllowed(approvals = true, mail = true), notices.allowed())
        notices.createChannels()
        assertEquals(setOf("sidecar_approvals", "sidecar_mail"), manager.notificationChannels.map(NotificationChannel::getId).toSet())
        manager.deleteNotificationChannel("sidecar_mail")
        manager.createNotificationChannel(NotificationChannel("sidecar_mail", "New mail", NotificationManager.IMPORTANCE_NONE))
        assertEquals(SidecarNoticesAllowed(approvals = true, mail = false), notices.allowed())
        assertFalse(notices.show(mail, "alice"))
        assertTrue(notices.show(approval, "alice"))
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(SidecarNoticesAllowed(approvals = false, mail = false), notices.allowed())
        assertFalse(notices.show(approval, "alice"))
    }

    @Test
    fun aNoticeGoesByItsKeyOrWithItsPerson() {
        notices.show(approval, "alice")
        notices.show(mail, "alice")
        // not one of these
        manager.notify("program", 7_503, Notification.Builder(app, "sidecar_mail").setSmallIcon(R.drawable.ic_status).build())
        notices.takeAway(listOf(approval.key))
        assertEquals(setOf(mail.key, "program"), manager.activeNotifications.map { it.tag }.toSet())
        notices.withdraw { it == "alice" }
        assertEquals(2, manager.activeNotifications.size)
        notices.withdraw { it == "bob" }
        assertEquals(listOf("program"), manager.activeNotifications.map { it.tag })
    }
}
