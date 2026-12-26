package com.bringyour.network.ui.account.cloud

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Google ended the sign-in to the person's own cloud, or it was to another account: what is said, and the way on. Over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class CloudSignInTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val asked = mutableListOf<String>()
    private val both = mapOf(
        Sdk.SidecarCloudErrorSignInEnded to R.string.cloud_error_sign_in_ended,
        Sdk.SidecarCloudErrorOtherAccount to R.string.cloud_error_other_account,
    )
    private val failed = CloudMachine(
        "k", Sdk.SidecarCloudGoogle, "sam-home", "us-central1", Sdk.SidecarCloudKindIndexerEnclave,
        stateId = Sdk.SidecarCloudMachineFailed, errorId = Sdk.SidecarCloudErrorSignInEnded, errorText = "from the core",
    )
    private var setup by mutableStateOf(
        CloudSetupUi(
            read = content, stepId = Sdk.SidecarCloudSetupMaking, regionsRead = content, priceRead = content, machine = failed,
            choice = CloudChoice(Sdk.SidecarCloudGoogle, Sdk.SidecarCloudKindIndexerEnclave), canTryAgain = true, signsInFirst = true,
        ),
    )
    private var machines by mutableStateOf(CloudMachinesUi(read = content, machineRead = content, priceRead = content, needsSignIn = true, canSignIn = true))

    private fun words(id: Int) = application.getString(id)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())

    private fun showSetup() = compose.setContent {
        URNetworkTheme {
            CloudSetupFrame(
                setup, SidecarHostState.Online,
                object : CloudSetupActions {
                    override fun tryAgain() {
                        asked += "again"
                    }

                    override fun deleteMade() {
                        asked += "delete"
                    }

                    override fun cancelSignIn() {
                        asked += "cancel"
                    }
                },
                CloudLinks(), onBack = {},
            )
        }
    }

    private fun showMachines() = compose.setContent {
        URNetworkTheme {
            CloudMachinesFrame(
                machines, SidecarHostState.Online,
                object : CloudMachinesActions {
                    override fun signInHere(machine: CloudMachine) {
                        asked += "sign in ${machine.key}"
                    }
                },
                CloudMachineLinks(), onBack = {},
            )
        }
    }

    @Test
    fun aFailedMakingSaysWhyInTheAppsWords() {
        showSetup()
        for ((errorId, said) in both) {
            compose.runOnIdle { setup = setup.copy(machine = failed.copy(errorId = errorId)) }
            compose.onNodeWithText(words(said)).assertExists()
            compose.onNodeWithText("from the core").assertDoesNotExist()
        }
    }

    @Test
    fun theButtonSaysThatTheSignInComesFirst() {
        showSetup()
        button(R.string.try_again).assertDoesNotExist()
        button(R.string.cloud_step_account).assertIsEnabled().performClick()
        button(R.string.cloud_delete_made).performClick()
        assertEquals(listOf("again", "delete"), asked)
        // the sdk's word decides, not the reason
        compose.runOnIdle { setup = setup.copy(signsInFirst = false) }
        button(R.string.cloud_step_account).assertDoesNotExist()
        button(R.string.try_again).assertExists()
        // one that was refused can only be deleted, whatever has to come first
        for (first in listOf(true, false)) {
            compose.runOnIdle { setup = setup.copy(canTryAgain = false, signsInFirst = first) }
            button(R.string.cloud_step_account).assertDoesNotExist()
            button(R.string.try_again).assertDoesNotExist()
            button(R.string.cloud_delete_made).assertExists()
        }
    }

    @Test
    fun whileTheCloudsPageIsOpenItCanBeLeft() {
        showSetup()
        compose.runOnIdle { setup = setup.copy(actId = Sdk.SidecarCloudSetupActSignIn) }
        button(R.string.cloud_step_account).assertDoesNotExist()
        button(R.string.cloud_delete_made).assertDoesNotExist()
        // nothing is being made while the person signs in
        compose.onNodeWithText(words(R.string.cloud_making_goes_on)).assertDoesNotExist()
        button(R.string.cancel).performClick()
        assertEquals(listOf("cancel"), asked)
    }

    @Test
    fun anUnfinishedMachineOffersTheSignInForBoth() {
        val left = failed.copy(errorId = "", errorText = "", isUnfinished = true)
        showMachines()
        for ((errorId, said) in both) {
            compose.runOnIdle {
                asked.clear()
                machines = machines.copy(
                    machines = listOf(left), openKey = "k", machine = left, notice = CloudNotice(Sdk.SidecarCloudMachineNoticeRefused, errorId, "from the core"),
                )
            }
            compose.onNodeWithText(words(said)).assertExists()
            compose.onNodeWithText("from the core").assertDoesNotExist()
            button(R.string.cloud_sign_in_here).assertIsEnabled().performClick()
            assertEquals(listOf("sign in k"), asked)
        }
    }
}
