package com.bringyour.network.ui.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** The search over a list whose controller holds it: the field and the list never say two things. */
@Config(qualifiers = WindowSizes.COMPACT)
class KitListSearchTest : ScreenshotTest() {
    private var searched by mutableStateOf("")
    private val asked = mutableListOf<String>()

    private val field get() = compose.onNode(hasSetTextAction())

    private fun asked() = compose.runOnIdle { asked.toList().also { asked.clear() } }

    // the controller of before ended while the app was away, and the next one searches for nothing
    @Test
    fun anotherControllerSearchesForWhatTheFieldHolds() {
        compose.setContent { URNetworkTheme { KitListSearch(searched, "Search sites") { asked += it } } }
        assertEquals(emptyList<String>(), asked())
        field.performTextInput("report ")
        assertEquals(listOf("report "), asked())
        // a controller that drops the blanks has the same search
        compose.runOnIdle { searched = "report" }
        assertEquals(emptyList<String>(), asked())
        compose.runOnIdle { searched = "" }
        assertEquals(listOf("report "), asked())
        field.assertTextContains("report ")
    }

    @Test
    fun nothingIsSearchedForBeforeTheFirstRead() {
        var now by mutableStateOf<String?>(null)
        compose.setContent { KitSearchAgain(now, { "report" }) { asked += it } }
        assertEquals(emptyList<String>(), asked())
        compose.runOnIdle { now = "" }
        assertEquals(listOf("report"), asked())
    }

    @Test
    fun theFieldKeepsItsWordsOutOfSight() {
        lateinit var focus: FocusManager
        compose.setContent {
            focus = LocalFocusManager.current
            URNetworkTheme {
                KitColumn {
                    block("search") { KitListSearch(searched, "Search sites") { searched = it } }
                    rows(List(80) { "Row $it" }, key = { it }) { KitRow(it) }
                }
            }
        }
        field.performTextInput("row")
        // a field that has the focus is never let go of
        compose.runOnIdle { focus.clearFocus() }
        val list = compose.onNode(hasScrollToKeyAction())
        list.performScrollToKey("Row 79")
        field.assertDoesNotExist()
        list.performScrollToKey("search")
        field.assertTextContains("row")
        compose.runOnIdle { assertEquals("row", searched) }
    }
}
