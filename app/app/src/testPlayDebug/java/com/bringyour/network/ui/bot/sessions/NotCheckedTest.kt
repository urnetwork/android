package com.bringyour.network.ui.bot.sessions

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadRowContent
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a removed device wrote and nobody had checked: a switch is refused with
 * the reason and, where an earlier part was checked, a press that plans from
 * there. A screen reader is told on the thread's row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h2400dp")
class NotCheckedTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var presses = 0
    private val actions = object : BotSessionsActions {
        override fun planFromLastChecked() { presses += 1 }
    }
    private val refused = BotSessionSwitch("a", state = "refused", errorId = Sdk.SidecarSessionErrorNotChecked, notCheckedDeviceName = "nas")

    private fun show(switching: () -> BotSessionSwitch) = compose.setContent {
        URNetworkTheme {
            Column {
                BotSwitchContent(switching(), onModel = {}, actions)
                BotSwitchFoot(switching(), actions)
            }
        }
    }

    @Test
    fun `the person presses to plan from the last checked part`() {
        val switching = mutableStateOf(refused.copy(lastCheckedMillis = 1_700_000_000_000))
        show { switching.value }
        compose.onNodeWithText(context.getString(R.string.sessions_not_checked_body, "nas"), substring = true).assertExists()
        assertEquals(0, presses)
        // the button names the time, so it is found by what comes before it
        val start = context.getString(R.string.sessions_not_checked_start, "\u0000").substringBefore('\u0000')
        compose.onNodeWithText(start, substring = true).performClick()
        assertEquals(1, presses)
    }

    @Test
    fun `with no checked part there is nothing to press`() {
        show { refused }
        compose.onNodeWithText(context.getString(R.string.sessions_not_checked_none)).assertExists()
        val start = context.getString(R.string.sessions_not_checked_start, "\u0000").substringBefore('\u0000')
        compose.onAllNodesWithText(start, substring = true).assertCountEquals(0)
    }

    @Test
    fun `a row that nobody checked says so to a screen reader alone`() {
        compose.setContent {
            URNetworkTheme {
                BotThreadRowContent(BotThreadRow("a", 1, kind = Sdk.SidecarThreadUser, notChecked = true), "hello", object : BotThreadLinks {}) { null }
            }
        }
        val words = context.getString(R.string.thread_not_checked_part)
        compose.onNodeWithText("hello").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words))
        compose.onAllNodesWithText(words).assertCountEquals(0)
    }
}
