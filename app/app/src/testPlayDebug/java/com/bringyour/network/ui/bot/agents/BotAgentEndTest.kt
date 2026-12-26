package com.bringyour.network.ui.bot.agents

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** End agent on an agent's page, over made-up state: offered as the sdk says, asked first, and told as it went. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class BotAgentEndTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = KitShown(KitBody.Content)
    private val page = BotAgentUi(content, name = NAME, facts = BotAgentFacts(state = "working"), runsShown = content)
    private var ui by mutableStateOf(page.copy(end = BotAgentEnd(canEnd = true)))
    private var ended = 0

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun row() = compose.onNode(hasText(words(R.string.bot_agent_end)) and hasClickAction())
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun line(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args))

    private fun show() = compose.setContent {
        URNetworkTheme {
            BotAgentFrame(
                NAME, ui, host = null, nowMillis = 0,
                actions = object : BotAgentActions {
                    override fun end() {
                        ended += 1
                    }
                },
                onBack = {}, onAgent = {}, onMessage = {}, onRun = {},
            )
        }
    }

    @Test
    fun itIsOfferedOnlyWhereTheSdkSaysSo() {
        ui = page
        show()
        compose.onNodeWithText(words(R.string.bot_agent_end)).assertDoesNotExist()
        compose.runOnIdle { ui = page.copy(end = BotAgentEnd(canEnd = true)) }
        row().assertExists()
    }

    @Test
    fun itAsksFirstAndSaysWhatStaysAndWhatDoesNot() {
        show()
        row().performClick()
        line(R.string.bot_agent_end_title, NAME).assertExists()
        line(R.string.bot_agent_end_body).assertExists()
        inQuestion(R.string.cancel).performClick()
        assertEquals(0, ended)
        row().performClick()
        inQuestion(R.string.bot_agent_end).performClick()
        assertEquals(1, ended)
        line(R.string.bot_agent_end_title, NAME).assertDoesNotExist()
    }

    @Test
    fun aQuestionThatStandsNoMoreIsClosedForGood() {
        show()
        row().performClick()
        compose.runOnIdle { ui = page }
        line(R.string.bot_agent_end_title, NAME).assertDoesNotExist()
        // a new agent took the name
        compose.runOnIdle { ui = page.copy(end = BotAgentEnd(canEnd = true)) }
        line(R.string.bot_agent_end_title, NAME).assertDoesNotExist()
        assertEquals(0, ended)
    }

    @Test
    fun whatCameOfItStandsAlsoOnceTheAgentIsGone() {
        show()
        compose.runOnIdle { ui = page.copy(end = BotAgentEnd(ending = true)) }
        row().assertDoesNotExist()
        // it left this device's lists, and the others' later
        compose.runOnIdle {
            ui = page.copy(shown = KitShown(KitBody.Empty), facts = null, end = BotAgentEnd(outcome = Sdk.SidecarAgentEndDone))
        }
        line(R.string.bot_agent_end_done, NAME).assertExists()
        line(R.string.bot_agent_end_later).assertExists()
        compose.runOnIdle { ui = ui.copy(end = ui.end.copy(retired = true)) }
        line(R.string.bot_agent_end_later).assertDoesNotExist()
    }

    @Test
    fun aLostAnswerIsNotToldAsAFailure() {
        show()
        val said = mapOf(
            Sdk.SidecarAgentEndNotHere to R.string.bot_agent_end_not_here,
            Sdk.SidecarAgentEndFailed to R.string.bot_agent_end_failed,
            Sdk.SidecarAgentEndUnsure to R.string.bot_agent_end_unsure,
        )
        for (outcome in said.keys) {
            compose.runOnIdle { ui = page.copy(end = BotAgentEnd(canEnd = outcome != Sdk.SidecarAgentEndNotHere, outcome = outcome)) }
            for ((other, words) in said) line(words, NAME).run { if (other == outcome) assertExists() else assertDoesNotExist() }
            line(R.string.bot_agent_end_done, NAME).assertDoesNotExist()
        }
    }

    private companion object {
        const val NAME = "limiter-fix"
    }
}
