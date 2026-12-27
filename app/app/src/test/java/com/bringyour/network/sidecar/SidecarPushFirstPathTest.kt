package com.bringyour.network.sidecar

import com.bringyour.network.ui.support.SupportNotification
import com.bringyour.network.ui.support.SupportNotifier
import com.bringyour.network.ui.support.SupportWakeHandler
import com.bringyour.network.ui.support.SupportWakeSurface
import com.bringyour.network.ui.support.supportNotificationOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-ui-push's first path (ANDROID-UI.md L26; §18.7's wake pushes; owner
 * decision 783), the app's whole route as SidecarPushHost wires it, over the
 * real registration, router and Support handler, with the sdk faked at its
 * two seams: the host's flows, and a Sidecar's own shapes (SetPushToken's
 * result, Support().Wake's count as decimal text, the core's
 * SupportNotification JSON). A launch posts the play flavor's token through
 * the app's Sidecar; in the background a vendor data message of class support
 * asks the host for a window, wakes Support in the Sidecar that window gets,
 * shows the reply its read raised as the app's own notification over the
 * item's number, and lets the window go. Which Sidecar serves a window is the
 * sdk's (sidecar_app_host_test.go). The vendor's side, Firebase Messaging's
 * service and token, is the play flavor's alone and needs the owner's
 * Firebase project (testPlay's SidecarFirebasePushTest drives it without
 * Firebase running): its source and its data message are the fixture's here.
 */
class SidecarPushFirstPathTest {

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
    }

    private data class PushPost(val platform: String, val token: String)

    // the sdk's Sidecar as the push host uses it: the push token's target, and Support()
    private class FakeSidecar : SidecarPushTarget {
        val support = FakeSupport()
        val pushPosts = mutableListOf<PushPost>()
        val pushAnswers = ArrayDeque<(SidecarAnswer) -> Unit>()

        override fun setPushToken(platform: String, token: String, answer: (SidecarAnswer) -> Unit) {
            pushPosts.add(PushPost(platform, token))
            pushAnswers.addLast(answer)
        }
    }

    // the play flavor's source with the owner's Firebase project in the build: one registration token
    private class PlayTokens(private val token: String) : SidecarPushTokenSource {
        override val platform = "fcm"

        override fun token(answer: (SidecarPushToken) -> Unit) = answer(SidecarPushToken.Token(token))

        override fun watch(changed: () -> Unit): () -> Unit = {}
    }

    private class Notices : SupportNotifier {
        val shown = mutableListOf<SupportNotification>()

        override fun show(notification: SupportNotification) {
            shown.add(notification)
        }

        override fun withdrawAll() = Unit
    }

    private class App {
        val settings = SidecarPushSettings.default()
        val posted = ArrayDeque<() -> Unit>()
        val post: (() -> Unit) -> Unit = { posted.addLast(it) }
        val timers = mutableListOf<Pair<Long, () -> Unit>>()
        val schedule: SidecarSchedule = { delayMillis, block ->
            val entry = delayMillis to block
            timers.add(entry)
            SidecarTimer { timers.remove(entry) }
        }
        val notices = Notices()
        val ends = mutableListOf<SidecarWakeEnd>()

        // the window asked of the host, open or let go
        val windows = mutableListOf<Boolean>()

        val registration = SidecarPushRegistration(source = PlayTokens(TOKEN), post = post)

        val wakes = SidecarWakes<FakeSidecar>(
            handlers = mapOf(
                WakeClass.SUPPORT to SupportWakeHandler<FakeSidecar>(
                    surfaceOf = { it.support },
                    notifier = notices,
                    schedule = schedule,
                    post = post,
                    settings = settings,
                ),
            ),
            setWindow = { open -> windows.add(open) },
            schedule = schedule,
            post = post,
            settings = settings,
        )

        // SidecarPushHost's collectors of the host's flows
        fun follow(state: SidecarHostState, open: FakeSidecar?, front: FakeSidecar?, wake: FakeSidecar?) {
            registration.setTarget(open)
            registration.setRuns(sidecarSurfaceRuns(state))
            wakes.setHostRuns(sidecarWakeMayRun(state))
            wakes.setAppSidecar(front)
            wakes.setWindowSidecar(wake)
        }

        fun runPosted() {
            while (posted.isNotEmpty()) {
                posted.removeFirst()()
            }
        }

        companion object {
            const val TOKEN = "fixture-fcm-registration-token"
        }
    }

    @Test
    fun aLaunchPostsTheTokenAndASupportWakeInTheBackgroundShowsTheReplyItsReadRaised() {
        val app = App()

        // the launch: the app's Sidecar is online and takes the token
        val sidecar = FakeSidecar()
        app.follow(SidecarHostState.Online, open = sidecar, front = sidecar, wake = null)
        app.runPosted()
        assertEquals(listOf(PushPost("fcm", App.TOKEN)), sidecar.pushPosts)
        sidecar.pushAnswers.removeFirst()(SidecarAnswer.Done(""))
        app.runPosted()
        assertEquals(SidecarPushStatus.Registered, app.registration.status)

        // the person leaves the app: its Sidecar stays open, paused, and is no one's to wake
        app.follow(SidecarHostState.Paused, open = sidecar, front = null, wake = null)
        app.runPosted()

        // FCM's data message, §18.7's {"t":"support","v":...}, from the play flavor's messaging service
        app.wakes.wake(mapOf("t" to "support", "v" to "1734000000123")) { app.ends.add(it) }
        app.runPosted()
        assertEquals(listOf(true), app.windows)
        assertTrue(sidecar.support.calls.isEmpty())

        // the host lets the paused one run for the window
        app.follow(SidecarHostState.Paused, open = sidecar, front = null, wake = sidecar)
        app.runPosted()
        assertEquals(listOf("listen", "wake"), sidecar.support.calls)
        // it has its token already
        assertEquals(1, sidecar.pushPosts.size)

        // the sdk: the read raised one notification, delivered on the listener's goroutine after the wake's answer
        sidecar.support.wakeAnswer!!(SidecarAnswer.Done("1"))
        app.runPosted()
        assertTrue(app.notices.shown.isEmpty())
        val notification = supportNotificationOf(
            """{"product":"urnetwork","entry":"800001","seq":7,"kind":"reply","status":"open","final":false,"unread":1}""",
        )!!
        sidecar.support.listener!!(notification)
        app.runPosted()

        assertEquals(listOf(SupportNotification(entry = "800001", reply = true)), app.notices.shown)
        assertEquals(listOf(SidecarWakeEnd.RAN), app.ends)
        assertEquals(listOf("listen", "wake", "close"), sidecar.support.calls)
        // the window went with the wake, and no timer of it is left
        assertEquals(listOf(true, false), app.windows)
        assertTrue(app.timers.isEmpty())
    }

    @Test
    fun aWakeEndsWithTheWindowsSidecarAndRunsNowhereBehindAClosedShell() {
        val app = App()
        val sidecar = FakeSidecar()
        app.follow(SidecarHostState.Paused, open = null, front = null, wake = null)
        app.wakes.wake(mapOf("t" to "support", "v" to "1")) { app.ends.add(it) }
        app.follow(SidecarHostState.Paused, open = null, front = null, wake = sidecar)
        // the phone signed out, or needs the memory
        app.follow(SidecarHostState.Paused, open = null, front = null, wake = null)
        assertEquals(listOf(SidecarWakeEnd.CLOSED), app.ends)
        assertEquals(listOf(true, false), app.windows)

        app.follow(SidecarHostState.Off, open = null, front = null, wake = null)
        app.wakes.wake(mapOf("t" to "support", "v" to "2")) { app.ends.add(it) }
        assertEquals(SidecarWakeEnd.OFF, app.ends.last())
        assertEquals(2, app.windows.size)
    }

    @Test
    fun aMailWakeIsTheSdksHostsAndNotSupports() {
        val app = App()
        app.follow(SidecarHostState.Paused, open = null, front = null, wake = null)
        // SidecarPushHost gives it to SidecarNoticeWakes
        assertEquals("mail", sidecarWakeClassId(WakeClass.MAIL))
        app.wakes.wake(mapOf("t" to "mail", "v" to "42")) { app.ends.add(it) }
        app.runPosted()
        assertEquals(listOf(SidecarWakeEnd.NOT_BUILT), app.ends)
        assertTrue(app.windows.isEmpty())
    }
}
