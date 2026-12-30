package com.bringyour.network.screenshots

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotQuestionOption
import com.bringyour.network.ui.bot.BotQuestionPart
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.bot.leftopen.LeftOpenNotice
import com.bringyour.network.ui.bot.leftopen.LeftOpenNoticeRow
import com.bringyour.network.ui.bot.models.NoModelUi
import com.bringyour.network.ui.bot.models.NoModelWayUi
import com.bringyour.network.ui.bot.review.DeliveryAct
import com.bringyour.network.ui.bot.review.DeliveryReason
import com.bringyour.network.ui.bot.review.DeliveryVerdict
import com.bringyour.network.ui.bot.run.BotApprovalElsewhere
import com.bringyour.network.ui.bot.run.BotRunActions
import com.bringyour.network.ui.bot.run.BotRunCard
import com.bringyour.network.ui.bot.run.BotRunCut
import com.bringyour.network.ui.bot.run.BotRunDeadlineActions
import com.bringyour.network.ui.bot.run.BotRunDeadlineCard
import com.bringyour.network.ui.bot.run.BotRunDeadlineUi
import com.bringyour.network.ui.bot.run.BotRunDetails
import com.bringyour.network.ui.bot.run.BotRunFrame
import com.bringyour.network.ui.bot.run.BotRunIndicator
import com.bringyour.network.ui.bot.run.BotRunIntent
import com.bringyour.network.ui.bot.run.BotRunIntentRow
import com.bringyour.network.ui.bot.run.BotRunModel
import com.bringyour.network.ui.bot.run.BotRunModelPrice
import com.bringyour.network.ui.bot.run.BotRunNotice
import com.bringyour.network.ui.bot.run.BotRunQuestion
import com.bringyour.network.ui.bot.run.BotRunQuestionActions
import com.bringyour.network.ui.bot.run.BotRunQuestionCard
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRequestCard
import com.bringyour.network.ui.bot.run.BotRunRequestOption
import com.bringyour.network.ui.bot.run.BotRunRoutes
import com.bringyour.network.ui.bot.run.BotRunSession
import com.bringyour.network.ui.bot.run.BotRunStep
import com.bringyour.network.ui.bot.run.BotRunUi
import com.bringyour.network.ui.bot.run.BotStopAsking
import com.bringyour.network.ui.bot.run.BotThreadApproval
import com.bringyour.network.ui.bot.run.BotThreadDiff
import com.bringyour.network.ui.bot.run.BotThreadDiffLine
import com.bringyour.network.ui.bot.run.BotThreadLine
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadMail
import com.bringyour.network.ui.bot.run.BotThreadNotAdded
import com.bringyour.network.ui.bot.run.BotThreadOpen
import com.bringyour.network.ui.bot.run.BotThreadPart
import com.bringyour.network.ui.bot.run.BotThreadPlan
import com.bringyour.network.ui.bot.run.BotThreadPlanStep
import com.bringyour.network.ui.bot.run.BotThreadResult
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadStatus
import com.bringyour.network.ui.bot.run.BotThreadTool
import com.bringyour.network.ui.bot.run.BotThreadUi
import com.bringyour.network.ui.bot.run.CalendarOfferActions
import com.bringyour.network.ui.bot.run.CalendarOfferCards
import com.bringyour.network.ui.bot.run.CalendarOfferEventUi
import com.bringyour.network.ui.bot.run.CalendarOfferUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalValue
import com.bringyour.network.ui.settings.calendars.CalendarEventUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The bot (T1) at each window size over a fixed run: what the person asked,
 * what the model said, a command, an edit, a job in the background, the plan
 * and the result. At the compact width alone: no session yet, the device
 * offline, and each thing that waits on the person, over the composer.
 * A decision names what was drawn. The content is a
 * fixed snapshot of the sdk's controllers, whose tests cover how it comes to
 * be.
 */
class BotRunScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() {
        page("bot-run-compact")
        compose.onNodeWithText("5 to check").assertExists()
        compose.onNodeWithContentDescription("1 question · 3 unmerged · 1 problem").assertExists()
    }

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = page("bot-run-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() {
        page("bot-run-expanded")
        // a little too narrow since the sessions are counted under their longer name: one count stands for the three, which are spoken
        compose.onNodeWithText("3 sessions").assertExists()
        compose.onNodeWithText("5 to check").assertExists()
        compose.onNodeWithContentDescription("1 question · 3 unmerged · 1 problem").assertExists()
    }

    // without the balance there is room for each count
    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun everyCountStandsWhereThereIsRoom() {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(run.copy(balanceNanoUsd = null), thread, TextFieldValue()) } }
        compose.onNodeWithText("1 question · 3 unmerged · 1 problem").assertExists()
        compose.onNodeWithText("5 to check").assertDoesNotExist()
    }

    // the head scrolls sideways where even one count doesn't fit
    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun largestText() = page("bot-run-large-font-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() {
        page("bot-run-compact-height")
        // the last pill whole beside the session's name, and clear of the menu
        val last = compose.onNodeWithText("5 to check").fetchSemanticsNode()
        assertEquals(last.size.width.toFloat(), last.boundsInRoot.width, 1f)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noSessionYet() = page("bot-run-empty-compact", noSession, thread = null)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offlineKeepsTheRun() = page(
        "bot-run-offline-compact",
        run.copy(notice = BotRunNotice(Sdk.SidecarBotNoticeSendOffline)),
        thread.copy(read = PageRead(KitShown(KitBody.Content, KitStale.Offline)), follow = Sdk.SidecarThreadReconnecting),
        draft = TextFieldValue("Keep the old format too"),
    )

    // the core's own error is no sentence for a person; what was typed stays to be sent again
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aMessageThatWasNotSent() {
        page(
            "bot-run-send-failed-compact",
            run.copy(notice = BotRunNotice(Sdk.SidecarBotNoticeSendFailed, "the harness config cannot be read now")),
            draft = TextFieldValue("Keep the old format too"),
        )
        compose.onNodeWithText("Your message wasn\u2019t sent").assertExists()
        compose.onNodeWithText("harness config", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Keep the old format too").assertExists()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDeviceThatCannotOpen() = page("bot-run-failed-compact", BotRunUi(PageRead(KitShown(KitBody.Failed, retry = true))), thread = null)

    // every part of the request is there to read, over the composer
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anApprovalWaits() = page("bot-run-approval-compact") { BotApprovalCard(approval, onDecide = {}) }

    // half the window is not enough for all of it: it says that it goes on, and Approve waits for its end
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aLongApprovalWaits() = page("bot-run-approval-long-compact") { BotApprovalCard(longApproval, onDecide = {}) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anApprovalInWords() = page("bot-run-approval-words-compact") {
        val push = ApprovalPage(
            worded = true,
            meanings = listOf(ApprovalNote("", id = "does_push")),
            fields = listOf(
                ApprovalField("repository", "", values = listOf(ApprovalValue("repository", Sdk.SidecarApprovalValueContent, "github.com/acme/web"))),
                ApprovalField("branch", "", values = listOf(ApprovalValue("branch", Sdk.SidecarApprovalValueContent, "fix-login"))),
                ApprovalField("new_commits", "", values = listOf(ApprovalValue("new_commits", Sdk.SidecarApprovalValueCount, number = 1))),
                ApprovalField("commits", "", values = listOf(ApprovalValue("commits", Sdk.SidecarApprovalValueContent, "Keep the session after a restart")), outside = true),
            ),
            warnings = listOf(ApprovalNote("", id = Sdk.SidecarApprovalNoteRequestReadOutside)),
        )
        BotApprovalCard(approval.copy(page = push), onDecide = {})
    }

    // the device that had the session was away as it went on here: what it may have done is said, and can be asked about no more
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDeviceThatWasAway() {
        var stops = 0
        page("bot-run-approval-away-compact") {
            BotApprovalElsewhere(
                BotThreadApproval(
                    "a3", "send the mail", devices = listOf("dana-phone"),
                    page = ApprovalPage(
                        warnings = listOf(
                            ApprovalNote("it was offline", id = Sdk.SidecarApprovalNoteActOffline, values = listOf(ApprovalValue("device", Sdk.SidecarApprovalValueDevice, "dana-laptop"))),
                        ),
                    ),
                ),
            )
            BotStopAsking(Sdk.SidecarThreadStopAskingOffered) { stops += 1 }
        }
        compose.onNodeWithText("dana-laptop was offline when you went on here. It may have done this already.").assertExists()
        compose.onNodeWithText("Stop asking in this session").performClick()
        assertEquals(1, stops)
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun anApprovalForAnotherDevice() = page("bot-run-approval-elsewhere-compact") {
        BotApprovalElsewhere(BotThreadApproval("a2", "git push origin main", tainted = true, parked = true, devices = listOf("dana-phone", "dana-laptop"), moreDevices = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun aDeadlineInALowWindow() = page("bot-run-deadline-compact-height", deadline = { BotRunDeadlineCard(BotRunDeadlineUi("a1", card), object : BotRunDeadlineActions {}, onOpen = {}, it) })

    // the actions are one tap further away, in the row's menu
    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun aDeadlineWithTheLargestText() {
        page("bot-run-deadline-large-font-compact", deadline = { BotRunDeadlineCard(BotRunDeadlineUi("a1", card), object : BotRunDeadlineActions {}, onOpen = {}, it) })
        compose.onNodeWithText("Stop now").assertDoesNotExist()
        compose.onNodeWithContentDescription("Extend").performClick()
        compose.onNodeWithText("Stop now").assertIsDisplayed()
    }

    // the lowest window with the largest text: two lines of the thread and both buttons stay, however long the request is
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aLongApprovalInALowWindow() {
        page("bot-run-approval-large-font-compact-height") { BotApprovalCard(longApproval, onDecide = {}) }
        val lines = with(compose.density) { (24.sp * 2).toDp() }
        assertTrue("two lines of the thread", lines <= compose.onNodeWithText("Needs your approval").getUnclippedBoundsInRoot().top)
        for (button in listOf("Deny", "Approve")) {
            val node = compose.onNodeWithText(button).fetchSemanticsNode()
            assertEquals(button, node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        }
        // and so does the way to its end, which Approve waits for
        compose.onNodeWithText("Approve").assertIsNotEnabled()
        compose.onNodeWithText("More below").assertIsDisplayed().performClick()
        compose.onNodeWithText("More below").assertDoesNotExist()
        compose.onNodeWithText("Approve").assertIsEnabled()
    }

    // beside the agents there's no room for the session's name and the pills on one line
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun theHeadInALowWindowWithTheLargestText() {
        page("bot-run-large-font-compact-height", noSession, thread = null)
        for (words in listOf("New session", "This device")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(words, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("$words is cut off", layouts.single().isLineEllipsized(0))
        }
    }

    // no deadline: what it understood is one row, which opens the rest
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRunWithNoDeadline() = page("bot-run-understood-compact", deadline = { BotRunIntentRow(understood, onOpen = {}) })

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theRunsDetails() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Column(Modifier.fillMaxSize().background(SheetBackground).padding(top = 20.dp)) {
                    KitSheetContent("fix-login", foot = null) {
                        BotRunDetails(run.session, BotRunDeadlineUi("a1", card.copy(intent = understood, movable = later, cuts = cut)), object : BotRunDeadlineActions {})
                    }
                }
            }
        }
        compose.captureWindow("bot-run-details-compact")
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDeadline() = page("bot-run-deadline-compact", deadline = { BotRunDeadlineCard(BotRunDeadlineUi("a1", card), object : BotRunDeadlineActions {}, onOpen = {}, it) })

    // a name and a time in one line stay whole beside Arabic
    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun aDeadlineFromRightToLeft() = page("bot-run-deadline-ar-compact", deadline = { BotRunDeadlineCard(BotRunDeadlineUi("a1", card), object : BotRunDeadlineActions {}, onOpen = {}, it) })

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aDeadlineExpanded() = page("bot-run-deadline-expanded", deadline = { BotRunDeadlineCard(BotRunDeadlineUi("a1", card), object : BotRunDeadlineActions {}, onOpen = {}, it) })

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aQuestionWaits() = page("bot-run-question-compact") { BotRunQuestionCard(question, object : BotRunQuestionActions {}) }

    // the reviewer's reasons and the mail that would go out are read before Send anyway (T70)
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aFailedReviewWaits() = page("bot-run-review-compact") { BotRunRequestCard(review, object : BotRunRequestActions {}) }

    // each thing a call can wait for, and the one it was refused for want of
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatCallsWaitFor() {
        fun row(key: String, needs: String, of: String = "", state: String = Sdk.SidecarThreadToolParked) =
            BotThreadRow(key, 1, Sdk.SidecarThreadTool, part = BotThreadTool("bash", "make release", state, needs = needs, needsOf = of))
        val rows = listOf(
            row("1", "approval"), row("2", "private_input"), row("3", "file", "docs/release notes.md"), row("4", "connection"),
            row("5", "private_input_not_here", state = Sdk.SidecarThreadToolFailed), row("6", ""),
        )
        page("bot-run-needs-compact", thread = thread.copy(window = KitWindow(rows, KitNewest.Last), texts = mapOf("5" to KitText("human input: use a device with a secure dialog"))))
        compose.onNodeWithText("human input", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eventsThatNoCalendarTook() {
        val events = BotThreadNotAdded(4, listOf("Dentist", "Rent is due", "Flight home"))
        val row = BotThreadRow("1", 1, Sdk.SidecarThreadTool, part = BotThreadTool("calendar_add", "4 events", Sdk.SidecarThreadToolDone, notAdded = events))
        page("bot-run-events-not-added-compact", thread = thread.copy(window = KitWindow(listOf(row), KitNewest.Last), texts = emptyMap()))
    }

    /** The same events where each can be added: one that waits for an answer, one whose sheet is open, and one the person said no to. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eventsToAdd() {
        val start = 1_925_456_400_000L
        val dentist = CalendarEventUi(
            key = "e1", calendarLabel = "", title = "Dentist", day = "2031-01-06", lastDay = "2031-01-06", allDay = false, startMillis = start, endMillis = start + 1_800_000,
            repeats = false, place = "3 Mill Lane", notes = "Bring the letter.",
        )
        val rent = dentist.copy(key = "e2", title = "Rent is due", repeats = true, place = "", notes = "")
        val trip = dentist.copy(key = "e3", title = "Trip to Lyon", allDay = true, lastDay = "2031-01-08", place = "Lyon", notes = "")
        val offer = CalendarOfferUi(
            listOf(
                CalendarOfferEventUi(dentist, people = listOf("Sam", "dana@example.org"), fitsSheet = true, canAdd = true, canDecline = true),
                CalendarOfferEventUi(rent, Sdk.SidecarCalendarOfferOpened, fitsSheet = true, canAdd = true, canDecline = true),
                CalendarOfferEventUi(trip, Sdk.SidecarCalendarOfferDeclined, canUndo = true),
            ),
        )
        page("bot-run-events-to-add-compact") { CalendarOfferCards(offer, object : CalendarOfferActions {}) }
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aFailedReviewExpanded() = page("bot-run-review-expanded") { BotRunRequestCard(review, object : BotRunRequestActions {}) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPlansLimit() = page("bot-run-limit-compact") { BotRunRequestCard(limit, object : BotRunRequestActions {}) }

    // in the person's language, and what a second try may cost stands in the question itself
    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT)
    fun aCallThatMayHaveBeenCharged() {
        page("bot-run-maybe-charged-german") { BotRunRequestCard(lost, object : BotRunRequestActions {}) }
        compose.onNodeWithText("Der erste Versuch wurde vielleicht schon berechnet.", substring = true).assertExists()
        compose.onNodeWithText("engine", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Another model", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatADecisionNames() {
        val said = mutableListOf<String>()
        val due = object : BotRunDeadlineActions {
            override fun extend(card: BotRunCard, minutes: Long) { said += "extend ${card.runId} ${card.revision} $minutes" }
            override fun stop(card: BotRunCard) { said += "stop ${card.runId} ${card.revision}" }
        }
        val asked = object : BotRunRequestActions {
            override fun choose(key: String, option: String) { said += "choose $key $option" }
        }
        val drawn = mutableStateOf(card)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Frame(run, thread) {
                    BotRunDeadlineCard(BotRunDeadlineUi("a1", drawn.value), due, onOpen = {})
                    BotRunRequestCard(limit, asked)
                }
            }
        }
        compose.onNode(hasText("+15 min") and hasClickAction()).performClick()
        compose.runOnIdle { drawn.value = card.copy(revision = 9) }
        compose.onNode(hasText("Stop now") and hasClickAction()).performClick()
        compose.onNodeWithText("Wait until it resets").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("extend r1 7 15", "stop r1 9", "choose p1 Wait for the reset"), said) }
    }

    // credit is added on the balance's own page, and the call's question stays for the person's "Retry" after that
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCallThatNobodyCouldPayOpensTheBalance() {
        val said = mutableListOf<String>()
        val asked = object : BotRunRequestActions {
            override fun choose(key: String, option: String) { said += "choose $key $option" }
        }
        val unpaid = lost.copy(options = listOf(BotRunRequestOption("add", Sdk.SidecarRunChoiceAddCredit), BotRunRequestOption("retry", Sdk.SidecarRunChoiceRetry)), maybeCharged = false)
        page("bot-run-unpaid-compact") { BotRunRequestCard(unpaid, asked, openBalance = { said += "balance" }) }
        compose.onNodeWithText("Add credit").performScrollTo().performClick()
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("balance", "choose f1 retry"), said) }
    }

    // the composer keeps its place while a message steers, and Queue and Stop are one tap away
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aMessageSteersTheWorkUnderWay() {
        val said = mutableListOf<String>()
        val actions = object : BotRunActions {
            override fun send() { said += "send" }
            override fun queue() { said += "queue" }
            override fun stopTurn() { said += "stop" }
        }
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(run.copy(canSend = true), thread, TextFieldValue("Also the docs"), actions) }
        }
        compose.onNode(hasContentDescription("Send now to steer")).performClick()
        compose.onNode(hasContentDescription("Stop") and hasClickAction()).performClick()
        compose.onNodeWithText("Queue").performClick()
        compose.runOnIdle { assertEquals(listOf("send", "queue"), said) }
    }

    // decision 1260: what the app's close cut off goes on only when the person says so, in their own language, and what they typed stays
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSessionThatTheAppsCloseCutOff() {
        val said = mutableListOf<String>()
        val actions = object : BotRunActions {
            override fun goOn(words: String) { said += words }
        }
        val cut = run.copy(session = run.session?.copy(running = false, cutOff = true), canStop = false, canQueue = false, canGoOn = true)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(cut, thread, TextFieldValue("Also the docs"), actions) }
        }
        compose.captureWindow("bot-run-cut-off-compact")
        compose.onNodeWithText("Go on").performClick()
        compose.onNodeWithText("Also the docs").assertExists()
        compose.runOnIdle { assertEquals(listOf("Go on"), said) }
    }

    // T1: the ways to a model stand over the field, which keeps what the person wrote
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPersonWithoutAModel() {
        page("bot-run-no-model-compact", noSession.copy(model = null, noModel = noModel), thread = null, draft = TextFieldValue("Fix the login"))
        for (words in listOf("What you can use now:", "Connect your own plan or provider key", "Use another of your computers", "Fix the login")) {
            compose.onNodeWithText(words).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun aPersonWithoutAModelInLargeTextRtl() =
        page("bot-run-no-model-large-rtl", noSession.copy(model = null, noModel = noModel), thread = null, draft = TextFieldValue("Fix the login"))

    // with the keyboard open the ways scroll, and the field keeps its height
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun aPersonWithoutAModelInALowWindow() {
        page("bot-run-no-model-compact-height", noSession.copy(model = null, noModel = noModel), thread = null, draft = TextFieldValue("Fix the login"))
        val field = compose.onNodeWithText("Fix the login").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the field is squeezed: $field", 20.dp <= field.bottom - field.top)
    }

    // decision 1283: only while an answer is written, and only for a private model that URnetwork sells
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatStopDoesNotSave() {
        val charged = run.model?.copy(stopCharged = true)
        var ui by mutableStateOf(run.copy(model = charged))
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(ui, thread) } }
        compose.captureWindow("bot-run-stop-charged-compact")
        val words = "If you stop an answer, the model may still finish it, and you pay for all it writes."
        compose.onNodeWithText(words).assertIsDisplayed()
        ui = run.copy(model = charged, canStop = false, canQueue = false)
        compose.onNodeWithText(words).assertDoesNotExist()
        ui = run
        compose.onNodeWithText(words).assertDoesNotExist()
    }

    // the week's notice of open work (T72), where the system may not show one: Open is the row, and Got it puts it away
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theWeeksNoticeWithoutNotifications() {
        val did = mutableListOf<String>()
        page("bot-run-weekly-compact") {
            LeftOpenNoticeRow(LeftOpenNotice("week", newCount = 3, waitingCount = 2), onOpen = { did.add("open") }, onGotIt = { did.add("got it") })
        }
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithText("3 new · 2 waiting for over a week", substring = true).performClick()
        assertEquals(listOf("got it", "open"), did)
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theWeeksNoticeOnATablet() = page("bot-run-weekly-expanded") {
        LeftOpenNoticeRow(LeftOpenNotice("week", newCount = 0, waitingCount = 1), onOpen = {}, onGotIt = {})
    }

    @Composable
    private fun Frame(
        ui: BotRunUi?,
        thread: BotThreadUi?,
        draft: TextFieldValue = TextFieldValue(),
        actions: BotRunActions = object : BotRunActions {},
        deadline: (@Composable (folded: Boolean) -> Unit)? = null,
        waiting: (@Composable () -> Unit)? = null,
    ) = BotRunFrame(
        ui = ui, host = SidecarHostState.Online, thread = thread, draft = draft, onDraft = {},
        routes = BotRunRoutes(sessions = {}, harnesses = {}, models = {}, agents = {}, balance = {}, programs = {}, plans = {}, leftOpen = {}, details = {}),
        actions = actions, links = object : BotThreadLinks {}, disclosures = { null },
        indicator = BotRunIndicator("1 question · 3 unmerged · 1 problem", amber = false, short = "5 to check"), deadline = deadline, waiting = waiting,
    )

    private fun page(
        name: String,
        ui: BotRunUi? = run,
        thread: BotThreadUi? = this.thread,
        draft: TextFieldValue = TextFieldValue(),
        deadline: (@Composable (folded: Boolean) -> Unit)? = null,
        waiting: (@Composable () -> Unit)? = null,
    ) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(ui, thread, draft, deadline = deadline, waiting = waiting) } }
        compose.captureWindow(name)
    }

    // nothing to read or to press lies under the clock, the status icons or the camera
    private fun underTheBars(name: String, top: Int, ui: BotRunUi = run, label: String = "fix-login", cutOutAtTheStart: Int = 0) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(ui, if (ui.session == null) null else thread) }
        }
        compose.runOnUiThread { setSystemBars(view, top, cutOutAtTheStart) }
        val head = compose.onNodeWithText(label).getUnclippedBoundsInRoot()
        assertTrue("under the camera: $head", cutOutAtTheStart.dp <= head.left)
        val bar = with(compose.density) { top.dp.toPx() }
        val shown = compose.onAllNodes(hasClickAction() or hasText("", substring = true)).fetchSemanticsNodes()
        assertTrue("the head, its pills, its menu and the tabs are all looked at: ${shown.size}", 8 < shown.size)
        for (node in shown) {
            val words = node.config.getOrNull(SemanticsProperties.Text) ?: node.config.getOrNull(SemanticsProperties.ContentDescription)
            assertTrue("$words is under the status bar: ${node.boundsInRoot}", bar <= node.boundsInRoot.top || node.boundsInRoot.isEmpty)
        }
        compose.captureWindow(name)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theHeadStandsUnderTheStatusBar() = underTheBars("bot-run-bars-compact", top = 48)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun theHeadStandsBesideTheCamera() = underTheBars("bot-run-bars-compact-height", top = 24, cutOutAtTheStart = 48)

    // as the emulator showed it, "New session" under the clock and the menu under the status icons
    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun theLargestTextStandsUnderTheStatusBar() = underTheBars("bot-run-bars-large-font-compact", top = 48, noSession, "New session")

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun theLargestTextStandsUnderTheStatusBarFromRightToLeft() = underTheBars("bot-run-bars-large-font-rtl-compact", top = 48, noSession, "جلسة جديدة")

    // nobody can take a message there: the field is gone, and a text that was typed stays
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDeviceThatCannotOpenKeepsWhatWasTyped() {
        val failed = BotRunUi(PageRead(KitShown(KitBody.Failed, retry = true)))
        val draft = mutableStateOf(TextFieldValue())
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Frame(failed, null, draft.value) } }
        compose.onNodeWithContentDescription("Message the agent").assertDoesNotExist()
        compose.onNodeWithContentDescription("Send").assertDoesNotExist()
        draft.value = TextFieldValue("Keep the old format too")
        compose.onNodeWithContentDescription("Message the agent").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        compose.captureWindow("bot-run-failed-typed-compact")
    }

    // a day that has passed or is to come reads the same on every other day
    private val now = 1_796_736_000_000L

    private val run = BotRunUi(
        read = PageRead(KitShown(KitBody.Content)),
        session = BotRunSession("a1", "r1", "fix-login", state = "open", running = true, contextTokens = 12_400, contextWindow = 32_000, contextPercent = 38),
        model = BotRunModel("engy/qwen3.8-27b", "Qwen3.8 27B", seen = Sdk.SidecarBotModelSeenTee),
        agentCount = 3, agentsWait = true, balanceNanoUsd = 12_400_000_000, canStop = true, canQueue = true,
    )

    private val noSession = run.copy(session = null, canStop = false, canQueue = false)

    private val noModel = NoModelUi(
        Sdk.SidecarNoModelOwnSettings,
        listOf(
            NoModelWayUi(Sdk.SidecarNoModelWayDownload, "local-gemma-4-e4b", "Gemma 4 E4B", 3_200_000_000),
            NoModelWayUi(Sdk.SidecarNoModelWayPlans),
            NoModelWayUi(Sdk.SidecarNoModelWayComputer),
        ),
    )

    private fun row(key: String, kind: String, part: BotThreadPart? = null, person: Boolean = false) = BotThreadRow(key, 1, kind, now, person = person, part = part)

    private val rows = listOf(
        row("1", Sdk.SidecarThreadUser, person = true),
        row("2", Sdk.SidecarThreadThinking),
        row("3", Sdk.SidecarThreadAnswer),
        row("4", Sdk.SidecarThreadTool, BotThreadTool("bash", "go test ./auth/...", Sdk.SidecarThreadToolDone, 8_200)),
        row(
            "5", Sdk.SidecarThreadTool,
            BotThreadTool(
                "edit", "auth/session.go", Sdk.SidecarThreadToolDone, 90,
                diff = BotThreadDiff(
                    listOf(BotThreadDiffLine("-\tif token.Expired() {", removed = true), BotThreadDiffLine("+\tif token.ExpiredAt(now) {", added = true)), 1, 1,
                ),
            ),
        ),
        row("6", Sdk.SidecarThreadTool, BotThreadTool("bash", "npm run build", Sdk.SidecarThreadToolBackground)),
        row(
            "11", Sdk.SidecarThreadTool,
            BotThreadTool("mail_read", "m1", Sdk.SidecarThreadToolDone, 40, mail = BotThreadMail("sam@net.example", "Marta", "Your lease")),
        ),
        row(
            "7", Sdk.SidecarThreadPlan,
            BotThreadPlan("Fix the login form", steps = listOf(BotThreadPlanStep("s2", "Run the whole test suite", "", "doing")), totalStepCount = 4, doneCount = 2, togetherCount = 2),
        ),
        row(
            "8", Sdk.SidecarThreadResult,
            BotThreadResult("passed", "42 tests ran", leftOpen = listOf(BotThreadOpen("w1", "Add rate limits", "Not merged yet", canPreview = true))),
        ),
        row("9", Sdk.SidecarThreadStatus, BotThreadStatus("Qwen3.8 27B", "A1", 12_000_000, 180_000_000)),
        row("10", Sdk.SidecarThreadLine, BotThreadLine(Sdk.SidecarThreadLinePlanCut, "OAuth login", "It would end 40 min after the deadline")),
    )

    private val thread = BotThreadUi(
        read = PageRead(KitShown(KitBody.Content)),
        follow = Sdk.SidecarThreadLive,
        window = KitWindow(rows, KitNewest.Last),
        texts = mapOf(
            "1" to "The login form signs people out after an hour. Find out why and fix it.",
            "2" to "The session is compared with the time it was read.\nThat time is kept.\nSo every session ends an hour after the first one.\nThe clock has to be read again.",
            "3" to "The check used the time the page opened. I changed it to read the clock each time.",
            "4" to "ok  auth/session  2.1s\nok  auth/token  0.4s\nok  auth/form  1.2s\nPASS",
        ).mapValues { KitText(it.value) },
        running = true, runNanoUsd = 180_000_000,
    )

    private val approval = BotApproval(
        "a1", 3, "r1", now, "git push origin fix-login\n\nto github.com/acme/web\n1 commit, 2 files\n\nauth/session.go\nauth/session_test.go",
        tainted = true, canApprove = true, canDeny = true,
    )

    private val longApproval = approval.copy(text = "git push origin fix-login\n\nto github.com/acme/web\n" + (1..40).joinToString("\n") { "auth/session_$it.go" })

    private val card = BotRunCard(
        "r1", 7, Sdk.SidecarRunFirstPass, dueMillis = now + 34 * 60_000, dueFrom = Sdk.SidecarRunDueProposal, remainingMinutes = 4, firstCount = 3, firstCheckedCount = 1,
        canChangeDue = true, canExtend = true, canStop = true,
    )

    private val understood = BotRunIntent(
        goal = "People stay signed in while they use the site",
        ask = "Find out why the login form signs people out, and fix it", done = "A session lasts an hour from its last use",
        firstPass = listOf("Read the clock on each check"), firstPassMinutes = 25,
        unclear = listOf("How long a session lasts" to "One hour, as now"),
    )

    private val later = listOf(BotRunStep("s5", "Cover the clock in a test", 10), BotRunStep("s6", "Say it in the changelog", 5))
    private val cut = listOf(BotRunCut("s7", "Sign out on every device", "It needs its own table", canMoveBack = true))

    private val question = BotRunQuestion(
        "q1", 1, Sdk.SidecarRunQuestionWaiting, working = true,
        parts = listOf(
            BotQuestionPart(
                "Session length", "How long should a session last?",
                options = listOf(
                    BotQuestionOption(0, "One hour, renewed by use", "What most sites do", recommended = true),
                    BotQuestionOption(1, "A day", "Fewer sign-ins"),
                ),
            ),
        ),
        oneTap = true, canSendRecommended = true,
    )

    private val review = BotRunRequest(
        "delivery_review/1", 1, Sdk.SidecarRunRequestSelect, Sdk.SidecarRunPurposeDeliveryReview, untrusted = true,
        review = DeliveryVerdict(
            Sdk.SidecarReviewSeverityMajor, "Gemma 4 31B",
            reasons = listOf(DeliveryReason("The tests pass", "Two tests of the session fail", "go test ./auth: FAIL TestSessionEnds")),
            actions = listOf(DeliveryAct("mail_send", listOf("recipients" to "ada@example.com"), "The login fix is in", listOf("All tests pass."), emptyList())),
            actionText = "", result = emptyList(),
        ),
        options = listOf(
            BotRunRequestOption("Stop", Sdk.SidecarRunChoiceStop),
            BotRunRequestOption("Send anyway", Sdk.SidecarRunChoiceSendAnyway),
            BotRunRequestOption("Retry", Sdk.SidecarRunChoiceRetry),
        ),
        canAnswer = true,
    )

    private val limit = BotRunRequest(
        "p1", 1, Sdk.SidecarRunRequestSelect, Sdk.SidecarRunPurposePlanLimit, plan = "Claude Max", resetMillis = now + 3 * 3_600_000L,
        options = listOf(
            BotRunRequestOption("Wait for the reset", Sdk.SidecarRunChoiceWaitForReset),
            BotRunRequestOption("Qwen3 8B on this device", Sdk.SidecarRunChoiceLocalModel),
            BotRunRequestOption("paid", Sdk.SidecarRunChoicePaidModel, BotRunModelPrice("Qwen3.8 27B", 300_000_000, 60_000_000, 1_200_000_000)),
            BotRunRequestOption("Stop", Sdk.SidecarRunChoiceStop),
        ),
        canAlwaysWait = true, canAnswer = true,
    )

    private val lost = BotRunRequest(
        "f1", 1, Sdk.SidecarRunRequestSelect, Sdk.SidecarRunPurposeModelFailure,
        title = "engy/qwen3.8-27b failed: engine_failed", message = "the engine closed the answer", model = "Qwen3.8 27B", code = Sdk.SidecarThreadFailedEngineFailed,
        maybeCharged = true,
        options = listOf(
            BotRunRequestOption("retry", Sdk.SidecarRunChoiceRetry),
            BotRunRequestOption("another model", Sdk.SidecarRunChoiceAnotherModel),
            BotRunRequestOption("local", Sdk.SidecarRunChoiceLocalModel),
            BotRunRequestOption("another provider", Sdk.SidecarRunChoiceAnotherProvider),
        ),
        canAnswer = true, canCancel = true,
    )
}
