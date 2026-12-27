package com.bringyour.network.ui.account.bridge

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Delete on an enclave's page, over made-up state: it asks first, waits for the person's request, and its page goes with it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class BridgeDeleteEnclaveTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    // it failed, so it has no Stop
    private val failed = BridgeEnclaveUi("e1", version = 7, stateId = Sdk.SidecarBridgeEnclaveFailed, canDelete = true)
    private var enclave by mutableStateOf(failed)

    private fun words(id: Int) = application.getString(id)

    private fun show() = compose.setContent {
        URNetworkTheme {
            KitColumn {
                enclave(
                    "Enclave", enclave, onStop = { asked += "stop" }, onDelete = { asked += "delete ${enclave.id} ${enclave.version}" },
                    onSupport = { asked += "support" },
                    onInternet = { asked += "internet" }, onProviderKeys = { asked += "keys $it" },
                )
            }
            Column {
                BridgeStopEnclave(enclave, onConfirm = { asked += "stop yes" }, onCancel = { asked += "stop no" })
                BridgeDeleteEnclave(enclave, onConfirm = { asked += "yes" }, onCancel = { asked += "no" })
            }
        }
    }

    private val delete get() = words(R.string.bridge_enclave_delete)
    private fun inQuestion(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    @Test
    fun aFailedOneIsDeletedAsItWasShownAndHasNoStop() {
        show()
        compose.onNodeWithText(words(R.string.bridge_enclave_stop)).assertDoesNotExist()
        compose.onNodeWithText(delete).assertIsEnabled().performClick()
        // the row opens the question, and only the controller's answer does
        assertEquals(listOf("delete e1 7"), asked)
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_title)).assertDoesNotExist()
    }

    @Test
    fun thereIsNoRowWhereItCannotBeDeleted() {
        enclave = failed.copy(canDelete = false)
        show()
        compose.onNodeWithText(delete).assertDoesNotExist()
        // nor for a stop that is on its way
        compose.runOnIdle { enclave = enclave.copy(stopStepId = Sdk.SidecarBridgeStepWorking) }
        compose.onNodeWithText(delete).assertDoesNotExist()
    }

    @Test
    fun theQuestionSaysWhatIsLost() {
        enclave = failed.copy(deleteStepId = Sdk.SidecarBridgeStepConfirm)
        show()
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_title)).assertExists()
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_body)).assertExists()
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_body_work)).assertDoesNotExist()
        compose.runOnIdle { enclave = enclave.copy(deleteLosesWork = true) }
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_body_work)).assertExists()
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_body)).assertDoesNotExist()
        inQuestion(words(R.string.cancel)).performClick()
        assertEquals(listOf("no"), asked)
        inQuestion(delete).performClick()
        assertEquals(listOf("no", "yes"), asked)
    }

    @Test
    fun itWaitsForTheRequestAndCanBeTriedAgainAfterAFailure() {
        enclave = failed.copy(canDelete = false, deleteStepId = Sdk.SidecarBridgeStepWorking)
        show()
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_waits), substring = true).assertExists()
        compose.onNodeWithText(delete).performClick()
        assertEquals(emptyList<String>(), asked)
        // denied, or left without an answer: nothing is said of it
        compose.runOnIdle { enclave = failed }
        compose.onNodeWithText(words(R.string.bridge_enclave_delete_waits), substring = true).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.compute_launch_failed)).assertDoesNotExist()
        compose.runOnIdle { enclave = failed.copy(deleteStepId = Sdk.SidecarBridgeStepFailed) }
        compose.onNodeWithText(words(R.string.compute_launch_failed), substring = true).assertExists()
        compose.onNodeWithText(delete).performClick()
        assertEquals(listOf("delete e1 7"), asked)
        compose.runOnIdle { enclave = enclave.copy(canDelete = false) }
        compose.onNodeWithText(delete).assertIsNotEnabled()
    }

    // the reason of the hold is never said, nor guessed at
    @Test
    fun aHoldSaysSoAndLeadsToSupport() {
        enclave = failed.copy(stateId = Sdk.SidecarBridgeEnclaveStopped, stopCause = "person")
        show()
        compose.onNodeWithText(words(R.string.compute_hold)).assertDoesNotExist()
        compose.runOnIdle { enclave = enclave.copy(stopCause = Sdk.SidecarBridgeStopHold) }
        compose.onNodeWithText(words(R.string.compute_hold)).assertExists()
        compose.onNodeWithText(words(R.string.storage_move_support)).performClick()
        assertEquals(listOf("support"), asked)
    }

    // the page of a device that is gone closes, and none that the controller has yet to open
    @Test
    fun itsPageGoesWithIt() {
        val page = BridgeDevicePage()
        assertFalse(page.isGone(open = false, ""))
        page.open("d1")
        assertFalse(page.isGone(open = false, ""))
        // the page that was open before
        assertFalse(page.isGone(open = true, "d0"))
        assertFalse(page.isGone(open = false, ""))
        assertFalse(page.isGone(open = true, "d1"))
        assertFalse(page.isGone(open = true, "enclave:e1"))
        assertTrue(page.isGone(open = false, ""))
        page.close()
        assertFalse(page.isGone(open = false, ""))
        // everyone's endpoints are no device
        page.open("")
        assertFalse(page.isGone(open = true, ""))
        assertFalse(page.isGone(open = false, ""))
    }
}
