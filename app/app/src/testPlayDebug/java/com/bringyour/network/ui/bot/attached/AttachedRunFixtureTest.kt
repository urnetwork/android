package com.bringyour.network.ui.bot.attached

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h800dp")
class AttachedRunFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val now = 200_000L
    private val run = AttachedRun("a".repeat(32), "laptop", "writing", "Test", "queued", 100_000L,
        position = 3, reason = "same folder", switchTo = "new_session", stoppable = true)
    private val sent = mutableListOf<AttachAction>()
    private val listed = HarnessOffer(
        "c".repeat(64), "small", "test", "Test", "Laptop", "coding", now,
        path = "app-server", permission = "ask", effort = "high", busy = false, closed = false,
        disclosure = HarnessDisclosure("harness:test", 2, "Review this device.", acknowledged = true),
    )

    private fun show(row: AttachedRun, pending: Boolean = false) {
        compose.setContent { URNetworkTheme { RunReceipt(row, now, pending, emptySet(), { sent.add(it) }) } }
    }

    @Test
    fun attachedCatalogOpensOnlyTheTappedOfferAndRequiresAnExplicitTaskAndSend() {
        val other = listed.copy(id = "d".repeat(64), device = "Other")
        val page = AttachPage(Any(), AttachedRuns(offers = listOf(other, listed)), { true })
        compose.setContent {
            URNetworkTheme { AttachedTaskReview(page, listed.id, now, false, false, {}, { sent.add(it) }) }
        }
        compose.onNodeWithText("Other · coding").assertDoesNotExist()
        compose.onNodeWithText("Review this device.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNodeWithText("Task").performTextInput("Read the list")
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithText("Send").performScrollTo().performClick()
        compose.runOnIdle {
            val start = sent.single() as AttachAction.Start
            assertEquals(listed, start.offer)
            assertEquals("Read the list", start.task)
        }
    }

    @Test
    fun aRetiredOfferDoesNotOpenAnotherSessionForTheSameModel() {
        val page = AttachPage(Any(), AttachedRuns(offers = listOf(listed)), { true })
        compose.setContent {
            URNetworkTheme { AttachedTaskReview(page, "e".repeat(64), now, false, false, {}, { sent.add(it) }) }
        }
        compose.onNodeWithText("Task").assertDoesNotExist()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Close").assertIsDisplayed()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test
    fun unansweredTimeoutPermitsWithdrawalButNoSwitch() {
        show(run.copy(position = 0))
        listOf("laptop is away", "Withdraw").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithText("Queue instead").assertDoesNotExist()
        compose.onNodeWithText("Start now instead").assertDoesNotExist()
    }

    @Test
    fun acknowledgedQueuePositionPermitsOnlyTheNamedSwitch() {
        val queued = run.copy(acknowledged = true)
        show(queued)
        listOf("same folder", "Position 3", "Withdraw").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithText("laptop is away").assertDoesNotExist()
        compose.onNodeWithText("Queue instead").assertDoesNotExist()
        compose.onNodeWithText("Start now instead").performClick()
        compose.runOnIdle { assertEquals(queued, (sent.single() as AttachAction.Switch).run) }
    }

    @Test
    fun fullDisclosureAndExplicitSessionSelectionPrecedeSend() {
        val offer = HarnessOffer("id", "m", "b", "Test", "phone", "coding", now,
            permission = "ask", effort = "normal", busy = true, closed = false,
            disclosure = HarnessDisclosure("harness:b", 1, "First line\nLast line"))
        val page = AttachPage(Any(), AttachedRuns(listOf(offer)), { true })
        compose.setContent { URNetworkTheme { AttachedRunCards(page, "m", now, false, { sent.add(it) }) } }
        compose.onNodeWithText("Attached sessions", substring = true).performClick()
        compose.onNodeWithText("phone · coding").performClick()
        compose.onNodeWithText("First line\nLast line").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Task").performTextInput("read")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test
    fun startedToolHasOnlyReadOnlyProgressWhenItCannotBeStopped() {
        show(run.copy(state = "started", switchTo = "", tool = "Read", lastWords = "two files", stoppable = false))
        compose.onNodeWithText("Read").assertIsDisplayed()
        compose.onNodeWithText("two files").assertIsDisplayed()
        compose.onNodeWithText("Can’t be stopped from here").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test
    fun aSinglePermissionAnswerIsBoundToTheCurrentPrompt() {
        val prompt = HarnessPrompt("e".repeat(32), "Read the file?", true, true, true, "phone", now + 10)
        show(run.copy(state = "waiting", prompt = prompt, switchTo = ""))
        compose.onNodeWithText("Read the file?").assertIsDisplayed()
        compose.onNodeWithText("Deny").performClick()
        compose.runOnIdle { assertEquals(prompt, (sent.single() as AttachAction.Answer).run.prompt) }
    }

    @Test
    fun unrelayedPromptsStayAtTheTerminal() {
        show(run.copy(state = "waiting", switchTo = ""))
        compose.onNodeWithText("Waiting at the prompt on laptop").assertIsDisplayed()
        compose.onNodeWithText("Allow").assertDoesNotExist()
    }

    @Test
    fun completedResultsAreLiteralAndKeepOutstandingWork() {
        show(run.copy(state = "finished", result = "<b>literal</b>", open = listOf("unmerged branch")))
        compose.onNodeWithText("<b>literal</b>").assertIsDisplayed()
        compose.onNodeWithText("unmerged branch").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test
    fun failureKeepsTheReason() {
        show(run.copy(state = "failed", stopped = "limit reached"))
        compose.onNodeWithText("limit reached").assertIsDisplayed()
        compose.onNodeWithText("Start now instead").assertDoesNotExist()
    }

    @Test
    fun stoppedRunDoesNotOfferASecondStop() {
        show(run.copy(state = "stopped"))
        compose.onNodeWithText("Stopped").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertDoesNotExist()
    }
}
