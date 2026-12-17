package com.bringyour.network.ui.account.beta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beta's decision: Burner and Bot on only with the build's switch, the
 * plan's admitted row and the server's sidecar availability for the signed-in
 * network (Q1); off for anyone else, after a leave, and in a build without
 * the switch (Q15); one account's answer never carried to another.
 */
class BetaMembershipTest {

    private val request = EarlyAccessState(EarlyAccessView.REQUEST)
    private val waiting = EarlyAccessState(EarlyAccessView.WAITING, place = BetaPlace(4L, 10L))
    private val admitted = EarlyAccessState(EarlyAccessView.ADMITTED)

    private fun signedIn(network: String = "n1") = BetaMembership(testChannel = true).apply {
        accountChanged(network)
    }

    @Test
    fun aBuildWithoutTheSwitchNeverTurnsAnythingOn() {
        val membership = BetaMembership(testChannel = false)
        membership.accountChanged("n1")

        assertFalse(membership.planRead("n1", admitted))
        assertFalse(membership.startAvailabilityRead())
        membership.availabilityRead("n1", true)

        assertEquals(BetaStatus.NONE, membership.status.value)
    }

    @Test
    fun aNonMemberHasBurnerAndBotOffAndSeesTheExplainer() {
        for (state in listOf(request, waiting, EarlyAccessState(EarlyAccessView.GUEST))) {
            val membership = signedIn()
            assertFalse("no availability read for ${state.view}", membership.planRead("n1", state))
            val status = membership.status.value
            assertFalse(status.member)
            assertTrue(status.preview)
            assertEquals(state, status.state)
        }
    }

    @Test
    fun aMemberHasBurnerAndBotOnOnceTheServerSaysAvailable() {
        val membership = signedIn()

        assertTrue(membership.planRead("n1", admitted))
        // admitted alone is not enough: the server's availability decides
        assertFalse(membership.status.value.member)
        assertTrue(membership.startAvailabilityRead())
        membership.availabilityRead("n1", true)

        assertTrue(membership.status.value.member)
        assertFalse(membership.status.value.preview)
        // keep the gate stable during the read, then honor a revoked rollout
        assertTrue(membership.planRead("n1", admitted))
        assertTrue(membership.status.value.member)
        assertTrue(membership.startAvailabilityRead())
        membership.availabilityRead("n1", false)
        assertFalse(membership.status.value.member)
    }

    @Test
    fun anAdmittedAccountTheServerDoesNotServeStaysOff() {
        val membership = signedIn()
        membership.planRead("n1", admitted)
        membership.startAvailabilityRead()

        membership.availabilityRead("n1", false)

        assertFalse(membership.status.value.member)
        assertTrue(membership.status.value.preview)
    }

    @Test
    fun aFailedAvailabilityReadKeepsThemOffUntilALaterReadAnswers() {
        val membership = signedIn()
        membership.planRead("n1", admitted)
        assertTrue(membership.startAvailabilityRead())
        // one read out at a time
        assertFalse(membership.startAvailabilityRead())

        membership.availabilityFailed("n1")
        assertFalse(membership.status.value.member)

        // the next plan read asks again
        assertTrue(membership.planRead("n1", admitted))
        assertTrue(membership.startAvailabilityRead())
        membership.availabilityRead("n1", true)
        assertTrue(membership.status.value.member)
    }

    @Test
    fun leavingTurnsThemOff() {
        val membership = signedIn()
        membership.planRead("n1", admitted)
        membership.startAvailabilityRead()
        membership.availabilityRead("n1", true)
        assertTrue(membership.status.value.member)

        // the server took the leave: off at once, before the plan is read again
        membership.membershipChanged()
        assertFalse(membership.status.value.member)

        membership.planRead("n1", request)
        assertFalse(membership.status.value.member)
        assertEquals(EarlyAccessView.REQUEST, membership.status.value.state.view)
    }

    @Test
    fun aPlanThatStopsSayingAdmittedTurnsThemOffAndALateAnswerIsDropped() {
        val membership = signedIn()
        membership.planRead("n1", admitted)
        membership.startAvailabilityRead()
        membership.planRead("n1", waiting)

        membership.availabilityRead("n1", true)

        assertFalse(membership.status.value.member)
    }

    @Test
    fun anotherAccountsReadsAreDropped() {
        val membership = signedIn("n1")

        assertFalse(membership.planRead("n2", admitted))
        assertEquals(EarlyAccessState.HIDDEN, membership.status.value.state)

        membership.planRead("n1", admitted)
        membership.startAvailabilityRead()
        membership.availabilityRead("n2", true)
        assertFalse(membership.status.value.member)
    }

    @Test
    fun aNewSignInStartsFromNothing() {
        val membership = signedIn("n1")
        membership.planRead("n1", admitted)
        membership.startAvailabilityRead()
        membership.availabilityRead("n1", true)
        assertTrue(membership.status.value.member)

        membership.accountChanged("n2")
        assertEquals(BetaStatus.NONE, membership.status.value)

        // and signing out shows nothing
        membership.accountChanged(null)
        assertEquals(BetaStatus.NONE, membership.status.value)
        assertFalse(membership.planRead("n2", admitted))
    }
}
