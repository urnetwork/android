package com.bringyour.network.ui.shell

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.BadgedBox
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bot's dot: an agent waits for the person. It has no number, stands beside the icon's motion, and moves nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS")
class ShellTabDotTest {
    @get:Rule val compose = createComposeRule()
    private var tab by mutableStateOf(ShellTab("bot", "bot"))

    private fun show() = compose.setContent {
        URNetworkTheme {
            Column {
                BadgedBox(badge = { ShellTabBadge(tab) }) { Box(Modifier.size(24.dp).testTag("icon")) }
                ShellTabName("Bot", shellTabSpoken(tab, "Bot"))
            }
        }
    }

    private fun dots() = compose.onAllNodesWithTag(SHELL_TAB_DOT).fetchSemanticsNodes().size

    @Test
    fun itStandsAndIsSaidOnlyWhileAnAgentWaits() {
        show()
        assertEquals(0, dots())
        compose.onNodeWithText("Bot").assertExists()
        assertEquals(0, compose.onAllNodesWithContentDescription("Needs you", substring = true).fetchSemanticsNodes().size)
        compose.runOnIdle { tab = tab.copy(needsYou = true) }
        compose.onNodeWithContentDescription("Bot · Needs you").assertExists()
        assertEquals(1, dots())
        compose.runOnIdle { tab = tab.copy(needsYou = false) }
        compose.waitForIdle()
        assertEquals(0, dots())
    }

    @Test
    fun workAloneHasNoDotAndBothAreSaidTogether() {
        tab = tab.copy(working = true)
        show()
        compose.onNodeWithContentDescription("Bot · Working").assertExists()
        assertEquals(0, dots())
        compose.runOnIdle { tab = tab.copy(needsYou = true) }
        compose.onNodeWithContentDescription("Bot · Working · Needs you").assertExists()
        assertEquals(1, dots())
    }

    @Test
    fun theDotMovesNothing() {
        show()
        val icon = compose.onNodeWithTag("icon").getUnclippedBoundsInRoot()
        val name = compose.onNodeWithText("Bot").getUnclippedBoundsInRoot()
        compose.runOnIdle { tab = tab.copy(needsYou = true) }
        compose.waitForIdle()
        assertEquals(1, dots())
        assertEquals(icon, compose.onNodeWithTag("icon").getUnclippedBoundsInRoot())
        assertEquals(name, compose.onNodeWithText("Bot").getUnclippedBoundsInRoot())
    }
}
