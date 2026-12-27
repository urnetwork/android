package com.bringyour.network.ui.burner.forwarding

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.MailTask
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

/** Mail tools > Forwarding (B18), over made-up state: no copy leaves the network before the person was asked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class ForwardingFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val said = mutableListOf<String>()
    private val actions = object : ForwardingActions {
        override fun editAddress(address: String) { said += "address $address" }
        override fun setSource(key: String, on: Boolean) { said += "source $key $on" }
        override fun sendCode() { said += "send" }
        override fun confirm(code: String) { said += "confirm $code" }
        override fun dropCode() { said += "drop" }
        override fun save() { said += "save" }
        override fun turnOff() { said += "off" }
    }
    private var ui by mutableStateOf(
        ForwardingUi(
            read = PageRead(kitShown("content", "", false)),
            stateId = Sdk.SidecarMailForwardingOff,
            sources = listOf(
                ForwardingSource("address:sam@net.example", "", "sam@net.example", on = true),
                ForwardingSource("category:shop", "Shopping", "shop-7@net.example", on = false),
            ),
        ),
    )

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args), substring = true)
    private fun act(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and !hasAnyAncestor(isDialog()))
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun show(next: ForwardingUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun open() = compose.setContent { URNetworkTheme { ForwardingFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }

    @Test
    fun aCodeGoesOutOnlyAfterTheQuestion() {
        open()
        act(R.string.burner_forwarding_send_code).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("lee@post.example")
        assertEquals("address lee@post.example", said.last())
        show(ui.copy(address = "lee@post.example", canSendCode = true))
        said.clear()
        act(R.string.burner_forwarding_send_code).performClick()
        text(R.string.burner_forwarding_ask, pageAddress("lee@post.example")).assertExists()
        text(R.string.burner_forwarding_ask_line).assertExists()
        inQuestion(R.string.cancel).performClick()
        assertEquals(emptyList<String>(), said)
        act(R.string.burner_forwarding_send_code).performClick()
        inQuestion(R.string.settings_confirm_do).performClick()
        assertEquals(listOf("send"), said)
    }

    /** A question that stands no more is closed for good: another address may be in the field once it could be asked again. */
    @Test
    fun aQuestionIsNotAnsweredForAnotherAddress() {
        ui = ui.copy(address = "lee@post.example", canSendCode = true)
        open()
        act(R.string.burner_forwarding_send_code).performClick()
        show(ui.copy(canSendCode = false))
        show(ui.copy(address = "kim@post.example", canSendCode = true))
        text(R.string.burner_forwarding_ask_line).assertDoesNotExist()
        assertEquals(emptyList<String>(), said)
    }

    @Test
    fun theCodeIsTypedHereAndItsErrorStandsOverTheButton() {
        ui = ui.copy(address = "lee@post.example", codeTo = "lee@post.example", triesLeft = 5, canConfirm = true)
        open()
        text(R.string.burner_forwarding_code_sent, pageAddress("lee@post.example")).assertExists()
        text(R.string.burner_forwarding_tries, 5).assertDoesNotExist()
        act(R.string.save).assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText(words(R.string.code))).performTextInput("12 34-56")
        act(R.string.save).performClick()
        assertEquals(listOf("confirm 123456"), said)
        show(ui.copy(triesLeft = 4, task = MailTask(Sdk.SidecarMailTaskRefused, Sdk.SidecarMailErrorForwardCode), taskKind = Sdk.SidecarMailForwardingTaskConfirm))
        text(R.string.burner_forwarding_error_code).assertExists()
        text(R.string.burner_forwarding_tries, 4).assertExists()
        act(R.string.burner_forwarding_drop_code).performClick()
        assertEquals("drop", said.last())
    }

    @Test
    fun whatGoesOnAndWhyItStopped() {
        ui = ui.copy(
            stateId = Sdk.SidecarMailForwardingOn, to = "lee@post.example", address = "lee@post.example",
            todayCount = 12, limitCount = 200, canSave = true, canTurnOff = true,
        )
        open()
        text(R.string.burner_forwarding_to, pageAddress("lee@post.example")).assertExists()
        text(R.string.burner_forwarding_today, 12, 200).assertExists()
        compose.onNode(hasText(pageAddress("sam@net.example")) and hasClickAction()).assertIsOn()
        compose.onNode(hasText("Shopping") and hasClickAction()).assertIsOff().performClick()
        assertEquals("source category:shop true", said.last())
        act(R.string.save).performClick()
        assertEquals("source category:shop true", said.last())
        inQuestion(R.string.settings_confirm_do).performClick()
        assertEquals("save", said.last())
        // the mail stays in the network from then on, so nothing is asked
        act(R.string.burner_forwarding_turn_off).performClick()
        assertEquals("off", said.last())
        show(ui.copy(stateId = Sdk.SidecarMailForwardingPaused, pausedReasonId = Sdk.SidecarMailForwardingStopped, canSave = false))
        text(R.string.burner_forwarding_paused_stopped, pageAddress("lee@post.example")).assertExists()
        text(R.string.burner_forwarding_today, 12, 200).assertDoesNotExist()
    }

    @Test
    fun everyRefusalHasItsWords() {
        assertEquals(R.string.burner_forwarding_error_address, forwardingRefusal(Sdk.SidecarMailErrorForwardAddress))
        assertEquals(R.string.burner_forwarding_error_no_code, forwardingRefusal(Sdk.SidecarMailErrorForwardNoCode))
        assertEquals(R.string.burner_forwarding_error_source, forwardingRefusal(Sdk.SidecarMailErrorForwardSource))
        assertEquals(R.string.burner_forwarding_error_not_sent, forwardingRefusal(Sdk.SidecarMailErrorForwardNotSent))
        assertEquals(R.string.burner_unavailable, forwardingRefusal("made_up"))
        assertEquals(null, forwardingStateWord("made_up"))
    }
}
