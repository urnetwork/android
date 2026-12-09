package com.bringyour.network.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.bot.sessions.BOT_SESSIONS_STATUS_CARD_TAG
import com.bringyour.network.ui.bot.sessions.BotSessionMatch
import com.bringyour.network.ui.bot.sessions.BotSessionsFixture
import com.bringyour.network.ui.bot.sessions.BotSessionsPresentation
import com.bringyour.network.ui.bot.sessions.BotSessionsReply
import com.bringyour.network.ui.bot.sessions.BotSessionsScreen
import com.bringyour.network.ui.bot.sessions.BotSessionsSelection
import com.bringyour.network.ui.bot.sessions.BotSessionsStatus
import com.bringyour.network.ui.bot.sessions.BotSessionsUi
import com.bringyour.network.ui.bot.sessions.sessionFixtureId
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises screen content with a synthetic selected run and a test-only owner. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w599dp-h640dp")
class BotSessionsScreenFixtureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun openSearchAndReturnThroughTheSelectedRun() {
        val fixture = BotSessionsFixture()
        val run = sessionFixtureId(2)
        val agent = sessionFixtureId(3)
        fixture.owner.state.value = requireNotNull(fixture.owner.state.value)
            .copy(selected = BotSessionsSelection(agent, run))
        fixture.owner.reply = {
            BotSessionsReply.Json("""{"runs":[{"run":"$run","agent":"$agent","last_millis":0}]}""")
        }
        compose.setContent {
            URNetworkTheme {
                var showing by remember { mutableStateOf(false) }
                if (showing) {
                    BotSessionsScreen(fixture.presentation { showing = false })
                } else {
                    TextButton(onClick = {
                        fixture.enter()
                        showing = true
                    }) {
                        Text("Open sessions from fixture run")
                    }
                }
            }
        }
        compose.onNodeWithText("Open sessions from fixture run").performClick()
        compose.onNodeWithContentDescription("Search sessions").performTextInput("synthetic query")
        compose.runOnIdle { assertTrue(fixture.owner.reads.isEmpty()) }
        compose.onNodeWithText("Search").performClick()
        compose.runOnIdle { fixture.finish() }
        compose.onNodeWithText("Current").assertIsDisplayed()
        compose.onNodeWithText(run, substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Open sessions from fixture run").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(run, fixture.owner.state.value?.selected?.runId)
            assertEquals(1, fixture.owner.reads.size)
        }
    }

    @Test
    fun ownerReplacementDisposesTheFormThatHeldKeyboardFocus() {
        val fixture = BotSessionsFixture()
        compose.setContent {
            URNetworkTheme {
                BotSessionsScreen(fixture.presentation())
            }
        }
        val field = compose.onNodeWithContentDescription("Search sessions")
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        field.assertIsFocused()
        field.performTextInput("former member draft")

        compose.runOnIdle {
            fixture.owner.replaceMember()
            fixture.model.synchronize()
        }

        compose.onNodeWithContentDescription("Search sessions").assertIsNotFocused()
        compose.runOnIdle {
            assertTrue(fixture.model.ui.query.text.isEmpty())
            assertTrue(fixture.owner.reads.isEmpty())
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h700dp")
    fun pendingEmptyAndFailureUseTheSameMeasuredStatusCardAtLargeType() {
        var status: BotSessionsStatus by mutableStateOf(BotSessionsStatus.Searching)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                URNetworkTheme {
                    BotSessionsScreen(BotSessionsPresentation(BotSessionsUi(status)))
                }
            }
        }
        fun cardHeight() = compose.onNodeWithTag(BOT_SESSIONS_STATUS_CARD_TAG).fetchSemanticsNode().boundsInRoot.height

        val height = cardHeight()
        assertTrue(height > 0f)
        compose.onNodeWithContentDescription("Searching sessions").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertDoesNotExist()

        compose.runOnIdle { status = BotSessionsStatus.NoMatches }
        assertEquals(height, cardHeight(), 0f)
        compose.onNodeWithText("No matching sessions on this device.").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertDoesNotExist()

        compose.runOnIdle { status = BotSessionsStatus.Failed }
        assertEquals(height, cardHeight(), 0f)
        compose.onNodeWithText("Could not search session history.").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w840dp-h640dp")
    fun wideningTransfersDisclosureFocusAndNarrowingKeepsTheScrolledRunVisible() {
        var width by mutableStateOf(599f)
        lateinit var focusManager: FocusManager
        val rows = (1..13).map { BotSessionMatch(sessionFixtureId(it), null, null, 0) }
        val presentation = BotSessionsPresentation(BotSessionsUi(BotSessionsStatus.Matches, rows = rows))
        compose.setContent {
            CompositionLocalProvider(
                LocalWindowLayout provides WindowLayout(width, 640f, tabletop = false, hinge = null),
            ) {
                URNetworkTheme {
                    focusManager = LocalFocusManager.current
                    Box(Modifier.width(width.dp)) {
                        BotSessionsScreen(presentation)
                    }
                }
            }
        }
        val heading = compose.onNodeWithText("Earlier (13)")
        val firstRun = compose.onNodeWithText(rows.first().runId, substring = true)
        firstRun.assertDoesNotExist()
        heading.performSemanticsAction(SemanticsActions.RequestFocus)
        heading.assertIsFocused()

        compose.runOnIdle { width = 600f }
        heading.assertIsFocused()
        firstRun.assertIsDisplayed()

        compose.runOnIdle { focusManager.clearFocus() }
        val anchor = rows[7].runId
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("run:$anchor")
        compose.runOnIdle { width = 599f }
        compose.onNodeWithText(anchor, substring = true).assertIsDisplayed()
    }
}
