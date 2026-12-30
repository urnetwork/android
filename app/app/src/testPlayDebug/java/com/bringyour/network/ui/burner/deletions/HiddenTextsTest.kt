package com.bringyour.network.ui.burner.deletions

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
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

/** What a removed device erased: the row that leads to it, and the sheet's two answers, the erasing one asked about first. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class HiddenTextsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val row = HiddenText("d", "r1", deviceName = "Old laptop", conversationCount = 2)
    private var ui by mutableStateOf(HiddenTextsUi(content, listOf(row), canShow = true, oneMessage = true))
    private val asked = mutableListOf<String>()
    private val actions = object : HiddenTextsActions {
        override fun refresh() {
            asked += "again"
        }

        override fun keepErased(shown: HiddenText) {
            asked += "erase " + shown.review
        }

        override fun showAgain(shown: HiddenText) {
            asked += "show " + shown.review
        }
    }

    private fun words(id: Int) = application.getString(id)

    private fun node(id: Int) = compose.onNodeWithText(words(id))

    @Test
    fun theRowStandsWhereThereIsSomethingAndTellsAFailureOnlyWhereItCanBeRetried() {
        var retries by mutableStateOf(true)
        compose.setContent {
            URNetworkTheme {
                KitColumn { hiddenTextsRow(ui, onRetry = if (retries) ({ actions.refresh() }) else null) { asked += "open" } }
            }
        }
        node(R.string.hidden_texts_title).performClick()
        compose.runOnIdle { ui = HiddenTextsUi(PageRead(KitShown(KitBody.Empty))) }
        node(R.string.hidden_texts_title).assertDoesNotExist()
        compose.runOnIdle { ui = HiddenTextsUi(PageRead(KitShown(KitBody.Failed))) }
        node(R.string.hidden_texts_failed).assertExists()
        node(R.string.try_again).performClick()
        compose.runOnIdle { retries = false }
        node(R.string.hidden_texts_title).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("open", "again"), asked) }
    }

    @Test
    fun showingAsksNothingAndErasingAsksFirst() {
        compose.setContent { URNetworkTheme { Column { HiddenTextSheetContent(ui, actions) } } }
        node(R.string.hidden_texts_show_one).performClick()
        node(R.string.hidden_texts_keep_erased_one).performClick()
        node(R.string.hidden_texts_erase_title).assertExists()
        compose.runOnIdle { assertEquals(listOf("show r1"), asked) }
        node(R.string.hidden_texts_erase).performClick()
        compose.runOnIdle { assertEquals(listOf("show r1", "erase r1"), asked) }

        compose.runOnIdle { ui = ui.copy(actId = Sdk.SidecarHiddenTextsActShow, actKey = "d") }
        node(R.string.hidden_texts_keep_erased_one).assertIsNotEnabled()

        // a device that can't bring them back says which can
        compose.runOnIdle { ui = ui.copy(actId = "", actKey = "", canShow = false) }
        node(R.string.hidden_texts_show_one).assertDoesNotExist()
        node(R.string.hidden_texts_other_device).assertExists()
    }
}
