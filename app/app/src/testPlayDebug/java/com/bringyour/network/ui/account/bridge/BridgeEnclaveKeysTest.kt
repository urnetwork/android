package com.bringyour.network.ui.account.bridge

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Whether an enclave's agents may use the person's provider keys, over made-up state: on only after what it means was read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class BridgeEnclaveKeysTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var keys by mutableStateOf(BridgeProviderKeysUi(canChange = true))

    private fun words(id: Int) = application.getString(id)
    private fun text(id: Int) = compose.onNodeWithText(words(id), substring = true)
    private fun row() = compose.onNode(hasText(words(R.string.provider_keys_title)) and !hasAnyAncestor(isDialog()))
    private fun show(next: BridgeProviderKeysUi) {
        compose.runOnIdle { keys = next }
        compose.waitForIdle()
    }

    private fun open() = compose.setContent {
        URNetworkTheme {
            Column {
                BridgeProviderKeysRow(keys) { asked += "set $it" }
                BridgeProviderKeysConfirm(keys, onConfirm = { asked += "yes" }, onCancel = { asked += "no" })
            }
        }
    }

    @Test
    fun itGoesOnAfterTheQuestionAndOffAtOnce() {
        open()
        row().assertIsOff().performClick()
        assertEquals(listOf("set true"), asked)
        show(keys.copy(stepId = Sdk.SidecarBridgeStepConfirm))
        text(R.string.bridge_enclave_keys_body).assertExists()
        text(R.string.bridge_enclave_keys_cathedral).assertDoesNotExist()
        show(keys.copy(warningId = Sdk.SidecarBridgeProviderKeysCathedral))
        text(R.string.bridge_enclave_keys_cathedral).assertExists()
        compose.onNode(hasText(words(R.string.settings_confirm_do)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        assertEquals("yes", asked.last())
        show(BridgeProviderKeysUi(isOn = true, canChange = true))
        row().assertIsOn().performClick()
        assertEquals("set false", asked.last())
    }

    @Test
    fun aFailureStandsInTheRowAndABusyOneTakesNoTap() {
        keys = BridgeProviderKeysUi(canChange = true, stepId = Sdk.SidecarBridgeStepFailed, errorId = Sdk.SidecarComputeErrorOffline)
        open()
        text(R.string.compute_pay_offline).assertExists()
        row().performClick()
        assertEquals(listOf("set true"), asked)
        show(BridgeProviderKeysUi(isOn = true, canChange = false))
        row().assertIsNotEnabled()
    }
}
