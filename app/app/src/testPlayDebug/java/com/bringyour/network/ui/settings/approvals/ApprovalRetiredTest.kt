package com.bringyour.network.ui.settings.approvals

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A request that nobody waits for any more, as after its run ended: it stays,
 * says so, and is decided as before. An approval of it did nothing, and is
 * never told as one that counts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class ApprovalRetiredTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val retired = context.getString(R.string.approval_retired)
    private val ended = context.getString(R.string.approval_outcome_ended)
    private val recorded = context.getString(R.string.settings_approvals_recorded)
    private val decided = mutableListOf<String>()

    private val row = ApprovalRow("b", Sdk.SidecarApprovalKindRequest, "publish", deviceName = "Studio desktop", retired = true)
    private val detail = ApprovalDetail(
        version = 1, key = "b", kindId = Sdk.SidecarApprovalKindRequest, actionId = "publish", text = "publish notes",
        retired = true, offersApprove = true, canApprove = true, canDeny = true,
    )
    private val list = ApprovalsUi(PageRead(KitShown(KitBody.Content)), KitWindow(listOf(row), KitNewest.First))

    private fun show(content: @Composable () -> Unit) = compose.setContent { URNetworkTheme(content = content) }

    private fun page(ui: ApprovalsUi) = show {
        ApprovalsFrame(ui, SidecarHostState.Online, object : ApprovalsActions {
            override fun decide(detail: ApprovalDetail, decision: String) {
                decided += decision
            }
        }, onBack = {})
    }

    private fun card(outcome: String = "") = show {
        BotApprovalCard(
            BotApproval("b", version = 1, text = "publish notes", canApprove = true, canDeny = true, retired = true, outcome = outcome),
            onDecide = { decided += if (it) Sdk.SidecarDecisionApprove else Sdk.SidecarDecisionDeny },
        )
    }

    /** The mark over the buttons, both of which decide. */
    private fun assertMarkedAndDecided() {
        val mark = compose.onNodeWithText(retired).getUnclippedBoundsInRoot()
        for (button in listOf("Approve", "Deny")) {
            val decides = compose.onNodeWithText(button).assertIsEnabled()
            assertTrue(mark.bottom <= decides.getUnclippedBoundsInRoot().top)
            decides.performClick()
        }
        assertEquals(listOf(Sdk.SidecarDecisionApprove, Sdk.SidecarDecisionDeny), decided)
    }

    @Test
    fun theListMarksIt() {
        page(list)
        compose.onNodeWithText(retired, substring = true).assertExists()
    }

    @Test
    fun itsPageMarksItOverBothButtons() {
        page(list.copy(detail = detail))
        assertMarkedAndDecided()
    }

    @Test
    fun theBotsCardMarksItOverBothButtons() {
        card()
        assertMarkedAndDecided()
    }

    @Test
    fun anApprovalThatDidNothingSaysSoAndTheRequestStays() {
        page(list.copy(detail = detail, outcomeId = Sdk.SidecarApprovalsOutcomeEnded))
        compose.onNodeWithText(ended).assertExists()
        compose.onNodeWithText("publish notes").assertExists()
        compose.onNodeWithText("Deny").assertIsEnabled()
    }

    @Test
    fun theBotsCardSaysItToo() {
        card(outcome = Sdk.SidecarApprovalsOutcomeEnded)
        compose.onNodeWithText(ended).assertExists()
        compose.onNodeWithText(recorded).assertDoesNotExist()
        compose.onNodeWithText("Deny").assertIsEnabled()
    }

    // one of a later sdk
    @Test
    fun theBotsCardNeverTellsAnUnknownAnswerAsRecorded() {
        card(outcome = "a_later_one")
        compose.onNodeWithText(recorded).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.something_went_wrong)).assertExists()
    }

    // that nobody waits any more makes it no other request, whose end was not seen
    @Test
    fun theMarkMakesItNoOtherRequest() = assertEquals(detail.copy(retired = false).asked, detail.asked)
}
