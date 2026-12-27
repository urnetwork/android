package com.bringyour.network.ui.kit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.bot.programs.ArchiveActions
import com.bringyour.network.ui.bot.programs.ArchiveFrame
import com.bringyour.network.ui.bot.programs.ArchiveUi
import com.bringyour.network.ui.bot.programs.Proposal
import com.bringyour.network.ui.bot.programs.ProposalAgent
import com.bringyour.network.ui.bot.tiers.TierCompanyUi
import com.bringyour.network.ui.bot.tiers.TierUi
import com.bringyour.network.ui.bot.tiers.TiersActions
import com.bringyour.network.ui.bot.tiers.TiersSheet
import com.bringyour.network.ui.bot.tiers.TiersUi
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalEvent
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * What decides for the person waits until the end of what it decides on was on
 * screen (decisions 1155 and 1156): on a card, whose words scroll over its
 * buttons, on the approval page, and in the sheet of a notice. What fits is
 * decided at once, Deny and Cancel never wait, and a text that is cut ends on
 * a whole line.
 */
@Config(qualifiers = WindowSizes.COMPACT)
class KitAskedTest : ScreenshotTest() {
    private val long = "Send mail from build@example.com\n" + (1..60).joinToString("\n") { "Line $it of the message" } + "\nTo: everyone@example.com"

    private var text by mutableStateOf(long)
    private val decided = mutableListOf<String>()

    private val approve get() = compose.onNodeWithText("Approve")
    private val deny get() = compose.onNodeWithText("Deny")
    private val more get() = compose.onNodeWithText("More below")

    private fun card(room: Dp = 320.dp, canDeny: Boolean = true) = compose.setContent {
        URNetworkTheme {
            CompositionLocalProvider(LocalKitCardRoom provides room) {
                BotApprovalCard(BotApproval("a1", version = 1, text = text, canApprove = true, canDeny = canDeny)) { decided += if (it) "approve" else "deny" }
            }
        }
    }

    @Test
    fun aLongRequestOnACardIsApprovedOnlyOnceItsEndWasShown() {
        card()
        approve.assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), decided)
        deny.assertIsEnabled()
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        approve.assertIsEnabled()
        // and it stays so, though the end is out of sight again
        compose.onNode(hasScrollAction()).performTouchInput { swipeDown() }
        more.assertIsDisplayed()
        approve.performClick()
        assertEquals(listOf("approve"), decided)
        // one that says something else starts again, from its top
        compose.runOnIdle { text = long.replace("everyone", "everybody") }
        approve.assertIsNotEnabled()
        more.assertIsDisplayed()
        deny.performClick()
        assertEquals(listOf("approve", "deny"), decided)
    }

    @Test
    fun aShortRequestOnACardIsApprovedAtOnce() {
        text = "git push origin main"
        card()
        more.assertDoesNotExist()
        approve.assertIsEnabled().performClick()
        assertEquals(listOf("approve"), decided)
    }

    @Test
    fun aLongRequestThatCanOnlyBeApprovedWaitsToo() {
        card(canDeny = false)
        approve.assertIsNotEnabled()
        more.performClick()
        approve.assertIsEnabled()
    }

    // they stand under the request on a card too, and nobody has to scroll to them before approving
    @Test
    fun theIdsForSupportAreNoPartOfWhatIsApproved() {
        val ids = ApprovalPage(support = (1..40).map { ApprovalField("a_later_id", "id-$it", name = "Id $it") })
        var request by mutableStateOf("git push origin main")
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalKitCardRoom provides 320.dp) {
                    BotApprovalCard(BotApproval("a1", version = 1, text = request, canApprove = true, canDeny = true, page = ids)) { decided += "approve" }
                }
            }
        }
        more.assertIsDisplayed()
        approve.assertIsEnabled()
        compose.runOnIdle { request = long }
        approve.assertIsNotEnabled()
        more.performClick()
        approve.assertIsEnabled().performClick()
        assertEquals(listOf("approve"), decided)
    }

    // the arrow keys, for which nothing has to be pressed
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theArrowKeysReachTheEndOfACard() {
        card()
        compose.onNode(hasScrollAction()).requestFocus().performKeyInput { repeat(60) { pressKey(Key.DirectionDown) } }
        more.assertDoesNotExist()
        approve.assertIsEnabled()
    }

    // a question whose recommended answer is the second of forty: what sends it waits for the question and that answer alone
    @Test
    fun aRecommendedAnswerWaitsForItsOwnEnd() {
        var question by mutableStateOf("Which one?")
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalKitCardRoom provides 320.dp) {
                    KitAskedCard(
                        request = question,
                        words = {
                            KitText(question, KitType.body, TextPrimary)
                            repeat(40) { KitText("Answer ${it + 1}", KitType.body, TextPrimary, if (it == 1) Modifier.kitAskedEnd() else Modifier) }
                        },
                    ) { read -> KitButton(KitAction("Approve", enabled = read) { decided += "recommended" }, KitWeight.Secondary) }
                }
            }
        }
        // the other answers go on below, and it can be sent
        more.assertIsDisplayed()
        approve.assertIsEnabled().performClick()
        assertEquals(listOf("recommended"), decided)
        compose.runOnIdle { question = (1..20).joinToString("\n") { "Line $it of a long question" } }
        approve.assertIsNotEnabled()
        more.performClick()
        approve.assertIsEnabled()
    }

    // in a page's own scroll nothing is cut, and the buttons come after the last word
    @Test
    fun aCardWithRoomForAllShowsAll() {
        compose.setContent { URNetworkTheme { Box(Modifier.height(4000.dp)) { BotApprovalCard(BotApproval("a1", version = 1, text = long, canApprove = true, canDeny = true)) {} } } }
        more.assertDoesNotExist()
        approve.assertIsEnabled()
    }

    // the letters of every line are as high in the picture as the others', and a cut line's would be lower
    @Test
    fun aCutTextEndsOnAWholeLine() {
        var room by mutableStateOf(200.dp)
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            URNetworkTheme {
                CompositionLocalProvider(LocalKitCardRoom provides room) {
                    KitAskedCard(long, words = { KitText(List(40) { "HHHH" }.joinToString("\n"), KitType.body, Color.Red) }, fill = Color.Black) {}
                }
            }
        }
        fun letters() = heights(view) { 200 < AndroidColor.red(it) && AndroidColor.green(it) < 60 && AndroidColor.blue(it) < 60 }
        for (height in 200..225 step 5) {
            room = height.dp
            val letters = letters()
            assertTrue("$height: $letters", 4 < letters.size && letters.max() - letters.min() <= 1)
        }
        // and while it is scrolled, at the end that is cut
        for (by in listOf(13f, 11f, 17f)) {
            compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
            val letters = letters().drop(1)
            assertTrue("$letters", letters.max() - letters.min() <= 1)
        }
    }

    // a value and a state stand at a row's end, beside its own words
    @Test
    fun aCutRowsEndIsAWholeLineToo() {
        var end by mutableStateOf<KitEnd>(KitEnd.None)
        var room by mutableStateOf(200.dp)
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            URNetworkTheme {
                CompositionLocalProvider(LocalKitCardRoom provides room) {
                    KitAskedCard(long, words = { repeat(20) { KitRow(" ", end = end) } }, fill = Color.Black) {}
                }
            }
        }
        for (shown in listOf(KitEnd.Value("HHHH"), KitEnd.Status(KitDot.Good, "HHHH"))) {
            compose.runOnIdle { end = shown }
            // all through the height of a row, so that some of them cut its letters
            for (height in 200..264 step 4) {
                compose.runOnIdle { room = height.dp }
                // the letters are grey, and neither "More below" nor the dot is
                val letters = heights(view) {
                    val parts = intArrayOf(AndroidColor.red(it), AndroidColor.green(it), AndroidColor.blue(it))
                    120 < parts.min() && parts.max() - parts.min() < 16
                }
                assertTrue("$shown, $height: $letters", 1 < letters.size && letters.max() - letters.min() <= 1)
            }
        }
    }

    // how many pixels high each line of letters is, whose colour is [ink]
    private fun heights(view: View, ink: (Int) -> Boolean): List<Int> {
        compose.waitForIdle()
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(picture)) }
        val row = IntArray(view.width)
        val runs = mutableListOf(0)
        for (y in 0 until view.height) {
            picture.getPixels(row, 0, view.width, 0, y, view.width, 1)
            if (row.any(ink)) runs[runs.lastIndex]++ else if (0 < runs.last()) runs += 0
        }
        return runs.dropLast(1)
    }

    private val ask = ApprovalDetail(
        version = 1, key = "b", kindId = Sdk.SidecarApprovalKindRequest, actionId = "calendar_write", approvalId = "0190-bb",
        deviceName = "Studio desktop", deviceId = "0190-cc", offersApprove = true, canApprove = true, canDeny = true,
    )
    private val events = (1L..12L).map {
        ApprovalEvent(it, on = true, operationId = "add", title = "Event $it", fields = listOf(ApprovalField(Sdk.SidecarApprovalFieldLocation, "Room $it")))
    }
    private var detail by mutableStateOf(ask)
    private lateinit var inputMode: InputModeManager

    @Composable
    private fun Page() = URNetworkTheme {
        inputMode = LocalInputModeManager.current
        CompositionLocalProvider(LocalWindowLayout provides rememberWindowLayout()) {
            ApprovalsFrame(
                ApprovalsUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First), detail = detail),
                SidecarHostState.Online,
                object : ApprovalsActions {
                    override fun decide(detail: ApprovalDetail, decision: String) {
                        decided += decision + " " + detail.version
                    }
                },
                onBack = {},
            )
        }
    }

    @Test
    fun aLongRequestOnThePageIsApprovedOnlyOnceItsEndWasShown() {
        detail = ask.copy(events = events)
        compose.setContent { Page() }
        approve.assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), decided)
        deny.assertIsEnabled()
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        compose.onNodeWithText("Room 12").assertIsDisplayed()
        approve.assertIsEnabled()
        // the person leaves one out, which makes another version and no other request
        compose.runOnIdle { detail = detail.copy(version = 2, onCount = 11, events = events.map { it.copy(on = it.index != 3L) }) }
        approve.assertIsEnabled().performClick()
        assertEquals(listOf(Sdk.SidecarDecisionApprove + " 2"), decided)
        compose.runOnIdle { detail = detail.copy(version = 3, events = events.map { it.copy(title = "Other " + it.index) }) }
        approve.assertIsNotEnabled()
        compose.onNodeWithText("Other 1").assertIsDisplayed()
    }

    // every part that the page draws belongs to what was read
    @Test
    fun aRequestThatChangesInOneSentenceIsReadAnew() {
        detail = ask.copy(text = long)
        compose.setContent { Page() }
        more.performClick()
        approve.assertIsEnabled()
        compose.runOnIdle { detail = detail.copy(version = 2, page = ApprovalPage(warnings = listOf(ApprovalNote("It goes to someone new.")))) }
        approve.assertIsNotEnabled()
    }

    @Test
    fun aShortRequestOnThePageIsApprovedAtOnce() {
        detail = ask.copy(text = "Publish notes.example at port 443")
        compose.setContent { Page() }
        more.assertDoesNotExist()
        approve.assertIsEnabled().performClick()
        assertEquals(listOf(Sdk.SidecarDecisionApprove + " 1"), decided)
    }

    // one block higher than the window, in a low one with the largest text
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun theEndIsReachedWithTheLargestTextInALowWindow() {
        detail = ask.copy(text = long, page = ApprovalPage(warnings = listOf(ApprovalNote("The address isn’t one the person has written to."))))
        compose.setContent { Page() }
        approve.assertIsNotEnabled()
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        approve.assertIsEnabled()
        val words = compose.onNodeWithText(long).getUnclippedBoundsInRoot()
        assertTrue("${words.bottom}", words.bottom <= deny.getUnclippedBoundsInRoot().top)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theKeyboardAloneReachesTheEndOfThePage() {
        detail = ask.copy(text = long)
        compose.setContent { Page() }
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        more.requestFocus().performKeyInput { pressKey(Key.Enter) }
        more.assertDoesNotExist()
        approve.assertIsEnabled()
    }

    // a rotation or an ended app keeps it, but only for the very same request
    @Test
    fun whatWasReadIsKeptForThatRequestAlone() {
        val restored = StateRestorationTester(compose)
        detail = ask.copy(text = long)
        restored.setContent { Page() }
        more.performClick()
        compose.onNode(hasScrollAction()).performTouchInput { swipeDown() }
        more.assertIsDisplayed()
        restored.emulateSavedInstanceStateRestore()
        approve.assertIsEnabled()
        detail = ask.copy(text = long.replace("everyone", "everybody"))
        restored.emulateSavedInstanceStateRestore()
        approve.assertIsNotEnabled()
    }

    private var companies by mutableStateOf((1..60).map { "Company $it" })
    private var changed by mutableStateOf("The provider reads what you send.")

    // the real sheet, in its window: who can read the person's work, over the act that waits for it
    private fun tiers() = compose.setContent {
        URNetworkTheme {
            TiersSheet(
                TiersUi(
                    read = PageRead(KitShown(KitBody.Content)), textVersion = 5, canAccept = true, note = "Mail is read on your own devices.",
                    tiers = listOf(
                        TierUi(
                            "not_private", Sdk.SidecarModelTierNotPrivate, changed, on = true,
                            companies = companies.map { TierCompanyUi(it, it, Sdk.SidecarModelTierCompanyModel) },
                        ),
                    ),
                ),
                object : TiersActions {
                    override fun accept(textVersion: Long) {
                        decided += "accepted $textVersion"
                    }
                },
                SidecarHostState.Online,
                onNotNow = { decided += "not now" },
            )
        }
    }

    private val goOn get() = compose.onNodeWithText("Continue")

    @Test
    fun whoCanReadItIsAcceptedOnlyOnceItsEndWasShown() {
        tiers()
        goOn.assertIsNotEnabled().performClick()
        compose.onNodeWithText("Not now").performClick()
        assertEquals(listOf("not now"), decided)
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        compose.onNodeWithText("Mail is read on your own devices.").assertIsDisplayed()
        goOn.assertIsEnabled().performClick()
        assertEquals(listOf("not now", "accepted 5"), decided)
        // its text changed while it was open
        compose.runOnIdle { changed = "The provider reads and keeps what you send." }
        goOn.assertIsNotEnabled()
    }

    @Test
    fun aShortPageIsAcceptedAtOnce() {
        companies = listOf("Northwind")
        tiers()
        more.assertDoesNotExist()
        goOn.assertIsEnabled()
    }

    // its title scrolls with it, so that something of it is left to read over the buttons
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun itsEndIsReachedWithTheLargestTextInALowWindow() {
        tiers()
        goOn.assertIsNotEnabled()
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        compose.onNodeWithText("Mail is read on your own devices.").assertIsDisplayed()
        goOn.assertIsEnabled()
    }

    // the ids for support come after it
    @Test
    fun whatFollowsTheRequestIsNoPartOfIt() {
        var height by mutableStateOf(300.dp)
        var read = false
        compose.setContent {
            URNetworkTheme {
                Box(Modifier.height(400.dp)) {
                    val asked = rememberKitAskedPage("request", after = 1)
                    read = asked.read
                    KitAskedPage(asked) {
                        block("request") { Spacer(Modifier.height(height)) }
                        block("after") { Spacer(Modifier.height(300.dp)) }
                    }
                }
            }
        }
        more.assertDoesNotExist()
        assertTrue(read)
        // a longer one is cut, and its end comes with the press, not that of what follows
        height = 900.dp
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
    }

    // every confirmation is the kit's: it waits as a notice does, and its Cancel never
    @Test
    fun aConfirmationWaitsForTheEndOfItsWords() {
        var body by mutableStateOf(long)
        compose.setContent {
            URNetworkTheme {
                Box(Modifier.height(320.dp)) {
                    KitConfirmContent("Send it anyway?", body, KitAction("Send anyway") { decided += "send" }, onDismiss = { decided += "cancel" })
                }
            }
        }
        val send = compose.onNodeWithText("Send anyway")
        send.assertIsNotEnabled().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("cancel"), decided)
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        send.assertIsEnabled().performClick()
        assertEquals(listOf("cancel", "send"), decided)
        // a short one asks nothing more
        compose.runOnIdle { body = "The one who asked is told." }
        more.assertDoesNotExist()
        send.assertIsEnabled()
    }

    // T16's smaller program, which a model wrote: the page scrolls, and Accept stands under it
    @Test
    fun aProposalIsAcceptedOnlyOnceItsEndWasShown() {
        val writer = ProposalAgent(
            name = "writer", role = "", model = "claude", profile = "", instructions = long, hiddenCount = 0, diff = null, leftOut = false,
            needsPlan = true, planAccepted = false,
        )
        val proposal = Proposal(
            version = 4, name = "Report", description = "", goal = "Report", model = "claude", untrusted = true, agents = listOf(writer),
            edges = emptyList(), citations = emptyList(), canAccept = true, accepted = false,
        )
        var ui by mutableStateOf(ArchiveUi(forGoal = true, goal = "Report", proposal = proposal))
        compose.setContent {
            URNetworkTheme {
                ArchiveFrame(ui, sharing = false, object : ArchiveActions {
                    override fun acceptProposal(proposalVersion: Long) { decided += "accept $proposalVersion" }
                }, onBack = {})
            }
        }
        // the switch of the plan's model has the same word, and comes with the end
        val accept = compose.onNode(hasText("Accept") and hasClickAction() and !isToggleable())
        accept.assertIsNotEnabled()
        more.assertIsDisplayed().performClick()
        more.assertDoesNotExist()
        accept.assertIsEnabled()
        // what the person sets on it, with the version that this makes, doesn't start it again
        compose.runOnIdle { ui = ui.copy(proposal = proposal.copy(version = 5, agents = listOf(writer.copy(planAccepted = true)))) }
        accept.assertIsEnabled().performClick()
        assertEquals(listOf("accept 5"), decided)
        compose.runOnIdle { ui = ui.copy(proposal = proposal.copy(version = 6, agents = listOf(writer.copy(instructions = "$long.")))) }
        accept.assertIsNotEnabled()
    }
}
