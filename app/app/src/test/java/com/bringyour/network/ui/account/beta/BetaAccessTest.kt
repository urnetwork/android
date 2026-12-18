package com.bringyour.network.ui.account.beta

import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarGateStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beta over a fake sdk and the real sidecar gate: Burner and Bot (the
 * gate) off for a non-member and on for a member (Q1); leaving turns them
 * off and touches nothing else (Q19); the four events with the right fields;
 * and a build without the switch follows, asks and sends nothing (Q15).
 */
class BetaAccessTest {

    private class FakeSdk : BetaSdk {
        var network: ((String?) -> Unit)? = null
        val availabilityReads = mutableListOf<(Boolean?) -> Unit>()
        val requests = mutableListOf<(BetaCallResult) -> Unit>()
        val leaves = mutableListOf<(BetaCallResult) -> Unit>()
        val events = mutableListOf<BetaEvent>()
        var initialNetwork: String? = "n1"

        var generation = 0

        override fun followNetwork(onChange: (String?, () -> Boolean) -> Unit) {
            network = { id ->
                val owner = ++generation
                onChange(id) { id != null && generation == owner }
            }
            network!!(initialNetwork)
        }

        override fun readAvailability(answer: (Boolean?) -> Unit) {
            availabilityReads += answer
        }

        override fun request(answer: (BetaCallResult) -> Unit) {
            requests += answer
        }

        override fun leave(answer: (BetaCallResult) -> Unit) {
            leaves += answer
        }

        override fun send(event: BetaEvent) {
            events += event
        }
    }

    // the switch's store, which the beta never reads or writes
    private class Store : SidecarGateStore {
        var touched = 0
        override fun readDeveloperShell(): Boolean {
            touched += 1
            return false
        }

        override fun writeDeveloperShell(open: Boolean) {
            touched += 1
        }
    }

    private val sdk = FakeSdk()
    private val store = Store()
    private val gate = SidecarAppGate(developerSwitchAllowed = false, store = store, testChannel = true)

    private fun access(testChannel: Boolean = true) =
        BetaAccess(testChannel = testChannel, sdk = sdk, gate = gate, post = { it() })

    private val request = EarlyAccessState(EarlyAccessView.REQUEST)
    private val waiting = EarlyAccessState(EarlyAccessView.WAITING, place = BetaPlace(4L, 10L))
    private val admitted = EarlyAccessState(
        EarlyAccessView.ADMITTED,
        testflightUrl = "https://testflight.example/join/abc",
        playUrl = "https://play.example/apps/testing/app",
    )

    private fun member(access: BetaAccess) {
        access.beginPlanRead()?.invoke(admitted)
        assertEquals(1, sdk.availabilityReads.size)
        sdk.availabilityReads.removeAt(0)(true)
    }

    @Test
    fun aNonMembersBurnerAndBotStayOff() {
        val access = access()
        for (state in listOf(request, waiting, EarlyAccessState(EarlyAccessView.GUEST))) {
            access.beginPlanRead()?.invoke(state)
            assertFalse(gate.open.value)
            assertFalse(access.status.value.member)
            assertTrue(access.status.value.preview)
        }
        assertTrue("no availability read for a non-member", sdk.availabilityReads.isEmpty())
    }

    @Test
    fun aMembersBurnerAndBotTurnOn() {
        val access = access()
        member(access)

        assertTrue(gate.open.value)
        assertTrue(access.status.value.member)
        assertFalse(access.status.value.preview)
    }

    @Test
    fun anAdmittedAccountTheServerDoesNotServeStaysOff() {
        val access = access()
        access.beginPlanRead()?.invoke(admitted)
        sdk.availabilityReads.removeAt(0)(false)
        assertFalse(gate.open.value)

        access.beginPlanRead()?.invoke(admitted)
        assertEquals(1, sdk.availabilityReads.size)
        sdk.availabilityReads.removeAt(0)(true)
        assertTrue(gate.open.value)
        access.beginPlanRead()?.invoke(admitted)
        sdk.availabilityReads.removeAt(0)(null)
        assertFalse(gate.open.value)
    }

    @Test
    fun aFailedAvailabilityReadIsNoAnswer() {
        val access = access()
        access.beginPlanRead()?.invoke(admitted)
        sdk.availabilityReads.removeAt(0)(null)
        assertFalse(gate.open.value)

        // asked again at the next plan read
        access.beginPlanRead()?.invoke(admitted)
        assertEquals(1, sdk.availabilityReads.size)
        sdk.availabilityReads.removeAt(0)(true)
        assertTrue(gate.open.value)
    }

    @Test
    fun leavingTheBetaTurnsThemOffAndTouchesNothingElse() {
        val access = access()
        member(access)
        assertTrue(gate.open.value)
        var answered: BetaCallResult? = null

        assertTrue(access.leave { answered = it })
        assertTrue("open until the server takes it", gate.open.value)
        sdk.leaves.removeAt(0)(BetaCallResult.TAKEN)

        assertEquals(BetaCallResult.TAKEN, answered)
        assertFalse(gate.open.value)
        assertEquals(listOf<BetaEvent>(BetaEvent.Left(fromBeta = true)), sdk.events)
        // the gate closing is the whole effect: the switch's store untouched,
        // and no call but the leave (the host keeps its files at a close)
        assertEquals(0, store.touched)
        assertTrue(sdk.requests.isEmpty())

        // the next plan read shows the request card again
        access.beginPlanRead()?.invoke(request)
        assertFalse(gate.open.value)
        assertEquals(EarlyAccessView.REQUEST, access.status.value.state.view)
    }

    @Test
    fun leavingTheWaitlistSaysSo() {
        val access = access()
        access.beginPlanRead()?.invoke(waiting)

        assertTrue(access.leave {})
        sdk.leaves.removeAt(0)(BetaCallResult.TAKEN)

        assertEquals(listOf<BetaEvent>(BetaEvent.Left(fromBeta = false)), sdk.events)
    }

    @Test
    fun aLeaveTheServerDidNotTakeChangesNothing() {
        val access = access()
        member(access)

        access.leave {}
        sdk.leaves.removeAt(0)(BetaCallResult.FAILED)

        assertTrue(gate.open.value)
        assertTrue(sdk.events.isEmpty())
    }

    @Test
    fun thereIsNothingToLeaveOrAskOutOfState() {
        val access = access()
        access.beginPlanRead()?.invoke(request)
        assertFalse(access.leave {})

        access.beginPlanRead()?.invoke(waiting)
        assertFalse(access.request {})

        assertTrue(sdk.leaves.isEmpty())
        assertTrue(sdk.requests.isEmpty())
        assertTrue(sdk.events.isEmpty())
    }

    @Test
    fun onlyAnAcceptedRequestForTheCurrentSignInCountsOnce() {
        val access = access()
        access.beginPlanRead()?.invoke(request)
        var answered: BetaCallResult? = null

        assertTrue(access.request { answered = it })
        assertTrue(sdk.events.isEmpty())
        assertEquals(1, sdk.requests.size)
        val answer = sdk.requests.removeAt(0)
        answer(BetaCallResult.TAKEN)
        answer(BetaCallResult.TAKEN)

        assertEquals(BetaCallResult.TAKEN, answered)
        assertEquals(listOf<BetaEvent>(BetaEvent.Requested), sdk.events)
        assertFalse(gate.open.value)
    }

    @Test
    fun refusedFailedAndRetiredRequestsSendNoEvent() {
        val access = access()
        for (result in listOf(BetaCallResult.GUEST, BetaCallResult.REFUSED, BetaCallResult.FAILED)) {
            access.beginPlanRead()!!(request)
            var answered: BetaCallResult? = null
            assertTrue(access.request { answered = it })
            sdk.requests.removeAt(0)(result)
            assertEquals(result, answered)
        }
        access.beginPlanRead()!!(request)
        assertTrue(access.request { error("retired request") })
        sdk.network!!("n1")
        sdk.requests.single()(BetaCallResult.TAKEN)
        assertTrue(sdk.events.isEmpty())
    }

    @Test
    fun theCardAndLinkEvents() {
        val access = access()
        access.beginPlanRead()!!(request)
        access.cardShown(access.activeSignIn.value)
        // a tap counts only from a member, and ur.io/app is no beta link
        access.linkTapped(BetaLink(BetaLinkPlatform.APPLE, "https://testflight.example/join/abc"))
        member(access)
        access.linkTapped(BetaLink(BetaLinkPlatform.APPLE, "https://testflight.example/join/abc"))
        access.linkTapped(BetaLink(BetaLinkPlatform.ANDROID, "https://play.example/apps/testing/app"))
        access.linkTapped(BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL))

        assertEquals(
            listOf(BetaEvent.CardShown, BetaEvent.LinkTapped("ios"), BetaEvent.LinkTapped("android")),
            sdk.events,
        )
    }

    @Test
    fun aDelayedPresentationCountsOnlyForItsCurrentSignInAndVisibleCard() {
        val access = access()
        access.beginPlanRead()!!(request)
        val retired = access.activeSignIn.value
        sdk.network!!("n1")
        access.cardShown(access.activeSignIn.value)
        access.beginPlanRead()!!(waiting)
        access.cardShown(retired)
        member(access)
        access.cardShown(retired)
        assertTrue(sdk.events.isEmpty())
    }

    @Test
    fun anotherSignInClosesTheGate() {
        val access = access()
        member(access)
        assertTrue(gate.open.value)

        sdk.network!!("n2")
        assertFalse(gate.open.value)
        assertEquals(BetaStatus.NONE, access.status.value)

        member(access)
        assertTrue(gate.open.value)
        sdk.network!!(null)
        assertFalse(gate.open.value)
    }

    @Test
    fun theFirstPlanReadFindsTheAccountItIsFor() {
        // the network is followed at construction, before any plan read
        val access = access()
        access.beginPlanRead()?.invoke(request)
        assertEquals(EarlyAccessView.REQUEST, access.status.value.state.view)
    }

    @Test
    fun aBuildWithoutTheSwitchFollowsAsksAndSendsNothing() {
        val access = access(testChannel = false)

        assertEquals(null, sdk.network)
        for (state in listOf(request, waiting, admitted)) {
            access.beginPlanRead()?.invoke(state)
            assertEquals(BetaStatus.NONE, access.status.value)
        }
        access.cardShown(access.activeSignIn.value)
        assertFalse(access.request {})
        assertFalse(access.leave {})
        access.linkTapped(BetaLink(BetaLinkPlatform.APPLE, "https://testflight.example/join/abc"))

        assertFalse(gate.open.value)
        assertTrue(sdk.availabilityReads.isEmpty())
        assertTrue(sdk.requests.isEmpty())
        assertTrue(sdk.leaves.isEmpty())
        assertTrue(sdk.events.isEmpty())
        assertEquals(0, store.touched)
    }

    @Test
    fun aLeaveDropsTheMembersLinksAndAnyLateAvailabilityAnswer() {
        val access = access()
        access.beginPlanRead()?.invoke(admitted)
        val stale = sdk.availabilityReads.removeAt(0)
        assertTrue(access.leave {})
        sdk.leaves.removeAt(0)(BetaCallResult.TAKEN)
        stale(true)
        assertFalse(gate.open.value)
        assertFalse(access.status.value.state.isAdmitted)
        assertEquals("", access.status.value.state.testflightUrl)
    }

    @Test
    fun anotherSignInCannotActOnAnAnswerFromTheOldOne() {
        val access = access()
        member(access)
        var calls = 0
        assertTrue(access.leave { calls += 1 })
        sdk.network!!(null)
        sdk.network!!("n1")
        member(access)
        sdk.leaves.removeAt(0)(BetaCallResult.TAKEN)
        assertTrue(gate.open.value)
        assertTrue(sdk.events.isEmpty())
        assertEquals(0, calls)
    }

    @Test
    fun anOldAvailabilityAnswerCannotOpenANewSignInOfTheSameNetwork() {
        val access = access()
        access.beginPlanRead()?.invoke(admitted)
        val stale = sdk.availabilityReads.removeAt(0)
        sdk.network!!(null)
        sdk.network!!("n1")
        access.beginPlanRead()?.invoke(admitted)
        stale(true)
        assertFalse(gate.open.value)
        sdk.availabilityReads.removeAt(0)(true)
        assertTrue(gate.open.value)
    }

    @Test
    fun aNewSignInOnTheSameNetworkStartsClosedEvenWithoutAnInterveningSignOut() {
        val access = access()
        member(access)
        val priorPlan = access.beginPlanRead()!!
        access.beginPlanRead()!!(admitted)
        val priorAvailability = sdk.availabilityReads.removeAt(0)
        assertTrue(access.leave { error("retired leave") })

        sdk.network!!("n1")
        assertFalse(gate.open.value)
        assertEquals(BetaAction.IDLE, access.action.value)
        assertEquals(BetaStatus.NONE, access.status.value)
        priorPlan(admitted)
        assertTrue(sdk.availabilityReads.isEmpty())
        access.beginPlanRead()!!(admitted)
        priorAvailability(true)
        assertFalse(gate.open.value)
        sdk.availabilityReads.single()(true)
        sdk.leaves.single()(BetaCallResult.TAKEN)
        assertTrue(sdk.events.isEmpty())
        assertTrue(gate.open.value)
    }

    @Test
    fun aSameNetworkSignInCannotInheritAConfirmOrAnOutstandingRequest() {
        val access = access()
        member(access)
        access.askLeave()
        sdk.network!!("n1")
        assertEquals(BetaAction.IDLE, access.action.value)
        assertFalse(access.leave {})
        access.beginPlanRead()!!(request)
        assertTrue(access.request { error("retired request") })
        sdk.network!!("n1")
        sdk.requests.single()(BetaCallResult.TAKEN)
        assertEquals(BetaStatus.NONE, access.status.value)
        assertEquals(BetaAction.IDLE, access.action.value)
    }

    @Test
    fun aRetiredOwnerCannotActWhileTheObserverIsStillQueued() {
        val access = access()
        member(access)
        val oldPlan = access.beginPlanRead()!!
        val link = BetaLink(BetaLinkPlatform.APPLE, admitted.testflightUrl)
        oldPlan(admitted)
        sdk.generation++
        gate.refreshBetaMember()
        assertFalse(gate.open.value)
        assertEquals(null, access.beginPlanRead())
        oldPlan(request)
        access.askLeave()
        assertEquals(BetaAction.IDLE, access.action.value)
        assertFalse(access.leave {})
        assertFalse(access.linkTapped(link))
        sdk.availabilityReads.single()(true)
        assertFalse(gate.open.value)
        assertTrue(sdk.events.isEmpty())
        sdk.network!!("n1")
        assertEquals(BetaStatus.NONE, access.status.value)
    }

    @Test
    fun retiredRequestsAndLeaveRepliesNeverPublishBeforeTheObserverRuns() {
        val access = access()
        access.beginPlanRead()!!(request)
        sdk.generation++
        assertFalse(access.request {})
        access.cardShown(access.activeSignIn.value)
        assertTrue(sdk.events.isEmpty())

        sdk.network!!("n1")
        member(access)
        assertTrue(access.leave { error("retired leave") })
        sdk.generation++
        sdk.leaves.single()(BetaCallResult.TAKEN)
        assertTrue(sdk.events.isEmpty())
        gate.refreshBetaMember()
        assertFalse(gate.open.value)
    }

    @Test
    fun aStaleBalanceAnswerNeverShowsLinksOrOpensTheGate() {
        val access = access()
        val old = access.beginPlanRead()!!
        sdk.network!!("n2")
        old(admitted)
        assertEquals(BetaStatus.NONE, access.status.value)
        assertTrue(sdk.availabilityReads.isEmpty())
        member(access)
        val beforeLeave = access.beginPlanRead()!!
        access.leave {}
        sdk.leaves.removeAt(0)(BetaCallResult.TAKEN)
        beforeLeave(admitted)
        assertEquals(EarlyAccessView.REQUEST, access.status.value.state.view)
        assertTrue(sdk.availabilityReads.isEmpty())
        assertFalse(gate.open.value)
    }

    @Test
    fun leavingInvalidatesTheOldCardAndOnlyOneTapIsSent() {
        val access = access()
        member(access)
        val link = BetaLink(BetaLinkPlatform.APPLE, admitted.testflightUrl)
        access.askLeave()
        assertEquals(BetaAction.CONFIRMING_LEAVE, access.action.value)
        assertTrue(access.leave {})
        assertFalse(access.leave {})
        assertEquals(1, sdk.leaves.size)
        assertEquals(BetaAction.SENDING, access.action.value)
        sdk.leaves.single()(BetaCallResult.TAKEN)
        assertEquals(BetaAction.IDLE, access.action.value)
        assertFalse(access.linkTapped(link))
        assertFalse(access.linkTapped(BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL)))
    }

    @Test
    fun anotherAccountNeverInheritsALeaveDialogOrSendingState() {
        val access = access()
        member(access)
        access.askLeave()
        sdk.network!!("n2")
        assertEquals(BetaAction.IDLE, access.action.value)
        access.beginPlanRead()!!(request)
        assertTrue(access.request {})
        assertFalse(access.request {})
        sdk.network!!("n3")
        assertEquals(BetaAction.IDLE, access.action.value)
        sdk.requests.single()(BetaCallResult.FAILED)
        assertEquals(BetaAction.IDLE, access.action.value)
    }

    @Test
    fun aGuestRefusalClosesTheGateBeforeANewPlanRead() {
        val access = access()
        member(access)
        assertTrue(access.leave {})
        sdk.leaves.single()(BetaCallResult.GUEST)
        assertEquals(EarlyAccessView.GUEST, access.status.value.state.view)
        assertFalse(gate.open.value)
        assertFalse(access.request {})
        assertTrue(sdk.events.isEmpty())
    }
}
