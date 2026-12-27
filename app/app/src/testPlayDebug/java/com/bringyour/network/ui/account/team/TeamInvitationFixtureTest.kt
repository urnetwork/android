package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What an invitation is for before anybody joins with it (TM2), and the end of a person's access from their own page, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class TeamInvitationFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val said = mutableListOf<String>()
    private val content = PageRead(kitShown("content", "", false))

    private val ready = TeamInvitationUi(
        Sdk.SidecarTeamInvitationReady, teamName = "tern", roleId = Sdk.SidecarTeamRoleMember, inviterEmail = "sam@example.test", expiresMillis = 1_798_800_000_000,
    )
    private var ui by mutableStateOf(
        TeamJoinUi(
            read = content, addresses = listOf("alex@example.test"), networkName = "alex", signInReasonId = "", inviteErrorId = "", canJoin = true,
            stateId = Sdk.SidecarTeamStepEdit, error = null, roleId = "", waitingForSeat = false, opening = null, invitation = ready,
        ),
    )

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args), substring = true)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())

    private fun open() = compose.setContent {
        URNetworkTheme {
            TeamJoinFrame(ui, TextFieldValue("ur-invite-example"), object : TeamJoinActions {
                override fun readInvitation() { said += "read" }
            }, onBack = {})
        }
    }

    private fun show(invitation: TeamInvitationUi?) {
        compose.runOnIdle { ui = ui.copy(invitation = invitation) }
        compose.waitForIdle()
    }

    @Test
    fun theTeamStandsOverTheJoin() {
        open()
        compose.onNodeWithText("You’re invited to", substring = true).assertExists()
        compose.onNodeWithText("tern", substring = true).assertExists()
        compose.onNodeWithText("sam@example.test", substring = true).assertExists()
        // who joins, once
        compose.onAllNodesWithText(words(R.string.team_join_as)).assertCountEquals(1)
        compose.onNodeWithText("This name changed hands", substring = true).assertDoesNotExist()
        show(ready.copy(nameChangedMillis = 1_796_000_000_000, accepted = true))
        compose.onNodeWithText("This name changed hands", substring = true).assertExists()
        text(R.string.team_invitation_accepted).assertExists()
    }

    /** What the person is told once they joined: who was in the Team before, and whether this phone has the invitation it needs to be let in. */
    @Test
    fun theEndSaysWhatThisPhoneNeeds() {
        ui = ui.copy(stateId = Sdk.SidecarTeamStepDone, roleId = Sdk.SidecarTeamRoleMember)
        open()
        text(R.string.team_join_done).assertExists()
        text(R.string.team_join_not_kept).assertDoesNotExist()
        compose.runOnIdle { ui = ui.copy(roleId = "", wasMember = true, notKept = true) }
        text(R.string.team_invitation_already_member).assertExists()
        text(R.string.team_join_not_kept).assertExists()
        button(R.string.team_join_open).assertExists()
        // on a phone that is signed in to that Team there is nowhere to go
        compose.runOnIdle {
            ui = ui.copy(stateId = Sdk.SidecarTeamStepFailed, wasMember = false, notKept = false, error = TeamRefusal(Sdk.SidecarTeamErrorInviteHere, ""))
        }
        text(R.string.team_join_here).assertExists()
        button(R.string.team_join_open).assertDoesNotExist()
    }

    /** It is read before the sign-in is, and what can't be joined with has no button to try again. */
    @Test
    fun itIsSaidWithoutASignIn() {
        ui = ui.copy(read = PageRead(kitShown("loading", "", false)), canJoin = false)
        open()
        compose.onNodeWithText("You’re invited to", substring = true).assertExists()
        show(TeamInvitationUi(Sdk.SidecarTeamInvitationReading))
        text(R.string.team_invitation_reading).assertExists()
        for ((id, line) in listOf(
            Sdk.SidecarTeamErrorInviteInvalid to R.string.team_invitation_invalid,
            Sdk.SidecarTeamErrorInviteExpired to R.string.team_invitation_expired,
            Sdk.SidecarTeamErrorInviteOtherEmail to R.string.team_invitation_other_email,
            Sdk.SidecarTeamErrorInviteInviterSignIn to R.string.team_invitation_inviter_sign_in,
            Sdk.SidecarTeamErrorInviteAlreadyMember to R.string.team_invitation_already_member,
            Sdk.SidecarTeamErrorInviteKeysUsed to R.string.team_invitation_keys_used,
        )) {
            show(TeamInvitationUi(Sdk.SidecarTeamInvitationRefused, errorId = id))
            text(line).assertExists()
            button(R.string.try_again).assertDoesNotExist()
        }
        show(TeamInvitationUi(Sdk.SidecarTeamInvitationFailed, errorId = Sdk.SidecarTeamErrorLimited))
        text(R.string.team_invitation_limited).assertExists()
        show(TeamInvitationUi(Sdk.SidecarTeamInvitationFailed, errorId = "failed"))
        text(R.string.team_invitation_failed).assertExists()
        button(R.string.try_again).performClick()
        assertEquals(listOf("read"), said)
    }

    @Test
    fun aPersonsAccessIsEndedFromTheirPage() {
        val person = TeamPerson(
            key = "m2", email = "robin@example.test", roleId = Sdk.SidecarTeamRoleMember, roleSigned = true, pending = false, me = false,
        )
        var people by mutableStateOf(
            TeamPeopleUi(
                read = content, people = KitWindow(listOf(person), KitNewest.First), showSearch = false, query = "", owedMemberIds = emptyList(),
                person = TeamPersonUi(person, removeReasonId = "", canSuspend = true), removal = null,
            ),
        )
        compose.setContent {
            URNetworkTheme {
                TeamPersonFrame(people, SidecarHostState.Online, object : TeamPeopleActions {
                    override fun suspend(memberId: String) { said += "suspend $memberId" }
                }, onBack = {})
            }
        }
        button(R.string.team_suspend).performClick()
        text(R.string.team_suspend_keeps).assertExists()
        assertEquals(emptyList<String>(), said)
        compose.onNode(hasText(words(R.string.team_suspend)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("suspend m2"), said)
        // it stands beside Remove, and only where the sdk offers it
        button(R.string.team_remove).assertExists()
        compose.runOnIdle { people = people.copy(person = TeamPersonUi(person, removeReasonId = "")) }
        button(R.string.team_suspend).assertDoesNotExist()
        button(R.string.team_remove).assertExists()
    }
}
