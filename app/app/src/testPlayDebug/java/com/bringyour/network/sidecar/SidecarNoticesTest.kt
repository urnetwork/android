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

    private val approval = SidecarNotice("approval-1f", Sdk.SidecarWakeNoticeApproval, "approval:01890a5d-ac96-774b-bcce-b302099a8057")
    private val answer = SidecarNotice("answer-3d", Sdk.SidecarWakeNoticeAnswer, "answer:01890a5d-ac96-774b-bcce-b302099a8058")
    private val mail = SidecarNotice("mail-2e", Sdk.SidecarWakeNoticeMail, "mail:202612/01890a5d-ac96-774b-bcce-b302099a8057")

    @Before
    fun allow() = shadowOf(manager).setNotificationsEnabled(true)

    @Test
    fun aNoticeSaysOnlyThatSomethingWaitsAndOpensIt() {
        for ((notice, text) in listOf(
            approval to "An approval waits for you", answer to "Your request was answered", mail to "New mail in Burner",
        )) {
            assertTrue(notices.show(notice, "alice"))
            val shown = manager.activeNotifications.single { it.tag == notice.key }.notification
            assertEquals(text, shown.extras.getString(Notification.EXTRA_TEXT))
            assertEquals(app.getString(R.string.app_name), shown.extras.getString(Notification.EXTRA_TITLE))
            // the same words on a locked phone
            assertEquals(Notification.VISIBILITY_PUBLIC, shown.visibility)
            // it has no button: a tap opens the app and decides nothing
            assertEquals(0, shown.actions.orEmpty().size)
            assertFalse(shown.extras.toString().contains(notice.link))
            val tap = shadowOf(shown.contentIntent).savedIntent
            assertEquals(QuickConnectActivity.ACTION_OPEN, tap.action)
            // where it leads is the sdk's to say
            assertEquals(notice.link, tap.getStringExtra(QuickConnectActivity.EXTRA_ROUTE))
        }
        // the same request again is the same notice
        assertTrue(notices.show(approval, "alice"))
        assertEquals(3, manager.activeNotifications.size)
    }

    @Test
    fun eachKindIsTurnedOffByItself() {
        val all = SidecarNoticesAllowed(approvals = true, mail = true, finishes = true, security = true)
        assertEquals(all, notices.allowed())
        notices.createChannels()
        assertEquals(
            mapOf(
                "sidecar_approvals" to NotificationManager.IMPORTANCE_DEFAULT, "sidecar_mail" to NotificationManager.IMPORTANCE_DEFAULT,
                "sidecar_finishes" to NotificationManager.IMPORTANCE_DEFAULT, "sidecar_security" to NotificationManager.IMPORTANCE_HIGH,
            ),
            manager.notificationChannels.associate { it.id to it.importance },
        )
        manager.deleteNotificationChannel("sidecar_mail")
        manager.createNotificationChannel(NotificationChannel("sidecar_mail", "New mail", NotificationManager.IMPORTANCE_NONE))
        assertEquals(all.copy(mail = false), notices.allowed())
        assertFalse(notices.show(mail, "alice"))
        assertTrue(notices.show(approval, "alice"))
        // an alarm goes by a channel of its own
        manager.deleteNotificationChannel("sidecar_security")
        manager.createNotificationChannel(NotificationChannel("sidecar_security", "Security", NotificationManager.IMPORTANCE_NONE))
        assertFalse(notices.show(SidecarNotice("security-1", Sdk.SidecarWakeNoticeSecurity, "approvals"), "alice"))
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(SidecarNoticesAllowed(approvals = false, mail = false, finishes = false, security = false), notices.allowed())
        assertFalse(notices.show(approval, "alice"))
    }

    private fun shown(notice: SidecarNotice): Notification {
        assertTrue(notice.toString(), notices.show(notice, "alice"))
        return manager.activeNotifications.single { it.tag == notice.key }.notification
    }

    private fun text(shown: Notification) = shown.extras.getString(Notification.EXTRA_TEXT)
    private fun link(shown: Notification) = shadowOf(shown.contentIntent).savedIntent.getStringExtra(QuickConnectActivity.EXTRA_ROUTE)

    @Test
    fun whatHasFinishedSaysHow() {
        val finish = SidecarNotice("finish", Sdk.SidecarWakeNoticeFinish, "program:01890a5d-ac96-774b-bcce-b302099a8057")
        for ((reason, words) in mapOf(
            Sdk.SidecarWakeReasonGoalDone to R.string.sidecar_notice_finish_done,
            Sdk.SidecarWakeReasonStopped to R.string.sidecar_notice_finish_stopped,
            Sdk.SidecarWakeReasonFailed to R.string.sidecar_notice_finish_failed,
            Sdk.SidecarWakeReasonScheduleFailed to R.string.programs_schedule_notice_failed,
            Sdk.SidecarWakeReasonSchedulePaused to R.string.programs_schedule_notice_paused,
            Sdk.SidecarWakeReasonAnswered to R.string.sidecar_notice_finish_answered,
        )) {
            val done = shown(finish.copy(key = "finish-$reason", reasonId = reason))
            assertEquals(reason, app.getString(words), text(done))
            assertEquals(finish.link, link(done))
            assertEquals("sidecar_finishes", done.channelId)
        }
        // nothing is said of a kind or an end that this build has no words for
        assertFalse(notices.show(finish.copy(key = "a", reasonId = "later"), "alice"))
        assertFalse(notices.show(finish.copy(key = "b", kindId = "later"), "alice"))
    }

    @Test
    fun aNoticeOfManySaysHowManyAndOpensTheirList() {
        for ((kind, words, list) in listOf(
            Triple(Sdk.SidecarWakeNoticeApproval, R.plurals.sidecar_notice_approval_many, "approvals"),
            Triple(Sdk.SidecarWakeNoticeHeld, R.plurals.sidecar_notice_held_many, "approvals"),
            Triple(Sdk.SidecarWakeNoticeAnswer, R.plurals.sidecar_notice_approval_many, "approvals"),
            Triple(Sdk.SidecarWakeNoticeSecurity, R.plurals.sidecar_notice_security_many, "approvals"),
            Triple(Sdk.SidecarWakeNoticeFinish, R.plurals.sidecar_notice_finish_many, "open_bot"),
            Triple(Sdk.SidecarWakeNoticeMail, R.plurals.sidecar_notice_mail_many, "inbox"),
        )) {
            val many = shown(SidecarNotice("many-$kind", kind, list, count = 4))
            assertEquals(kind, app.resources.getQuantityString(words, 4, 4), text(many))
            assertEquals(kind, list, link(many))
        }
    }

    @Test
    fun aHeldMailGoesByTheApprovalsAndAnAlarmByAChannelOfItsOwn() {
        val held = shown(SidecarNotice("held-1", Sdk.SidecarWakeNoticeHeld, "approval:01890a5d-ac96-774b-bcce-b302099a8057"))
        assertEquals(app.getString(R.string.sidecar_notice_held), text(held))
        assertEquals("sidecar_approvals", held.channelId)
        val alarm = shown(SidecarNotice("security-1", Sdk.SidecarWakeNoticeSecurity, "approvals"))
        assertEquals(app.getString(R.string.sidecar_notice_security), text(alarm))
        assertEquals("sidecar_security", alarm.channelId)
        // neither has a button that decides anything
        for (notice in listOf(held, alarm)) assertEquals(0, notice.actions.orEmpty().size)
    }

    // it is on the lock screen too, so neither the name nor who claims it is in it
    @Test
    fun newsAboutTheNetworksNameSaysOnlyThatThereIsSome() {
        val news = shown(SidecarNotice("name-1", Sdk.SidecarWakeNoticeNetworkName, "network_name"))
        assertEquals(app.getString(R.string.name_notify), text(news))
        assertEquals("network_name", link(news))
        assertEquals("sidecar_security", news.channelId)
        assertEquals(0, news.actions.orEmpty().size)
    }

    @Test
    fun aQuietNoticeMakesNoSound() {
        val loud = shown(approval)
        val quiet = shown(approval.copy(key = "approval-2f", quiet = true))
        // the group that androidx gives a silent one, whose summary alone would sound
        assertEquals(null, loud.group)
        assertEquals("silent", quiet.group)
        assertEquals(Notification.GROUP_ALERT_SUMMARY, quiet.groupAlertBehavior)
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
