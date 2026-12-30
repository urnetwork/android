package com.bringyour.network.ui.bot.files

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card of a file that the editor can't take (T43, OPEN-3, OPEN-10). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h800dp")
class BotFileCardTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun useReducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun card(name: String, location: String) = BotFileCard(
        key = name, name = name, path = name, location = location, preview = "", why = "", readOnly = "",
        change = BotFileChange(), byteCount = 9, draftIds = emptyList(),
    )

    /** A picture opens in no editor, so its card alone offers Share and Export, each under the warning. */
    @Test
    fun aPicturesCardHandsItOver() {
        val asked = mutableListOf<String>()
        val actions = object : BotFileActions {
            override fun handOver(path: String, share: Boolean) {
                asked += (if (share) "share " else "export ") + path
            }
        }
        val ui = BotFileUi(
            version = 1, closed = false, path = "map", canSearch = true,
            cards = listOf(
                card("map.png", "here").copy(readOnly = "Can't be edited here yet", handOver = true),
                card("b.md", "there").copy(openIn = "vim", openOn = "dana-laptop"),
            ),
        )
        compose.setContent { URNetworkTheme { BotFileFrame(BotFileShown(ui), actions) } }
        // the reason stands behind it (0e1b6120f)
        compose.onNodeWithText("Can’t be edited here", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open in vim on dana-laptop").assertIsDisplayed()
        // the text file's card offers neither
        for (action in listOf("Share", "Export")) compose.onAllNodes(hasText(action) and hasClickAction()).assertCountEquals(1)
        compose.onNodeWithText("Share").performClick()
        compose.onNodeWithText("Exported files are no longer protected by URnetwork.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(asked.isEmpty()) }
        for (action in listOf("Share", "Export")) {
            compose.onNodeWithText(action).performClick()
            compose.onNode(hasText(action) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        }
        compose.runOnIdle { assertEquals(listOf("share map.png", "export map.png"), asked) }
    }

    /** The repositories whose names the phone put away are said once, with the button that looks in them too. */
    @Test
    fun whatThePhonePutAwayIsLookedInWhenAsked() {
        var asked = 0
        val actions = object : BotFileActions {
            override fun searchMore() {
                asked += 1
            }
        }
        val away = "3 repos not searched on this phone: Search more"
        val ui = BotFileUi(
            version = 1, closed = false, path = "map", canSearch = true, canSearchMore = true,
            cards = listOf(card("b.md", "there")), coverage = listOf("build1 is offline", away), awayCount = 3, awayLine = away,
        )
        compose.setContent { URNetworkTheme { BotFileFrame(BotFileShown(ui), actions) } }
        compose.onNodeWithText("build1 is offline", substring = true).assertIsDisplayed()
        compose.onAllNodes(hasText(away, substring = true)).assertCountEquals(0)
        compose.onNodeWithText("3 repos not searched on this device").assertIsDisplayed()
        compose.onNodeWithText("Search more").performClick()
        compose.runOnIdle { assertEquals(1, asked) }
    }
}
