package com.bringyour.network.sidecar

import com.bringyour.network.ui.support.SupportJson
import com.bringyour.network.ui.support.SupportNotification
import com.bringyour.network.ui.support.SupportNotifier
import com.bringyour.network.ui.support.SupportWakeHandler
import com.bringyour.network.ui.support.SupportWakeSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-ui-push's first path (ANDROID-UI.md L26; §18.7's wake pushes; owner
 * decision 783), the app's whole route as SidecarPushHost wires it, over the
 * real lifecycle, registration, router and Support handler, with only the sdk
 * faked at the session's seam in its own shapes (SetPushToken's result,
 * Support().Wake's count as decimal text, the core's SupportNotification
 * JSON): a launch posts the play flavor's token through the app's Sidecar; in
 * the background a vendor data message of class support opens a core-only
 * window Sidecar for this sign-in's enrolled sidecar, wakes Support there,
 * shows the reply its read raised as the app's own notification over the
 * item's number, and closes the window. The vendor's side, Firebase
 * Messaging's service and token, is the play flavor's alone and needs the
 * owner's Firebase project (testPlay's SidecarFirebasePushTest drives it
 * without Firebase running): its source and its data message are the
 * fixture's here.
 */
class SidecarPushFirstPathTest {

    private class Device(val name: String)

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

    // the sdk's Sidecar at the host's seams: the session, the push token's target and Support()
    private class FakeSidecar(val kind: SidecarSessionKind, var core: SidecarCoreState) :
        SidecarSession<Device>, SidecarPushTarget {
        val support = FakeSupport()
        val pushPosts = mutableListOf<PushPost>()
        val pushAnswers = ArrayDeque<(SidecarAnswer) -> Unit>()
        var closed = false
        var settle: (() -> Unit)? = null

        override fun coreState() = core

        override fun sidecarId() = "fixture-sidecar"

        override fun enroll(device: Device, answer: (SidecarAnswer) -> Unit) = Unit

        override fun setForwardingDevice(device: Device) = Unit

        override fun unlock(answer: (SidecarAnswer) -> Unit) = Unit

        override fun checkClock() = Unit

        override fun close(closed: () -> Unit) {
            this.closed = true
            settle = closed
        }

        override fun setPushToken(platform: String, token: String, answer: (SidecarAnswer) -> Unit) {
            pushPosts.add(PushPost(platform, token))
            pushAnswers.addLast(answer)
        }
    }

    private class Opening(val kind: SidecarSessionKind, val answer: (SidecarOpenResult<Device>) -> Unit)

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
        val opens = mutableListOf<Opening>()
        val enrolled = mutableMapOf<String, String>()
        val notices = Notices()
        val ends = mutableListOf<SidecarWakeEnd>()

        val registration = SidecarPushRegistration(source = PlayTokens(TOKEN), post = post)

        // made after the lifecycle, whose callbacks reach it only once a Sidecar opens
        lateinit var wakes: SidecarWakes<FakeSidecar>

        val lifecycle = SidecarLifecycle(
            runtime = object : SidecarRuntime<Device> {
                override fun open(
                    account: SidecarAccount<Device>,
                    instance: String,
                    kind: SidecarSessionKind,
                    listener: SidecarSessionListener,
                    answer: (SidecarOpenResult<Device>) -> Unit,
                ) {
                    opens.add(Opening(kind, answer))
                }
            },
            records = object : SidecarEnrollmentRecords {
                override fun enrolledUnder(networkId: String) = enrolled[networkId]

                override fun recordEnrolled(networkId: String, deviceClientId: String) {
                    enrolled[networkId] = deviceClientId
                }
            },
            post = post,
            onEvent = {},
            // SidecarPushHost's wiring, through SdkSidecarHost's flows
            onSessionChanged = { session ->
                registration.setTarget(session as? SidecarPushTarget)
                wakes.setAppSidecar(session as? FakeSidecar)
            },
            onWindowSessionChanged = { session -> wakes.setWindowSidecar(session as? FakeSidecar) },
            onWakeWindowSessionChanged = { session -> wakes.setWindowSidecar(session as? FakeSidecar) },
        )

        init {
            wakes = SidecarWakes(
                handlers = mapOf(
                    WakeClass.SUPPORT to SupportWakeHandler<FakeSidecar>(
                        surfaceOf = { it.support },
                        notifier = notices,
                        schedule = schedule,
                        post = post,
                        settings = settings,
                    ),
                ),
                setWindow = { open -> lifecycle.setWakeWindow(open) },
                schedule = schedule,
                post = post,
                settings = settings,
            )
        }

        // the host's state as SidecarPushHost follows it
        fun followState() {
            val state = lifecycle.state.value
            registration.setRuns(sidecarSurfaceRuns(state))
            wakes.setHostRuns(sidecarWakeMayRun(state))
        }

        fun runPosted() {
            while (posted.isNotEmpty()) {
                posted.removeFirst()()
                followState()
            }
            followState()
        }

        fun answerOpen(core: SidecarCoreState): FakeSidecar {
            val opening = opens.last()
            val sidecar = FakeSidecar(opening.kind, core)
            opening.answer(SidecarOpenResult.Opened(sidecar))
            runPosted()
            return sidecar
        }

        companion object {
            const val TOKEN = "fixture-fcm-registration-token"
        }
    }

    private val networkId = "2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d4e5f"
    private val deviceClientId = "11111111-2222-4333-8444-555555555555"
    private val online = SidecarCoreState("online", "")

    @Test
    fun aLaunchPostsTheTokenAndASupportWakeInTheBackgroundShowsTheReplyItsReadRaised() {
        val app = App()
        val device = Device("phone")
        // this sign-in's sidecar is enrolled (an earlier launch's EnrollWithDevice)
        app.enrolled[networkId] = deviceClientId
        app.lifecycle.setUserUnlocked(true)
        app.lifecycle.setGateOpen(true)
        app.lifecycle.setAccount(SidecarAccount(networkId, deviceClientId, device))

        // the launch: the app's Sidecar opens online and takes the token
        app.lifecycle.setForeground(true)
        app.followState()
        val appSidecar = app.answerOpen(online)
        assertEquals(SidecarSessionKind.APP, appSidecar.kind)
        assertEquals(listOf(PushPost("fcm", App.TOKEN)), appSidecar.pushPosts)
        appSidecar.pushAnswers.removeFirst()(SidecarAnswer.Done(""))
        app.runPosted()
        assertEquals(SidecarPushStatus.Registered, app.registration.status)

        // the person leaves the app: its Sidecar closes, keeping its state
        app.lifecycle.setForeground(false)
        app.runPosted()
        assertTrue(appSidecar.closed)
        appSidecar.settle!!()
        app.runPosted()
        assertEquals(SidecarHostState.Paused, app.lifecycle.state.value)
        assertEquals(1, app.opens.size)

        // FCM's data message, §18.7's {"t":"support","v":...}, from the play flavor's messaging service
        app.wakes.wake(mapOf("t" to "support", "v" to "1734000000123")) { app.ends.add(it) }
        app.runPosted()
        val opening = app.opens.last()
        assertEquals(SidecarSessionKind.WAKE_WINDOW, opening.kind)
        assertEquals(listOf<String>(), sidecarComponents(opening.kind))
        val window = app.answerOpen(online)
        // nothing of the window reaches a screen or the token's target
        assertEquals(SidecarHostState.Paused, app.lifecycle.state.value)
        assertTrue(window.pushPosts.isEmpty())
        assertEquals(listOf("listen", "wake"), window.support.calls)

        // the sdk: the read raised one notification, delivered on the listener's goroutine after the wake's answer
        window.support.wakeAnswer!!(SidecarAnswer.Done("1"))
        app.runPosted()
        assertTrue(app.notices.shown.isEmpty())
        val notification = SupportJson.notification(
            """{"product":"urnetwork","entry":"800001","seq":7,"kind":"reply","status":"open","final":false,"unread":1}""",
        )!!
        window.support.listener!!(notification)
        app.runPosted()

        assertEquals(listOf(SupportNotification(entry = "800001", reply = true, unread = 1)), app.notices.shown)
        assertEquals(listOf(SidecarWakeEnd.RAN), app.ends)
        assertEquals(listOf("listen", "wake", "close"), window.support.calls)
        // the window closed with the wake, and no timer of it is left
        assertTrue(window.closed)
        assertTrue(app.timers.isEmpty())
        assertEquals(SidecarHostState.Paused, app.lifecycle.state.value)
    }

    @Test
    fun aMailWakeOpensNothingUntilTheSdkHasItsCall() {
        val app = App()
        app.enrolled[networkId] = deviceClientId
        app.lifecycle.setUserUnlocked(true)
        app.lifecycle.setGateOpen(true)
        app.lifecycle.setAccount(SidecarAccount(networkId, deviceClientId, Device("phone")))
        app.followState()
        // mail-paired-wakes (QD-1684) waits for AN-135
        app.wakes.wake(mapOf("t" to "mail", "v" to "42")) { app.ends.add(it) }
        app.runPosted()
        assertEquals(listOf(SidecarWakeEnd.NOT_BUILT), app.ends)
        assertTrue(app.opens.isEmpty())
    }
}
