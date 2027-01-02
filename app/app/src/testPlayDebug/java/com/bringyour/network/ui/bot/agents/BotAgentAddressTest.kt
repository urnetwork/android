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
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val AGENT = "scout"
private const val ADDRESS = "scout@net.example"

/** Email address on an agent's page (T8), over made-up state: it is made and deleted only after the question. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class BotAgentAddressTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = KitShown(KitBody.Content)
    private var ended by mutableStateOf(false)
    private var ui by mutableStateOf(
        BotAgentAddressUi(PageRead(kitShown("content", "", false)), Sdk.SidecarAgentMailAddressNone, ADDRESS, canCreate = true),
    )
    private val said = mutableListOf<String>()

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args), substring = true)
    private fun act(id: Int, vararg args: Any) = compose.onNode(hasText(words(id, *args)) and hasClickAction() and !hasAnyAncestor(isDialog()))
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun show(next: BotAgentAddressUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun open() = compose.setContent {
        URNetworkTheme {
            BotAgentFrame(
                AGENT, BotAgentUi(content, name = AGENT, facts = BotAgentFacts(state = "working", retired = ended), runsShown = content),
                host = null, nowMillis = 0, actions = object : BotAgentActions {}, onBack = {}, onAgent = {}, onMessage = {}, onRun = {},
                address = ui,
                addressActions = object : BotAgentAddressActions {
                    override fun create() { said += "create" }
                    override fun delete() { said += "delete" }
                },
            )
        }
    }

    @Test
    fun itIsMadeAfterTheQuestion() {
        open()
        text(R.string.burner_agent_address_none).assertExists()
        act(R.string.burner_agent_address_create, pageAddress(ADDRESS)).performClick()
        text(R.string.burner_agent_address_create_ask, pageAddress(ADDRESS)).assertExists()
        assertEquals(emptyList<String>(), said)
        inQuestion(R.string.create).performClick()
        assertEquals(listOf("create"), said)
        show(ui.copy(task = MailTask(Sdk.SidecarMailTaskWaiting), taskKind = Sdk.SidecarAgentMailAddressTaskCreate))
        text(R.string.waiting_for_approval).assertExists()
    }

    @Test
    fun itIsDeletedAfterTheQuestionAlsoOnceTheAgentEnded() {
        ui = ui.copy(stateId = Sdk.SidecarAgentMailAddressOwn, canCreate = false, canDelete = true)
        ended = true
        open()
        compose.onNodeWithText(pageAddress(ADDRESS), substring = true).assertExists()
        act(R.string.burner_agent_address_delete).performClick()
        text(R.string.burner_agent_address_delete_line).assertExists()
        // somebody deleted it meanwhile, and another has it now
        show(ui.copy(canDelete = false))
        show(ui.copy(canDelete = true))
        text(R.string.burner_agent_address_delete_line).assertDoesNotExist()
        act(R.string.burner_agent_address_delete).performClick()
        inQuestion(R.string.burner_agent_address_delete).performClick()
        assertEquals(listOf("delete"), said)
        // an agent that ended gets none
        show(ui.copy(stateId = Sdk.SidecarAgentMailAddressNone, canCreate = true, canDelete = false))
        text(R.string.burner_agent_address_none).assertDoesNotExist()
    }

    @Test
    fun aNetworkWithoutMailSaysNothingOfIt() {
        ui = ui.copy(stateId = Sdk.SidecarAgentMailAddressNoMail, address = "", canCreate = false)
        open()
        compose.onNodeWithText(words(R.string.burner_agent_address)).assertDoesNotExist()
        show(ui.copy(stateId = Sdk.SidecarAgentMailAddressTaken, address = ADDRESS))
        text(R.string.burner_agent_address_taken, pageAddress(ADDRESS)).assertExists()
        show(ui.copy(stateId = Sdk.SidecarAgentMailAddressRefused, address = ""))
        text(R.string.burner_agent_address_refused).assertExists()
    }
}
