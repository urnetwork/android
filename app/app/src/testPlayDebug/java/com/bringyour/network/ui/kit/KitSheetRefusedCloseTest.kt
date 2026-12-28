package com.bringyour.network.ui.kit

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** A sheet whose step can't be left now, since something is being sent, still stands after a person pulled it down. */
@Config(qualifiers = WindowSizes.COMPACT)
class KitSheetRefusedCloseTest : ScreenshotTest() {
    @Test
    fun aSheetThatMayNotCloseStands() {
        var asked by mutableStateOf(0)
        compose.setContent { URNetworkTheme { KitSheet("Add a webhook", onDismiss = { asked += 1 }) { Text("Sending") } } }
        compose.onNodeWithText("Sending").assertIsDisplayed()
        // the drag handle's own act, which hides the sheet as a pull does
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        assertEquals("the page was asked", 1, asked)
        compose.onNodeWithText("Sending").assertIsDisplayed()
    }
}
