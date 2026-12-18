package com.bringyour.network.ui.bot.intent

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.bot.BotDeadlineAction
import com.bringyour.network.ui.bot.BotDeadlineJson
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class PlanIntentFixtureTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun collapseKeepsTheGoalAndSteeringNeverStartsWork() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val agent = "00000000-0000-4000-8000-000000000011"
        val run = "00000000-0000-4000-8000-000000000012"
        val card = BotDeadlineJson.decode(agent, """{"agent":"$agent","at":"2026-12-17T11:00:00Z",
            "clock":{"run":"$run","revision":1,"source":"person","due":"2026-12-17T12:00:00Z"},
            "work_revision":1,"fit":{},"goal":"Prepare notes","ask":"List decisions","done":"List ready",
            "first_pass":["Read"],"estimate":15,"later":[{"text":"Archive","kind":"offer"}]}""")
        var opened = 0
        val actions = mutableListOf<BotDeadlineAction>()
        compose.setContent {
            URNetworkTheme {
                WhatIUnderstood(requireNotNull(card.intent), card, false, { opened++ }) { actions.add(it) }
            }
        }
        compose.onNodeWithText("Prepare notes").assertExists()
        compose.onNodeWithText("List decisions").assertDoesNotExist()
        compose.onNodeWithText("Show more").performClick()
        compose.onNodeWithText("List decisions").assertExists()
        compose.onNodeWithText("List ready").assertExists()
        compose.onNodeWithText("Optional work").assertExists()
        compose.onNodeWithText("Go").assertDoesNotExist()
        compose.onNodeWithText("Steer").performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertTrue(actions.isEmpty())
        }
    }
}
