package com.bringyour.network.ui.bot

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every row comes from a live run, with no production account or network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h800dp")
class BotWaitRowsFixtureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun oneWaitingCallDoesNotTurnTheOtherAgentIdle() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var snapshot by mutableStateOf(
            BotWorkSnapshot(
                agent = "12345678-1234-1234-1234-123456789abc",
                run = "12345678-1234-1234-1234-123456789abd",
                revision = 1uL, progressRevision = 2uL, work = null,
                activity = BotWorkActivity(
                    busy = BotWorkBusy.Working, needsYou = 1, runningCount = 1,
                    waits = listOf(BotWorkWait("K-29", "approval", "call", "push", 240000)),
                ),
                parked = listOf(BotWorkParked("p1", "send1", "send", "your approval")),
                jobs = listOf(BotWorkJob("j1", "build", "compile1")),
            ),
        )
        compose.setContent {
            URNetworkTheme {
                Column {
                    BotRunWorkStrip(BotWorkUi.Current(snapshot), rememberBotWorkLabels(), false, {})
                    BotRunWaitRows(snapshot)
                    BotLineRow(BotTerminalEntry.Line(1, BotLineKind.WAITED, "approval · push", 240000))
                }
            }
        }
        compose.onNodeWithText("Working").assertIsDisplayed()
        compose.onNodeWithText("1 waiting on you").assertIsDisplayed()
        compose.onNodeWithText("Call · approval · push · 4 min").assertIsDisplayed()
        compose.onNodeWithText("Parked · send · send1 · your approval").assertIsDisplayed()
        compose.onNodeWithText("Job · build · compile1 · j1").assertIsDisplayed()
        compose.onNodeWithText("Waited 4 min on approval · push").assertIsDisplayed()
        compose.runOnIdle {
            snapshot = snapshot.copy(
                activity = BotWorkActivity(BotWorkBusy.Waiting),
                parked = emptyList(),
                jobs = emptyList(),
            )
        }
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onNodeWithText("Working").assertDoesNotExist()
        compose.onNodeWithText("1 waiting on you").assertDoesNotExist()
        compose.onNodeWithText("Call · approval · push · 4 min").assertDoesNotExist()
        compose.onNodeWithText("Job · build · compile1 · j1").assertDoesNotExist()
    }
}
