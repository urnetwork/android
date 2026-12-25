package com.bringyour.network.ui.bot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.BotAgentActions
import com.bringyour.network.ui.bot.agents.BotAgentFrame
import com.bringyour.network.ui.bot.agents.BotAgentsActions
import com.bringyour.network.ui.bot.agents.BotAgentsFrame
import com.bringyour.network.ui.bot.harnesses.BotHarnessesActions
import com.bringyour.network.ui.bot.harnesses.BotHarnessesFrame
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenActions
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenPages
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenPanes
import com.bringyour.network.ui.bot.sessions.BotSessionsActions
import com.bringyour.network.ui.bot.sessions.BotSessionsFrame
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** T2, T5, T8, T9 and T35 word their read themselves: each offers Retry where a refused sidecar can start again, and nowhere else. */
@Config(qualifiers = WindowSizes.COMPACT)
class BotHostRetryTest : ScreenshotTest() {

    private val query = TextFieldValue()

    private val pages: List<Pair<String, @Composable (SidecarHostState) -> Unit>> = listOf(
        "harnesses" to { host -> BotHarnessesFrame(null, host, query, object : BotHarnessesActions {}, onQuery = {}, onBack = {}, onCreate = null) },
        "agents" to { host ->
            BotAgentsFrame(
                ui = null, approvals = null, deliveries = null, host = host, query = query, draft = query, nowMillis = 0,
                actions = object : BotAgentsActions {}, onQuery = {}, onDraft = {}, onBack = null, onAgent = {}, onOpenRun = {},
            )
        },
        "agent" to { host ->
            BotAgentFrame("scout", null, host, 0, object : BotAgentActions {}, onBack = {}, onAgent = {}, onMessage = {}, onRun = {})
        },
        "sessions" to { host ->
            BotSessionsFrame(
                ui = null, host = host, query = query, nowMillis = 0, actions = object : BotSessionsActions {},
                onQuery = {}, onBack = {}, onCompact = {}, onNewSession = {}, onFile = {},
            )
        },
        "left open" to { host -> BotLeftOpenPanes(null, host, query, object : BotLeftOpenActions {}, BotLeftOpenPages(), onQuery = {}, onBack = {}) },
    )

    @Test
    fun aRefusedHostCanBeTriedAgainOnEachPage() {
        var tried = 0
        val refused = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED, retry = { tried += 1 })
        val fixed = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_NOT_PREVIEW)
        var page by mutableStateOf(pages.first())
        var host: SidecarHostState by mutableStateOf(refused)
        compose.setContent { URNetworkTheme { page.second(host) } }
        pages.forEachIndexed { index, next ->
            compose.runOnIdle {
                page = next
                host = refused
            }
            compose.onNodeWithText("Retry").performClick()
            compose.runOnIdle { assertEquals(next.first, index + 1, tried) }
            for (none in listOf(fixed, SidecarHostState.Locked(), SidecarHostState.Off)) {
                compose.runOnIdle { host = none }
                compose.onAllNodesWithText("Retry").assertCountEquals(0)
            }
        }
    }
}
