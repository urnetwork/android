package com.bringyour.network.ui.account.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Removing a person: the plan first, a held removal only with a yes of its own, and nothing for a role that was lost. */
class TeamMemberRemovalTest {
    private val calls = mutableListOf<String>()
    private var visible = true
    private var granted = true
    private var planned: TeamRemovalAnswer = TeamRemovalAnswer.Planned(TeamRemovalPlan(2, 1, 1, listOf()))
    private val sent = mutableListOf<(TeamRemovalAnswer) -> Unit>()
    private val removal = TeamMemberRemoval(
        current = { visible },
        recheck = { act -> if (granted) act() },
        plan = { person, finish ->
            calls += "plan:${person.id}"
            finish(planned)
        },
        send = { person, loseInboxes, finish ->
            calls += "send:${person.id}:$loseInboxes"
            sent += finish
        },
        changed = { calls += "changed" },
    )

    private fun person(id: String, signed: Boolean = true, me: Boolean = false) =
        TeamPerson(id, "$id@people.example", TeamPeopleRole.Member, signed, pending = !signed, me = me)

    @Test
    fun thePlanComesBeforeTheYesAndTheListIsReadAgain() {
        removal.open(person("me", me = true))
        assertTrue(calls.isEmpty())
        removal.open(person("a"))
        val prompt = removal.prompt!!
        assertEquals(2, prompt.plan!!.deviceCount)
        assertEquals(listOf("plan:a"), calls)
        removal.confirm(prompt, loseInboxes = false)
        assertTrue(removal.busy)
        assertNull(removal.prompt)
        // the same yes twice is one removal, and no other starts beside it
        removal.confirm(prompt, loseInboxes = false)
        removal.open(person("b"))
        assertEquals(listOf("plan:a", "send:a:false"), calls)
        sent.single()(TeamRemovalAnswer.Removed(waits = true))
        assertFalse(removal.busy)
        assertEquals(TeamRemovalAnswer.Removed(waits = true), removal.outcome!!.answer)
        assertEquals("changed", calls.last())
    }

    @Test
    fun keysThatWouldBeLostNeedAYesOfTheirOwn() {
        val holding = TeamRemovalPlan(1, 0, 1, listOf(TeamRemovalInbox("nobody else reads it", holds = true)))
        planned = TeamRemovalAnswer.Planned(holding)
        removal.open(person("a"))
        val prompt = removal.prompt!!
        removal.confirm(prompt, loseInboxes = false)
        assertEquals(listOf("plan:a"), calls)
        removal.confirm(prompt, loseInboxes = true)
        assertEquals("send:a:true", calls.last())

        // the inbox came to hold it after the plan was read: another prompt, which the first yes did not confirm
        planned = TeamRemovalAnswer.Planned(TeamRemovalPlan(1, 0, 1, listOf()))
        sent.last()(TeamRemovalAnswer.Refused("offline"))
        removal.open(person("a"))
        val early = removal.prompt!!
        // a box ticked for nothing is not sent as a loss read
        removal.confirm(early, loseInboxes = true)
        assertEquals("send:a:false", calls.last())
        sent.last()(TeamRemovalAnswer.Held(holding, "nobody else reads it"))
        assertNotSame(early, removal.prompt)
        assertTrue(removal.prompt!!.holds)
        assertNull(removal.prompt!!.held)
        val count = sent.size
        removal.confirm(early, loseInboxes = true)
        assertEquals(count, sent.size)
        // unreadable inboxes hold it the same way, with the core's words in the plan's place
        removal.confirm(removal.prompt!!, loseInboxes = true)
        sent.last()(TeamRemovalAnswer.Held(null, "the inboxes could not be read"))
        assertEquals("the inboxes could not be read", removal.prompt!!.held)
        assertTrue(removal.prompt!!.holds)
    }

    @Test
    fun anOwedSignatureIsAskedForAgainAndARefusalLeavesTheList() {
        removal.open(person("a"))
        removal.confirm(removal.prompt!!, loseInboxes = false)
        sent.last()(TeamRemovalAnswer.Owed("no connection"))
        assertEquals("changed", calls.last())
        removal.open(removal.outcome!!.person)
        assertNull(removal.outcome)
        removal.confirm(removal.prompt!!, loseInboxes = false)
        sent.last()(TeamRemovalAnswer.Refused("the last Owner stays"))
        assertEquals(1, calls.count { it == "changed" })
        assertEquals(TeamRemovalAnswer.Refused("the last Owner stays"), removal.outcome!!.answer)
    }

    @Test
    fun somebodyTheLogDoesNotHoldYetHasNoPlanAndAMemberWithoutOneIsNotAsked() {
        planned = TeamRemovalAnswer.Refused("no such member")
        removal.open(person("a"))
        assertNull(removal.prompt)
        assertEquals(planned, removal.outcome!!.answer)
        removal.open(person("b", signed = false))
        val prompt = removal.prompt!!
        assertNull(prompt.plan)
        assertFalse(prompt.holds)
    }

    @Test
    fun aRoleThatWasLostSendsNothingAndLeavesNoStepWaiting() {
        removal.open(person("a"))
        val prompt = removal.prompt!!
        granted = false
        removal.confirm(prompt, loseInboxes = false)
        // the check found no admin: the view model puts the prompt away
        removal.cancel()
        assertFalse(removal.busy)
        assertNull(removal.prompt)
        assertEquals(listOf("plan:a"), calls)

        granted = true
        removal.open(person("a"))
        removal.confirm(removal.prompt!!, loseInboxes = false)
        // a removal under way outlives a closed dialog, and not a change of account
        removal.cancel()
        assertTrue(removal.busy)
        removal.clear()
        sent.last()(TeamRemovalAnswer.Removed(waits = false))
        assertNull(removal.outcome)
        assertFalse(calls.contains("changed"))
        visible = false
        assertFalse(removal.offers(person("b")))
    }

    @Test
    fun theSdksAnswersAreReadAsTheyAreWritten() {
        val id = "00000000-0000-0000-0000-000000000010"
        assertEquals("""{"member_id":"$id"}""", teamRemovalRequestJson(id))
        assertEquals("""{"member_id":"$id","lose_inboxes":true}""", teamRemovalRequestJson(id, loseInboxes = true))
        val plan = """{"member_id":"$id","role":"member","signatures":2,"device_ids":["$id","$id"],"agent_ids":["$id"],"repos_rotating":[],""" +
            """"inboxes":[{"repo_id":"$id","inbox":"group","keys":"nobody","notice":"nobody else reads it","holds":true}],"notice":"n","keeps_note":"k"}"""
        val read = TeamRemovalPlan(2, 1, 2, listOf(TeamRemovalInbox("nobody else reads it", true)))
        assertEquals(TeamRemovalAnswer.Planned(read), decodeTeamRemovalPlan("""{"ok":true,"plan":$plan}"""))
        assertEquals(TeamRemovalAnswer.Refused("why"), decodeTeamRemovalPlan("""{"ok":false,"code":"error","message":"why"}"""))
        assertEquals(TeamRemovalAnswer.Held(read, "held"), decodeTeamRemoval("""{"ok":false,"code":"inbox_keys","message":"held","plan":$plan}"""))
        assertEquals(TeamRemovalAnswer.Held(null, "unread"), decodeTeamRemoval("""{"ok":false,"code":"inbox_keys","message":"unread"}"""))
        assertEquals(TeamRemovalAnswer.Owed("later"), decodeTeamRemoval("""{"ok":false,"code":"signature_owed","message":"later","denied":true}"""))
        assertEquals(TeamRemovalAnswer.Removed(waits = false), decodeTeamRemoval("""{"ok":true,"denied":true,"revocation":{"entry_version":7}}"""))
        assertEquals(TeamRemovalAnswer.Removed(waits = true), decodeTeamRemoval("""{"ok":true,"denied":true,"revocation":{"proposal_id":"ab"}}"""))
        assertEquals(TeamRemovalAnswer.Refused(""), decodeTeamRemoval("nothing"))
    }
}
