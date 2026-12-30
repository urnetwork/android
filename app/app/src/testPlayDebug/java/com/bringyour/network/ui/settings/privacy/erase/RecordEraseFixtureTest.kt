package com.bringyour.network.ui.settings.privacy.erase

import android.app.Application
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.run.BotDisclosureWords
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadRowContent
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Erasing from the record: what goes and what stays stand before the one button, whose yes is for the count that is drawn. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w480dp-h2000dp")
class RecordEraseFixtureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var left = 0
    private val content = PageRead(KitShown(KitBody.Content))

    private val actions = object : RecordEraseActions {
        override fun choose(key: String) = say("choose $key")
        override fun chooseScope(scopeId: String) = say("scope $scopeId")
        override fun setHelpers(on: Boolean) = say("helpers $on")
        override fun searchAgain() = say("search")
        override fun takeSession() = say("session")
        override fun takeTeam() = say("team")
        override fun erase(revision: Long) = say("erase $revision")
        override fun retry() = say("retry")
        override fun back() = say("back")
    }

    private val plan = RecordErasePlan(
        7, Sdk.SidecarRecordEraseSession, "Fix the start page", "nas", 1_790_000_000_000, scopeId = Sdk.SidecarRecordEraseScopeAll, canChooseScope = true,
        helperCount = 2, othersCount = 3, beforeCount = 1,
        goes = listOf(RecordEraseLine(Sdk.SidecarRecordEraseGoesMessages, 12), RecordEraseLine(Sdk.SidecarRecordEraseGoesTools, 4)),
        stays = listOf(RecordEraseLine(Sdk.SidecarRecordEraseStaysMemory), RecordEraseLine(Sdk.SidecarRecordEraseStaysCopies), RecordEraseLine("made_up", 9)),
        canTakeTeam = true,
    )
    private val review = RecordEraseUi(Sdk.SidecarRecordEraseStepReview, content, plan = plan, canErase = true)

    @Before
    fun still() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun say(what: String) {
        asked += what
    }

    private fun words(@StringRes id: Int, vararg values: Any) = app.getString(id, *values)
    private fun many(id: Int, count: Int) = app.resources.getQuantityString(id, count, count)
    private fun button(@StringRes id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun has(text: String) = assertNotEquals(text, 0, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size)
    private fun hasNot(text: String) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(0)
    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked.toList()) }

    private fun draw(first: RecordEraseUi, isForOne: Boolean = false): (RecordEraseUi) -> Unit {
        var ui by mutableStateOf(first)
        compose.setContent { URNetworkTheme { RecordErasePage(ui, SidecarHostState.Online, isForOne, actions) { left++ } } }
        return { next ->
            compose.runOnIdle { ui = next }
            compose.waitForIdle()
        }
    }

    private fun goBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    // the sdk's lists, written out: one that it gets anew has no words here
    @Test
    fun everyIdHasItsWords() {
        assertEquals(setOf("messages", "files", "tools", "models", "other"), eraseGoes.keys)
        assertEquals(
            setOf("rest", "runs", "helpers", "shared", "calls", "search", "open", "unsent", "team", "author", "memory", "words", "copies", "facts"),
            eraseStays.keys,
        )
        assertEquals(listOf("all", "context", "blobs"), eraseScopes.map { it.first })
        assertEquals(
            setOf("offline", "not_admin", "not_confirmed", "missing", "gone", "forever", "too_large", "index_unavailable", "failed"),
            eraseErrors.keys,
        )
    }

    /** What stays is all there before the button, and a second tap is no second yes. */
    @Test
    fun theYesIsForWhatIsDrawnAndGivenOnce() {
        val show = draw(review)
        has(words(R.string.record_erase_session_title))
        has(many(R.plurals.record_erase_goes_messages, 12))
        has(many(R.plurals.record_erase_others, 3))
        has(many(R.plurals.record_erase_before, 1))
        has(words(R.string.record_erase_stays_memory))
        has(words(R.string.record_erase_stays_copies))
        has(words(R.string.record_erase_undone))
        hasNot("made_up")
        compose.onNodeWithText(words(R.string.record_erase_scope_blobs)).performClick()
        compose.onNode(isToggleable()).performClick()
        val yes = button(R.string.record_erase_yes).performScrollTo()
        yes.performTouchInput {
            down(center)
            up()
            down(center)
            up()
        }
        assertAsked("scope blobs", "helpers true", "erase 7")

        show(review.copy(canErase = false))
        button(R.string.record_erase_yes).assertDoesNotExist()
    }

    @Test
    fun aCountThatGoesOnTakesNoYes() {
        val show = draw(review.copy(step = Sdk.SidecarRecordEraseStepPlanning, canErase = false))
        has(words(R.string.record_erase_counting))
        // the choice can still be changed
        compose.onNodeWithText(words(R.string.record_erase_scope_context)).performClick()
        assertAsked("scope context")
        button(R.string.record_erase_yes).assertDoesNotExist()
        button(R.string.record_erase_take_team).assertDoesNotExist()
        show(RecordEraseUi(Sdk.SidecarRecordEraseStepPlanning, content))
        has(words(R.string.record_erase_counting))
    }

    /** An erasure can't be stopped, so the way back only leaves its page. */
    @Test
    fun theWayBackGoesToTheListOrLeaves() {
        val show = draw(review)
        goBack()
        assertAsked("back")
        for (step in listOf(Sdk.SidecarRecordEraseStepErasing, Sdk.SidecarRecordEraseStepChecking)) {
            show(RecordEraseUi(step, content))
            button(R.string.cancel).assertDoesNotExist()
        }
        assertAsked("back")
        assertEquals(0, left)
    }

    @Test
    fun aPageThatAMenuOpenedIsLeft() {
        assertTrue(RecordEraseRoute(runId = "a").isForOne)
        assertTrue(RecordEraseRoute(logId = "l", entryId = "e").isForOne)
        assertFalse(RecordEraseRoute().isForOne)
        draw(review, isForOne = true)
        compose.onNode(hasClickAction() and hasContentDescription(words(R.string.back))).performClick()
        assertAsked()
        assertEquals(1, left)
    }

    /** Only the step says what became of it, and trying again after it is no yes. */
    @Test
    fun eachEndSaysWhatIsKnown() {
        val show = draw(RecordEraseUi(Sdk.SidecarRecordEraseStepDone, content, plan = plan, erasedCount = 16))
        has(many(R.plurals.record_erase_done, 16))
        button(R.string.record_erase_take_team).performClick()
        show(RecordEraseUi(Sdk.SidecarRecordEraseStepGoesOn, content, pendingCount = 5))
        has(many(R.plurals.record_erase_goes_on, 5))
        button(R.string.retry).assertDoesNotExist()
        show(RecordEraseUi(Sdk.SidecarRecordEraseStepPartial, content, erasedCount = 2, leftCount = 3, errorId = Sdk.SidecarRecordEraseErrorIndex, canRetry = true))
        has(words(R.string.record_erase_partial))
        has(many(R.plurals.record_erase_done, 2))
        has(many(R.plurals.record_erase_left, 3))
        has(words(R.string.record_erase_error_index_unavailable))
        hasNot(many(R.plurals.record_erase_goes_on, 0))
        button(R.string.retry).performClick()
        show(RecordEraseUi(Sdk.SidecarRecordEraseStepFailed, content, errorId = "made_up", canRetry = true))
        has(words(R.string.record_erase_failed))
        has(words(R.string.record_erase_error_failed))
        hasNot("made_up")
        show(RecordEraseUi(Sdk.SidecarRecordEraseStepUnsure, content, errorId = Sdk.SidecarRecordEraseErrorOffline, canRetry = true))
        has(words(R.string.record_erase_unsure))
        button(R.string.waiting_look_again).performClick()
        show(RecordEraseUi(Sdk.SidecarRecordEraseStepRefused, content, errorId = Sdk.SidecarRecordEraseErrorGone))
        has(words(R.string.record_erase_error_gone))
        button(R.string.retry).assertDoesNotExist()
        // a step of a newer sdk claims nothing
        show(RecordEraseUi("made_up", content))
        has(words(R.string.record_erase_unsure))
        assertAsked("team", "retry", "retry")
    }

    @Test
    fun aSessionIsFoundByItsNameOrAnEntryByItsId() {
        val row = RecordEraseRow("r1", label = "Fix the\nstart page", deviceName = "nas", lastMillis = 1, byteCount = 3_000_000, inUse = true)
        val show = draw(RecordEraseUi(Sdk.SidecarRecordEraseStepFind, content, rows = listOf(row, RecordEraseRow("r2", helper = true)), moreCount = 4))
        has("Fix the start page")
        has(words(R.string.record_erase_in_use))
        has(words(R.string.record_erase_session_unnamed))
        has(words(R.string.record_erase_helper))
        has(many(R.plurals.record_erase_more, 4))
        compose.onNodeWithText("Fix the start page").performClick()
        val typed = RecordEraseUi(Sdk.SidecarRecordEraseStepFind, PageRead(KitShown(KitBody.Empty)), query = "e1", search = Sdk.SidecarSessionSearchNone)
        show(typed.copy(rows = listOf(RecordEraseRow("e1", isEntry = true))))
        compose.onNodeWithText(words(R.string.record_erase_entry, "e1"), substring = true).performClick()
        show(typed.copy(search = Sdk.SidecarSessionSearchRunning))
        hasNot(words(R.string.record_erase_no_match))
        show(typed.copy(search = Sdk.SidecarSessionSearchFailed))
        has(words(R.string.record_erase_no_match))
        button(R.string.retry).performClick()
        show(typed.copy(query = ""))
        has(words(R.string.record_erase_empty))
        assertAsked("choose r1", "choose e1", "search")
    }

    /** A name is another's text: one line, in its own direction. */
    @Test
    fun aNameStaysOneLine() {
        assertEquals("one two three", eraseLabel(" one\r\ntwo\u2028 three\n"))
        assertEquals(null, eraseLabel(" \n"))
        val mixed = eraseLabel("\u05d0\u05d1\nabc").orEmpty()
        assertFalse('\n' in mixed)
        assertTrue("\u05d0\u05d1 abc" in mixed)
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp", fontScale = 2f)
    fun theButtonIsReachedWithTheLargestText() {
        draw(review)
        // a list composes only what is in view, and the button stands after all of what goes and stays
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(words(R.string.record_erase_yes)) and hasClickAction())
        button(R.string.record_erase_yes).assertIsDisplayed()
    }

    /** A message is erased from its own menu, and one that the record doesn't have offers nothing. */
    @Test
    fun aMessageOffersItOnlyWhereTheRecordHasIt() {
        val opened = mutableListOf<RecordEraseRoute>()
        val links = object : BotThreadLinks {
            override val erase = { route: RecordEraseRoute -> opened += route }
        }
        var row by mutableStateOf(BotThreadRow("k", 1, Sdk.SidecarThreadThinking, runId = "r1", entryIds = "e1,e2"))
        compose.setContent { URNetworkTheme { BotThreadRowContent(row, "Look at the page first", links, BotDisclosureWords { null }) } }
        compose.onNodeWithText("Look at the page first", substring = true).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText(words(R.string.record_erase_menu)).performClick()
        compose.runOnIdle {
            assertEquals(listOf(RecordEraseRoute("r1", "e1,e2")), opened)
            row = row.copy(entryIds = "")
        }
        compose.onNodeWithText("Look at the page first", substring = true).performTouchInput { longClick() }
        compose.waitForIdle()
        hasNot(words(R.string.record_erase_menu))
    }
}
