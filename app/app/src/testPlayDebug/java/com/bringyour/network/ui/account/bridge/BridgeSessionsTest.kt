package com.bringyour.network.ui.account.bridge

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Decisions 1517 and 1525 on a device's page: one row for a harness, which counts its sessions and opens them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h800dp")
class BridgeSessionsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val website = BridgeHarnessUi("claude:1", "Claude Code", "website", "working", openId = Sdk.SidecarBridgeOpenAttached, attachedRunId = "r1")
    private val notes = BridgeHarnessUi("claude:2", "Claude Code", "release-notes", "ready", openId = Sdk.SidecarBridgeOpenAttached, attachedRunId = "r2")
    private val claude = BridgeHarnessUi(
        "claude", "Claude Code", statusId = "working", sessionCount = 2, openId = Sdk.SidecarBridgeOpenSessions, sessions = listOf(website, notes),
    )
    private var rows by mutableStateOf(listOf(claude))
    private var opened by mutableStateOf("")
    private val asked = mutableListOf<String>()

    private fun sessions(count: Int) = application.resources.getQuantityString(R.plurals.bot_harnesses_sessions, count, count)

    private fun show() = compose.setContent {
        URNetworkTheme {
            KitColumn { harnesses("Harnesses", rows) { if (it.openId == Sdk.SidecarBridgeOpenSessions) opened = it.key else asked += it.key } }
            BridgeSessions(opened, rows, onOpen = { asked += it.attachedRunId }) { opened = "" }
        }
    }

    private fun draw(next: List<BridgeHarnessUi>) {
        compose.runOnIdle { rows = next }
        compose.waitForIdle()
    }

    private fun inSheet(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    @Test
    fun aHarnessOpensItsSessionsAndOneOfThemItself() {
        show()
        compose.onNodeWithText(sessions(2)).assertExists()
        compose.onNodeWithText("website").assertDoesNotExist()
        compose.onNodeWithText("Claude Code").performClick()
        inSheet("website").assertExists()
        inSheet("release-notes").performClick()
        compose.runOnIdle {
            assertEquals(listOf("r2"), asked)
            assertEquals("", opened)
        }
    }

    /** It follows the harness by its key, closes with it or with its second session, and nothing opens it again but the person. */
    @Test
    fun theSheetClosesWithTheHarness() {
        for (next in listOf(emptyList(), listOf(claude.copy(sessions = emptyList(), sessionCount = 1, text = "website", openId = Sdk.SidecarBridgeOpenAttached)))) {
            if (asked.isEmpty()) show()
            asked += "shown"
            draw(listOf(claude))
            compose.runOnIdle { opened = "claude" }
            inSheet("website").assertExists()
            draw(listOf(claude.copy(sessions = listOf(notes, website))))
            inSheet("website").assertExists()
            draw(next)
            compose.runOnIdle { assertEquals("", opened) }
            draw(listOf(claude))
            inSheet("release-notes").assertDoesNotExist()
        }
    }

    /** That there is no session is said of a harness that answers alone. */
    @Test
    fun noSessionsIsSaidOnlyOfAHarnessThatAnswers() {
        show()
        val none = application.getString(R.string.bot_harnesses_no_sessions)
        val own = BridgeHarnessUi("own")
        for (status in listOf("ready", "working")) {
            draw(listOf(own.copy(statusId = status)))
            compose.onNodeWithText(none).assertExists()
        }
        for (status in listOf("not_open", "unknown", "stopped", "denied", "not_answering", "")) {
            draw(listOf(own.copy(statusId = status)))
            compose.onNodeWithText(none).assertDoesNotExist()
        }
        draw(listOf(own.copy(statusId = "stopped", sessionCount = 1)))
        compose.onNodeWithText(sessions(1)).assertExists()
        // one session of a connected harness has its name, and no count
        draw(listOf(claude.copy(sessions = emptyList(), sessionCount = 1, text = "website")))
        compose.onAllNodesWithText(sessions(1), substring = true).assertCountEquals(0)
        compose.onNodeWithText("website").assertExists()
    }
}
