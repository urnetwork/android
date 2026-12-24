package com.bringyour.network.ui.account.lostkeys

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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

/** Going back to the old device deletes what this one has stored: the page says so before anything can be pressed. */
@Config(qualifiers = WindowSizes.COMPACT)
class TakeBackTest : ScreenshotTest() {

    private val kept = TakeBackUi(
        PageRead(KitShown(KitBody.Content)),
        Sdk.SidecarTakeBackChoose,
        startedAtMillis = 1_766_780_400_000,
        hasCodeField = true,
        canTakeBack = true,
    )
    private var ui: TakeBackUi by mutableStateOf(kept)
    private val code = TypedCode()
    private var taken = 0

    private val actions = object : TakeBackActions {
        override fun takeBack() {
            taken += 1
        }
    }

    private fun show() = compose.setContent {
        URNetworkTheme { TakeBackFrame(ui, SidecarHostState.Waiting(""), code, actions, onBack = {}) }
    }

    // the text up to the day it names
    private fun before(id: Int) = RuntimeEnvironment.getApplication().getString(id, "|").substringBefore("|")

    private fun words(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun itSaysWhatIsDeletedAndNothingIsChosenBefore() {
        show()
        compose.onNodeWithText(before(R.string.take_back_loses), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.take_back_opens)).assertExists()
        compose.onNodeWithText(words(R.string.take_back_action)).assertIsNotEnabled()
        compose.runOnIdle { code.text = "one two three" }
        compose.onNodeWithText(words(R.string.take_back_action)).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, taken) }
    }

    @Test
    fun aStorageOnThisDeviceAloneGoesWhole() {
        ui = kept.copy(losesAll = true)
        show()
        compose.onNodeWithText(before(R.string.take_back_loses_all), substring = true).assertExists()
    }

    // the old device can't come back any more: why, and no field
    @Test
    fun aDeviceThatWasLetInHasNoWayBack() {
        ui = TakeBackUi(PageRead(KitShown(KitBody.Empty)), Sdk.SidecarTakeBackChoose, errorId = Sdk.SidecarCodeTakeBackAdmitted)
        show()
        compose.onNodeWithText(words(R.string.take_back_admitted)).assertExists()
        compose.onNodeWithText(words(R.string.take_back_action)).assertDoesNotExist()
    }
}
