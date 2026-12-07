package com.bringyour.network.ui.bot.sessions

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A test-only entry from a selected run. The fixture owns all replies. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w599dp-h640dp")
class BotSessionsRouteFixtureTest {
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
                    BotSessionsScreen(
                        ui = fixture.model.presentation(fixture.owner),
                        onEdit = fixture.model::edit,
                        onSearch = fixture.model::submit,
                        onRetry = fixture.model::retry,
                        onBack = {
                            fixture.model.bind(null)
                            showing = false
                        },
                    )
                } else {
                    TextButton(onClick = {
                        fixture.model.bind(fixture.owner)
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
}
