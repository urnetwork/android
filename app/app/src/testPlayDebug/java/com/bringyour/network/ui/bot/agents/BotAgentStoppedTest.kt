package com.bringyour.network.ui.bot.agents

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An agent that was stopped starts no turn for a message, so the person sees that it was stopped, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class BotAgentStoppedTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = KitShown(KitBody.Content)

    private fun said(id: Int, count: Int) = compose.onAllNodesWithText(application.getString(id), substring = true).assertCountEquals(count)

    @Test
    fun theFeedSaysItInPlaceOfIdle() {
        val agent = BotAgent("limiter-fix", "build1", "idle")
        var ui by mutableStateOf(BotAgentsUi(content, KitWindow(listOf(agent), KitNewest.First), shown = content, window = KitWindow(emptyList(), KitNewest.First)))
        compose.setContent {
            URNetworkTheme {
                BotAgentsFrame(
                    ui = ui, approvals = null, deliveries = null, host = null, query = TextFieldValue(), draft = TextFieldValue(), nowMillis = 0,
                    actions = object : BotAgentsActions {}, onQuery = {}, onDraft = {}, onBack = {}, onAgent = {}, onOpenRun = {},
                )
            }
        }
        said(R.string.bot_agent_status_idle, 1)
        said(R.string.bot_run_stopped, 0)
        compose.runOnIdle { ui = ui.copy(agents = KitWindow(listOf(agent.copy(stopped = true)), KitNewest.First)) }
        said(R.string.bot_agent_status_idle, 0)
        said(R.string.bot_run_stopped, 1)
    }

    @Test
    fun itsPageSaysItAndTheMessageStaysOffered() {
        var written = 0
        val idle = BotAgentUi(content, name = "limiter-fix", facts = BotAgentFacts(state = "idle"), runsShown = content, canMessage = true)
        var ui by mutableStateOf(idle)
        compose.setContent {
            URNetworkTheme {
                BotAgentFrame(
                    "limiter-fix", ui, host = null, nowMillis = 0, actions = object : BotAgentActions {}, onBack = {}, onAgent = {},
                    onMessage = { written += 1 }, onRun = {},
                )
            }
        }
        said(R.string.bot_agent_status_idle, 1)
        compose.runOnIdle { ui = idle.copy(facts = BotAgentFacts(state = "idle", stopped = true)) }
        said(R.string.bot_agent_status_idle, 0)
        said(R.string.bot_run_stopped, 1)
        compose.onNode(hasText(application.getString(R.string.bot_agent_message, "limiter-fix")) and hasClickAction()).performClick()
        assertEquals(1, written)
    }

    @Test
    fun itHasTheMarkOfAnIdleOne() {
        assertEquals(KitDot.Idle, botAgentDot("idle", retired = false, stopped = true))
        assertEquals(R.string.bot_run_stopped, botAgentStateWords("idle", retired = false, stopped = true))
        // it has ended, whatever became of it before
        assertEquals(R.string.bot_agent_retired, botAgentStateWords("idle", retired = true, stopped = true))
    }
}
