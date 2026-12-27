package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A Team's open invitations, and a waiting device that is refused, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class TeamInvitesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun text(id: Int, vararg values: Any) = compose.onNodeWithText(words(id, *values), substring = true)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and !hasAnyAncestor(isDialog()))
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    // the open invitations

    private val content = PageRead(KitShown(KitBody.Content))
    private val invites = listOf(
        TeamInvite("i1", "kim@example.test", Sdk.SidecarTeamRoleMember, mine = true, expireMillis = 1_800_000_000_000),
        TeamInvite("i2", "lee@example.test", "made_up", inviterEmail = "sam@example.test", expireMillis = 1_800_000_000_000),
    )
    private var page by mutableStateOf(TeamInvitesUi(content, invites))

    private fun showInvites() = compose.setContent {
        URNetworkTheme {
            TeamInvitesFrame(page, SidecarHostState.Online, object : TeamInvitesActions {
                override fun openTakeBack(key: String) {
                    asked += "open $key"
                }

                override fun confirmTakeBack(id: Long) {
                    asked += "yes $id"
                }

                override fun cancelTakeBack(id: Long) {
                    asked += "no $id"
                }
            }, onBack = {})
        }
    }

    @Test
    fun eachSaysAsWhatAndByWhom() {
        showInvites()
        compose.onNodeWithText("kim@example.test", substring = true).assertExists()
        text(R.string.team_people_role_member).assertExists()
        text(R.string.team_people_role_unavailable).assertExists()
        compose.onNodeWithText("sam@example.test", substring = true).assertExists()
        text(R.string.team_invites_more).assertDoesNotExist()
        compose.onAllNodesWithText(words(R.string.approvals_lasting_take_back)).onFirst().performClick()
        assertEquals(listOf("open i1"), asked)
        // nothing is asked before the controller says so
        text(R.string.team_invite_take_back_title).assertDoesNotExist()
        compose.runOnIdle { page = page.copy(more = true) }
        text(R.string.team_invites_more).assertExists()
    }

    // offline, the list that was read stays, without a button
    @Test
    fun noneIsTakenBackWhereItCannotBe() {
        page = page.copy(changeReasonId = Sdk.SidecarTeamNotOffline)
        showInvites()
        compose.onNodeWithText("kim@example.test", substring = true).assertExists()
        compose.onNodeWithText(words(R.string.approvals_lasting_take_back)).assertDoesNotExist()
    }

    @Test
    fun takingOneBackIsAskedFirstAndCannotBeLeftWhileItIsSent() {
        val question = TeamInviteTakeBack(5, "kim@example.test", Sdk.SidecarTeamStepConfirm)
        page = page.copy(takeBack = question)
        showInvites()
        text(R.string.team_invite_take_back_title).assertExists()
        inQuestion(R.string.approvals_lasting_take_back).performClick()
        assertEquals(listOf("yes 5"), asked)
        compose.runOnIdle { page = page.copy(takeBack = question.copy(stateId = Sdk.SidecarTeamStepSending)) }
        inQuestion(R.string.cancel).assertIsNotEnabled()
        // the row is gone, which says it
        compose.runOnIdle { page = page.copy(takeBack = question.copy(stateId = Sdk.SidecarTeamStepDone)) }
        compose.waitForIdle()
        text(R.string.team_invite_take_back_title).assertDoesNotExist()
        assertEquals(listOf("yes 5", "no 5"), asked)
    }

    @Test
    fun oneThatWasAcceptedInTheMeantimeSaysSo() {
        val failed = TeamInviteTakeBack(5, "kim@example.test", Sdk.SidecarTeamStepFailed, TeamRefusal(Sdk.SidecarTeamErrorInviteAccepted, ""))
        page = page.copy(takeBack = failed)
        showInvites()
        text(R.string.team_invite_take_back_accepted).assertExists()
        compose.runOnIdle { page = page.copy(takeBack = failed.copy(error = TeamRefusal(Sdk.SidecarTeamErrorInviteNotOpen, ""))) }
        text(R.string.team_invite_take_back_ended).assertExists()
    }

    // a waiting device

    private val device = TeamWaitingDevice("d1", "m1", "kim@example.test", mine = false, raisedMillis = 0, signatures = 0, signaturesNeeded = 1, reasonId = "")
    private val open = TeamWaitingRequest(
        id = 1, device = device, safetyNumber = (1..12).map { it.toString().padStart(5, '0') }, canApprove = true, readsId = "",
        mismatch = false, canRefuse = true, sending = false, error = null,
    )
    private var request by mutableStateOf(open)

    private fun showRequest() = compose.setContent {
        URNetworkTheme {
            TeamWaitingRequestFrame(request, object : TeamWaitingActions {
                override fun approve(id: Long) {
                    asked += "approve $id"
                }

                override fun openRefusal(id: Long) {
                    asked += "open $id"
                }

                override fun cancelRefusal(id: Long) {
                    asked += "no $id"
                }

                override fun refuse(id: Long) {
                    asked += "refuse $id"
                }
            }, onBack = {})
        }
    }

    @Test
    fun aDeviceIsRefusedAfterAQuestion() {
        showRequest()
        button(R.string.team_wait_refuse).performClick()
        assertEquals(listOf("open 1"), asked)
        text(R.string.team_wait_refuse_title).assertDoesNotExist()
        compose.runOnIdle { request = open.copy(asksRefusal = true, canApprove = false) }
        text(R.string.team_wait_refuse_effect).assertExists()
        inQuestion(R.string.cancel).performClick()
        inQuestion(R.string.team_wait_refuse).performClick()
        assertEquals(listOf("open 1", "no 1", "refuse 1"), asked)
    }

    // another number: the approval isn't offered again, also after a refusal that failed, and the device can be refused
    @Test
    fun afterAnotherNumberItCanOnlyBeRefused() {
        request = open.copy(mismatch = true, canApprove = false)
        showRequest()
        button(R.string.team_wait_matches).assertDoesNotExist()
        button(R.string.team_wait_refuse).performClick()
        assertEquals(listOf("open 1"), asked)
        compose.runOnIdle { request = request.copy(refusing = true, error = TeamRefusal(Sdk.SidecarTeamErrorWaitingSettled, "")) }
        text(R.string.team_wait_admitted).assertExists()
        button(R.string.team_wait_matches).assertDoesNotExist()
    }

    @Test
    fun whoeverCannotRefuseItReadsWhoCan() {
        request = open.copy(canRefuse = false, refuseReasonId = Sdk.SidecarTeamWaitingOther)
        showRequest()
        text(R.string.team_wait_refuse_other).assertExists()
        button(R.string.team_wait_refuse).assertDoesNotExist()
        // where it is gone already, or offline, the page says so by itself
        compose.runOnIdle { request = request.copy(refuseReasonId = Sdk.SidecarTeamNotOffline) }
        text(R.string.team_wait_refuse_other).assertDoesNotExist()
        button(R.string.team_wait_refuse).assertDoesNotExist()
    }

    // the yes to an invited person's first device is a yes to the person too, and says as what
    @Test
    fun aYesThatLetsThePersonInSaysSo() {
        val note = words(R.string.team_waiting_invited_note, "kim@example.test", words(R.string.team_people_role_admin))
        request = open.copy(device = device.copy(invited = true, invitedEmail = "kim@example.test", givesRoleId = Sdk.SidecarTeamRoleAdmin))
        showRequest()
        compose.onNodeWithText(note).assertExists()
        // they are in it already, or it is no invited person's
        compose.runOnIdle { request = request.copy(device = request.device.copy(inTeam = true)) }
        compose.onNodeWithText(note).assertDoesNotExist()
        compose.runOnIdle { request = request.copy(device = device.copy(invitedEmail = "kim@example.test", givesRoleId = Sdk.SidecarTeamRoleAdmin)) }
        compose.onNodeWithText(note).assertDoesNotExist()
    }
}
