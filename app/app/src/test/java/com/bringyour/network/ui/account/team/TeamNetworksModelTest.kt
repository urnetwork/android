package com.bringyour.network.ui.account.team

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamNetworksModelTest {
    private val home = "0193f2a4-0000-7000-8000-00000000a001"
    private val team = "0193f2a4-0000-7000-8000-00000000b002"

    private class Controller(override val networkId: String) : TeamNetworksController {
        override var current = true
        override var phraseUnsaved = false
        var accept: () -> String = { error("not asked") }
        var list: () -> String = { error("not asked") }
        var switch: () -> String = { error("not asked") }
        var opens = true
        val requests = mutableListOf<String>()
        val opened = mutableListOf<String>()

        override suspend fun acceptInvite(requestJson: String): String {
            requests += requestJson
            return accept()
        }

        override suspend fun networks(): String = list()

        override suspend fun switchNetwork(requestJson: String): String {
            requests += requestJson
            return switch()
        }

        override fun open(byJwt: String): Boolean {
            if (opens) opened += byJwt
            return opens
        }
    }

    private fun model(controller: Controller) = TeamNetworksModel().apply { bind(controller) }

    @Test
    fun `an accepted invite names the role and the network that opens next`() = runBlocking {
        val controller = Controller(home)
        controller.accept = {
            """{"ok":true,"network_id":"$team","member_id":"0193f2a4-0000-7000-8000-00000000c003","invited_role":"auditor","invite_kept":true}"""
        }
        val model = model(controller)
        model.join("  ur-invite-a-b#c\n")
        assertEquals(listOf("""{"invite":"ur-invite-a-b#c"}"""), controller.requests)
        assertEquals(TeamJoinState.Joined(team, TeamPeopleRole.Auditor, waitingForSeat = false), model.ui.join)

        controller.switch = { """{"ok":true,"by_jwt":"header.payload.signature","network_id":"$team","network_name":"Work"}""" }
        model.open(team)
        assertEquals("""{"network_id":"$team"}""", controller.requests.last())
        assertEquals(listOf("header.payload.signature"), controller.opened)
        assertFalse("the token stays out of what the screen reads", model.ui.toString().contains("payload"))
    }

    @Test
    fun `each way an invite does not join is told apart`() = runBlocking {
        val cases = listOf(
            """{"ok":false,"code":"request","message":"the invite is malformed","invite_kept":false}""" to
                TeamJoinState.Invite(TeamJoinProblem.Malformed),
            """{"ok":false,"code":"refused","message":"This invite was used.","invite_kept":false}""" to
                TeamJoinState.Invite(TeamJoinProblem.Failed, "This invite was used."),
            """{"ok":true,"network_id":"$team","invited_role":"member","invite_kept":false}""" to
                TeamJoinState.Invite(TeamJoinProblem.NotKept),
            """{"ok":false,"code":"refused","message":"You are in it.","network_id":"$home","invite_kept":false}""" to
                TeamJoinState.Invite(TeamJoinProblem.Here),
            // in the Team already: the next device joins by the invite
            """{"ok":false,"code":"refused","message":"You are in it.","network_id":"$team","invite_kept":true}""" to
                TeamJoinState.Joined(team, null, waitingForSeat = false),
            """{"ok":true,"network_id":"$team","invited_role":"member","waiting_for_seat":true,"invite_kept":true}""" to
                TeamJoinState.Joined(team, TeamPeopleRole.Member, waitingForSeat = true),
            """{"ok":true,"network_id":"not an id","invite_kept":true}""" to TeamJoinState.Invite(TeamJoinProblem.Failed),
            "" to TeamJoinState.Invite(TeamJoinProblem.Failed),
            "[]" to TeamJoinState.Invite(TeamJoinProblem.Failed),
        )
        for ((answer, expected) in cases) {
            val controller = Controller(home)
            controller.accept = { answer }
            val model = model(controller)
            model.join("ur-invite-a-b#c")
            assertEquals(answer, expected, model.ui.join)
        }
        val broken = model(Controller(home))
        broken.join("ur-invite-a-b#c")
        assertEquals(TeamJoinState.Invite(TeamJoinProblem.Failed), broken.ui.join)
    }

    @Test
    fun `a blank invite asks nobody`() = runBlocking {
        val controller = Controller(home)
        val model = model(controller)
        model.join(" \n")
        assertTrue(controller.requests.isEmpty())
        assertEquals(TeamJoinState.Invite(), model.ui.join)
    }

    @Test
    fun `the list names this device's network and refuses an answer that is none`() = runBlocking {
        val controller = Controller(home)
        controller.list = {
            """{"v":1,"ok":true,"more":true,"networks":[
                {"network_id":"$home","network_name":"ana","role":"owner","tier":"free"},
                {"network_id":"$team","network_name":"Work","role":"later_role","tier":"team"}]}"""
        }
        val model = model(controller)
        assertNull(model.ui.networks)
        model.load()
        assertEquals(
            listOf(
                TeamNetwork(home, "ana", TeamPeopleRole.Owner, team = false, here = true),
                TeamNetwork(team, "Work", null, team = true, here = false),
            ),
            model.ui.networks,
        )
        assertTrue(model.ui.more)

        for (answer in listOf(
            """{"v":1,"ok":false,"code":"signed_out","message":"Sign in again."}""",
            """{"v":1,"ok":true}""",
            """{"v":1,"ok":true,"networks":[{"network_id":"x","network_name":"ana","role":"owner","tier":"free"}]}""",
            """{"v":1,"ok":true,"networks":[
                {"network_id":"$home","network_name":"a","role":"owner","tier":"free"},
                {"network_id":"$home","network_name":"b","role":"owner","tier":"free"}]}""",
        )) {
            controller.list = { answer }
            model.load()
            assertTrue(answer, model.ui.listFailed)
            assertEquals("the networks read before stay", 2, model.ui.networks?.size)
        }
    }

    @Test
    fun `a refused switch signs nothing out and says why`() = runBlocking {
        val controller = Controller(home)
        controller.switch = { """{"ok":false,"code":"refused","message":"This team signs in through its IdP."}""" }
        val model = model(controller)
        model.open(team)
        assertEquals(
            TeamOpenFailure(team, TeamOpenProblem.Failed, "This team signs in through its IdP."), model.ui.openFailure,
        )
        for (answer in listOf(
            // another network's sign-in is never taken for the one asked
            """{"ok":true,"by_jwt":"header.payload.signature","network_id":"$home"}""",
            """{"ok":true,"network_id":"$team"}""",
            "no answer",
        )) {
            controller.switch = { answer }
            model.open(team)
            assertEquals(answer, TeamOpenFailure(team, TeamOpenProblem.Failed), model.ui.openFailure)
        }
        assertTrue(controller.opened.isEmpty())
        assertNull(model.ui.opening)

        controller.switch = { """{"ok":true,"by_jwt":"header.payload.signature","network_id":"$team"}""" }
        controller.opens = false
        model.open(team)
        assertEquals(TeamOpenFailure(team, TeamOpenProblem.Failed), model.ui.openFailure)
        assertFalse(model.ui.busy)
    }

    @Test
    fun `an account whose recovery phrase was never saved is not signed out`() = runBlocking {
        val controller = Controller(home)
        controller.phraseUnsaved = true
        val model = model(controller)
        model.open(team)
        assertEquals(TeamOpenFailure(team, TeamOpenProblem.PhraseUnsaved), model.ui.openFailure)
        assertTrue(controller.requests.isEmpty())
        model.open(home)
        assertTrue("the network it is in is not opened", controller.requests.isEmpty())
    }

    @Test
    fun `an answer after the page or the sign-in changed opens nothing`() = runBlocking {
        val left = Controller(home)
        val model = model(left)
        left.switch = {
            left.current = false
            """{"ok":true,"by_jwt":"header.payload.signature","network_id":"$team"}"""
        }
        model.open(team)
        assertTrue(left.opened.isEmpty())
        assertEquals(TeamNetworksUi(), model.ui)

        val replaced = Controller(home)
        val next = Controller(home)
        model.bind(replaced)
        replaced.accept = {
            model.bind(next)
            """{"ok":true,"network_id":"$team","invited_role":"member","invite_kept":true}"""
        }
        model.join("ur-invite-a-b#c")
        assertEquals("another sign-in's page never shows it", TeamJoinState.Invite(), model.ui.join)
    }

    @Test
    fun `a waiting device shows the number its approver compares`() {
        val format = TeamSafetyNumberSettings.default()
        val number = "0123456789".repeat(6)
        val waiting = decodeTeamDeviceWaiting("""{"ok":true,"admitted":false,"waiting":true,"safety_number":"$number"}""", format)
        assertEquals(teamSafetyNumber(number, format), waiting)
        assertEquals("", decodeTeamDeviceWaiting("""{"ok":true,"admitted":false,"waiting":true}""", format))
        assertNull(decodeTeamDeviceWaiting("""{"ok":true,"admitted":true,"waiting":false}""", format))
        assertNull(decodeTeamDeviceWaiting("""{"ok":false,"code":"closed","message":"closed","admitted":false,"waiting":false}""", format))
        assertNull(decodeTeamDeviceWaiting("", format))
    }
}
