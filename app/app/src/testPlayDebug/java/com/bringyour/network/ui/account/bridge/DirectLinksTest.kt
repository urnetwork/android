package com.bringyour.network.ui.account.bridge

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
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

/** The switch for direct connections under the Bridge's devices, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class DirectLinksTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<Boolean>()

    private val on = DirectLinksUi(PageRead(KitShown(KitBody.Content)), on = true, canChange = true, isFixed = false, errorId = "")
    private var ui by mutableStateOf(on)

    private fun words(id: Int) = application.getString(id)
    private val row get() = compose.onNode(hasText(words(R.string.direct_links_title)) and isToggleable())

    private fun show() = compose.setContent {
        URNetworkTheme {
            val shown = directLinksShown(ui, onChange = { asked += it })
            KitColumn { directLinks(shown) }
        }
    }

    @Test
    fun aTapAsksForTheOtherAndTheRowSaysWhatIsSo() {
        show()
        row.assertIsOn().performClick()
        // the row moves only with the controller's answer
        row.assertIsOn()
        ui = on.copy(on = false)
        compose.onNodeWithText(words(R.string.direct_links_off), substring = true).assertExists()
        row.assertIsOff().performClick()
        assertEquals(listOf(false, true), asked)
    }

    @Test
    fun whoMayNotChangeItSeesHowItStandsAndWhy() {
        ui = on.copy(canChange = false, isFixed = true)
        show()
        row.assertIsOn().assertIsNotEnabled()
        compose.onNodeWithText(words(R.string.direct_links_admin)).assertExists()
        // an error stands in its place
        ui = ui.copy(errorId = Sdk.SidecarDirectLinksErrorOffline)
        compose.onNodeWithText(words(R.string.direct_links_error_offline)).assertExists()
        compose.onNodeWithText(words(R.string.direct_links_admin)).assertDoesNotExist()
        ui = on
        row.assertIsEnabled()
    }

    @Test
    fun nothingStandsUntilItIsKnown() {
        ui = on.copy(read = PageRead(KitShown(KitBody.Skeleton)))
        show()
        compose.onNodeWithText(words(R.string.direct_links_title)).assertDoesNotExist()
    }

    @Test
    fun aReasonThisAppDoesNotKnowHasTheGeneralSentence() {
        assertEquals(null, directLinksError(""))
        assertEquals(R.string.direct_links_admin, directLinksError(Sdk.SidecarDirectLinksErrorRole))
        assertEquals(R.string.direct_links_error_failed, directLinksError("made_up"))
    }
}
