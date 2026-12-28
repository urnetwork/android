package com.bringyour.network.ui.settings.memory

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    // a switch is there only where it is known whether it is on, and where something can be kept
    @Test
    fun theSwitchIsLeftOutUntilThereIsAPlaceForMemories() {
        val empty = PageRead(kitShown("empty", "", false))
        var ui by mutableStateOf(MemoryUi(read = empty, enabled = true, canAct = true))
        compose.setContent { URNetworkTheme { MemoryFrame(ui, SidecarHostState.Online, object : MemoryActions {}, onBack = {}) } }
        compose.onNode(isToggleable()).assertExists()
        compose.runOnIdle { ui = ui.copy(noVault = true) }
        compose.onNode(isToggleable()).assertDoesNotExist()
        compose.onNodeWithText("Nothing remembered", substring = true).assertExists()
        // kept, and another device has to bring it: never the empty page
        compose.runOnIdle { ui = MemoryUi(PageRead(kitShown("failed", "", true), errorId = Sdk.SidecarMemoryWaitingForDevice)) }
        compose.onNode(isToggleable()).assertDoesNotExist()
        compose.onNodeWithText("Waiting for another of your devices", substring = true).assertExists()
        compose.onNodeWithText("Nothing remembered", substring = true).assertDoesNotExist()
    }

    // the sheet stays with the person's words until the change is kept, and says why it wasn't
    @Test
    fun aRefusedChangeKeepsWhatThePersonWrote() {
        val asked = mutableListOf<String>()
        val actions = object : MemoryActions {
            override fun change(key: String, version: Long, text: String) { asked += "$key:$version:$text" }
        }
        fun row(version: Long, text: String) = MemoryRow(
            "p1", version, Sdk.SidecarMemoryPreference, text, why = "", how = "", passedCheck = "", ambiguous = false, timeMillis = 0, canChange = true,
        )
        fun held(row: MemoryRow) = MemoryUi(
            read = PageRead(kitShown("content", "", false)), enabled = true, canAct = true, counts = listOf(Sdk.SidecarMemoryPreference to 1),
            window = KitWindow(listOf(row), KitNewest.First),
        )
        val before = held(row(1, "Use tabs"))
        var ui by mutableStateOf(before)
        compose.setContent { URNetworkTheme { MemoryFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        compose.onNodeWithText("Use tabs").performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("Use spaces")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            assertEquals(listOf("p1:1:Use spaces"), asked)
            ui = before.copy(failedKey = "p1", failedId = Sdk.SidecarMemoryTextInvalid)
        }
        field.assertTextContains("Use spaces")
        assertTrue(compose.onAllNodesWithText("Too long, or empty.").fetchSemanticsNodes().isNotEmpty())

        // changed elsewhere meanwhile: both are there to compare
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { ui = held(row(2, "Use two tabs")).copy(failedKey = "p1", failedId = Sdk.SidecarMemoryChanged) }
        field.assertTextContains("Use spaces")
        assertTrue(compose.onAllNodesWithText("Use two tabs", substring = true).fetchSemanticsNodes().isNotEmpty())

        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { ui = held(row(2, "Use two tabs")).copy(canAct = false, actId = Sdk.SidecarMemoryActChange, actKey = "p1") }
        field.assertTextContains("Use spaces")
        // the act is over before its failure is told
        compose.runOnIdle { ui = held(row(2, "Use two tabs")) }
        field.assertTextContains("Use spaces")
        compose.runOnIdle { ui = held(row(3, "Use spaces")) }
        field.assertDoesNotExist()
        assertEquals(listOf("p1:1:Use spaces", "p1:1:Use spaces", "p1:2:Use spaces"), asked)
    }

    // changed elsewhere while the person writes: they see it before they write over it
    @Test
    fun aChangeFromElsewhereIsSeenBeforeItIsWrittenOver() {
        fun held(version: Long, text: String) = MemoryUi(
            read = PageRead(kitShown("content", "", false)), enabled = true, canAct = true, counts = listOf(Sdk.SidecarMemoryPreference to 1),
            window = KitWindow(
                listOf(MemoryRow("p1", version, Sdk.SidecarMemoryPreference, text, why = "", how = "", passedCheck = "", ambiguous = false, timeMillis = 0, canChange = true)),
                KitNewest.First,
            ),
        )
        var ui by mutableStateOf(held(1, "Use tabs"))
        compose.setContent { URNetworkTheme { MemoryFrame(ui, SidecarHostState.Online, object : MemoryActions {}, onBack = {}) } }
        compose.onNodeWithText("Use tabs").performClick()
        val field = compose.onNode(hasSetTextAction())
        compose.runOnIdle { ui = held(2, "Use two tabs") }
        field.assertTextContains("Use two tabs")
        field.performTextReplacement("Use spaces")
        compose.onNodeWithText("It changed since you opened it. This is how it is now.").assertDoesNotExist()
        compose.runOnIdle { ui = held(3, "Use four tabs") }
        field.assertTextContains("Use spaces")
        compose.onNodeWithText("It changed since you opened it. This is how it is now.").assertExists()
        assertTrue(compose.onAllNodesWithText("Use four tabs", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    // an Arabic or a Hebrew keyboard types marks that the sdk doesn't keep
    @Test
    fun aTextIsComparedAsItIsKept() {
        assertEquals("Use tabs\n\tin Go", keptText(" \u200fUse\u0007 tabs\n\tin\u2069 Go\u061c "))
        assertEquals("", keptText("\u200e \u202b"))
    }
}
