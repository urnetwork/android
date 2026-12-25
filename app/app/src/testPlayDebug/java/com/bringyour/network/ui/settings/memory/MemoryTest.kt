package com.bringyour.network.ui.settings.memory

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextClearance
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** T30's search, which comes with the thirteenth thing. */
@Config(qualifiers = WindowSizes.COMPACT)
class MemoryTest : ScreenshotTest() {
    // erasing what was found leaves too few for a search, and the one that is set still limits the list
    @Test
    fun aSearchThatIsSetCanBeClearedHoweverFewAreLeft() {
        val asked = mutableListOf<String>()
        val actions = object : MemoryActions {
            override fun search(kindId: String, text: String) { asked += "$kindId:$text" }
        }
        fun held(count: Int, query: String) = MemoryUi(
            read = PageRead(kitShown("content", "", false)), enabled = true, canAct = true, query = query, noMatch = query.isNotEmpty(),
            counts = listOf(Sdk.SidecarMemorySuccess to count),
        )
        var ui by mutableStateOf(held(13, "tabs"))
        compose.setContent { URNetworkTheme { MemoryFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        val field = compose.onNode(hasSetTextAction())
        field.assertTextContains("tabs")
        compose.runOnIdle { ui = held(12, "tabs") }
        field.assertTextContains("tabs")
        field.performTextClearance()
        compose.runOnIdle {
            assertEquals(listOf(":"), asked)
            ui = held(12, "")
        }
        field.assertDoesNotExist()
    }
}
