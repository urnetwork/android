package com.bringyour.network.ui.bot

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A local SDK response exercises the sheet and the exact change the person chose. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h800dp")
class BotDeadlineFixtureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun checkedFirstPassAndFailedLaterAttemptStayDistinctWhileExtending() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val agent = "12345678-1234-1234-1234-123456789abc"
        val card = BotDeadlineJson.decode(agent, """{
            "agent":"$agent","at":"2026-04-01T17:02:01Z",
            "clock":{"run":"12345678-1234-1234-1234-123456789abd","revision":8,
                "due":"2026-04-01T17:00:00Z","phase":"Overdue","first_ready":"2026-04-01T16:45:00Z"},
            "fit":{"cuts":[{"step":"OAuth","why":"40 min behind"}],"skeleton_working":true},
            "results":[{"stage":"delivered","checks":"passed"},{"index":1,"stage":"tried, not kept","checks":"failure","detail":"timeout"}],
            "hosts":[{"sidecar_id":"one","physical":1,"logical":2,"load":0.96,"total":4096,"available":512,
                "volumes":[{"total":8192,"free":2048}]}]
        }""")
        val sent = mutableListOf<BotDeadlineAction>()
        compose.setContent { URNetworkTheme { BotRunDeadline(card, false, null) { sent.add(it) } } }
        compose.onNodeWithText("Overdue 3 min", substring = true).assertIsDisplayed().performClick()
        compose.onNodeWithText("First pass · passed").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Tried, not kept · failure").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("one · CPU 96%").assertExists()
        compose.onNodeWithText("RAM ", substring = true).assertExists()
        compose.onNodeWithText("Storage ", substring = true).assertExists()
        compose.onNodeWithText("+15 min").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(card.action(BotDeadlineAction.Choice.ADD_QUARTER)), sent) }
    }
}
