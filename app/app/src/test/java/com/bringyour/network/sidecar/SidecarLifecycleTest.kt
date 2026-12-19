package com.bringyour.network.sidecar

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sidecar host's reconcile machine over a fake runtime: when the Sidecar
 * opens and closes, which instance it opens, what each start hands it, when
 * it enrolls and unlocks, and where the sidecar role stands, every answer and
 * event delivered through the posted queue the test runs by hand.
 */
class SidecarLifecycleTest {

    private class Device(val name: String)

    private class FakeSession(
        val account: SidecarAccount<Device>,
        val listener: SidecarSessionListener,
        var core: SidecarCoreState,
    ) : SidecarSession<Device> {
        var id = ""
        val calls = mutableListOf<String>()
        val enrollAnswers = mutableListOf<(SidecarAnswer) -> Unit>()
        val unlockAnswers = mutableListOf<(SidecarAnswer) -> Unit>()
        var onCloseEntry: (() -> Unit)? = null
        var closed = false
        // the close's settled callback, which the test calls as the runtime would
        var settle: (() -> Unit)? = null

        override fun coreState(): SidecarCoreState = core

        override fun sidecarId(): String = id

        override fun enroll(device: Device, answer: (SidecarAnswer) -> Unit) {
            calls.add("enroll:${device.name}")
            enrollAnswers.add(answer)
        }

        override fun setForwardingDevice(device: Device) {
            calls.add("forwarding:${device.name}")
        }

        override fun unlock(answer: (SidecarAnswer) -> Unit) {
            calls.add("unlock")
            unlockAnswers.add(answer)
        }

        override fun checkClock() {
            calls.add("checkClock")
        }

        override fun close(closed: () -> Unit) {
            onCloseEntry?.invoke()
            this.closed = true
            settle = closed
            calls.add("close")
        }
    }

    private class Open(
        val account: SidecarAccount<Device>,
        val instance: String,
        val kind: SidecarSessionKind,
        val listener: SidecarSessionListener,
        val answer: (SidecarOpenResult<Device>) -> Unit,
    )

    private class Records : SidecarEnrollmentRecords {
        val enrolled = mutableMapOf<String, String>()

        override fun enrolledUnder(networkId: String): String? = enrolled[networkId]

        override fun recordEnrolled(networkId: String, deviceClientId: String) {
            enrolled[networkId] = deviceClientId
        }
    }

    private class Host {
        val opens = mutableListOf<Open>()
        val records = Records()
        val posted = ArrayDeque<() -> Unit>()
        val events = mutableListOf<SidecarHostEvent>()
        val sessionChanges = mutableListOf<SidecarSession<Device>?>()
        val windowChanges = mutableListOf<SidecarSession<Device>?>()
        val fillChanges = mutableListOf<SidecarSession<Device>?>()
        val wakeWindowChanges = mutableListOf<SidecarSession<Device>?>()
        val lifecycle = SidecarLifecycle(
            runtime = object : SidecarRuntime<Device> {
                override fun open(
                    account: SidecarAccount<Device>,
                    instance: String,
                    kind: SidecarSessionKind,
                    listener: SidecarSessionListener,
                    answer: (SidecarOpenResult<Device>) -> Unit,
                ) {
                    opens.add(Open(account, instance, kind, listener, answer))
                }
            },
            records = records,
            post = { block -> posted.addLast(block) },
            onEvent = { event -> events.add(event) },
            onSessionChanged = { session -> sessionChanges.add(session) },
            onFillWindowSessionChanged = { session -> fillChanges.add(session) },
            onWindowSessionChanged = { session -> windowChanges.add(session) },
            onWakeWindowSessionChanged = { session -> wakeWindowChanges.add(session) },
        )

        fun runPosted() {
            while (posted.isNotEmpty()) {
                posted.removeFirst()()
            }
        }

        // the last open answered with a session whose core reads core
        fun answerOpen(core: SidecarCoreState, open: Open = opens.last()): FakeSession {
            val session = FakeSession(open.account, open.listener, core)
            open.answer(SidecarOpenResult.Opened(session))
            runPosted()
            return session
        }

        val state: SidecarHostState get() = lifecycle.state.value

        val detail: SidecarHostDetail get() = lifecycle.detail.value
    }

    private val networkId = "2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d4e5f"
    private val otherNetworkId = "9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a"
    private val deviceClientId = "11111111-2222-4333-8444-555555555555"
    private val newDeviceClientId = "66666666-7777-4888-9999-aaaaaaaaaaaa"

    private val unenrolled = SidecarCoreState("unenrolled", "")
    private val offline = SidecarCoreState("offline", "")
    private val online = SidecarCoreState("online", "")
    private val locked = SidecarCoreState("locked", "")

    private fun account(device: Device, network: String = networkId, client: String = deviceClientId) =
        SidecarAccount(networkId = network, deviceClientId = client, device = device)

    // every input that runs the Sidecar, with the account of device
    private fun Host.runFor(device: Device, network: String = networkId, client: String = deviceClientId) {
        lifecycle.setUserUnlocked(true)
        lifecycle.setGateOpen(true)
        lifecycle.setAccount(account(device, network, client))
        lifecycle.setForeground(true)
    }

    private fun stateEvent(state: String, reason: String = "") = sidecarHostEventOf(
        kind = SidecarHostEvent.KIND_STATE,
        generation = 1,
        values = listOf(SidecarHostEvent.FIELD_STATE to state, SidecarHostEvent.FIELD_REASON to reason),
    )

    @Test
    fun theSidecarOpensOnlyWithTheGateASignedInDeviceTheForegroundAndTheUsersUnlock() {
        val host = Host()
        val device = Device("phone")
        assertEquals(SidecarHostState.Off, host.state)

        host.lifecycle.setGateOpen(true)
        assertEquals(SidecarHostState.NotSignedIn, host.state)
        host.lifecycle.setAccount(account(device))
        assertEquals(SidecarHostState.Paused, host.state)
        host.lifecycle.setForeground(true)
        // credential storage, where the state directory and the key store's
        // files are, is closed until the user's first unlock
        assertEquals(SidecarHostState.Locked, host.state)
        assertTrue(host.opens.isEmpty())

        host.lifecycle.setUserUnlocked(true)
        assertEquals(1, host.opens.size)
        assertEquals(SidecarHostState.Starting, host.state)

        // each input alone closes it
        val session = host.answerOpen(offline)
        assertEquals(SidecarHostState.Offline(""), host.state)
        host.lifecycle.setGateOpen(false)
        assertTrue(session.closed)
        assertEquals(SidecarHostState.Off, host.state)
        assertEquals(listOf(session, null), host.sessionChanges)
    }

    @Test
    fun releaseWaitsForTheCurrentNetworkBeforeOpeningOrSettingUp() {
        val gate = SidecarAppGate(false, object : SidecarGateStore {
            override fun readDeveloperShell() = true
            override fun writeDeveloperShell(open: Boolean) = Unit
        })
        val host = Host()
        val signIns = SidecarSignIns<Device>()
        val device = Device("phone")
        val answers = mutableListOf<(Boolean) -> Unit>()
        fun update(network: String) {
            val binding = signIns.bind(device, { true }, { it })
            gate.refreshAvailability(binding) { _, answer -> answers.add(answer) }
            host.lifecycle.setGateOpen(gate.open.value)
            host.lifecycle.setAccount(account(device, network))
        }
        fun answer(index: Int, available: Boolean) {
            answers[index](available)
            host.lifecycle.setGateOpen(gate.open.value)
        }

        host.lifecycle.setUserUnlocked(true)
        host.lifecycle.setForeground(true)
        signIns.set(device)
        update(networkId)
        assertTrue(host.opens.isEmpty())
        answer(0, false)
        assertTrue(host.opens.isEmpty())
        assertTrue(host.records.enrolled.isEmpty())

        update(networkId)
        answer(1, true)
        assertEquals(networkId, host.opens.single().account.networkId)
        val first = host.answerOpen(online)
        update(networkId)
        signIns.set(device)
        update(otherNetworkId)
        assertTrue(first.closed)
        answer(2, true)
        answer(3, false)
        assertEquals(1, host.opens.size)
        assertEquals(SidecarHostState.Off, host.state)
    }

    @Test
    fun eachNetworkRunsItsOwnInstanceNamedFromItsId() {
        val host = Host()
        val device = Device("phone")
        host.runFor(device)
        assertEquals("2f0c9a4e7b1d4c3a9e5f0a1b2c3d4e5f", host.opens.single().instance)
        val first = host.answerOpen(online)

        // a sign-in to another network closes the first one's Sidecar and
        // opens that network's own instance, never the first one's state
        host.lifecycle.setAccount(account(Device("phone"), network = otherNetworkId, client = newDeviceClientId))
        assertTrue(first.closed)
        assertEquals(2, host.opens.size)
        assertEquals("9d8c7b6a5f4e4d3c8b2a1f0e9d8c7b6a", host.opens.last().instance)
        assertEquals(SidecarHostState.Starting, host.state)
    }

    @Test
    fun theInstanceIsTheNetworkIdsHexDigitsInTheCoresForm() {
        assertEquals("2f0c9a4e7b1d4c3a9e5f0a1b2c3d4e5f", sidecarInstanceForNetwork(networkId))
        assertEquals(
            "2f0c9a4e7b1d4c3a9e5f0a1b2c3d4e5f",
            sidecarInstanceForNetwork("2F0C9A4E-7B1D-4C3A-9E5F-0A1B2C3D4E5F"),
        )
        // §5.9's form: a lowercase letter or digit, then up to 31 of those and dashes
        val instance = sidecarInstanceForNetwork(otherNetworkId)!!
        assertTrue(instance.length <= 32)
        assertTrue(instance.all { it in 'a'..'z' || it in '0'..'9' || it == '-' })
        assertFalse(instance.startsWith("-"))
        // nothing but a UUID as the sdk prints one names an instance
        for (id in listOf(
            "",
            "default",
            "2f0c9a4e7b1d4c3a9e5f0a1b2c3d4e5f",
            "2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d4e5",
            "2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d4e5g",
            "../../2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d",
        )) {
            assertNull(id, sidecarInstanceForNetwork(id))
        }
    }

    @Test
    fun aNetworkIdThatNamesNoInstanceOpensNothing() {
        val host = Host()
        host.runFor(Device("phone"), network = "not-a-network-id")

        assertTrue(host.opens.isEmpty())
        val state = host.state as SidecarHostState.Unavailable
        assertEquals(SidecarHostState.UNAVAILABLE_OPEN_FAILED, state.code)
    }

    @Test
    fun theBackgroundAndASignOutCloseTheSidecarAndKeepItsState() {
        val host = Host()
        val device = Device("phone")
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(device)
        val session = host.answerOpen(online)

        host.lifecycle.setForeground(false)
        assertTrue(session.closed)
        assertEquals(SidecarHostState.Paused, host.state)
        // the next foreground opens the same network's instance again, once
        // the earlier close has settled
        host.lifecycle.setForeground(true)
        session.settle!!()
        host.runPosted()
        assertEquals(2, host.opens.size)
        assertEquals(host.opens.first().instance, host.opens.last().instance)
        val reopened = host.answerOpen(online)

        // an account sign-out closes it, and nothing but the close reaches
        // the session: the sdk has no sign-out of its own (AN-23), so its
        // state is never wiped unsigned
        host.lifecycle.setAccount(null)
        assertTrue(reopened.closed)
        assertEquals(listOf("forwarding:phone", "checkClock", "close"), reopened.calls)
        assertEquals(SidecarHostState.NotSignedIn, host.state)
    }

    @Test
    fun eachStartHandsTheVpnComponentAndChecksTheClock() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)

        assertEquals(listOf("forwarding:phone", "checkClock"), session.calls)
        assertEquals(SidecarHostState.Online, host.state)
    }

    @Test
    fun aClockChangeChecksTheOpenSessionsClockAndNoClosedOnes() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)
        session.calls.clear()

        session.listener.onClockChanged()
        assertTrue(session.calls.isEmpty())
        host.runPosted()
        assertEquals(listOf("checkClock"), session.calls)

        host.lifecycle.setForeground(false)
        session.calls.clear()
        session.listener.onClockChanged()
        host.runPosted()
        assertTrue(session.calls.isEmpty())
    }

    @Test
    fun aFreshSidecarEnrollsOnceAndRecordsItsSignIn() {
        val host = Host()
        host.runFor(Device("phone"))
        val session = host.answerOpen(unenrolled)

        assertEquals(listOf("forwarding:phone", "checkClock", "enroll:phone"), session.calls)
        assertEquals(SidecarHostState.Unenrolled(""), host.state)

        // the core moves before the answer comes: nothing enrolls twice
        session.core = offline
        session.listener.onEvent(stateEvent("offline"))
        host.runPosted()
        assertEquals(1, session.enrollAnswers.size)

        session.id = "0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"
        session.enrollAnswers.single()(SidecarAnswer.Done(session.id))
        host.runPosted()
        assertEquals(deviceClientId, host.records.enrolled[networkId])
        assertEquals(SidecarHostState.Offline(""), host.state)
        assertEquals(session.id, host.detail.sidecarId)

        session.core = online
        session.listener.onEvent(stateEvent("online"))
        host.runPosted()
        assertEquals(SidecarHostState.Online, host.state)
        assertEquals(1, session.calls.count { it.startsWith("enroll") })
    }

    @Test
    fun anEnrolledSidecarDoesNotEnrollAgainAtItsNextStart() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(offline)

        assertFalse(session.calls.any { it.startsWith("enroll") })
    }

    @Test
    fun aNewSignInRePairsTheSidecarUnderItsDeviceClient() {
        val host = Host()
        // enrolled under the device client of an earlier sign-in
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"), client = newDeviceClientId)
        val session = host.answerOpen(online)

        assertEquals(listOf("forwarding:phone", "checkClock", "enroll:phone"), session.calls)
        session.enrollAnswers.single()(SidecarAnswer.Done("0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"))
        host.runPosted()
        assertEquals(newDeviceClientId, host.records.enrolled[networkId])
    }

    @Test
    fun aSessionThePersonEndedEnrollsAgainOnlyAtANewSignIn() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val ended = SidecarCoreState("unenrolled", "session_ended")
        val session = host.answerOpen(ended)

        assertFalse(session.calls.any { it.startsWith("enroll") })
        assertEquals(SidecarHostState.Unenrolled("session_ended"), host.state)

        // signed out and in again on this device: a new device client
        host.lifecycle.setAccount(null)
        host.lifecycle.setAccount(account(Device("phone"), client = newDeviceClientId))
        session.settle!!()
        host.runPosted()
        val next = host.answerOpen(ended)
        assertTrue(next.calls.contains("enroll:phone"))
    }

    @Test
    fun aRePairRemediesExpiredRefusedAndParentLostOnceASession() {
        for (reason in listOf("expired", "refused", "parent_lost")) {
            val host = Host()
            host.records.enrolled[networkId] = deviceClientId
            host.runFor(Device("phone"))
            val session = host.answerOpen(SidecarCoreState("unenrolled", reason))
            assertEquals(reason, listOf("enroll:phone"), session.calls.filter { it.startsWith("enroll") })

            // refused: the sdk's message, never a second try in this session
            session.enrollAnswers.single()(SidecarAnswer.Refused(code = "", message = "api refused the sidecar's client"))
            host.runPosted()
            assertEquals(
                reason,
                SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED, "api refused the sidecar's client"),
                host.state,
            )
            session.listener.onEvent(stateEvent("unenrolled", reason))
            host.runPosted()
            assertEquals(reason, 1, session.calls.count { it.startsWith("enroll") })

            // the next foreground tries once more
            host.lifecycle.setForeground(false)
            host.lifecycle.setForeground(true)
            session.settle!!()
            host.runPosted()
            val next = host.answerOpen(SidecarCoreState("unenrolled", reason))
            assertEquals(reason, 1, next.calls.count { it.startsWith("enroll") })
        }
    }

    @Test
    fun anEnrollmentRefusedNotPreviewIsUnavailableForThisNetwork() {
        val host = Host()
        host.runFor(Device("phone"))
        val session = host.answerOpen(unenrolled)

        session.enrollAnswers.single()(
            SidecarAnswer.Refused(code = "not_preview", message = "This network cannot hold sidecar clients yet."),
        )
        host.runPosted()

        assertEquals(
            SidecarHostState.Unavailable(
                SidecarHostState.UNAVAILABLE_NOT_PREVIEW,
                "This network cannot hold sidecar clients yet.",
            ),
            host.state,
        )
        assertNull(host.records.enrolled[networkId])
        assertEquals("This network cannot hold sidecar clients yet.", host.detail.message)
    }

    @Test
    fun anEnrollmentThatWaitsOnPeopleDidNotEnroll() {
        val host = Host()
        host.runFor(Device("phone"))
        val session = host.answerOpen(unenrolled)

        session.enrollAnswers.single()(SidecarAnswer.ApprovalPending("8c9d0e1f-2a3b-4c5d-8e6f-7a8b9c0d1e2f"))
        host.runPosted()

        assertNull(host.records.enrolled[networkId])
        assertEquals(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED, (host.state as SidecarHostState.Unavailable).code)
    }

    @Test
    fun aLostKeyStoreARevokedSidecarAndAnUnknownStateNeverEnroll() {
        for ((core, expected) in listOf(
            SidecarCoreState("unenrolled", "keystore_lost") to SidecarHostState.Unenrolled("keystore_lost"),
            SidecarCoreState("unenrolled", "a_newer_reason") to SidecarHostState.Unenrolled("a_newer_reason"),
            SidecarCoreState("revoked", "signed") to SidecarHostState.Revoked,
            SidecarCoreState("paused", "") to SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
        )) {
            val host = Host()
            host.runFor(Device("phone"), client = newDeviceClientId)
            val session = host.answerOpen(core)
            assertFalse(core.toString(), session.calls.any { it.startsWith("enroll") })
            assertEquals(core.toString(), expected, host.state)
        }
    }

    @Test
    fun aLockedKeychainGetsOneUnlockAndOneThatStaysLockedReadsKeystoreFailed() {
        val host = Host()
        host.runFor(Device("phone"))
        val session = host.answerOpen(locked)

        assertEquals(listOf("forwarding:phone", "checkClock", "unlock"), session.calls)
        assertEquals(SidecarHostState.Locked, host.state)

        session.unlockAnswers.single()(SidecarAnswer.Refused(code = "", message = "the key store failed"))
        host.runPosted()
        assertEquals(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_KEYSTORE_FAILED, "the key store failed"),
            host.state,
        )
        // a state event asks nothing more of the key store
        session.listener.onEvent(stateEvent("locked"))
        host.runPosted()
        assertEquals(1, session.unlockAnswers.size)

        // the user's next unlock tries again, and an opened keychain moves on
        host.lifecycle.setUserUnlocked(false)
        host.lifecycle.setUserUnlocked(true)
        session.settle!!()
        host.runPosted()
        val reopened = host.answerOpen(locked)
        assertEquals(1, reopened.unlockAnswers.size)
        reopened.core = unenrolled
        reopened.unlockAnswers.single()(SidecarAnswer.Done("unenrolled"))
        host.runPosted()
        assertTrue(reopened.calls.contains("enroll:phone"))
        assertEquals(SidecarHostState.Unenrolled(""), host.state)
    }

    @Test
    fun anOpenThatFailsIsUnavailableUntilTheNextForeground() {
        val host = Host()
        host.runFor(Device("phone"))
        host.opens.single().answer(SidecarOpenResult.Failed("a local sidecar's StateDir must be an absolute directory"))
        host.runPosted()

        assertEquals(
            SidecarHostState.Unavailable(
                SidecarHostState.UNAVAILABLE_OPEN_FAILED,
                "a local sidecar's StateDir must be an absolute directory",
            ),
            host.state,
        )
        // no loop: nothing opens again until the next foreground
        host.lifecycle.setGateOpen(true)
        host.lifecycle.setAccount(account(Device("phone")))
        assertEquals(1, host.opens.size)
        host.lifecycle.setForeground(false)
        host.lifecycle.setForeground(true)
        assertEquals(2, host.opens.size)
        assertEquals(SidecarHostState.Starting, host.state)
    }

    @Test
    fun closingSessionRevokesAQueuedReadBeforeTheHandleIsCleared() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val first = host.answerOpen(online)
        val readReady = CountDownLatch(1)
        val closeEntered = CountDownLatch(1)
        val worker = Executors.newSingleThreadExecutor()
        var reads = 0

        try {
            val queuedRead = worker.submit(Runnable {
                val currentBeforeClose = host.lifecycle.isCurrentSession(first)
                readReady.countDown()
                assertTrue(currentBeforeClose)
                assertTrue("close did not enter", closeEntered.await(5, TimeUnit.SECONDS))
                assertSame(first, host.sessionChanges.last())
                if (host.lifecycle.isCurrentSession(first)) {
                    reads++
                }
            })
            assertTrue("read was not queued", readReady.await(5, TimeUnit.SECONDS))
            first.onCloseEntry = {
                assertFalse(first.closed)
                assertNull(first.settle)
                closeEntered.countDown()
                queuedRead.get(5, TimeUnit.SECONDS)
                assertEquals(0, reads)
            }

            host.lifecycle.setForeground(false)
            assertEquals(listOf(first, null), host.sessionChanges)
            assertFalse(host.lifecycle.isCurrentSession(first))

            host.lifecycle.setForeground(true)
            assertEquals(1, host.opens.size)
            first.settle!!()
            assertEquals(1, host.opens.size)
            host.runPosted()
            assertEquals(2, host.opens.size)
            assertEquals(host.opens.first().instance, host.opens.last().instance)
            val replacement = host.answerOpen(online)
            assertSame(replacement, host.sessionChanges.last())
            assertTrue(host.lifecycle.isCurrentSession(replacement))
            assertFalse(host.lifecycle.isCurrentSession(first))
        } finally {
            first.onCloseEntry = null
            closeEntered.countDown()
            worker.shutdownNow()
            assertTrue("read worker did not stop", worker.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun anAnswerOrAnEventOfAClosedSessionIsDropped() {
        val host = Host()
        host.runFor(Device("phone"))
        val session = host.answerOpen(unenrolled)
        val enrolled = session.enrollAnswers.single()

        host.lifecycle.setForeground(false)
        enrolled(SidecarAnswer.Done("0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"))
        session.listener.onEvent(stateEvent("online"))
        host.runPosted()

        // the answer came after the close: nothing is recorded or shown
        assertNull(host.records.enrolled[networkId])
        assertTrue(host.events.isEmpty())
        assertEquals(SidecarHostState.Paused, host.state)

        // a Sidecar that opens after its session was closed closes at once
        host.lifecycle.setForeground(true)
        session.settle!!()
        host.runPosted()
        val late = host.opens.last()
        host.lifecycle.setForeground(false)
        val lateSession = host.answerOpen(online, late)
        assertTrue(lateSession.closed)
        assertEquals(SidecarHostState.Paused, host.state)
        assertNull(host.sessionChanges.last())
    }

    @Test
    fun anInstanceOpensAgainOnlyOnceItsCloseHasSettled() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)

        // Close returns before the core's teardown ends: no second core on
        // the state directory until the close settles
        host.lifecycle.setForeground(false)
        host.lifecycle.setForeground(true)
        assertEquals(1, host.opens.size)
        assertEquals(SidecarHostState.Starting, host.state)

        session.settle!!()
        assertEquals(1, host.opens.size)
        host.runPosted()
        assertEquals(2, host.opens.size)
        host.answerOpen(online)
        assertEquals(SidecarHostState.Online, host.state)
    }

    @Test
    fun anOpenInFlightHoldsItsInstanceAndALateSidecarClosesAndHoldsIt() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val first = host.opens.single()

        // the first open has not answered: the next foreground waits for it
        host.lifecycle.setForeground(false)
        host.lifecycle.setForeground(true)
        assertEquals(1, host.opens.size)

        // it opens after its session was closed: it closes at once, and its
        // close holds the instance until it settles
        val late = host.answerOpen(online, first)
        assertTrue(late.closed)
        assertEquals(1, host.opens.size)
        assertEquals(SidecarHostState.Starting, host.state)

        late.settle!!()
        host.runPosted()
        assertEquals(2, host.opens.size)
    }

    @Test
    fun anOpenThatFailedHoldsNothing() {
        val host = Host()
        host.runFor(Device("phone"))
        val first = host.opens.single()
        host.lifecycle.setForeground(false)
        host.lifecycle.setForeground(true)
        assertEquals(1, host.opens.size)

        first.answer(SidecarOpenResult.Failed("the sdk refused"))
        host.runPosted()
        // nothing of the instance is in flight now, so the wanted Sidecar opens
        assertEquals(2, host.opens.size)
    }

    @Test
    fun anotherNetworksInstanceDoesNotWaitForThisOnesClose() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)

        host.lifecycle.setAccount(account(Device("phone"), network = otherNetworkId, client = newDeviceClientId))

        // the first instance's close has not settled, and the other's opens at once
        assertTrue(session.closed)
        assertNotNull(session.settle)
        assertEquals(2, host.opens.size)
        assertEquals("9d8c7b6a5f4e4d3c8b2a1f0e9d8c7b6a", host.opens.last().instance)
    }

    @Test
    fun eventsReachTheHostAndAStateEventReadsTheStateAgain() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(offline)

        val approval = sidecarHostEventOf(
            kind = SidecarHostEvent.KIND_APPROVAL_PENDING,
            generation = 1,
            values = listOf(SidecarHostEvent.FIELD_APPROVAL_ID to "8c9d0e1f-2a3b-4c5d-8e6f-7a8b9c0d1e2f"),
        )
        session.listener.onEvent(approval)
        session.core = online
        session.listener.onEvent(stateEvent("online"))
        assertTrue(host.events.isEmpty())
        assertEquals(SidecarHostState.Offline(""), host.state)

        host.runPosted()
        assertEquals(listOf("approval_pending", "state"), host.events.map { it.kind })
        assertEquals(
            "8c9d0e1f-2a3b-4c5d-8e6f-7a8b9c0d1e2f",
            host.events.first().fields[SidecarHostEvent.FIELD_APPROVAL_ID],
        )
        assertEquals(SidecarHostState.Online, host.state)
        assertEquals("online", host.detail.coreState)
    }

    @Test
    fun theSameSignInOnANewDeviceObjectMovesTheVpnComponentWithoutAReopen() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)

        host.lifecycle.setAccount(account(Device("phone-restarted")))

        assertEquals(1, host.opens.size)
        assertFalse(session.closed)
        assertEquals("forwarding:phone-restarted", session.calls.last())
    }

    @Test
    fun theDetailCarriesTheCoresNamesAndTheSidecarsId() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(SidecarCoreState("offline", "subprotocol_store_failed"))

        assertEquals(SidecarHostState.Offline("subprotocol_store_failed"), host.state)
        assertEquals(
            SidecarHostDetail(coreState = "offline", coreReason = "subprotocol_store_failed"),
            host.detail,
        )
        session.id = "0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"
        session.core = online
        session.listener.onEvent(stateEvent("online"))
        host.runPosted()
        assertEquals(SidecarHostDetail(coreState = "online", sidecarId = session.id), host.detail)
    }

    @Test
    fun endingTheHostClosesTheSidecarForGood() {
        val host = Host()
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)

        host.lifecycle.end()
        assertTrue(session.closed)
        assertEquals(SidecarHostState.Off, host.state)
        host.lifecycle.setForeground(false)
        host.lifecycle.setForeground(true)
        assertEquals(1, host.opens.size)
        assertSame(null, host.sessionChanges.last())
    }

    @Test
    fun aColdFillOpensOnlyForAnEnrolledUnlockedSignInAndClosesOnRelease() {
        val host = Host()
        val device = Device("phone")
        host.lifecycle.setFillWindow(true)
        host.lifecycle.setAccount(account(device))
        host.lifecycle.setGateOpen(true)
        host.lifecycle.setUserUnlocked(true)
        assertTrue(host.opens.isEmpty())
        host.lifecycle.setGateOpen(false)
        host.records.enrolled[networkId] = deviceClientId
        host.lifecycle.setUserUnlocked(false)
        host.lifecycle.setGateOpen(true)
        assertTrue(host.opens.isEmpty())
        host.lifecycle.setUserUnlocked(true)
        assertEquals(SidecarSessionKind.FILL_WINDOW, host.opens.single().kind)
        val session = host.answerOpen(offline)
        assertSame(session, host.fillChanges.single())
        assertTrue(session.calls.isEmpty())
        assertTrue(host.sessionChanges.isEmpty())
        assertTrue(host.windowChanges.isEmpty())
        assertEquals(SidecarHostState.Paused, host.state)
        host.lifecycle.setFillWindow(false)
        assertTrue(session.closed)
        assertEquals(listOf(session, null), host.fillChanges)
    }

    @Test
    fun aClosedGateRetiresTheFillAndAForegroundFillKeepsTheApp() {
        val cold = Host()
        cold.enrolledInTheBackground(Device("phone"))
        cold.lifecycle.setFillWindow(true)
        val session = cold.answerOpen(online)
        cold.lifecycle.setGateOpen(false)
        assertTrue(session.closed)
        assertNull(cold.fillChanges.last())
        val warm = Host()
        warm.runFor(Device("tablet"))
        val app = warm.answerOpen(online)
        warm.lifecycle.setFillWindow(true)
        warm.lifecycle.setFillWindow(false)
        assertTrue(warm.fillChanges.isEmpty())
        assertFalse(app.closed)
        assertEquals(1, warm.opens.size)
    }

    // ---- a search window the OS granted (§18.7)

    // a phone whose sidecar this sign-in enrolled, in the background
    private fun Host.enrolledInTheBackground(device: Device) {
        records.enrolled[networkId] = deviceClientId
        lifecycle.setUserUnlocked(true)
        lifecycle.setGateOpen(true)
        lifecycle.setAccount(account(device))
    }

    @Test
    fun aSearchWindowOpensASmallSidecarInTheBackgroundThatNoScreenSees() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        assertTrue(host.opens.isEmpty())

        host.lifecycle.setSearchWindow(true)
        val open = host.opens.single()
        assertEquals(SidecarSessionKind.SEARCH_WINDOW, open.kind)
        assertEquals("2f0c9a4e7b1d4c3a9e5f0a1b2c3d4e5f", open.instance)
        val session = host.answerOpen(online)

        // only the window hears of it, and the person's state stays paused
        assertEquals(listOf<SidecarSession<Device>?>(session), host.windowChanges)
        assertTrue(host.sessionChanges.isEmpty())
        assertEquals(SidecarHostState.Paused, host.state)
        // it is not handed the VPN component, enrolled, unlocked or told of the clock
        assertTrue(session.calls.isEmpty())
        // and its events go to no screen
        session.listener.onEvent(stateEvent("offline"))
        session.listener.onClockChanged()
        host.runPosted()
        assertTrue(host.events.isEmpty())
        assertTrue(session.calls.isEmpty())

        // the window's end closes it, keeping its state
        host.lifecycle.setSearchWindow(false)
        assertTrue(session.closed)
        assertEquals(listOf(session, null), host.windowChanges)
        assertEquals(listOf("close"), session.calls)
    }

    @Test
    fun aWindowOpensNothingForASidecarThisSignInDidNotEnroll() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        // never enrolled
        host.records.enrolled.clear()
        host.lifecycle.setSearchWindow(true)
        assertTrue(host.opens.isEmpty())
        // enrolled under an earlier sign-in's device client
        host.records.enrolled[networkId] = newDeviceClientId
        host.lifecycle.setSearchWindow(false)
        host.lifecycle.setSearchWindow(true)
        assertTrue(host.opens.isEmpty())
        // and nothing with the gate closed
        host.records.enrolled[networkId] = deviceClientId
        host.lifecycle.setGateOpen(false)
        host.lifecycle.setSearchWindow(false)
        host.lifecycle.setSearchWindow(true)
        assertTrue(host.opens.isEmpty())
        assertEquals(SidecarHostState.Off, host.state)
    }

    @Test
    fun inTheForegroundAWindowChangesNothing() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)
        host.lifecycle.setSearchWindow(true)
        host.lifecycle.setSearchWindow(false)
        assertEquals(1, host.opens.size)
        assertEquals(SidecarSessionKind.APP, host.opens.single().kind)
        assertFalse(session.closed)
        assertTrue(host.windowChanges.isEmpty())
        assertEquals(SidecarHostState.Online, host.state)
    }

    @Test
    fun theAppComingToTheForegroundClosesTheWindowsSidecarAndOpensItsOwnOnceThatSettles() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        host.lifecycle.setSearchWindow(true)
        val window = host.answerOpen(online)

        host.lifecycle.setForeground(true)
        assertTrue(window.closed)
        assertEquals(listOf(window, null), host.windowChanges)
        // two cores never run on one state directory
        assertEquals(1, host.opens.size)
        assertEquals(SidecarHostState.Starting, host.state)
        window.settle!!()
        host.runPosted()
        assertEquals(SidecarSessionKind.APP, host.opens.last().kind)
        val app = host.answerOpen(online)
        assertEquals(listOf<SidecarSession<Device>?>(app), host.sessionChanges)
        assertEquals(listOf("forwarding:phone", "checkClock"), app.calls)

        // back in the background with the window still open, the window's
        // own Sidecar opens again once the app's has settled
        host.lifecycle.setForeground(false)
        assertTrue(app.closed)
        assertEquals(listOf(app, null), host.sessionChanges)
        app.settle!!()
        host.runPosted()
        assertEquals(SidecarSessionKind.SEARCH_WINDOW, host.opens.last().kind)
    }

    @Test
    fun aWindowsSidecarThatOpensAfterTheWindowEndedClosesAtOnce() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        host.lifecycle.setSearchWindow(true)
        host.lifecycle.setSearchWindow(false)
        val late = host.answerOpen(online)
        assertTrue(late.closed)
        assertTrue(host.windowChanges.isEmpty())
    }

    // ---- a vendor wake's window the OS granted (§18.7's wake pushes)

    @Test
    fun aWakeWindowOpensTheCoreAloneInTheBackgroundThatNoScreenSees() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        host.lifecycle.setWakeWindow(true)
        val open = host.opens.single()
        assertEquals(SidecarSessionKind.WAKE_WINDOW, open.kind)
        assertEquals("2f0c9a4e7b1d4c3a9e5f0a1b2c3d4e5f", open.instance)
        val session = host.answerOpen(online)

        // only the wake hears of it; the person's state stays paused
        assertEquals(listOf<SidecarSession<Device>?>(session), host.wakeWindowChanges)
        assertTrue(host.windowChanges.isEmpty())
        assertTrue(host.sessionChanges.isEmpty())
        assertEquals(SidecarHostState.Paused, host.state)
        // not handed the VPN component, enrolled, unlocked or told of the clock
        assertTrue(session.calls.isEmpty())
        session.listener.onEvent(stateEvent("offline"))
        host.runPosted()
        assertTrue(host.events.isEmpty())

        // the wake's end closes it, keeping its state
        host.lifecycle.setWakeWindow(false)
        assertTrue(session.closed)
        assertEquals(listOf(session, null), host.wakeWindowChanges)
        assertEquals(listOf("close"), session.calls)
    }

    @Test
    fun aWakeWindowOpensNothingForASidecarThisSignInDidNotEnrollOrWithTheGateClosed() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        host.records.enrolled[networkId] = newDeviceClientId
        host.lifecycle.setWakeWindow(true)
        assertTrue(host.opens.isEmpty())
        host.records.enrolled.clear()
        host.lifecycle.setWakeWindow(false)
        host.lifecycle.setWakeWindow(true)
        assertTrue(host.opens.isEmpty())
        host.records.enrolled[networkId] = deviceClientId
        host.lifecycle.setGateOpen(false)
        host.lifecycle.setWakeWindow(false)
        host.lifecycle.setWakeWindow(true)
        assertTrue(host.opens.isEmpty())
        assertEquals(SidecarHostState.Off, host.state)
    }

    @Test
    fun inTheForegroundAWakeWindowChangesNothing() {
        val host = Host()
        host.records.enrolled[networkId] = deviceClientId
        host.runFor(Device("phone"))
        val session = host.answerOpen(online)
        host.lifecycle.setWakeWindow(true)
        host.lifecycle.setWakeWindow(false)
        assertEquals(SidecarSessionKind.APP, host.opens.single().kind)
        assertFalse(session.closed)
        assertTrue(host.wakeWindowChanges.isEmpty())
    }

    @Test
    fun anOpenSearchWindowServesAWakeAndOneThatOpensDuringAWakeWindowReplacesIt() {
        val host = Host()
        host.enrolledInTheBackground(Device("phone"))
        // a search window first: the wake's window opens nothing more
        host.lifecycle.setSearchWindow(true)
        val search = host.answerOpen(online)
        host.lifecycle.setWakeWindow(true)
        assertEquals(1, host.opens.size)
        assertFalse(search.closed)
        assertTrue(host.wakeWindowChanges.isEmpty())
        // the search window's end leaves the wake's: its own Sidecar opens once the search one settles
        host.lifecycle.setSearchWindow(false)
        assertTrue(search.closed)
        search.settle!!()
        host.runPosted()
        assertEquals(SidecarSessionKind.WAKE_WINDOW, host.opens.last().kind)
        val wake = host.answerOpen(online)
        assertEquals(listOf<SidecarSession<Device>?>(wake), host.wakeWindowChanges)

        // a search window during the wake's replaces its Sidecar, as any change of kind
        host.lifecycle.setSearchWindow(true)
        assertTrue(wake.closed)
        assertEquals(listOf(wake, null), host.wakeWindowChanges)
        wake.settle!!()
        host.runPosted()
        assertEquals(SidecarSessionKind.SEARCH_WINDOW, host.opens.last().kind)
    }
}
