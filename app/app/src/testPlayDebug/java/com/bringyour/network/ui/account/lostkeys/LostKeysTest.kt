package com.bringyour.network.ui.account.lostkeys

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.R
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the lost-keys page says and offers. When each way is offered is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class LostKeysTest : ScreenshotTest() {

    private val lost = LostKeysUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarLostKeysChoose)
    private var ui: LostKeysUi by mutableStateOf(lost)
    private var started = 0

    private val actions = object : LostKeysActions {
        override fun startNew() {
            started += 1
        }
    }

    private fun show() = compose.setContent {
        URNetworkTheme {
            LostKeysFrame(ui, SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_KEYSTORE_LOST), TypedCode(), actions, onBack = {})
        }
    }

    private fun set(next: LostKeysUi) = compose.runOnIdle { ui = next }

    private fun words(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun startingNewIsOfferedWhereSomebodyCanLetTheDeviceIn() {
        ui = lost.copy(offersStartNew = true)
        show()
        // nobody has answered yet
        compose.onNodeWithText("Start new").assertIsNotEnabled()
        set(lost.copy(offersStartNew = true, offline = true))
        compose.onNodeWithText("No connection.").assertExists()
        compose.onNodeWithText("Start new").assertIsNotEnabled()
        set(lost.copy(admitterId = Sdk.SidecarLostKeysAdmitterNobody))
        compose.onNodeWithText("Nobody can let this device back in", substring = true).assertExists()
        compose.onNodeWithText("Start new").assertDoesNotExist()
        set(lost.copy(admitterId = Sdk.SidecarLostKeysAdmitterDevice, offersStartNew = true, canStartNew = true))
        compose.onNodeWithText("Start new").assertIsEnabled()
    }

    // who lets the device in, and how long that takes, stands in the question too
    @Test
    fun theQuestionSaysWhatIsLostAndWhoLetsTheDeviceIn() {
        ui = lost.copy(hasCodeField = true, admitterId = Sdk.SidecarLostKeysAdmitterCode, offersStartNew = true, canStartNew = true, codeAdmits = true, codeWaits = true)
        show()
        compose.onNodeWithText("Start new").performClick()
        compose.onNodeWithText(words(R.string.lost_keys_start_body), substring = true).assertExists()
        compose.onAllNodesWithText(words(R.string.lost_keys_admit_code_later), substring = true).fetchSemanticsNodes().let { assertEquals(2, it.size) }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(0, started) }

        compose.onNodeWithText("Start new").performClick()
        compose.onAllNodesWithText("Start new").onLast().performClick()
        compose.runOnIdle { assertEquals(1, started) }
    }

    // where the old device can come back for a while, the question says until when instead of that it is lost
    @Test
    fun theQuestionSaysThatTheOldDeviceCanComeBack() {
        ui = lost.copy(admitterId = Sdk.SidecarLostKeysAdmitterDevice, offersStartNew = true, canStartNew = true, canComeBack = true)
        show()
        compose.onNodeWithText("Start new").performClick()
        compose.onNodeWithText(words(R.string.lost_keys_start_back), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.lost_keys_start_kept), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.lost_keys_start_body), substring = true).assertDoesNotExist()
    }

    @Test
    fun aMistypedWordIsNamedByItsPlaceAlone() {
        ui = lost.copy(hasCodeField = true, codeErrorId = Sdk.SidecarCodeRecoveryWords, codeWordPosition = 4)
        show()
        compose.onNodeWithText("Word 4 isn’t on the list. Check its spelling.").assertExists()
        compose.onNodeWithText("Open").assertIsNotEnabled()
    }
}
