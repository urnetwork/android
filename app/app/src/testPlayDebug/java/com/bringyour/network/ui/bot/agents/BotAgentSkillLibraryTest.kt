package com.bringyour.network.ui.bot.agents

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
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

/** The skill library's switch on an agent's page (T8), for its session alone, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class BotAgentSkillLibraryTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = KitShown(KitBody.Content)
    private val asked = mutableListOf<Boolean>()
    private val actions = object : BotAgentActions {
        override fun setLibraryOn(on: Boolean) { asked += on }
    }
    private val agent = BotAgentUi(
        content, name = "limiter-fix", facts = BotAgentFacts(state = "idle", model = "Example 1"), runsShown = content, library = BotAgentLibrary(on = false),
    )
    private var ui by mutableStateOf(agent)

    private fun switch() = compose.onNode(hasText(application.getString(R.string.skill_library_title)) and isToggleable())

    private fun show() = compose.setContent {
        URNetworkTheme {
            BotAgentFrame("limiter-fix", ui, host = null, nowMillis = 0, actions = actions, onBack = {}, onAgent = {}, onMessage = {}, onRun = {})
        }
    }

    @Test
    fun itsSessionHasASwitchOfItsOwn() {
        show()
        switch().assertIsOff().performClick()
        compose.runOnIdle {
            assertEquals(listOf(true), asked)
            ui = agent.copy(library = BotAgentLibrary(on = true))
        }
        switch().assertIsOn()
        // it leads no session here, or the device keeps no library
        compose.runOnIdle { ui = agent.copy(library = null) }
        switch().assertDoesNotExist()
    }

    @Test
    fun aChangeThatWasNotKeptSaysWhy() {
        ui = agent.copy(library = BotAgentLibrary(on = false, errorId = Sdk.SidecarSkillLibraryErrorGone))
        show()
        switch().assertIsOff()
        compose.onNodeWithText(application.getString(R.string.bot_agent_gone)).assertExists()
        compose.runOnIdle { ui = agent.copy(library = BotAgentLibrary(on = false, errorId = Sdk.SidecarSkillLibraryErrorFailed, errorText = "disk full")) }
        compose.onNodeWithText("disk full", substring = true).assertExists()
    }
}
