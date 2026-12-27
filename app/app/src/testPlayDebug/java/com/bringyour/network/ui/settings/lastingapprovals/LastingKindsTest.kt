package com.bringyour.network.ui.settings.lastingapprovals

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

/** The kinds of owner decision 1472: an open port, a way to the internet, a group's address and a higher limit. Over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class LastingKindsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var ui by mutableStateOf(LastingApprovalsUi(PageRead(KitShown(KitBody.Content))))

    private fun words(id: Int) = application.getString(id)

    private fun one(kindId: String) = LastingApproval(
        key = kindId, kindId = kindId, groupId = Sdk.SidecarStandingGroupDevices, name = "name of it", deviceName = "Laptop", canTakeBack = true,
    )

    private fun show() = compose.setContent {
        URNetworkTheme {
            LastingApprovalsPage(
                ui, SidecarHostState.Online,
                object : LastingApprovalsActions {
                    override fun askTakeBack(key: String) {
                        asked += "ask $key"
                    }

                    override fun confirm(revision: String) {
                        asked += "confirm $revision"
                    }
                },
                onBack = {},
            )
        }
    }

    @Test
    fun eachSaysWhatItIsAndWhatEndsWithIt() {
        show()
        val kinds = listOf(
            Triple(Sdk.SidecarStandingKindExpose, R.string.approval_act_expose, R.string.approvals_lasting_ask_expose),
            Triple(Sdk.SidecarStandingKindEgress, R.string.approval_act_egress_change, R.string.approvals_lasting_ask_egress),
            Triple(Sdk.SidecarStandingKindGroupAddress, R.string.approval_act_alias_create, R.string.approvals_lasting_ask_address),
            Triple(Sdk.SidecarStandingKindSpendingLimit, R.string.approval_act_compute_budget_raise, R.string.approvals_lasting_ask_limit),
            Triple(Sdk.SidecarStandingKindMailServer, R.string.approval_act_mail_tls_unauthenticated, R.string.approvals_lasting_ask_mail_server),
        )
        for ((kindId, title, ends) in kinds) {
            val approval = one(kindId)
            compose.runOnIdle { ui = ui.copy(count = 1, matchCount = 1, approvals = listOf(approval), review = null) }
            compose.onNodeWithText(words(title)).assertExists()
            compose.onNodeWithText("name of it", substring = true).assertExists()
            compose.runOnIdle { ui = ui.copy(review = LastingReview("r $kindId", approval)) }
            compose.onNodeWithText(words(ends), substring = true).assertExists()
            compose.onNodeWithText(words(R.string.approvals_lasting_take_back)).performClick()
        }
        assertEquals(kinds.map { "confirm r ${it.first}" }, asked)
    }

    @Test
    fun theWayOutAndTheLimitSayHowTheyAreSet() {
        val way = one(Sdk.SidecarStandingKindEgress).copy(name = "")
        ui = ui.copy(approvals = listOf(way.copy(egressModeId = Sdk.SidecarStandingEgressExits)))
        show()
        compose.onNodeWithText(words(R.string.approval_word_internet_chosen), substring = true).assertExists()
        compose.runOnIdle { ui = ui.copy(approvals = listOf(way.copy(egressModeId = Sdk.SidecarStandingEgressNone))) }
        compose.onNodeWithText(words(R.string.approval_word_internet_none), substring = true).assertExists()
        // a way that this version doesn't know is not guessed at
        compose.runOnIdle { ui = ui.copy(approvals = listOf(way.copy(egressModeId = "a newer way"))) }
        compose.onAllNodesWithText("a newer way", substring = true).assertCountEquals(0)
        val limit = one(Sdk.SidecarStandingKindSpendingLimit).copy(name = "$10.00", agentName = "Asker", forAgentName = "Researcher")
        compose.runOnIdle { ui = ui.copy(approvals = listOf(limit.copy(periodId = Sdk.SidecarStandingPeriodDay))) }
        compose.onNodeWithText("$10.00", substring = true).assertExists()
        compose.onNodeWithText(words(R.string.approval_word_per_day), substring = true).assertExists()
        compose.runOnIdle { ui = ui.copy(selected = limit.copy(periodId = Sdk.SidecarStandingPeriodMonth)) }
        compose.onAllNodesWithText("Researcher", substring = true).assertCountEquals(1)
        compose.onAllNodesWithText("Asker", substring = true).assertCountEquals(0)
    }

    // it is still allowed, so it doesn't read as taken back
    @Test
    fun oneThatNeedsAnotherYesSaysThatItStands() {
        val way = one(Sdk.SidecarStandingKindEgress)
        ui = ui.copy(approvals = listOf(way), notice = LastingNotice(Sdk.SidecarStandingOutcomeAsks, way))
        show()
        compose.onNodeWithText(words(R.string.approvals_lasting_asks), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.approvals_lasting_done)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.approvals_lasting_still), substring = true).assertDoesNotExist()
    }
}
