package com.bringyour.network.ui.settings.devices

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Other devices: whether the person still has a device decides what still counts, so the page chooses no answer for them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp")
class OtherDevicesAnswerTest {
    @get:Rule
    val compose = createComposeRule()

    private val asked = mutableListOf<String>()
    private val actions = object : OtherDevicesActions {
        override fun answer(reasonId: String) {
            asked += "answer $reasonId"
        }

        override fun preview() {
            asked += "preview"
        }
    }
    private val question = RevocationUi(1, "one", "Old phone", Sdk.SidecarRevokeStepReason)
    private var revocation = mutableStateOf(question)

    private fun show(first: RevocationUi) {
        revocation.value = first
        compose.setContent {
            URNetworkTheme {
                OtherDevicesFrame(
                    OtherDevicesUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First), revocation.value),
                    SidecarHostState.Online, actions, onBack = {},
                )
            }
        }
    }

    @Test
    fun noAnswerIsChosenAndNothingGoesOnWithoutOne() {
        show(question)
        compose.onNodeWithText(GONE).assertIsNotSelected()
        compose.onNodeWithText(HAVE).assertIsNotSelected()
        compose.onNodeWithText(CONTINUE).assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), asked)

        compose.onNodeWithText(HAVE).performClick()
        compose.onNodeWithText(GONE).performClick()
        assertEquals(listOf("answer ${Sdk.SidecarRevokeLost}", "answer ${Sdk.SidecarRevokeCompromise}"), asked)
    }

    @Test
    fun lostOrStolenAsksSinceWhenAndTheOtherDoesNot() {
        show(question.copy(reasonId = Sdk.SidecarRevokeCompromise))
        compose.onNodeWithText(GONE).assertIsSelected()
        compose.onNodeWithText(SINCE_WHEN).assertExists()
        compose.onNodeWithText(CONTINUE).assertIsNotEnabled()

        revocation.value = question.copy(reasonId = Sdk.SidecarRevokeLost, canPreview = true)
        compose.onNodeWithText(HAVE).assertIsSelected()
        compose.onNodeWithText(SINCE_WHEN).assertDoesNotExist()
        compose.onNodeWithText(CONTINUE).assertIsEnabled().performClick()
        assertEquals(listOf("preview"), asked)
    }

    @Test
    fun aRemovedDeviceIsReportedWithoutTheQuestion() {
        show(question.copy(removed = true, reasonId = Sdk.SidecarRevokeCompromise))
        compose.onNodeWithText("It was lost or stolen").assertExists()
        compose.onNodeWithText(SINCE_WHEN).assertExists()
        compose.onNodeWithText(HAVE).assertDoesNotExist()
    }

    @Test
    fun anotherDeviceIsNamedOnlyWhereOneCanRemoveIt() {
        val refused = question.copy(
            stepId = Sdk.SidecarRevokeStepRefused, reasonId = Sdk.SidecarRevokeCompromise, refusalId = Sdk.SidecarCodeRevokeParksSelf,
        )
        show(refused)
        compose.onNode(hasText("another device", substring = true)).assertDoesNotExist()
        revocation.value = refused.copy(anotherCanRevoke = true)
        compose.onNode(hasText("remove it from another device", substring = true)).assertExists()
    }

    private companion object {
        const val GONE = "Lost or stolen"
        const val HAVE = "I still have it"
        const val SINCE_WHEN = "When did you last have this device?"
        const val CONTINUE = "Continue"
    }
}
