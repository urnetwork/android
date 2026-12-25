package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotQuestionOption
import com.bringyour.network.ui.bot.BotQuestionPart
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenActions
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenCounts
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenEffect
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenGroup
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenItem
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenLoss
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenNote
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenOutcome
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenPages
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenPanes
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenReview
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRow
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenStep
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenUi
import com.bringyour.network.ui.bot.leftopen.botLeftOpenIndicator
import com.bringyour.network.ui.bot.run.BotRunIndicator
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * What the Bot left open (T35) at each window size, with an item beside it
 * where there is room, over the design's samples: a question that has waited
 * for over a week, one of the redactor's, a problem three runs reported, two
 * branches, one that waits on others, one closed and one dropped. At the
 * compact width alone: nothing left behind, the list kept offline, the review
 * of a Finish (T36) with its commits and checks, one that can't be made, the
 * answer to a question, and the review of a Drop (T37) with what is lost. A
 * decision names the revision or the version that was drawn. The content is a
 * fixed snapshot of the sdk's controller, whose tests cover how it comes to be.
 */
class BotLeftOpenScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = page("bot-left-open-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun anItemBesideTheList() = page("bot-left-open-expanded", sample.copy(item = branch))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = page("bot-left-open-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatBecameOfADroppedAction() = page(
        "bot-left-open-drops-compact",
        sample.copy(
            window = window(
                listOf(
                    rows[5].copy(title = "Send the notes to the list", dropUnconfirmed = true),
                    rows[5].copy(key = "d1", group = "closed", title = "Push the release branch", closedMillis = now - HOUR, closedBy = "taken_back"),
                    rows[5].copy(key = "d2", group = "closed", title = "Delete the old index", closedMillis = now - DAY, closedBy = "started"),
                ),
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nothingLeftBehind() = page(
        "bot-left-open-empty-compact",
        BotLeftOpenUi(KitShown(KitBody.Empty), keptId = Sdk.SidecarLeftOpenKeptNone, nothingLeft = true, window = window(emptyList())),
    )

    // somebody may wipe the device on "Nothing left behind", so only the sdk's word brings it (owner decision 1273)
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unsavedWorkIsNotNothing() {
        val empty = BotLeftOpenUi(KitShown(KitBody.Empty), window = window(emptyList()))
        val some = sample.copy(problemCount = 0, openCount = 5)
        val failed = KitShown(KitBody.Failed, retry = true)
        val shown = mutableStateOf(empty)
        var said: BotRunIndicator? = null
        compose.setContent {
            said = botLeftOpenIndicator(shown.value)
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Panes(shown.value, object : BotLeftOpenActions {}) }
        }
        fun says(ui: BotLeftOpenUi, text: String?, short: String? = text, onlyKept: Boolean = false) {
            shown.value = ui
            compose.waitForIdle()
            assertEquals(text, said?.text)
            assertEquals(short, said?.short)
            assertEquals(onlyKept, said?.onlyKept == true)
            compose.onAllNodesWithText("Nothing left behind").assertCountEquals(if (ui.nothingLeft) 1 else 0)
        }
        says(empty, null)
        says(empty.copy(keptId = Sdk.SidecarLeftOpenKeptNone), null)
        says(empty.copy(keptId = Sdk.SidecarLeftOpenKeptNone, nothingLeft = true), "Nothing left behind")
        says(empty.copy(keptId = Sdk.SidecarLeftOpenKeptWork), "Unsaved work", onlyKept = true)
        says(empty.copy(keptId = Sdk.SidecarLeftOpenKeptUnread), "Couldn’t check for unsaved work", onlyKept = true)
        says(empty.copy(shown = failed, keptId = Sdk.SidecarLeftOpenKeptWork), "Unsaved work", onlyKept = true)
        says(some, "2 questions · 3 unmerged", "5 to check")
        says(some.copy(keptId = Sdk.SidecarLeftOpenKeptWork), "2 questions · 3 unmerged · Unsaved work", "5 to check · Unsaved work")
        says(some.copy(keptId = Sdk.SidecarLeftOpenKeptUnread), "2 questions · 3 unmerged · Couldn’t check for unsaved work", "5 to check · Couldn’t check for unsaved work")
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offlineKeepsTheList() = page(
        "bot-left-open-offline-compact",
        sample.copy(shown = KitShown(KitBody.Content, KitStale.Offline, retry = true), updatedAtMillis = now - 2 * HOUR),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anItem() = page("bot-left-open-item-compact", sample.copy(item = branch))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aProblem() = page(
        "bot-left-open-problem-compact",
        sample.copy(item = BotLeftOpenItem(rows[2], why = "The enclave has no Go", runIds = listOf("run-8c1f", "run-77b2", "run-02aa"))),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theReviewOfAFinish() = page("bot-finish-compact", sample.copy(review = finish))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aFinishThatCantBeMade() = page(
        "bot-finish-blocked-compact",
        sample.copy(review = finish.copy(blockedId = "no_session", canConfirm = false)),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theAnswerToAQuestion() = page("bot-finish-question-compact", sample.copy(review = question))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theAnswerBeforeItIsSent() = page("bot-finish-answer-compact", sample.copy(review = answer))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theReviewOfADrop() = page("bot-drop-compact", sample.copy(review = drop))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDecisionThatWasMade() = page(
        "bot-left-open-done-compact",
        sample.copy(outcome = BotLeftOpenOutcome(1, "done", "drop", "work", "Try a smaller index")),
    )

    // Drop names the revision that was drawn, and Confirm the version of the review
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDecisionNamesWhatWasDrawn() {
        val said = mutableListOf<String>()
        val actions = object : BotLeftOpenActions {
            override fun drop(row: BotLeftOpenRow) {
                said += "drop ${row.key} ${row.revision}"
            }

            override fun confirm(version: Long) {
                said += "confirm $version"
            }
        }
        val drawn = mutableStateOf(sample.copy(item = branch))
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Panes(drawn.value, actions) } }
        compose.onNode(hasText("Drop") and hasClickAction()).performClick()
        compose.runOnIdle { drawn.value = sample.copy(review = drop) }
        compose.onNode(hasText("Drop") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("drop w1 r-w1", "confirm 6"), said) }
    }

    @Composable
    private fun Panes(ui: BotLeftOpenUi?, actions: BotLeftOpenActions, host: SidecarHostState? = null) = BotLeftOpenPanes(
        ui = ui, host = host, query = TextFieldValue(), actions = actions, pages = BotLeftOpenPages(privacy = {}, editor = {}), onQuery = {}, onBack = {},
    )

    private fun page(name: String, ui: BotLeftOpenUi = sample) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { Panes(ui, object : BotLeftOpenActions {}) } }
        compose.captureWindow(name)
    }

    private val now = System.currentTimeMillis()

    private val rows = listOf(
        BotLeftOpenRow(
            "q1", "waiting", "r-q1", "question", title = "Keep the old API for one more release?", waitsOnPerson = true, amber = true,
            sinceMillis = SINCE, repository = "acme/api", deviceName = "studio", fromName = "fix-login", canFinish = true, canRecommend = true,
        ),
        BotLeftOpenRow(
            "q2", "waiting", "r-q2", "question", title = "A value was hidden from the model. Show it once?", waitsOnPerson = true,
            sinceMillis = now - 3 * HOUR, fromName = "docs", pageId = "privacy",
        ),
        BotLeftOpenRow(
            "p1", "waiting", "r-p1", "problem", title = "Tests can't run: no Go toolchain in the enclave", untrusted = true, waitsOnPerson = true,
            sinceMillis = now - DAY, runCount = 3, canFinish = true, canDrop = true,
        ),
        BotLeftOpenRow(
            "w1", "repo:api", "r-w1", "work", title = "Add rate limits", waitsOnPerson = true, sinceMillis = now - 2 * DAY,
            repository = "acme/api", branch = "rate-limits", deviceName = "studio", fromName = "fix-login", canFinish = true, canDrop = true,
        ),
        BotLeftOpenRow(
            "w2", "repo:api", "r-w2", "work", title = "Try a smaller index", waitsOnPerson = true, sinceMillis = now - 5 * DAY,
            repository = "acme/api", branch = "small-index", deviceName = "laptop", fromName = "bench", canFinish = true, canDrop = true,
        ),
        BotLeftOpenRow(
            "w3", "others", "r-w3", "work", title = "Document the limits", repository = "acme/docs", branch = "limits", deviceName = "studio", canDrop = true,
        ),
        BotLeftOpenRow(
            "w4", "closed", "r-w4", "work", state = "finished", title = "Fix the login form", closedMillis = now - DAY, repository = "acme/web", branch = "login",
        ),
        BotLeftOpenRow(
            "w5", "dropped", "r-w5", "work", state = "dropped", title = "An older plan", closedMillis = now - 4 * DAY, repository = "acme/web",
            branch = "plan", canRestore = true, restoreUntilMillis = UNTIL,
        ),
    )

    private val sample = BotLeftOpenUi(
        shown = KitShown(KitBody.Content),
        openCount = 6, questionCount = 2, workCount = 3, problemCount = 1, amber = true, waitingCount = 3, closedCount = 1, droppedCount = 1,
        groups = listOf(
            BotLeftOpenGroup("waiting", "waiting", rowCount = 3),
            BotLeftOpenGroup("repo:api", "repository", "acme/api", rowCount = 2, finishCount = 2),
            BotLeftOpenGroup("others", "others", rowCount = 1),
            BotLeftOpenGroup("closed", "closed", rowCount = 1),
            BotLeftOpenGroup("dropped", "dropped", rowCount = 1),
        ),
        window = window(rows),
        finishCount = 2,
    )

    private val branch = BotLeftOpenItem(
        rows[3], why = "The run ended with work that is not merged", next = "Merge it into main", worktree = "/work/api-rate-limits",
        paths = listOf("api/limits.go", "api/limits_test.go"),
    )

    private val finish = BotLeftOpenReview(
        version = 5, shown = KitShown(KitBody.Content), verb = "finish", title = "Add rate limits",
        window = window(
            listOf(
                BotLeftOpenEffect("1", "step", step = BotLeftOpenStep("acme/api", "rate-limits", "main", "merge", remote = "origin", update = true)),
                BotLeftOpenEffect("2", "commit_file", "api/limits.go", change = "unstaged"),
                BotLeftOpenEffect("3", "commit_file", "api/limits_test.go", change = "untracked"),
                BotLeftOpenEffect("4", "check", "go test ./..."),
            ),
        ),
        counts = BotLeftOpenCounts(steps = 1, commitFiles = 2), canSetPractice = true, practice = "merge", canSetAlways = true, canConfirm = true,
    )

    private val question = BotLeftOpenReview(
        version = 4, shown = KitShown(KitBody.Content), verb = "finish", kind = "question", title = "Keep the old API for one more release?",
        window = window(emptyList()), needId = "answers", canReviewAnswer = true,
        question = listOf(
            BotQuestionPart(
                header = "Old API", question = "Which clients still use it?", multiple = true,
                options = listOf(
                    BotQuestionOption(0, "The phone app", "Its last release calls v1", recommended = true, chosen = true),
                    BotQuestionOption(1, "The web app", "It moved in October"),
                ),
                otherChosen = false, other = "",
            ),
        ),
    )

    private val answer = question.copy(
        needId = "", canReviewAnswer = false, canConfirm = true,
        window = window(
            listOf(
                BotLeftOpenEffect("1", "question", "Which limit should the old API have?"),
                BotLeftOpenEffect("2", "choice", "Count in the handler", preview = "+func limit(n int) bool {\n+\treturn n < maxCount\n+}"),
                BotLeftOpenEffect("3", "other", "Keep v1 until March"),
            ),
        ),
    )

    private val drop = BotLeftOpenReview(
        version = 6, shown = KitShown(KitBody.Content), verb = "drop", title = "Add rate limits",
        notes = listOf(BotLeftOpenNote("archived", "studio", 30), BotLeftOpenNote("archive_bytes", count = 48_000)),
        window = window(
            listOf(
                BotLeftOpenEffect("1", "loss", loss = BotLeftOpenLoss("Add rate limits", "acme/api", "rate-limits", "/work/api-rate-limits", "studio", 48_000, UNTIL)),
                BotLeftOpenEffect("2", "file", "api/limits.go", byteCount = 2_310, change = "unstaged"),
                BotLeftOpenEffect("3", "ignored_file", ".env.local", byteCount = 43),
                BotLeftOpenEffect("4", "commit", "Count requests by key"),
            ),
        ),
        counts = BotLeftOpenCounts(losses = 1, files = 1, commits = 1, ignored = 1, ignoredBytes = 43), canConfirm = true,
    )

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR

        // Dec 1, 2025 and Jan 22, 2030: a date that is written out must not move with the day a picture is drawn
        const val SINCE = 1_764_590_400_000L
        const val UNTIL = 1_895_313_600_000L
    }
}
