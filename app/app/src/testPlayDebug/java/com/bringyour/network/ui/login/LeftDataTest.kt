package com.bringyour.network.ui.login

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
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

/**
 * "Erase this device's data" for whoever can't sign in any more (owner
 * decision 1471). What is left, which goes and when none may is the sdk's and
 * tested there: here each state is drawn, and each tap is its act.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h800dp")
class LeftDataTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val home = LeftNetwork("1/a", "0a1b2c3d-0000-4000-8000-000000000001", "home", byteCount = 5_000_000, lastUsedAtMillis = 1_735_819_200_000)
    private val work = LeftNetwork("2/b", "9f8e7d6c-0000-4000-8000-000000000002", "work")
    private val offered = LeftDataUi(Sdk.SidecarLeftDataOffer, listOf(home))
    private val asked = LeftDataUi(Sdk.SidecarLeftDataAsked, listOf(home), canChoose = true, canErase = true)
    private var ui by mutableStateOf(offered)
    private val told = mutableListOf<String>()
    private val actions = object : LeftDataActions {
        override fun ask() { told += "ask" }
        override fun choose(id: String, chosen: Boolean) { told += "$id $chosen" }
        override fun erase() { told += "erase" }
        override fun dismiss() { told += "dismiss" }
    }

    private fun words(id: Int) = application.getString(id)
    private fun offer() = compose.onNode(hasText(words(R.string.left_data_erase)) and hasClickAction())
    private fun question() = compose.onNodeWithText(words(R.string.left_data_title))
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun row(name: String) = compose.onNode(hasText(name, substring = true) and isToggleable())

    private fun show(first: LeftDataUi) {
        ui = first
        compose.setContent { URNetworkTheme { LeftDataOffer(ui, actions) } }
    }

    private fun becomes(next: LeftDataUi) = compose.runOnIdle { ui = next }

    @Test
    fun whereNothingIsLeftThereIsNothing() {
        show(LeftDataUi())
        offer().assertDoesNotExist()
        // a state that a later sdk names erases nothing
        becomes(asked.copy(stateId = "later"))
        offer().assertDoesNotExist()
        question().assertDoesNotExist()
    }

    @Test
    fun nothingGoesBeforeTheRedButton() {
        show(offered)
        question().assertDoesNotExist()
        offer().performClick()
        becomes(asked)
        question().assertExists()
        compose.onNodeWithText(words(R.string.left_data_body)).assertExists()
        // a single network is named, with nothing to choose
        compose.onNodeWithText("home", substring = true).assertExists()
        compose.onNodeWithText("0a1b2c3d", substring = true).assertExists()
        compose.onNode(isToggleable()).assertDoesNotExist()
        button(R.string.cancel).performClick()
        assertEquals(listOf("ask", "dismiss"), told)
        button(R.string.deleted_network_erase).assertIsEnabled().performClick()
        assertEquals(listOf("ask", "dismiss", "erase"), told)
    }

    /** It can't be left or asked for twice while it runs, and says when it is done. */
    @Test
    fun whileItErasesThereIsNothingToPress() {
        show(asked.copy(stateId = Sdk.SidecarLeftDataErasing, canChoose = false, canErase = false))
        button(R.string.cancel).assertIsNotEnabled()
        becomes(LeftDataUi(Sdk.SidecarLeftDataErased))
        question().assertDoesNotExist()
        compose.onNodeWithText(words(R.string.deleted_network_erased)).assertExists()
        button(R.string.done).performClick()
        assertEquals(listOf("dismiss"), told)
    }

    /** Nobody loses a second network by an answer about the first. */
    @Test
    fun eachOfSeveralNetworksIsChosen() {
        val several = asked.copy(networks = listOf(home, work.copy(chosen = false), LeftNetwork("3/")))
        show(several)
        row("home").assertIsOn().performClick()
        row("work").assertIsOff().performClick()
        row(words(R.string.left_data_unknown)).assertIsOn()
        assertEquals(listOf("1/a false", "2/b true"), told)
        // without one there is nothing to erase, and while it runs nothing to choose
        becomes(several.copy(canErase = false))
        button(R.string.deleted_network_erase).assertIsNotEnabled()
        becomes(several.copy(canChoose = false))
        row("work").assertIsNotEnabled()
    }

    @Test
    fun aFailureStaysInTheQuestion() {
        show(asked.copy(stateId = Sdk.SidecarLeftDataFailed))
        compose.onNodeWithText(words(R.string.storage_restore_retry)).assertExists()
        button(R.string.deleted_network_erase).assertIsEnabled().performClick()
        assertEquals(listOf("erase"), told)
        becomes(asked)
        compose.onNodeWithText(words(R.string.storage_restore_retry)).assertDoesNotExist()
    }
}
