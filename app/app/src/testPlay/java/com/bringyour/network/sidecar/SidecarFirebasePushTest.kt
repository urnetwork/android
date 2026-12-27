package com.bringyour.network.sidecar

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The play flavor's FCM side (SidecarFirebasePush.kt, under
 * SidecarPushSupport.kt, SidecarMessagingService and SidecarWakeWorker)
 * without Firebase or WorkManager running: that it fails closed without the
 * owner's project, what a token request answers, that a new token reaches the
 * watchers, and that a vendor message of the wake form reaches the wake
 * router through its work and holds the work until the wake ends. A real
 * token and a real message need the owner's Firebase project and a device.
 */
class SidecarFirebasePushTest {

    private val project = SidecarFirebaseProject.of(
        applicationId = "1:100000000000:android:0000000000000000",
        apiKey = "test-api-key",
        projectId = "test-project",
        senderId = "100000000000",
    )

    private val supportWake = mapOf("t" to "support", "v" to "7")

    @Test
    fun withoutTheOwnersProjectNoTokenIsMadeOrPosted() {
        var made = 0
        val source = sidecarPushTokenSourceFor(null) {
            made += 1
            NoSidecarPushTokens("unexpected")
        }
        assertEquals(0, made)
        // a source with no vendor is never asked to post (SidecarPushRegistration)
        assertEquals("", source.platform)
        var answer: SidecarPushToken? = null
        source.token { answer = it }
        assertEquals(SidecarPushToken.None(NoSidecarPushTokens.REASON_NO_FIREBASE), answer)
    }

    @Test
    fun aProjectMissingAnyValueIsNoProject() {
        val complete = listOf("1:100000000000:android:0000000000000000", "test-api-key", "test-project", "100000000000")
        assertNotNull(project)
        for (blank in complete.indices) {
            val values = complete.mapIndexed { index, value -> if (index == blank) " " else value }
            assertNull("value $blank blank", SidecarFirebaseProject.of(values[0], values[1], values[2], values[3]))
        }
        // no log line carries a value
        val named = project.toString()
        assertTrue(complete.none { named.contains(it) })
    }

    @Test
    fun withTheOwnersProjectTheSourceIsFirebases() {
        val fcm = object : SidecarPushTokenSource {
            override val platform = "fcm"
            override fun token(answer: (SidecarPushToken) -> Unit) = Unit
            override fun watch(changed: () -> Unit): () -> Unit = {}
        }
        var given: SidecarFirebaseProject? = null
        val source = sidecarPushTokenSourceFor(project) {
            given = it
            fcm
        }
        assertSame(fcm, source)
        assertSame(project, given)
    }

    @Test
    fun aTokenRequestAnswersTheTokenOrNone() {
        val token = fcmTokenAnswer(true, "registration-token")
        assertTrue(token is SidecarPushToken.Token)
        assertEquals("registration-token", (token as SidecarPushToken.Token).value)
        assertFalse(token.toString().contains("registration-token"))
        val unavailable = SidecarPushToken.None(REASON_FCM_UNAVAILABLE)
        assertEquals(unavailable, fcmTokenAnswer(true, ""))
        assertEquals(unavailable, fcmTokenAnswer(true, null))
        assertEquals(unavailable, fcmTokenAnswer(false, null))
    }

    @Test
    fun aNewTokenReachesEveryWatcherUntilItStops() {
        val events = SidecarPushTokenEvents()
        var first = 0
        var second = 0
        val stopFirst = events.watch { first += 1 }
        events.watch { second += 1 }
        events.changed()
        stopFirst()
        events.changed()
        assertEquals(1, first)
        assertEquals(2, second)
    }

    @Test
    fun onlyAWakeWithTheOwnersProjectBecomesWork() {
        val queued = mutableListOf<Map<String, String>>()
        val enqueue: (Map<String, String>) -> Boolean = { queued.add(it) }
        assertFalse(sidecarVendorMessage(null, supportWake, enqueue))
        assertFalse(sidecarVendorMessage(project, mapOf("t" to "support"), enqueue))
        assertFalse(sidecarVendorMessage(project, supportWake + ("body" to "hello"), enqueue))
        assertFalse(sidecarVendorMessage(project, mapOf("t" to "chat", "v" to "7"), enqueue))
        assertTrue(queued.isEmpty())
        assertTrue(sidecarVendorMessage(project, supportWake, enqueue))
        assertEquals(listOf(supportWake), queued)
        // WorkManager refusing the work is no wake
        assertFalse(sidecarVendorMessage(project, supportWake) { false })
    }

    @Test
    fun aWakesDataComesBackFromItsWorkInput() {
        val input: Map<String, Any?> = supportWake + mapOf("n" to 3, "z" to null)
        assertEquals(supportWake, sidecarWakeDataOf(input))
    }

    @Test
    fun aVendorMessageRunsSupportsWakeThroughItsWork() = runTest {
        // the router as SidecarPushHost builds it, with a fake support call
        // and the app's Sidecar open
        val runs = mutableListOf<(SidecarAnswer) -> Unit>()
        val wakes = SidecarWakes<Any>(
            handlers = mapOf(
                WakeClass.SUPPORT to SidecarWakeHandler { _, _, answer ->
                    runs.add(answer)
                    SidecarTimer {}
                },
            ),
            setWindow = {},
            schedule = { _, _ -> SidecarTimer {} },
            post = { it() },
            settings = SidecarPushSettings.default(),
        )
        wakes.setHostRuns(true)
        wakes.setAppSidecar(Any())

        val queued = mutableListOf<Map<String, String>>()
        assertTrue(sidecarVendorMessage(project, supportWake) { queued.add(it) })
        val input: Map<String, Any?> = queued.single()

        val work = async(start = CoroutineStart.UNDISPATCHED) {
            runSidecarWake(EmptyCoroutineContext, { it() }) { done -> wakes.wake(sidecarWakeDataOf(input), done) }
        }
        // the work holds its window until the call answers
        assertEquals(1, runs.size)
        assertFalse(work.isCompleted)
        runs.single()(SidecarAnswer.Done(""))
        assertEquals(SidecarWakeEnd.RAN, work.await())
    }

    @Test
    fun theOsStoppingTheWorkStopsItsWake() = runTest {
        var stopped = 0
        var ended: ((SidecarWakeEnd) -> Unit)? = null
        val work = async(start = CoroutineStart.UNDISPATCHED) {
            runSidecarWake(EmptyCoroutineContext, { it() }) { done ->
                ended = done
                SidecarTimer { stopped += 1 }
            }
        }
        assertNotNull(ended)
        work.cancel()
        assertEquals(1, stopped)
        // an end after the work stopped is dropped
        ended!!(SidecarWakeEnd.STOPPED)
        assertTrue(work.isCancelled)
    }

    // the vendor's side of a token: whether it has a network, and what it was asked
    private class Vendor {
        var held = SidecarHeldToken.NONE
        val file = object : SidecarHeldTokenFile {
            override var held: SidecarHeldToken
                get() = this@Vendor.held
                set(value) {
                    this@Vendor.held = value
                }
        }
        val deletions = ArrayDeque<(Boolean) -> Unit>()
        val asks = ArrayDeque<(SidecarPushToken) -> Unit>()
        var later = 0

        fun process() = SidecarPushTokenDrop(file, delete = { deletions.addLast(it) }, later = { later += 1 })
    }

    private fun Vendor.ask(drop: SidecarPushTokenDrop): MutableList<SidecarPushToken> {
        val answers = mutableListOf<SidecarPushToken>()
        drop.token({ asks.addLast(it) }) { answers.add(it) }
        return answers
    }

    @Test
    fun aTokenIsDeletedWithItsPersonsSignOutAndTheNextPersonGetsAnother() {
        val vendor = Vendor()
        val drop = vendor.process()
        // a phone that never had one has nothing to delete
        drop.drop()
        assertTrue(vendor.deletions.isEmpty())
        val first = vendor.ask(drop)
        vendor.asks.removeFirst()(SidecarPushToken.Token("first"))
        assertEquals("first", (first.single() as SidecarPushToken.Token).value)

        drop.drop()
        assertEquals(SidecarHeldToken.DROPPED, vendor.held)
        // the next person signs in while the vendor deletes it: one deletion, and no token before it is done
        val next = vendor.ask(drop)
        assertEquals(1, vendor.deletions.size)
        assertTrue(vendor.asks.isEmpty())
        vendor.deletions.removeFirst()(true)
        vendor.asks.removeFirst()(SidecarPushToken.Token("second"))
        assertEquals("second", (next.single() as SidecarPushToken.Token).value)
        assertEquals(SidecarHeldToken.MADE, vendor.held)
        assertEquals(0, vendor.later)
    }

    @Test
    fun aSignOutWithoutANetworkIsMadeUpForInALaterProcess() {
        val vendor = Vendor()
        val drop = vendor.process()
        vendor.ask(drop)
        vendor.asks.removeFirst()(SidecarPushToken.Token("first"))
        drop.drop()
        vendor.deletions.removeFirst()(false)
        assertEquals(1, vendor.later)
        // still no network: nobody is given the last person's token
        val next = vendor.ask(vendor.process())
        vendor.deletions.removeFirst()(false)
        assertEquals(listOf<SidecarPushToken>(SidecarPushToken.None(REASON_FCM_UNAVAILABLE)), next)
        // the work, once there is one
        var done: Boolean? = null
        vendor.process().settle { done = it }
        vendor.deletions.removeFirst()(true)
        assertEquals(true, done)
        assertEquals(SidecarHeldToken.NONE, vendor.held)
        vendor.process().settle { done = null }
        assertNull(done)
        assertTrue(vendor.deletions.isEmpty())
    }

    @Test
    fun aTokenThatComesAfterTheSignOutIsDeletedAndNotGiven() {
        val vendor = Vendor()
        val drop = vendor.process()
        val answers = vendor.ask(drop)
        drop.drop()
        vendor.asks.removeFirst()(SidecarPushToken.Token("late"))
        assertEquals(listOf<SidecarPushToken>(SidecarPushToken.None(REASON_FCM_UNAVAILABLE)), answers)
        assertEquals(1, vendor.deletions.size)
        vendor.deletions.removeFirst()(true)
        assertEquals(SidecarHeldToken.NONE, vendor.held)
    }
}
