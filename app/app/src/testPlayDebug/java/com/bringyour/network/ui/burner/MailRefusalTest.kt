package com.bringyour.network.ui.burner

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.group.GroupActions
import com.bringyour.network.ui.burner.group.GroupFrame
import com.bringyour.network.ui.burner.group.GroupUi
import com.bringyour.network.ui.burner.senders.BlockedActions
import com.bringyour.network.ui.burner.senders.BlockedFrame
import com.bringyour.network.ui.burner.senders.BlockedRow
import com.bringyour.network.ui.burner.senders.BlockedUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A change that was refused is told from mail that can't be reached, and neither from one that may have been made. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class MailRefusalTest {
    @get:Rule val compose = createComposeRule()
    private val shown = PageRead(KitShown(KitBody.Content))
    private val refused = "That change didn\u2019t go through."
    private val unavailable = "Mail isn\u2019t available right now."
    private var task by mutableStateOf(MailTask())

    private fun says(vararg words: String) {
        compose.waitForIdle()
        for (said in listOf(refused, unavailable)) {
            assertEquals(said, words.count { it == said }, compose.onAllNodesWithText(said, substring = true).fetchSemanticsNodes().size)
        }
    }

    private fun walk() {
        says()
        task = MailTask(Sdk.SidecarMailTaskRefused, "MAIL_REFUSED")
        says(refused)
        task = MailTask(Sdk.SidecarMailTaskRefused, "MAIL_UNAVAILABLE")
        says(unavailable)
        // no answer came: it may have been made
        task = MailTask(Sdk.SidecarMailTaskUnknown, "MAIL_REFUSED")
        says()
    }

    @Test
    fun aGroup() {
        compose.setContent {
            URNetworkTheme {
                GroupFrame(
                    GroupUi(shown, "family@net.example", "Family", "family", manages = true, canManage = true, mailRead = shown, task = task),
                    SidecarHostState.Online, object : GroupActions {}, onBack = {},
                )
            }
        }
        walk()
    }

    @Test
    fun aBlockedSenderWhoseRowStaysToAskAgain() {
        compose.setContent {
            URNetworkTheme {
                BlockedFrame(
                    BlockedUi(
                        shown, canChange = true, blockedCount = 1,
                        rows = listOf(BlockedRow("a", "Example Deals", "list", Sdk.SidecarMailBlockedBlocked, canUnblock = true, task = task)),
                    ),
                    SidecarHostState.Online, object : BlockedActions {}, onBack = {},
                )
            }
        }
        walk()
        task = MailTask(Sdk.SidecarMailTaskRefused, "MAIL_REFUSED")
        compose.onNode(hasText("Example Deals") and hasClickAction()).assertIsEnabled()
    }

    @Test
    fun everyOtherReasonKeepsItsWords() {
        assertEquals(R.string.storage_act_refused, mailChangeRefusal("MAIL_REFUSED"))
        for (id in listOf("", "MAIL_UNAVAILABLE", "MAIL_NO_MAILBOX", "made_up")) assertEquals(id, R.string.burner_unavailable, mailChangeRefusal(id))
    }
}
