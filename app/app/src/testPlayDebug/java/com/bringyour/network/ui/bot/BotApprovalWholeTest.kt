package com.bringyour.network.ui.bot

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.bringyour.network.ui.bot.agents.BotAgentsActions
import com.bringyour.network.ui.bot.agents.BotAgentsApproval
import com.bringyour.network.ui.bot.agents.BotAgentsComposer
import com.bringyour.network.ui.bot.agents.BotAgentsFeedItem
import com.bringyour.network.ui.bot.agents.BotAgentsFrame
import com.bringyour.network.ui.bot.agents.BotAgentsPart
import com.bringyour.network.ui.bot.agents.BotAgentsRoster
import com.bringyour.network.ui.bot.agents.BotAgentsSettings
import com.bringyour.network.ui.bot.agents.BotAgentsUi
import com.bringyour.network.ui.bot.agents.BotMentionChoice
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What a person approves shows whole beside the button that approves it, in
 * the feed (T5) and in the run (T1), and a request from a run that read
 * outside content says so.
 */
@RunWith(RobolectricTestRunner::class)
// text is measured as a phone does, so that a cut would show
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class BotApprovalWholeTest {
    @get:Rule
    val compose = createComposeRule()

    // the part that matters comes last, where a cut would hide it
    private val action = "Send mail from build@example.com\n" +
        (1..30).joinToString("\n") { "Line $it of the message, long enough to wrap on a phone held upright" } +
        "\nTo: everyone@example.com"

    private fun assertWhole(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(text, layout.layoutInput.text.text)
        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized))
        assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
        assertTrue(layout.getLineBottom(layout.lineCount - 1) <= layout.size.height + 1)
    }

    @Test
    fun theFeedShowsTheWholeActionBesideApprove() {
        val decided = mutableListOf<Pair<String, Boolean>>()
        val actions = object : BotAgentsActions {
            override fun retry() = Unit
            override fun setShowAll(on: Boolean) = Unit
            override fun editDraft(text: String, cursor: Int) = Unit
            override fun choose(choice: BotMentionChoice) = Unit
            override fun send() = Unit
            override fun decide(approvalId: String, approve: Boolean) {
                decided += approvalId to approve
            }
            override fun dismissNotice() = Unit
            override fun returnFocusTaken() = Unit
        }
        val item = BotAgentsFeedItem.Approval(
            key = "approval:p1", atMillis = 1_000,
            approval = BotAgentsApproval("p1", "mail_send", action, 1_000, setOf("approve", "deny")),
        )
        compose.setContent {
            URNetworkTheme {
                BotAgentsFrame(
                    ui = BotAgentsUi(
                        roster = BotAgentsPart.Ready(BotAgentsRoster(listOf(), me = "me", more = false)),
                        feed = listOf(item),
                        inbox = BotAgentsPart.Ready(Unit),
                    ),
                    composer = BotAgentsComposer(), actions = actions, settings = BotAgentsSettings.default(),
                    nowMillis = 61_000, onBack = {}, onAgent = { _, _ -> },
                )
            }
        }
        assertWhole(action)
        compose.onNodeWithText("Approve").performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("p1" to true), decided)
    }

    @Test
    fun theRunSaysWhenItReadOutsideContent() {
        val tainted = mutableStateOf(true)
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BotTerminalEntryRow(
                        BotTerminalEntry.Approval(1, "p1", "mail_send", action, tainted.value, state = "", automatic = false),
                        BotRunUi(
                            decidable = mapOf("p1" to BotPendingApproval("p1", "mail_send", action, setOf("approve", "deny"))),
                        ),
                        BotRunSettings.default(), noRunActions, {}, rememberBotWorkLabels(),
                    )
                }
            }
        }
        val mark = "This run read outside content. Check the destination."
        compose.onNodeWithText(mark).assertExists()
        assertWhole(action)
        compose.onNodeWithText("Approve").performScrollTo().assertIsEnabled()
        compose.runOnIdle { tainted.value = false }
        compose.onNodeWithText(mark).assertDoesNotExist()
    }

    private val noRunActions = object : BotRunActions {
        override fun retry() = Unit
        override fun editDraft(text: String) = Unit
        override fun send() = Unit
        override fun queue() = Unit
        override fun abort() = Unit
        override fun command(slash: BotSlash) = Unit
        override fun dismissNotice() = Unit
        override fun editCompactFocus(text: String) = Unit
        override fun compact() = Unit
        override fun chooseModel(name: String) = Unit
        override fun dismissSheet() = Unit
        override fun decide(approvalId: String, approve: Boolean) = Unit
        override fun answer(requestId: String, answer: BotUiAnswer) = Unit
        override fun openDisclosure(requestId: String) = Unit
        override fun acknowledge() = Unit
        override fun openPlan(target: BotWorkPlanRef?) = Unit
        override fun closePlan() = Unit
    }
}
