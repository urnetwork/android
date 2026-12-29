package com.bringyour.network.ui.account.storage

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Changes that aren't in the storage (T45, owner decisions 1466 and 1480): what each row offers, and that nothing goes without a question. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class UnsentFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val here = UnsentVersion(atMillis = 1_798_000_000_000, byteCount = 2_000)
    private val there = UnsentVersion(deviceName = "nas", atMillis = 1_798_000_900_000)
    private val keep = UnsentChoice(Sdk.SidecarStorageConflictTakeMine, asksId = Sdk.SidecarStorageConflictAsksKeep)
    private val take = UnsentChoice(Sdk.SidecarStorageConflictTakeTheirs, asksId = Sdk.SidecarStorageConflictAsksTake, danger = true)
    private val again = UnsentChoice(Sdk.SidecarStorageConflictTakeAgain)
    private val delete = UnsentChoice(Sdk.SidecarStorageConflictTakeDelete, asksId = Sdk.SidecarStorageConflictAsksDelete, danger = true)
    private val keepDeleted = UnsentChoice(
        Sdk.SidecarStorageConflictTakeMine, Sdk.SidecarStorageConflictLabelKeepDeleted, Sdk.SidecarStorageConflictAsksKeepDeleted, danger = true, keepsNoOldVersions = true,
    )
    private val keepFile = UnsentChoice(Sdk.SidecarStorageConflictTakeTheirs, Sdk.SidecarStorageConflictLabelKeepFile)
    private val changed = UnsentRow(
        "q1", "changed v4", name = "plan.md", folderPath = "Notes", reasonId = Sdk.SidecarStorageConflictReasonChanged, mine = here, theirs = there,
        choices = listOf(keep, take, UnsentChoice(Sdk.SidecarStorageConflictTakeBoth)), canSave = true,
    )
    private val refused = UnsentRow(
        "q2", "no_room", kindId = Sdk.SidecarStorageConflictKindMail, reasonId = Sdk.SidecarStorageConflictReasonNoRoom, mine = here,
        choices = listOf(again, delete), canSave = true,
    )
    private var ui by mutableStateOf(UnsentUi(content, listOf(changed)))
    private var saved by mutableStateOf<UnsentSaved?>(null)
    private val asked = mutableListOf<String>()
    private val actions = object : UnsentActions {
        override fun compare(key: String) {
            asked += "compare $key"
        }

        override fun save(key: String, folder: Uri) {
            asked += "save $key"
        }

        override fun settle(key: String, versionKey: String, takeId: String) {
            asked += "$takeId $key $versionKey"
        }

        override fun clearDone() {
            asked += "done"
        }
    }

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and !hasAnyAncestor(isDialog()))
    private fun answer(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun press(id: Int) = button(id).performScrollTo().performClick()

    private fun show(vararg rows: UnsentRow, done: UnsentDone? = null) {
        ui = UnsentUi(content, rows.toList(), done)
        compose.setContent { URNetworkTheme { UnsentFrame(ui, SidecarHostState.Online, saved, actions, onBack = {}) } }
    }

    @Test
    fun aVersionGoesOnlyAfterItsQuestion() {
        show(changed)
        press(R.string.bot_file_take)
        compose.onNodeWithText(words(R.string.unsent_take_title)).assertExists()
        compose.onNodeWithText(words(R.string.unsent_take_line)).assertExists()
        compose.onNodeWithText(words(R.string.unsent_take_unseen), substring = true).assertDoesNotExist()
        assertEquals(emptyList<String>(), asked)
        answer(R.string.cancel).performClick()
        assertEquals(emptyList<String>(), asked)
        press(R.string.bot_file_take)
        answer(R.string.bot_file_take).performClick()
        assertEquals(listOf("theirs q1 changed v4"), asked)
    }

    /** Nobody answers about a version that they haven't seen. */
    @Test
    fun aRowThatChangedClosesItsQuestion() {
        show(changed)
        press(R.string.bot_file_keep)
        compose.onNodeWithText(words(R.string.unsent_keep_title)).assertExists()
        compose.runOnIdle { ui = ui.copy(rows = listOf(changed.copy(versionKey = "changed v5"))) }
        compose.onNodeWithText(words(R.string.unsent_keep_title)).assertDoesNotExist()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun keepingMineSaysWhereTheOtherVersionStays() {
        show(changed.copy(choices = listOf(keep.copy(keepsNoOldVersions = true))))
        press(R.string.bot_file_keep)
        compose.onNodeWithText(words(R.string.unsent_keep_line_none)).assertExists()
        answer(R.string.bot_file_keep).performClick()
        assertEquals(listOf("mine q1 changed v4"), asked)
    }

    /** What loses nothing asks nothing. */
    @Test
    fun aCopyAndTryingAgainAskNothing() {
        show(changed, refused)
        press(R.string.bot_file_copy)
        press(R.string.unsent_again)
        assertEquals(listOf("both q1 changed v4", "again q2 no_room"), asked)
    }

    @Test
    fun whatWasRefusedIsNamedAndDeletedOnlyAfterItsQuestion() {
        show(refused)
        compose.onNodeWithText(words(R.string.unsent_mail)).assertExists()
        compose.onNodeWithText(words(R.string.unsent_reason_no_room)).assertExists()
        for (id in listOf(R.string.bot_file_keep, R.string.bot_file_take, R.string.bot_file_copy)) button(id).assertDoesNotExist()
        press(R.string.delete)
        compose.onNodeWithText(words(R.string.unsent_delete_line)).assertExists()
        assertEquals(emptyList<String>(), asked)
        answer(R.string.delete).performClick()
        assertEquals(listOf("delete q2 no_room"), asked)
    }

    /** One that a later sdk names is a message, with the reason that says the least. */
    @Test
    fun whatThisAppDoesNotKnowIsStillShown() {
        show(refused.copy(kindId = "later", reasonId = "later"))
        compose.onNodeWithText(words(R.string.unsent_mail)).assertExists()
        compose.onNodeWithText(words(R.string.unsent_reason_refused)).assertExists()
    }

    @Test
    fun sendingAgainWhatMayHaveArrivedSaysSo() {
        show(refused.copy(reasonId = Sdk.SidecarStorageConflictReasonUncertain, choices = listOf(again.copy(mayBeTwice = true), delete)))
        compose.onNodeWithText(words(R.string.unsent_again_twice)).assertExists()
        compose.runOnIdle { ui = ui.copy(rows = listOf(refused)) }
        compose.onNodeWithText(words(R.string.unsent_again_twice)).assertDoesNotExist()
    }

    @Test
    fun aDeletionMadeHereHasItsOwnWords() {
        show(changed.copy(mine = here.copy(removed = true), choices = listOf(keepDeleted, keepFile)))
        press(R.string.unsent_take_kept)
        assertEquals(listOf("theirs q1 changed v4"), asked)
        press(R.string.unsent_keep_deleted)
        compose.onNodeWithText(words(R.string.unsent_keep_deleted_title)).assertExists()
        assertEquals(1, asked.size)
    }

    @Test
    fun theOtherVersionThatCannotBeReadIsSaidBeforeItIsTaken() {
        show(changed.copy(theirs = null, theirsOffline = true, choices = listOf(take.copy(theirsUnseen = true))))
        compose.onNodeWithText(words(R.string.unsent_there_offline)).assertExists()
        press(R.string.bot_file_take)
        compose.onNodeWithText(words(R.string.unsent_take_unseen), substring = true).assertExists()
    }

    /** A choice without words here has no button, and neither has one whose question nobody could read. */
    @Test
    fun aChoiceThatThisAppDoesNotKnowIsNotOffered() {
        show(changed.copy(choices = listOf(keep.copy(labelId = "later"), take.copy(asksId = "later"), UnsentChoice(Sdk.SidecarStorageConflictTakeBoth))))
        for (id in listOf(R.string.bot_file_keep, R.string.bot_file_take)) button(id).assertDoesNotExist()
        press(R.string.bot_file_copy)
        assertEquals(listOf("both q1 changed v4"), asked)
    }

    /** A text is shown as it was written: no link of it can be pressed. */
    @Test
    fun aTextIsPlain() {
        val text = "see [this](https://example.com) <b>now</b>"
        show(changed.copy(mine = here.copy(textStateId = Sdk.SidecarStorageConflictTextShown, text = text), theirs = there.copy(textStateId = Sdk.SidecarStorageConflictTextOther)))
        compose.onNodeWithText(text).assertExists()
        compose.onAllNodes(hasText(text) and hasClickAction()).assertCountEquals(0)
        compose.onNodeWithText(words(R.string.unsent_text_other)).assertExists()
        button(R.string.unsent_compare).assertDoesNotExist()
    }

    @Test
    fun nothingElseIsPressedWhileAChoiceIsMade() {
        show(changed.copy(takingId = Sdk.SidecarStorageConflictTakeBoth))
        for (id in listOf(R.string.bot_file_keep, R.string.bot_file_take, R.string.unsent_save_both)) button(id).assertIsNotEnabled()
    }

    @Test
    fun whereItWasSavedIsSaidOnItsRowAlone() {
        saved = UnsentSaved("q2", folder = "Documents")
        show(changed, refused)
        compose.onAllNodesWithText(words(R.string.unsent_saved, "Documents")).assertCountEquals(1)
        compose.runOnIdle { saved = UnsentSaved("q2") }
        compose.onNodeWithText(words(R.string.unsent_error_folder)).assertExists()
    }

    @Test
    fun whatAChoiceDidStandsUntilItIsDismissed() {
        show(changed, done = UnsentDone("plan.md", copyName = "plan (2).md", waits = true))
        compose.onNodeWithText(words(R.string.unsent_done_waits), substring = true).assertExists()
        compose.onNodeWithText("plan (2).md", substring = true).assertExists()
        press(R.string.got_it)
        assertEquals(listOf("done"), asked)
    }

    @Test
    fun nothingToDecideSaysSo() {
        ui = UnsentUi(PageRead(KitShown(KitBody.Empty)))
        compose.setContent { URNetworkTheme { UnsentFrame(ui, SidecarHostState.Online, null, actions, onBack = {}) } }
        compose.onNodeWithText(words(R.string.unsent_none)).assertExists()
        compose.onNodeWithText(words(R.string.unsent_intro)).assertDoesNotExist()
    }

    /** Every error has a sentence, and none of them says that something is lost. */
    @Test
    fun eachReasonAndErrorHasItsOwnWords() {
        val reasons = listOf(
            Sdk.SidecarStorageConflictReasonChanged, Sdk.SidecarStorageConflictReasonNotAllowed, Sdk.SidecarStorageConflictReasonRepositoryGone,
            Sdk.SidecarStorageConflictReasonNoRoom, Sdk.SidecarStorageConflictReasonNotStorable, Sdk.SidecarStorageConflictReasonFailed,
            Sdk.SidecarStorageConflictReasonUncertain, Sdk.SidecarStorageConflictReasonContentLost, Sdk.SidecarStorageConflictReasonRefused,
        ).map(::unsentReason)
        assertEquals(reasons.size, reasons.toSet().size)
        for (id in listOf(
            Sdk.SidecarStorageConflictErrorMoved, Sdk.SidecarStorageConflictErrorWaits, Sdk.SidecarStorageConflictErrorHolderOffline,
            Sdk.SidecarStorageConflictErrorNoRoom, Sdk.SidecarStorageConflictErrorFolder, Sdk.SidecarStorageConflictErrorUnsure,
        )) assertNotEquals(id, R.string.unsent_error_failed, unsentError(id))
        assertEquals(R.string.unsent_error_failed, unsentError("later"))
    }
}
