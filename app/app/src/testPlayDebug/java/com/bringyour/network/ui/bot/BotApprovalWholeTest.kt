package com.bringyour.network.ui.bot

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.bot.agents.BotAgentsActions
import com.bringyour.network.ui.bot.agents.BotAgentsFrame
import com.bringyour.network.ui.bot.agents.BotAgentsUi
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.bot.agents.BotApprovalsUi
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenEffect
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenEffectRow
import com.bringyour.network.ui.bot.run.BotApprovalElsewhere
import com.bringyour.network.ui.bot.run.BotThreadApproval
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What a person approves shows whole beside the button that approves it, in
 * the feed (T5) and in the run (T1), and a request from a run that read
 * outside content says so.
 */
@RunWith(RobolectricTestRunner::class)
// text is measured as a phone does, so that a cut would show
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class BotApprovalWholeTest {
    @get:Rule
    val compose = createComposeRule()

    // the part that matters comes last, where a cut would hide it
    private val action = "Send mail from build@example.com\n" +
        (1..30).joinToString("\n") { "Line $it of the message, long enough to wrap on a phone held upright" } +
        "\nTo: everyone@example.com"

    private fun assertWhole(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(text, layout.layoutInput.text.text)
        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized))
        assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
        assertTrue(layout.getLineBottom(layout.lineCount - 1) <= layout.size.height + 1)
    }

    private val command = "rm -rf /srv/web/releases/2.9.4 /srv/web/releases/3.0.0"

    private fun lines(width: Dp): List<String> {
        compose.setContent { KitCode(command, Modifier.width(width)) }
        return shownLines()
    }

    private fun shownLines(): List<String> {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(command).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue((0 until layout.lineCount).all { layout.getLineRight(it) <= layout.size.width })
        return (0 until layout.lineCount).map { command.substring(layout.getLineStart(it), layout.getLineEnd(it)) }
    }

    // "rm -rf /srv/web/releases/2.9.4 /" above "srv/web/releases/3.0.0" was read as "rm -rf /"
    @Test
    fun aCommandNeverBreaksAfterTheSlashThatBeginsAPath() =
        assertEquals(listOf("rm -rf /srv/web/releases/2.9.4 ", "/srv/web/releases/3.0.0"), lines(328.dp))

    @Test @Config(fontScale = 2f)
    fun norInLargestText() =
        assertEquals(listOf("rm -rf ", "/srv/web/releases/", "2.9.4 ", "/srv/web/releases/", "3.0.0"), lines(328.dp))

    // what a review does stands in rows, whose titles are else cut after a line (T35)
    @Test
    fun aReviewShowsAWholeCommand() {
        compose.setContent { URNetworkTheme { Box(Modifier.width(360.dp)) { BotLeftOpenEffectRow(BotLeftOpenEffect("1", "command", command)) } } }
        assertWhole(command)
        assertEquals(listOf("rm -rf /srv/web/releases/2.9.4 ", "/srv/web/releases/3.0.0"), shownLines())
    }

    @Test
    fun aReviewShowsAWholePathAndSentence() {
        val path = "services/api/internal/limits/very_long_package_name/token_bucket_test.go"
        val answer = "Merge it once the tests of the whole service have passed on the machine in the office"
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.width(360.dp)) {
                    BotLeftOpenEffectRow(BotLeftOpenEffect("1", "commit_file", path, change = "untracked"))
                    BotLeftOpenEffectRow(BotLeftOpenEffect("2", "other", answer))
                }
            }
        }
        assertWhole(path)
        assertWhole(answer)
    }

    @Test
    fun theFeedShowsTheWholeActionBesideApprove() {
        val decided = mutableListOf<Triple<String, Long, String>>()
        val actions = object : BotAgentsActions {
            override fun decide(approval: BotApproval, decision: String) {
                decided += Triple(approval.key, approval.version, decision)
            }
        }
        val approval = mutableStateOf(BotApproval("p1", version = 3, text = action, tainted = true, canApprove = true, canDeny = true))
        val content = KitShown(KitBody.Content)
        val unread = mutableStateOf(false)
        compose.setContent {
            URNetworkTheme {
                BotAgentsFrame(
                    ui = BotAgentsUi(content, KitWindow(emptyList(), KitNewest.First), shown = content, window = KitWindow(emptyList(), KitNewest.First)),
                    approvals = BotApprovalsUi(content, approvals = listOf(approval.value), waitingCount = 1, unread = unread.value),
                    deliveries = null,
                    host = null, query = TextFieldValue(), draft = TextFieldValue(), nowMillis = 61_000, actions = actions,
                    onQuery = {}, onDraft = {}, onBack = {}, onAgent = {}, onOpenRun = {},
                )
            }
        }
        // while not all requests could be read, the page says so over those that it has
        compose.onNodeWithText("Still reading your agents", substring = true).assertDoesNotExist()
        compose.runOnIdle { unread.value = true }
        compose.onNodeWithText("Still reading your agents", substring = true).assertExists()
        assertWhole(action)
        compose.onNodeWithText("This run read outside content. Check the destination.", substring = true).assertExists()
        compose.onNodeWithText("Approve").performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        // the very request that was shown, once: while it is on its way there is nothing to tap
        assertEquals(listOf(Triple("p1", 3L, "approve")), decided)
        compose.runOnIdle { approval.value = approval.value.copy(deciding = true) }
        compose.onNodeWithText("Approve").assertIsNotEnabled()
        compose.onNodeWithText("Deny").assertIsNotEnabled()
        compose.runOnIdle { approval.value = approval.value.copy(deciding = false, canApprove = false, offersApprove = false, canDeny = false) }
        compose.onNodeWithText("Approve").assertDoesNotExist()
        compose.onNodeWithText("This can be answered on another device", substring = true).assertExists()
    }

    @Test
    fun sendAndSendOnlyThisOneMakeDifferentDecisions() {
        val decided = mutableListOf<String>()
        val mail = mutableStateOf(
            BotApproval(
                "p2", version = 1, text = "To a member", actionId = "mail_send", offersApprove = true,
                canApprove = true, mailSession = true, canDeny = true,
            ),
        )
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { BotApprovalCard(mail.value, onDecide = { decided += it }) }
            }
        }
        for (label in listOf("Send only this one", "Send", "Deny")) {
            compose.onNodeWithText(label).performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        }
        assertEquals(listOf("approve", "approve_session", "deny"), decided)
        compose.runOnIdle { mail.value = mail.value.copy(canApprove = false) }
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNodeWithText("Send only this one").assertIsNotEnabled()
        compose.onNodeWithText("Deny").assertIsEnabled()
        compose.runOnIdle { mail.value = mail.value.copy(version = 2, mailSession = false, canApprove = true) }
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Send only this one").assertDoesNotExist()
        compose.onNodeWithText("Approve").assertIsEnabled()
    }

    @Test
    fun theRunSaysWhenItReadOutsideContent() {
        val approval = mutableStateOf(BotApproval("p1", version = 1, text = action, tainted = true, canApprove = true, canDeny = true))
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { BotApprovalCard(approval.value, onDecide = {}) }
            }
        }
        val mark = "This run read outside content. Check the destination."
        compose.onNodeWithText(mark).assertExists()
        assertWhole(action)
        compose.onNodeWithText("Approve").performScrollTo().assertIsEnabled()
        compose.runOnIdle { approval.value = approval.value.copy(tainted = false) }
        compose.onNodeWithText(mark).assertDoesNotExist()
    }

    // as on the approval page: a habit from there must not approve here
    @Test
    fun denyStandsBeforeApprove() {
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val width = mutableStateOf(360.dp)
        val approval = BotApproval("p1", version = 1, text = "git push", canApprove = true, canDeny = true)
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                    Box(Modifier.width(width.value)) { BotApprovalCard(approval, onDecide = {}) }
                }
            }
        }
        val deny = compose.onNodeWithText("Deny")
        val approve = compose.onNodeWithText("Approve")
        assertTrue(deny.getUnclippedBoundsInRoot().right <= approve.getUnclippedBoundsInRoot().left)
        compose.runOnIdle { direction.value = LayoutDirection.Rtl }
        assertTrue(approve.getUnclippedBoundsInRoot().right <= deny.getUnclippedBoundsInRoot().left)
        // no room for both: one below the other, each as wide as the card
        compose.runOnIdle { width.value = 150.dp }
        val (above, below) = deny.getUnclippedBoundsInRoot() to approve.getUnclippedBoundsInRoot()
        assertTrue(above.bottom <= below.top)
        assertEquals(above.left, below.left)
        assertEquals(above.right, below.right)
    }

    // where another device decides, the action is as whole
    @Test
    fun anApprovalForAnotherDeviceIsWholeToo() {
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BotApprovalElsewhere(BotThreadApproval("p1", action, tainted = true, parked = false))
                }
            }
        }
        compose.onNodeWithText("This run read outside content. Check the destination.", substring = true).assertExists()
        assertWhole(action)
        compose.onNodeWithText("Approve").assertDoesNotExist()
    }
}
