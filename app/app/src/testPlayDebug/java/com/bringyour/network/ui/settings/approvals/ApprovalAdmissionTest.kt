package com.bringyour.network.ui.settings.approvals

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A device that waits to be let in, among the pending approvals: it is refused on its own page, and a yes says whom it lets in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class ApprovalAdmissionTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val decided = mutableListOf<String>()

    private val waiting = ApprovalDetail(
        version = 1, key = "a", kindId = Sdk.SidecarApprovalKindAdmission, approvalId = "p1", deviceId = "d1", text = "admit",
        offersApprove = true, canApprove = true, canDeny = true,
    )
    private val note = context.getString(R.string.team_waiting_invited_note, "kim@example.test", context.getString(R.string.team_people_role_member))
    private var detail by mutableStateOf(waiting)

    private fun show() = compose.setContent {
        URNetworkTheme {
            ApprovalsFrame(
                ApprovalsUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First), detail = detail),
                SidecarHostState.Online,
                object : ApprovalsActions {
                    override fun decide(detail: ApprovalDetail, decision: String) {
                        decided += decision
                    }
                },
                onBack = {},
                openDevice = { approvalId, sidecarId -> decided += "$approvalId $sidecarId" },
            )
        }
    }

    // a denial here would close the question on this device alone
    @Test
    fun itIsRefusedOnThePageOfItsRequest() {
        show()
        compose.onNodeWithText(context.getString(R.string.bot_run_deny)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.team_wait_refuse)).performClick()
        assertEquals(listOf("p1 d1"), decided)
        // anything else is denied here
        compose.runOnIdle { detail = waiting.copy(kindId = Sdk.SidecarApprovalKindRequest) }
        compose.onNodeWithText(context.getString(R.string.team_wait_refuse)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.bot_run_deny)).performClick()
        assertEquals(listOf("p1 d1", Sdk.SidecarDecisionDeny), decided)
    }

    @Test
    fun onlyAnInvitedPersonWhoIsNotInTheTeamIsLetIntoIt() {
        val invited = waiting.copy(invited = true, invitedEmail = "kim@example.test", givesRoleId = Sdk.SidecarTeamRoleMember)
        detail = invited
        show()
        compose.onNodeWithText(note).assertExists()
        // a yes to the one is no yes to the other
        for (other in listOf(invited.copy(inTeam = true), invited.copy(invited = false), waiting.copy(claimedMemberEmail = "kim@example.test"))) {
            assertNotEquals(invited.asked, other.asked)
            compose.runOnIdle { detail = other }
            compose.onNodeWithText(note).assertDoesNotExist()
        }
        assertNotEquals(invited.asked, invited.copy(givesRoleId = Sdk.SidecarTeamRoleAdmin).asked)
    }
}
