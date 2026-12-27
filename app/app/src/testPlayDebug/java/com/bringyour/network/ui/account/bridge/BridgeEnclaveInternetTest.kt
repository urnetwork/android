package com.bringyour.network.ui.account.bridge

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How an enclave reaches the internet, over made-up state: what it says itself, what was only chosen, and the choices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class BridgeEnclaveInternetTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    private val none = InternetWay(Sdk.SidecarBridgeInternetNone)
    private val direct = InternetWay(Sdk.SidecarBridgeInternetDirect)
    private val ready = BridgeInternetUi(now = none, chosen = none, canChange = true)
    private var internet by mutableStateOf<BridgeInternetUi?>(ready)

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun text(id: Int, vararg values: Any) = compose.onNodeWithText(words(id, *values), substring = true)
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private val row get() = text(R.string.approval_field_internet)

    private fun showRow() = compose.setContent {
        URNetworkTheme {
            KitColumn {
                enclave(
                    "Enclave", BridgeEnclaveUi("e1", version = 7, stateId = Sdk.SidecarBridgeEnclaveRunning, internet = internet),
                    onStop = {}, onDelete = {}, onSupport = {}, onInternet = { asked += "open" }, onProviderKeys = {},
                )
            }
            BridgeInternetConfirm(internet, onConfirm = { asked += "yes" }, onCancel = { asked += "no" })
        }
    }

    @Test
    fun theRowSaysWhatTheEnclaveHasAndOpensTheChoices() {
        showRow()
        text(R.string.approval_word_internet_none).assertExists()
        row.assertHasClickAction().performClick()
        assertEquals(listOf("open"), asked)
        compose.runOnIdle { internet = ready.copy(now = InternetWay(Sdk.SidecarBridgeInternetExit, "Home")) }
        text(R.string.models_exits_exit, "Home").assertExists()
        // nothing to say of it: no row
        compose.runOnIdle { internet = null }
        row.assertDoesNotExist()
    }

    // before the first answer, and where it can't be read, there is no value to stand on
    @Test
    fun whatIsNotKnownIsNotShownAsIfItWere() {
        internet = BridgeInternetUi(stateId = Sdk.SidecarBridgeInternetReading, chosen = direct)
        showRow()
        for (state in listOf(Sdk.SidecarBridgeInternetReading, Sdk.SidecarBridgeInternetUnavailable)) {
            compose.runOnIdle { internet = BridgeInternetUi(stateId = state, chosen = direct) }
            row.assertExists().assertHasNoClickAction()
            text(R.string.approval_word_internet_straight).assertDoesNotExist()
        }
        text(R.string.sidecar_state_unavailable).assertExists()
        // it doesn't answer: the choice is told as a choice
        compose.runOnIdle { internet = BridgeInternetUi(stateId = Sdk.SidecarBridgeInternetUnasked, chosen = direct, canChange = true) }
        text(R.string.bridge_internet_unasked, words(R.string.approval_word_internet_straight)).assertExists()
    }

    @Test
    fun aChoiceThatDoesNotHoldYetSaysWhy() {
        showRow()
        val straight = words(R.string.approval_word_internet_straight)
        val reasons = mapOf(
            Sdk.SidecarBridgeInternetChanging to words(R.string.bridge_internet_changing, straight),
            Sdk.SidecarBridgeInternetUnread to words(R.string.bridge_internet_unread),
            Sdk.SidecarBridgeInternetNotApplied to words(R.string.bridge_internet_not_applied),
        )
        for ((reason, words) in reasons) {
            compose.runOnIdle { internet = ready.copy(chosen = direct, reasonId = reason) }
            compose.onNodeWithText(words, substring = true).assertExists()
            // and what it has now stays at the end
            text(R.string.approval_word_internet_none).assertExists()
        }
    }

    @Test
    fun whileItIsAskedAndWaitsForTheRequestNothingOpens() {
        showRow()
        for (step in listOf(Sdk.SidecarBridgeInternetChecking, Sdk.SidecarBridgeStepWorking)) {
            compose.runOnIdle { internet = ready.copy(stepId = step, asked = direct) }
            row.assertHasNoClickAction()
        }
        text(R.string.bridge_internet_waits).assertExists()
        // denied: nothing changed, and nothing is said
        compose.runOnIdle { internet = ready }
        text(R.string.bridge_internet_waits).assertDoesNotExist()
        compose.runOnIdle { internet = ready.copy(stepId = Sdk.SidecarBridgeStepFailed, asked = direct) }
        text(R.string.compute_launch_failed).assertExists()
        row.performClick()
        assertEquals(listOf("open"), asked)
    }

    @Test
    fun theQuestionNamesTheWayAndItsWarningAndClosingItOnlyCancels() {
        internet = ready.copy(stepId = Sdk.SidecarBridgeStepConfirm, asked = direct, warningId = Sdk.SidecarBridgeInternetProviderSees)
        showRow()
        text(R.string.approval_note_does_straight).assertExists()
        text(R.string.approval_note_does_internet_after).assertDoesNotExist()
        inQuestion(R.string.cancel).performClick()
        assertEquals(listOf("no"), asked)
        compose.runOnIdle {
            internet = ready.copy(
                stepId = Sdk.SidecarBridgeStepConfirm, asked = InternetWay(Sdk.SidecarBridgeInternetAuto), warningId = Sdk.SidecarBridgeInternetTookInput,
            )
        }
        text(R.string.approval_word_internet_exits).assertExists()
        text(R.string.approval_note_does_internet_after).assertExists()
        inQuestion(R.string.change).performClick()
        assertEquals(listOf("no", "yes"), asked)
    }

    @Test
    fun oneThatCannotBeChosenSaysWhy() {
        internet = ready.copy(
            choices = listOf(
                InternetChoice("n", none, chosen = true),
                InternetChoice("a", InternetWay(Sdk.SidecarBridgeInternetAuto)),
                InternetChoice("x", InternetWay(Sdk.SidecarBridgeInternetExit, "Home"), available = false, whyNotId = Sdk.SidecarBridgeInternetUnasked),
                InternetChoice("d", direct, available = false, whyNotId = Sdk.SidecarBridgeInternetAfterInput),
                InternetChoice("p", InternetWay(Sdk.SidecarBridgeInternetExit, "Office"), available = false, whyNotId = Sdk.SidecarBridgeInternetPolicy),
            ),
        )
        compose.setContent { URNetworkTheme { Column { BridgeInternetChoices(internet!!) { asked += it } } } }
        text(R.string.bridge_internet_note).assertExists()
        text(R.string.models_exits_exit, "Home").assertIsNotEnabled()
        for (why in listOf(R.string.bridge_internet_ask_later, R.string.bridge_internet_after_input, R.string.models_exits_refused_policy)) text(why).assertExists()
        text(R.string.approval_word_internet_straight).assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), asked)
        text(R.string.approval_word_internet_exits).assertIsEnabled().performClick()
        assertEquals(listOf("a"), asked)
    }
}
