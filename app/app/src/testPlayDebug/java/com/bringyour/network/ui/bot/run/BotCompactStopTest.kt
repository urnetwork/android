package com.bringyour.network.ui.bot.run

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** The summary of a session takes as long as its model works (DESIGN-COMPUTE 7.4): the sheet says so, and Stop ends it. Over made-up state. */
@Config(qualifiers = WindowSizes.COMPACT)
class BotCompactStopTest : ScreenshotTest() {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val said = mutableListOf<String>()
    private var compact by mutableStateOf(BotRunCompact(Sdk.SidecarBotCompactReady, contextTokens = 29_000, contextWindow = 131_072))
    private var canStop by mutableStateOf(false)
    private var stopCharged by mutableStateOf(false)

    private fun text(id: Int) = compose.onNodeWithText(application.getString(id))
    private fun show(change: () -> Unit) {
        compose.runOnIdle(change)
        compose.waitForIdle()
    }

    @Test
    fun theSummaryBeingMadeIsSaidAndStopped() {
        compose.setContent {
            URNetworkTheme {
                BotCompactSheet(compact, canStop, stopCharged, onCompact = { said += "compact" }, onStop = { said += "stop" }, onDismiss = { said += "close" })
            }
        }
        // idle, there is nothing to stop
        text(R.string.bot_run_stop).assertDoesNotExist()
        text(R.string.bot_run_compacting).assertDoesNotExist()
        text(R.string.bot_run_compact).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("compact"), said)

        show { compact = compact.copy(state = Sdk.SidecarBotCompactCompacting) }
        text(R.string.bot_run_compacting).assertExists()
        text(R.string.bot_run_compact).assertIsNotEnabled()
        // until the session is read at work
        text(R.string.bot_run_stop).assertIsNotEnabled()
        show { canStop = true }
        text(R.string.bot_run_stop).assertIsEnabled()
        text(R.string.bot_run_stop_charged).assertDoesNotExist()
        show { stopCharged = true }
        text(R.string.bot_run_stop_charged).assertExists()
        text(R.string.bot_run_stop).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("compact", "stop"), said)

        // one that fails by itself says so
        show { compact = compact.copy(state = Sdk.SidecarBotCompactReady, failed = true) }
        text(R.string.bot_run_stop).assertDoesNotExist()
        text(R.string.bot_run_compact_failed).assertExists()
    }
}
