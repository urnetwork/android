package com.bringyour.network.ui.account.lostkeys

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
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

/** Going back to the old device deletes nothing, and the page says what stays, or what stands in the way, before anything can be pressed. */
@Config(qualifiers = WindowSizes.COMPACT)
class TakeBackTest : ScreenshotTest() {

    private val kept = TakeBackUi(
        PageRead(KitShown(KitBody.Content)),
        Sdk.SidecarTakeBackChoose,
        startedAtMillis = 1_766_780_400_000,
        staysSince = true,
        hasCodeField = true,
        canTakeBack = true,
    )
    private var ui: TakeBackUi by mutableStateOf(kept)
    private val code = TypedCode()
    private var taken = 0
    private var takenAsIs = 0
    private var looked = 0

    private val actions = object : TakeBackActions {
        override fun takeBack() {
            taken += 1
        }

        override fun takeBackAsIs() {
            takenAsIs += 1
        }

        override fun refresh() {
            looked += 1
        }
    }

    private fun show() = compose.setContent {
        URNetworkTheme { TakeBackFrame(ui, SidecarHostState.Waiting(""), code, actions, onBack = {}) }
    }

    // the text up to the day it names
    private fun before(id: Int) = RuntimeEnvironment.getApplication().getString(id, "|").substringBefore("|")

    private fun words(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun itSaysWhatStaysAndNothingIsChosenBefore() {
        show()
        compose.onNodeWithText(before(R.string.take_back_stays), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.take_back_opens)).assertExists()
        compose.onNodeWithText(words(R.string.storage_use)).assertIsNotEnabled()
        compose.runOnIdle { code.text = "one two three" }
        compose.onNodeWithText(words(R.string.storage_use)).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(1, 0), listOf(taken, takenAsIs)) }
    }

    // the network's storage is elsewhere, so there are no two here to choose from
    @Test
    fun aDeviceWithNoStorageOfItsOwnGoesBack() {
        ui = kept.copy(staysSince = false)
        show()
        compose.onNodeWithText(before(R.string.take_back_stays), substring = true).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.take_back_opens)).assertExists()
        compose.onNodeWithText(words(R.string.storage_use)).assertDoesNotExist()
        // the page's title and its button
        compose.onAllNodesWithText(words(R.string.take_back_title)).assertCountEquals(2)
    }

    // a device that was set aside has its keys, so nothing is typed
    @Test
    fun aDeviceThatWasSetAsideNeedsNoCode() {
        ui = kept.copy(hasCodeField = false, needsNothing = true)
        show()
        compose.onNodeWithText(words(R.string.recovery_code)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.take_back_opens)).assertDoesNotExist()
        // the page's title has the same words
        val use = compose.onNode(hasText(words(R.string.storage_use)) and hasClickAction())
        use.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(0, 1), listOf(taken, takenAsIs)) }
        compose.runOnIdle { ui = ui.copy(stateId = Sdk.SidecarTakeBackReturning, canTakeBack = false) }
        use.assertIsNotEnabled()
    }

    // what stands in the way stands in place of the code's field, and is looked at again
    @Test
    fun whatStandsInTheWayIsSaidInPlaceOfTheField() {
        var looks = 0
        ui = kept.copy(refusalId = Sdk.SidecarCodeTakeBackShared, canTakeBack = false)
        show()
        for ((id, text) in listOf(
            Sdk.SidecarCodeTakeBackShared to R.string.take_back_shared,
            Sdk.SidecarCodeTakeBackMachines to R.string.take_back_machines,
            Sdk.SidecarCodeTakeBackUnchecked to R.string.take_back_unchecked,
        )) {
            compose.runOnIdle { ui = ui.copy(refusalId = id) }
            compose.onNodeWithText(words(text)).assertExists()
            for (absent in listOf(R.string.take_back_opens, R.string.recovery_code, R.string.storage_use)) {
                compose.onNodeWithText(words(absent)).assertDoesNotExist()
            }
            compose.onNodeWithText(words(R.string.try_again)).performClick()
            looks += 1
            compose.runOnIdle { assertEquals(looks, looked) }
        }
    }

    // the old device can't come back any more: why, and no field
    @Test
    fun aDeviceThatWasLetInHasNoWayBack() {
        ui = TakeBackUi(PageRead(KitShown(KitBody.Empty)), Sdk.SidecarTakeBackChoose, errorId = Sdk.SidecarCodeTakeBackAdmitted)
        show()
        compose.onNodeWithText(words(R.string.take_back_admitted)).assertExists()
        compose.onNodeWithText(words(R.string.storage_use)).assertDoesNotExist()
    }
}
