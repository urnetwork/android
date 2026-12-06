package com.bringyour.network

import java.util.Base64
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A sign-in's device, brought up off the main thread as a restore's
 * (DeviceRestore.startSignIn), the way the sign-in's client session waits for
 * it (LoginClientCoordinator and its ClientSessionStarter): the device is
 * built on the device thread, published on the main thread, and only then is
 * the sign-in ready and the sign-in screen answered; a sign-in that ends
 * while its device is built publishes nothing. Before, the session's start
 * built and configured the device on the main thread
 * (MainApplication.startClientSession > initDevice > DeviceManager.initDevice),
 * the stored jwt read with the rest of its configuration (Play Android
 * vitals: factury crash/android A3c). SignInDeviceWiringTest reads the
 * application's use of it.
 *
 * The starter here does what MainApplication.startClientSession does around
 * the device: the device stage, the build, the publication, the answer.
 * The main thread is one thread ("test-main"), as the main looper is; the
 * device thread is one thread ("device-restore"), as the application's is.
 * Every ordering is forced with latches, never with sleeps.
 */
class SignInDeviceTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val DEVICE_THREAD = "device-restore"
        private const val CLIENT_ID = "00000000-0000-0000-0000-000000000008"

        private fun awaitLatch(latch: CountDownLatch) {
            assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        }

        // a client token of the synthetic client: its claims, as the sign-in decodes them
        private fun clientJwt(): String {
            val encoder = Base64.getUrlEncoder().withoutPadding()
            return listOf("{}", "{\"client_id\":\"$CLIENT_ID\"}", "signature")
                .joinToString(".") { encoder.encodeToString(it.toByteArray()) }
        }
    }

    private lateinit var main: ExecutorService
    private lateinit var deviceExecutor: ExecutorService
    private lateinit var deviceRestore: DeviceRestore
    private val tracker = LoginStartupTracker()

    // the sign-in the device is built for (MainApplication.authSessionOwner);
    // a sign-out replaces it. Main thread
    private var sessionOwner = Any()

    // every build, publication, discard and answer, with its thread, in order
    private val events = Collections.synchronizedList(mutableListOf<String>())

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        deviceExecutor = Executors.newSingleThreadExecutor { Thread(it, DEVICE_THREAD) }
        deviceRestore = DeviceRestore(
            runOnDeviceThread = { work -> deviceExecutor.execute(work) },
            runOnMainThread = { work -> main.execute(work) },
        )
    }

    @After
    fun stopThreads() {
        deviceExecutor.shutdownNow()
        main.shutdownNow()
    }

    /** Runs [work] on the main thread and waits for it. */
    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    /** Waits until the device thread has run everything asked so far, and the main thread every answer. */
    private fun drain() {
        deviceExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
    }

    private fun thread() = Thread.currentThread().name

    /**
     * The sign-in's client session as MainApplication.startClientSession
     * starts it around its device: [build] stands for DeviceManager.buildDevice.
     */
    private fun starter(build: () -> String) = ClientSessionStarter { _, completion ->
        val attemptId = tracker.state.value.attemptId!!
        tracker.pending(attemptId, LoginStartupStage.DEVICE_LOCAL_INITIALIZATION)
        val owner = sessionOwner
        deviceRestore.startSignIn(
            build = {
                events += "build on ${thread()}"
                build()
            },
            isCurrent = { sessionOwner === owner },
            publish = { device ->
                events += "publish $device on ${thread()}"
                DeviceInitResult.Ready
            },
            discard = { device -> events += "discard $device on ${thread()}" },
            answered = { result ->
                completion(
                    when (result) {
                        DeviceInitResult.Ready -> ClientSessionStartResult.Ready
                        is DeviceInitResult.Failed -> ClientSessionStartResult.Failed(LoginStartupFailure.DEVICE_LOCAL_CONFIGURATION_FAILED)
                        null -> ClientSessionStartResult.Failed(LoginStartupFailure.STALE_ATTEMPT)
                    },
                )
            },
        )
    }

    /** The sign-in's auth client answer, then the session's start, as MainApplication's coordinator runs it. */
    private fun signIn(build: () -> String) {
        val coordinator = LoginClientCoordinator(
            tracker = tracker,
            requester = AuthClientRequester { callback -> callback(AuthClientWireResult(CLIENT_ID, clientJwt()), null) },
            starter = starter(build),
            dispatch = { work -> if (thread() == MAIN_THREAD) work() else main.execute(work) },
        )
        val attempt = tracker.begin(LoginStartupStage.AUTH_CLIENT)
        coordinator.authenticate(attempt) { completion -> events += "answered $completion on ${thread()}" }
    }

    // the device is built on the device thread and published on the main
    // thread, and only then is the sign-in ready and its screen answered.
    // Before: built, published and answered on the main thread
    @Test
    fun theSignInsDeviceIsBuiltOffTheMainThreadAndPublishedOnIt() {
        onMain { signIn { "device" } }
        drain()
        assertEquals(
            listOf(
                "build on $DEVICE_THREAD",
                "publish device on $MAIN_THREAD",
                "answered ${LoginClientCompletion.Ready(CLIENT_ID)} on $MAIN_THREAD",
            ),
            events.toList(),
        )
        assertTrue(tracker.state.value is LoginStartupState.Ready)
    }

    // a device that takes long to build holds the device thread, not the main
    // thread: the main thread runs its next work, and the sign-in stays
    // pending at the device stage until the device is published. Before: the
    // main thread built it, the ANR
    @Test
    fun theMainThreadRunsWhileTheDeviceIsBuilt() {
        val buildStarted = CountDownLatch(1)
        val buildEnds = CountDownLatch(1)
        try {
            main.execute {
                signIn {
                    buildStarted.countDown()
                    awaitLatch(buildEnds)
                    "device"
                }
            }
            awaitLatch(buildStarted)
            val state = onMain {
                events += "next work on ${thread()}"
                tracker.state.value
            }
            assertEquals(listOf("build on $DEVICE_THREAD", "next work on $MAIN_THREAD"), events.toList())
            assertEquals(LoginStartupStage.DEVICE_LOCAL_INITIALIZATION, (state as LoginStartupState.Pending).stage)
        } finally {
            buildEnds.countDown()
        }
        drain()
        assertEquals("answered ${LoginClientCompletion.Ready(CLIENT_ID)} on $MAIN_THREAD", events.last())
    }

    // a sign-out while the device is built: the device is closed on the
    // device thread, nothing is published, and the sign-in screen is answered
    // that the sign-in is over. Before: nothing could come in between
    @Test
    fun aSignOutWhileTheDeviceIsBuiltPublishesNothing() {
        val buildStarted = CountDownLatch(1)
        val buildEnds = CountDownLatch(1)
        try {
            main.execute {
                signIn {
                    buildStarted.countDown()
                    awaitLatch(buildEnds)
                    "device"
                }
            }
            awaitLatch(buildStarted)
            // MainApplication.logout: stop() replaces the sign-in's owner
            onMain {
                sessionOwner = Any()
                tracker.loggedOut()
            }
        } finally {
            buildEnds.countDown()
        }
        drain()
        drain()
        assertEquals(
            listOf(
                "build on $DEVICE_THREAD",
                "discard device on $DEVICE_THREAD",
            ),
            events.filterNot { it.startsWith("answered") },
        )
        assertEquals(
            "answered ${LoginClientCompletion.Failed(LoginStartupFailure.STALE_ATTEMPT, clientId = CLIENT_ID)} on $MAIN_THREAD",
            events.single { it.startsWith("answered") },
        )
    }

    // the sdk's sign-out of a device reported while it was built waits for its
    // publication (DeviceRestore.whenIdle, bindDeviceSessionHandlers)
    @Test
    fun workWaitingForTheDeviceRunsAfterItsPublication() {
        val buildStarted = CountDownLatch(1)
        val buildEnds = CountDownLatch(1)
        try {
            main.execute {
                signIn {
                    buildStarted.countDown()
                    awaitLatch(buildEnds)
                    "device"
                }
            }
            awaitLatch(buildStarted)
            onMain { deviceRestore.whenIdle { events += "sign-out handler on ${thread()}" } }
        } finally {
            buildEnds.countDown()
        }
        drain()
        assertEquals(
            listOf(
                "build on $DEVICE_THREAD",
                "publish device on $MAIN_THREAD",
                "answered ${LoginClientCompletion.Ready(CLIENT_ID)} on $MAIN_THREAD",
                "sign-out handler on $MAIN_THREAD",
            ),
            events.toList(),
        )
    }
}
