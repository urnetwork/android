package com.bringyour.network.ui.account.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamDeletionTest {
    private val network = "00000000-0000-0000-0000-000000000001"
    private val member = "00000000-0000-0000-0000-000000000002"
    private val other = "00000000-0000-0000-0000-000000000003"
    private val signIn = Any()
    private val owner = TeamDeleteTarget(signIn, network, "North Fleet", member)

    private var current = true
    private var granted: (() -> Unit)? = null
    private var result: ((TeamDeleteFailure?) -> Unit)? = null
    private val sent = mutableListOf<TeamDeleteTarget>()
    private val deletion = TeamDeletion({ current }, { granted = it }) { target, _, finish ->
        sent.add(target)
        result = finish
    }

    private fun confirmOwner(): TeamDeletePrompt {
        deletion.observe(owner)
        deletion.open()
        assertNull(deletion.prompt)
        granted!!()
        return checkNotNull(deletion.prompt)
    }

    @Test
    fun exactTypedNameAndFreshOwnerAreBothRequiredForOneRequest() {
        val first = confirmOwner()
        for (typed in listOf("", " North Fleet", "North Fleet ", "north fleet", "North  Fleet")) {
            deletion.confirm(first, typed)
            assertFalse(deletion.checking)
        }
        assertTrue(sent.isEmpty())
        deletion.confirm(first, "North Fleet")
        val admission = granted
        deletion.confirm(first, "North Fleet")
        assertSame(admission, granted)
        assertTrue(sent.isEmpty())
        admission!!()
        admission()
        deletion.confirm(first, "North Fleet")
        deletion.open()
        assertNull(deletion.prompt)
        assertFalse(deletion.available)
        assertEquals(listOf(owner), sent)
        assertEquals(network, sent.single().networkId)
        assertEquals("North Fleet", sent.single().networkName)
        assertEquals(member, sent.single().memberId)
        result!!(null)
        assertFalse(deletion.available)
        assertNull(deletion.failure)
    }

    @Test
    fun cancellationAndEveryScopeChangeRetireTheOldPrompt() {
        for (next in listOf(
            null,
            TeamDeleteTarget(Any(), network, "North Fleet", member),
            TeamDeleteTarget(signIn, network, "Renamed", member),
            TeamDeleteTarget(signIn, other, "North Fleet", member),
            TeamDeleteTarget(signIn, network, "North Fleet", other),
        )) {
            val first = confirmOwner()
            deletion.confirm(first, "North Fleet")
            deletion.observe(next)
            granted!!()
            assertNull(deletion.prompt)
            deletion.observe(owner)
            deletion.confirm(first, "North Fleet")
        }
        val next = confirmOwner()
        deletion.confirm(next, "North Fleet")
        deletion.cancel()
        granted!!()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun missingAuthorityAndMissingClaimsHideTheRoute() {
        for (invalid in listOf(
            null,
            TeamDeleteTarget(signIn, "", "North Fleet", member),
            TeamDeleteTarget(signIn, network, " ", member),
            TeamDeleteTarget(signIn, network, "North Fleet", ""),
        )) {
            deletion.observe(invalid)
            assertFalse(deletion.available)
            deletion.open()
            assertNull(granted)
        }
        val first = confirmOwner()
        current = false
        deletion.confirm(first, "North Fleet")
        assertNull(deletion.prompt)
        assertFalse(deletion.available)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun refusalAndLostAnswerRetainAnExplanationWithNoAutomaticRetry() {
        for (failure in listOf(TeamDeleteFailure("Owner changed"), TeamDeleteFailure(null))) {
            val first = confirmOwner()
            val before = sent.size
            deletion.confirm(first, "North Fleet")
            granted!!()
            result!!(failure)
            assertFalse(deletion.available)
            deletion.observe(owner)
            granted!!()
            assertSame(failure, deletion.failure)
            assertTrue(deletion.available)
            assertNull(deletion.prompt)
            deletion.confirm(first, "North Fleet")
            assertEquals(before + 1, sent.size)
        }
    }
}
