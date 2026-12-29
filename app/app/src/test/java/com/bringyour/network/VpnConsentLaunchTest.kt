package com.bringyour.network

import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Android's VPN connection request is shown once while it is up
 * (VpnConsentLaunch, askVpnConsent), through the VPN start queue the way the
 * app asks for it: MainApplication.startVpnService asks VpnService.prepare on
 * the queue and, when the consent is needed, hands the request to the started
 * main screen (vpnRequestStartListener, or the screen's onStart with
 * vpnRequestStart set), which asks prepare again on the queue and launches the
 * consent intent with the answer.
 *
 * Found after a fresh install, with the consent not granted beforehand as the
 * device runs grant it: Connect showed two of Android's connection requests,
 * one over the other. Every start decided while the request was up (the
 * reconcile of a later state change, the screen's start) launched another:
 * the screen stays started under the request, a dialog over it, so neither its
 * started check nor its listener stopped one.
 *
 * The main thread here is one thread ("test-main"), the queue's another
 * ("vpn-start"); every ordering is forced by settling both, or by holding the
 * queue on a latch, never with sleeps.
 */
class VpnConsentLaunchTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val QUEUE_THREAD = "vpn-start"
    }

    private lateinit var main: ExecutorService
    private lateinit var queueExecutor: ExecutorService
    private lateinit var queue: VpnStartQueue

    // work handed to the queue so far
    private val queued = AtomicInteger()

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        queueExecutor = Executors.newSingleThreadExecutor { Thread(it, QUEUE_THREAD) }
        queue = VpnStartQueue(
            executor = Executor { work ->
                queued.incrementAndGet()
                queueExecutor.execute(work)
            },
            postToMain = { main.execute(it) },
        )
    }

    @After
    fun stopThreads() {
        queueExecutor.shutdownNow()
        main.shutdownNow()
    }

    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    /**
     * Runs the queue and the main thread until neither has work: each round
     * runs what the queue holds and the answers it handed back, and an answer
     * that asks the queue again makes another round.
     */
    private fun settle() {
        while (true) {
            val before = queued.get()
            queueExecutor.submit {}.get(10, TimeUnit.SECONDS)
            onMain {}
            if (queued.get() == before) return
        }
    }

    /** MainApplication's side of the start, to the request it hands the screen. */
    private inner class App {
        // the clock of the request, main thread
        var nowMillis = 5_000L
        val consentLaunch = VpnConsentLaunch(nowMillis = { nowMillis })
        val consent = VpnConsentRequests()
        // the consent intents launched, main thread
        val launched = mutableListOf<Any>()
        var connectRequested = false
        var vpnRequestStart = false
        var foregroundStarts = 0
        // vpnRequestStartListener's screen: null while none is started
        var screen: Screen? = null

        // Android: the app is the prepared VPN once the user answered OK
        @Volatile
        var prepared = false

        /** VpnService.prepare: a consent intent, or null. */
        fun prepareNow(): Any? = if (prepared) null else Any()

        private val prepare = VpnPrepareCheck(queue) { prepareNow() }

        /** startVpnService for a cold start: prepare on the queue, the launch decided with its answer (launchVpnService). */
        fun start() = prepare.ask { answer ->
            val decision = decideVpnServiceLaunch(
                serviceActive = false,
                startPending = false,
                vpnPermissionRequired = answer.getOrThrow() != null,
            )
            when (decision) {
                VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION -> if (consent.ask(connectRequested)) {
                    vpnRequestStart = true
                    screen?.requestStart()
                }
                VpnServiceLaunchDecision.START_FOREGROUND -> {
                    vpnRequestStart = false
                    foregroundStarts += 1
                }
                VpnServiceLaunchDecision.ALREADY_RUNNING -> {}
            }
        }

        /** vpnPermissionDeclined: the connect cleared, the decline recorded. */
        fun declined(byAndroid: Boolean) {
            consent.declined(byAndroid)
            vpnRequestStart = false
            connectRequested = false
        }
    }

    /** MainActivity's side: its start, stop, consent ask and launcher. */
    private inner class Screen(private val app: App) {
        var started = false
        // what a launch throws, as with nothing on the device to show the request
        var launchThrows: RuntimeException? = null
        val failures = mutableListOf<Throwable>()

        /** onStart (startWithApplicationState): vpnRequestStart asks, and the listener is set. */
        fun start() {
            started = true
            app.screen = this
            requestStart()
        }

        /** onStop: the listener is cleared. */
        fun stop() {
            started = false
            if (app.screen === this) app.screen = null
        }

        /** The listener and the start: `if (app.vpnRequestStart) prepareVpnService()`. */
        fun requestStart() {
            if (app.vpnRequestStart) prepareVpnService()
        }

        fun prepareVpnService() = askVpnConsent(
            queue = queue,
            prepare = { app.prepareNow() },
            started = { started },
            wanted = { app.vpnRequestStart },
            consentLaunch = app.consentLaunch,
            launch = { intent ->
                launchThrows?.let { throw it }
                app.launched += intent
            },
            start = { app.start() },
            onFailure = { failures += it },
        )

        /** The consent launcher's answer, OK or Cancel, [afterMillis] after the last event. */
        fun answer(ok: Boolean, afterMillis: Long = 3_000L) {
            app.nowMillis += afterMillis
            val unseen = app.consentLaunch.answered()
            if (ok) {
                app.prepared = true
                app.start()
            } else {
                app.declined(byAndroid = unseen)
            }
        }

        /** onDestroy of a finishing screen. */
        fun finish() {
            stop()
            app.consentLaunch.answered()
        }
    }

    // Connect on a fresh install: the connect's reconcile asks, and the
    // request is shown; a later state change reconciles again while it is up
    // and asks again. One request. Before: a second request over the first
    @Test
    fun aStartWhileTheRequestIsUpShowsNoSecondRequest() {
        val app = App()
        val screen = Screen(app)
        onMain {
            screen.start()
            app.connectRequested = true
            app.start()
        }
        settle()
        assertEquals(1, onMain { app.launched.size })

        // the screen stays started under the request
        onMain { app.start() }
        settle()
        onMain { app.start() }
        settle()
        assertEquals(1, onMain { app.launched.size })

        // OK starts the VPN, and nothing asks again
        onMain { screen.answer(ok = true) }
        settle()
        assertEquals(1, onMain { app.foregroundStarts })
        assertEquals(1, onMain { app.launched.size })
    }

    // the quick connect surfaces open the app for the consent: a start
    // decided while no screen was started leaves vpnRequestStart for the
    // screen's start, and a reconcile after it asks through the listener.
    // One request. Before: two
    @Test
    fun theScreensStartAndAStartShowOneRequest() {
        val app = App()
        val screen = Screen(app)
        onMain {
            app.connectRequested = true
            app.start()
        }
        settle()
        assertTrue(onMain { app.vpnRequestStart })
        assertEquals(0, onMain { app.launched.size })

        onMain { screen.start() }
        settle()
        onMain { app.start() }
        settle()
        assertEquals(1, onMain { app.launched.size })
    }

    // the request hid the screen (stopped under a request that is not a
    // dialog): the screen's start asks again before the Cancel reaches it,
    // and the Cancel comes before that ask's answer. No request again.
    // Before: the request was shown again after Cancel
    @Test
    fun aCancelBeforeTheScreensAskIsAnsweredShowsNoRequestAgain() {
        val app = App()
        val screen = Screen(app)
        onMain {
            screen.start()
            app.connectRequested = true
            app.start()
        }
        settle()
        assertEquals(1, onMain { app.launched.size })

        onMain { screen.stop() }
        // the queue holds the screen's ask until the Cancel has been handled
        val asked = CountDownLatch(1)
        val release = CountDownLatch(1)
        queueExecutor.execute {
            asked.countDown()
            release.await(10, TimeUnit.SECONDS)
        }
        assertTrue(asked.await(10, TimeUnit.SECONDS))
        onMain { screen.start() }
        onMain { screen.answer(ok = false) }
        release.countDown()
        settle()

        assertEquals(1, onMain { app.launched.size })
        assertEquals(false, onMain { app.connectRequested })
    }

    // the request is answered, or the screen that showed it finished: the
    // next Connect shows it again
    @Test
    fun anAnsweredRequestIsShownForTheNextConnect() {
        val app = App()
        val screen = Screen(app)
        onMain {
            screen.start()
            app.connectRequested = true
            app.start()
        }
        settle()
        onMain { screen.answer(ok = false) }
        settle()
        assertEquals(1, onMain { app.launched.size })

        onMain {
            app.connectRequested = true
            app.start()
        }
        settle()
        assertEquals(2, onMain { app.launched.size })

        // finished with the request up: a new screen's start shows it
        onMain { screen.finish() }
        val next = Screen(app)
        onMain { next.start() }
        settle()
        assertEquals(3, onMain { app.launched.size })
    }

    // a launch that throws leaves no request up: the next start shows it
    @Test
    fun aLaunchThatThrowsLeavesNoRequestUp() {
        val app = App()
        val screen = Screen(app)
        screen.launchThrows = IllegalStateException("no activity shows the request")
        onMain {
            screen.start()
            app.connectRequested = true
            app.start()
        }
        settle()
        assertEquals(1, onMain { screen.failures.size })
        assertEquals(0, onMain { app.launched.size })

        onMain {
            screen.launchThrows = null
            app.start()
        }
        settle()
        assertEquals(1, onMain { app.launched.size })
    }

    // another app is the Always-on VPN, or the device's policy allows none:
    // Android's request closes itself as it opens. The user is told, for each
    // Connect that ends so. Before: Disconnected again, with no word
    @Test
    fun aRequestAndroidDeclinesItselfIsToldToTheUser() {
        val app = App()
        val screen = Screen(app)
        onMain { screen.start() }
        for (attempt in 1..2) {
            onMain {
                app.connectRequested = true
                app.start()
            }
            settle()
            assertEquals(attempt, onMain { app.launched.size })
            // shown again only for this attempt's own answer
            assertFalse(app.consent.blockedByAndroid.value)

            onMain { screen.answer(ok = false, afterMillis = 60) }
            settle()
            assertTrue(app.consent.blockedByAndroid.value)
            assertFalse(onMain { app.connectRequested })
        }

        // the app's own starts neither ask nor clear the notice
        onMain { app.start() }
        settle()
        assertEquals(2, onMain { app.launched.size })
        assertTrue(app.consent.blockedByAndroid.value)

        onMain { app.consent.blockedNoticeClosed() }
        assertFalse(app.consent.blockedByAndroid.value)
    }

    // a user who reads the request and cancels it knows why nothing connects
    @Test
    fun aRequestTheUserDeclinesIsNotToldToThem() {
        val app = App()
        val screen = Screen(app)
        onMain {
            screen.start()
            app.connectRequested = true
            app.start()
        }
        settle()
        onMain { screen.answer(ok = false, afterMillis = VPN_CONSENT_UNSEEN_MILLIS) }
        settle()
        assertFalse(app.consent.blockedByAndroid.value)

        // an answer to no request, as after the process was started again under
        // one, is the user's too
        onMain { screen.answer(ok = false, afterMillis = 0) }
        settle()
        assertFalse(app.consent.blockedByAndroid.value)
    }
}
