package com.bringyour.network.ui.account.storage

import android.app.Application
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitSaid
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GB = 1_000_000_000L
private const val AT = 1_735_819_200_000L

/** The three pages that bring files into the storage in use or keep copies of it, over what each asked for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class StoragePagesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private lateinit var view: View

    private fun draw(page: @Composable () -> Unit) = compose.setContent {
        view = LocalView.current
        URNetworkTheme { page() }
    }

    private fun View.field(): EditText? = when (this) {
        is EditText -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).field() }
        else -> null
    }

    private fun button(@StringRes id: Int, vararg values: Any) = compose.onNode(hasText(words(id, *values)) and hasClickAction())

    private fun noButton(@StringRes id: Int) = button(id).assertDoesNotExist()

    // a bar's words are what a screen reader is told of it, and no text of their own
    private fun has(text: String) = assertNotEquals(text, 0, compose.onAllNodes(kitSaid(text)).fetchSemanticsNodes().size)

    private fun hasNot(text: String) = compose.onAllNodes(kitSaid(text)).assertCountEquals(0)

    private fun change(act: () -> Unit) {
        compose.runOnIdle(act)
        compose.waitForIdle()
    }

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked.toList()) }

    private val joinActions = object : StorageJoinActions {
        override fun answer(numberVersion: Long, yes: Boolean) = say("answer $numberVersion $yes")
        override fun askAgain() = say("ask again")
        override fun allowReaders(key: String) = say("allow $key")
        override fun leaveOut(key: String) = say("leave $key")
        override fun bringStayed(key: String) = say("bring $key")
        override fun done() = say("done")
    }

    private fun say(what: String) {
        asked += what
    }

    private val compare = StorageJoinUi(
        content, Sdk.SidecarStorageJoinCompare, Sdk.SidecarStorageHolderDevice, "nas", numberText = "12345 67890\n12345 67890\n12345 67890", numberVersion = 7,
        canAnswer = true,
        parts = listOf(
            StorageBroughtPart(Sdk.SidecarStorageBroughtRepositories, 2, 3 * GB), StorageBroughtPart(Sdk.SidecarStorageBroughtVault, 0, 0),
            StorageBroughtPart("made_up", 4, GB),
        ),
        names = listOf(StorageBroughtName("notes", "notes (Pixel 9)")),
    )

    /** The answer carries the version of the number that the person saw, and each state offers its own acts alone. */
    @Test
    fun theFilesComeInByOneAnswer() {
        var ui by mutableStateOf(compare)
        var left = 0
        draw { StorageJoinFrame(ui, SidecarHostState.Online, joinActions) { left++ } }
        has("12345 67890")
        has(application.resources.getQuantityString(R.plurals.storage_brought_repositories, 2, 2))
        has(words(R.string.storage_brought_vault))
        hasNot("made_up")
        has(words(R.string.storage_join_both_stay))
        has(words(R.string.storage_join_name_will, "notes", "notes (Pixel 9)"))
        button(R.string.storage_pair_mismatch).performClick()
        button(R.string.storage_pair_match).performClick()
        assertAsked("answer 7 false", "answer 7 true")
        change { ui = compare.copy(canAnswer = false) }
        button(R.string.storage_pair_match).assertIsNotEnabled()

        // where URnetwork keeps the storage there is no number to compare
        change { ui = compare.copy(stateId = Sdk.SidecarStorageJoinAsk, holderKindId = Sdk.SidecarStorageHolderHosted, holderName = "", numberText = "", numberVersion = 8) }
        has(words(R.string.storage_join_about_hosted))
        noButton(R.string.storage_pair_match)
        button(R.string.not_now).performClick()
        button(R.string.storage_join_bring).performClick()
        assertAsked("answer 7 false", "answer 7 true", "answer 8 false", "answer 8 true")

        change { ui = compare.copy(stateId = Sdk.SidecarStorageJoinBringing, bringing = StorageBringing(GB, 3 * GB, Sdk.SidecarStorageBringWaitsHolder)) }
        has(words(R.string.storage_brought_waits_holder, "nas"))
        has(words(R.string.storage_join_name_is, "notes", "notes (Pixel 9)"))
        hasNot(words(R.string.storage_join_both_stay))
        noButton(R.string.storage_join_bring)

        change {
            asked.clear()
            ui = compare.copy(stateId = Sdk.SidecarStorageJoinDoneSome, stays = listOf(StorageStayed("payroll", Sdk.SidecarStorageStaysOtherMember)))
        }
        has(words(R.string.storage_join_done_some))
        has(words(R.string.storage_stays_other_member))
        button(R.string.done).performClick()
        assertAsked("done")
        assertEquals(0, left)
        change { ui = StorageJoinUi(content) }
        assertEquals("with nothing left to say the page closes", 1, left)
    }

    /** What stayed can come after all, one thing at a time, and what has no name says what it is. */
    @Test
    fun whatStayedIsBroughtByItsOwnButton() {
        val stays = listOf(
            StorageStayed("payroll", Sdk.SidecarStorageStaysUnfinished, "k1", canBring = true),
            StorageStayed("", Sdk.SidecarStorageStaysNotAdmin, "k2", Sdk.SidecarStorageBroughtSettings),
        )
        var ui by mutableStateOf(compare.copy(stateId = Sdk.SidecarStorageJoinDoneSome, parts = emptyList(), stays = stays))
        draw { StorageJoinFrame(ui, SidecarHostState.Online, joinActions) {} }
        has(words(R.string.storage_stays_unfinished))
        has(words(R.string.storage_brought_settings))
        compose.onAllNodesWithText(words(R.string.storage_join_bring_stayed)).assertCountEquals(1)
        button(R.string.storage_join_bring_stayed).performClick()
        assertAsked("bring k1")
        change { ui = ui.copy(actId = Sdk.SidecarStorageJoinActBring, actKey = "k1") }
        noButton(R.string.storage_join_bring_stayed)
        change { ui = ui.copy(actId = Sdk.SidecarStorageJoinActDone, actKey = "") }
        button(R.string.storage_join_bring_stayed).assertIsNotEnabled()
    }

    /** People who could read what comes in stand by name, and each repository waits for its own answer. */
    @Test
    fun whoCouldReadItIsAskedForEachRepository() {
        var ui by mutableStateOf(
            compare.copy(readers = listOf(StorageReaders("r1", "notes", listOf("Mara", "Tom")), StorageReaders("r2", "plans", listOf("Mara", "Tom", "Ida"), 4))),
        )
        draw { StorageJoinFrame(ui, SidecarHostState.Online, joinActions) {} }
        has(words(R.string.storage_join_readers, "Mara and Tom", "notes"))
        has(application.resources.getQuantityString(R.plurals.storage_join_readers_more, 4, 4, "Mara, Tom, and Ida", "plans"))
        compose.onAllNodesWithText(words(R.string.storage_join_readers_allow))[0].performClick()
        compose.onAllNodesWithText(words(R.string.storage_join_readers_leave))[1].performClick()
        assertAsked("allow r1", "leave r2")
        change { ui = ui.copy(actId = Sdk.SidecarStorageJoinActReaders, actKey = "r1") }
        compose.onAllNodesWithText(words(R.string.storage_join_readers_allow))[1].assertIsNotEnabled()
    }

    /** Over the app, Not now beside a number answers nothing, and beside the plain question it is the answer. */
    @Test
    fun notNowOnTheSheetAnswersOnlyWhereItIsTheAnswer() {
        var ui by mutableStateOf(compare)
        draw { JoinSheetFoot(ui, joinActions, read = false) { say("closed") } }
        // the yes waits until all that it agrees to was on screen, and a no never does
        button(R.string.storage_pair_match).assertIsNotEnabled()
        button(R.string.storage_pair_mismatch).assertIsEnabled()
        button(R.string.not_now).performClick()
        assertAsked("closed")
        change { ui = compare.copy(stateId = Sdk.SidecarStorageJoinAsk) }
        button(R.string.not_now).performClick()
        assertAsked("closed", "answer 7 false")
    }

    private val backActions = object : StorageBringBackActions {
        override fun pickFolder(folder: Uri) = say("folder")
        override fun checkCopy() = say("copy")
        override fun open() = say("open")
        override fun choose(key: String, on: Boolean) = say("$key $on")
        override fun chooseAll(on: Boolean) = say("all $on")
        override fun bring() = say("bring")
        override fun cancel() = say("cancel")
        override fun giveUp() = say("give up")
        override fun done() = say("done")
    }

    private val choose = StorageBringBackUi(
        content, Sdk.SidecarStorageBringBackChoose, AT, "nas", unknownCount = 2,
        rows = listOf(
            StorageBackRow("a", Sdk.SidecarStorageBroughtRepositories, "notes", Sdk.SidecarStorageBringBackDiffers, 3, "notes (export)", chosen = true, canChoose = true),
            StorageBackRow("b", Sdk.SidecarStorageBroughtRepositories, "old plans", Sdk.SidecarStorageBringBackErased, 1, canChoose = true),
            StorageBackRow("c", Sdk.SidecarStorageBroughtVault, "", Sdk.SidecarStorageBringBackSame),
        ),
        chosenByteCount = 2 * GB, freeByteCount = 5 * GB, hasRoom = true, canBring = true, canGiveUp = true,
    )

    /** What was deleted for good is never ticked for the person, and a row that can't come has no tick. */
    @Test
    fun whatComesBackIsChosenRowByRow() {
        var ui by mutableStateOf(choose)
        draw { StorageBringBackFrame(ui, SidecarHostState.Online, TypedCode(), wordsWrong = false, backActions) {} }
        has(application.resources.getQuantityString(R.plurals.storage_back_differs, 3, 3))
        has(words(R.string.storage_back_as, "notes (export)"))
        has(application.resources.getQuantityString(R.plurals.storage_back_unknown, 2, 2))
        // all, and the two that can come: the logins, which have no name of their own, are there already
        compose.onAllNodes(isToggleable()).assertCountEquals(3)
        has(words(R.string.storage_brought_vault))
        compose.onNode(hasText("old plans") and isToggleable()).performClick()
        compose.onNode(hasText(words(R.string.burner_all)) and isToggleable()).performClick()
        compose.onNode(hasText("Bring back", substring = true) and hasClickAction()).assertIsEnabled().performClick()
        assertAsked("b true", "all true", "bring")
        change { ui = choose.copy(canBring = false, hasRoom = false, errorId = Sdk.SidecarStorageBringBackErrorRoomThere) }
        has(words(R.string.storage_back_error_room_there))
        compose.onNode(hasText("Bring back", substring = true) and hasClickAction()).assertIsNotEnabled()
    }

    /** What can't come back says why before anything is chosen, by a row without a tick, and again at the end. */
    @Test
    fun whatCantComeBackSaysWhy() {
        val rows = listOf(
            choose.rows.first(),
            StorageBackRow("g", Sdk.SidecarStorageBroughtRepositories, "code", Sdk.SidecarStorageBringBackMissing, 1, stayedId = Sdk.SidecarStorageStaysGitFile),
            StorageBackRow("h", Sdk.SidecarStorageBroughtRepositories, "site", Sdk.SidecarStorageBringBackMissing, 1, stayedId = Sdk.SidecarStorageStaysGit),
            StorageBackRow("i", Sdk.SidecarStorageBroughtRepositories, "books", Sdk.SidecarStorageBringBackMissing, 1, stayedId = Sdk.SidecarStorageStaysNewReaders),
        )
        var ui by mutableStateOf(choose.copy(rows = rows))
        draw { StorageBringBackFrame(ui, SidecarHostState.Online, TypedCode(), wordsWrong = false, backActions) {} }
        val said = { compose.onAllNodesWithText(words(R.string.storage_stays_git_file), substring = true).assertCountEquals(1) }
        said()
        compose.onAllNodesWithText(words(R.string.storage_stays_git), substring = true).assertCountEquals(1)
        has(words(R.string.storage_stays_new_readers))
        // all, and the one that can come
        compose.onAllNodes(isToggleable()).assertCountEquals(2)
        change { ui = ui.copy(stateId = Sdk.SidecarStorageBringBackDone, canDone = true) }
        said()
        has(words(R.string.storage_stays_new_readers))
        // nobody was asked here
        hasNot(words(R.string.storage_stays_readers))
    }

    /** A copy with more than the storage in use is brought back from beside the picker, and only where this device has one. */
    @Test
    fun whatAFullCopyHasComesBackWithoutAPicker() {
        var ui by mutableStateOf(StorageBringBackUi(content, Sdk.SidecarStorageBringBackPick, canPick = true))
        draw { StorageBringBackFrame(ui, SidecarHostState.Online, TypedCode(), wordsWrong = false, backActions) {} }
        hasNot(words(R.string.storage_back_copy))
        change { ui = ui.copy(canPickCopy = true) }
        button(R.string.storage_back_copy).performClick()
        assertAsked("copy")
        change { ui = ui.copy(actId = Sdk.SidecarStorageBringBackActCheck) }
        button(R.string.storage_back_copy).assertIsNotEnabled()
    }

    @Test
    fun eachStepSaysWhatItWaitsFor() {
        var ui by mutableStateOf(StorageBringBackUi(content, Sdk.SidecarStorageBringBackPick, canPick = true, errorId = Sdk.SidecarStorageBringBackErrorFiles))
        var wrong by mutableStateOf(false)
        val code = TypedCode()
        draw { StorageBringBackFrame(ui, SidecarHostState.Online, code, wrong, backActions) {} }
        has(words(R.string.storage_back_about))
        has(words(R.string.storage_back_error_files))
        button(R.string.storage_export_choose).assertIsEnabled()
        button(R.string.filelink_choose).assertIsEnabled()

        change { ui = StorageBringBackUi(content, Sdk.SidecarStorageBringBackWords, AT, "nas", canOpen = true, canGiveUp = true) }
        button(R.string.continue_txt).assertIsNotEnabled()
        // the words go into a field of the system's own, which the test's text actions don't reach
        compose.runOnIdle { view.rootView.field()!!.setText("twelve words") }
        button(R.string.continue_txt).performClick()
        assertAsked("open")
        change { wrong = true }
        has(words(R.string.storage_restore_words_wrong))

        change { ui = StorageBringBackUi(content, Sdk.SidecarStorageBringBackBringing, canCancel = true, bringing = StorageBringing(GB, 2 * GB)) }
        button(R.string.cancel).performClick()
        assertAsked("open", "cancel")

        change {
            ui = choose.copy(stateId = Sdk.SidecarStorageBringBackDone, canDone = true, rows = choose.rows.map { if (it.key == "a") it.copy(stayedId = Sdk.SidecarStorageStaysRules) else it })
        }
        has(words(R.string.storage_back_done))
        has(words(R.string.storage_stays_rules))
        hasNot("old plans")
        button(R.string.done).performClick()
        assertAsked("open", "cancel", "done")
    }

    private val copiesActions = object : StorageCopiesActions {
        override fun add(key: String) = say("add $key")
        override fun remove(key: String) = say("remove $key")
        override fun askTakeOver(key: String) = say("ask take over $key")
        override fun confirmTakeOver(questionVersion: Long) = say("take over $questionVersion")
        override fun cancelTakeOver() = say("cancel take over")
        override fun delete(key: String) = say("delete $key")
        override fun removeLost() = say("remove lost")
    }

    private val copies = StorageCopiesUi(
        content, offered = true, holderName = "nas", awaySinceMillis = AT,
        rows = listOf(
            StorageCopyRow(
                "a", Sdk.SidecarStorageCopyGroupCopies, "desk", stateId = Sdk.SidecarStorageCopyCurrent, currentAtMillis = AT, unreadCount = 1,
                actionId = Sdk.SidecarStorageCopyActionTakeOver, canRemove = true,
            ),
            StorageCopyRow("b", Sdk.SidecarStorageCopyGroupCopies, "laptop", stateId = Sdk.SidecarStorageCopyAsked, actionId = Sdk.SidecarStorageCopyActionRemove),
            StorageCopyRow("c", Sdk.SidecarStorageCopyGroupOther, "Pixel 9", thisDevice = true, actionId = Sdk.SidecarStorageCopyActionAdd),
        ),
    )

    /** A copy is removed, or takes the holder's place, only after the question that says what is lost by it. */
    @Test
    fun aCopyIsAskedForBeforeAnythingIsLost() {
        var ui by mutableStateOf(copies)
        draw { StorageCopiesFrame(ui, SidecarHostState.Online, copiesActions) {} }
        has(words(R.string.storage_copy_asked, "laptop"))
        has(application.resources.getQuantityString(R.plurals.storage_copy_unread, 1, 1))
        button(R.string.storage_copy_add).performClick()
        assertAsked("add c")

        button(R.string.storage_copy_take_over).performClick()
        assertAsked("add c", "ask take over a")

        // beside the way that goes first, removing is in the row's menu
        compose.onNodeWithContentDescription("desk", substring = true).performClick()
        compose.onAllNodesWithText(words(R.string.storage_copy_remove)).let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        has(words(R.string.storage_copy_remove_title, "desk"))
        // the copy ended by itself, and took its question with it
        change { ui = copies.copy(rows = copies.rows.drop(1)) }
        hasNot(words(R.string.storage_copy_remove_title, "desk"))
        assertAsked("add c", "ask take over a")
    }

    /** A copy takes over only by the yes to the question that is on the screen, with every name of what it lacks. */
    @Test
    fun whatACopyLacksStandsInTheQuestionBeforeTheYes() {
        var asks by mutableStateOf(StorageTakeOverQuestion(4, "desk", "nas"))
        draw {
            Column {
                TakeOverContent(asks)
                TakeOverFoot(asks, read = true, busy = false, copiesActions)
            }
        }
        has(words(R.string.storage_copy_take_over_unfinished))
        has(words(R.string.storage_copy_take_over_checking))
        button(R.string.storage_copy_take_over).assertIsNotEnabled()

        change {
            asks = asks.copy(version = 5, currentAtMillis = AT, missingKnown = true, missingCount = 4, missingNames = listOf("ledger", "notes"), moreCount = 2, canConfirm = true)
        }
        has(words(R.string.storage_copy_take_over_body, "desk", "nas"))
        hasNot(words(R.string.other_device_signs_out))
        change { asks = asks.copy(signOutHintId = Sdk.SidecarSignOutHintEnds) }
        has(words(R.string.other_device_signs_out))
        change { asks = asks.copy(signOutHintId = Sdk.SidecarSignOutHintUnless) }
        has(words(R.string.other_device_signs_out_unless))
        has(application.resources.getQuantityString(R.plurals.storage_copy_take_over_missing, 4, 4))
        has("ledger")
        has("notes")
        has(application.resources.getQuantityString(R.plurals.storage_copy_take_over_missing_more, 2, 2))
        hasNot(words(R.string.storage_copy_take_over_checking))
        button(R.string.storage_copy_take_over).performClick()
        button(R.string.cancel).performClick()
        assertAsked("take over 5", "cancel take over")
    }

    /** The storage is at the copy already: that is said, and the lost device can be taken out of the network. */
    @Test
    fun aLostDeviceIsRemovedFromHere() {
        var ui by mutableStateOf(copies.copy(takeOverId = Sdk.SidecarStorageTakeOverWaits, takeOverName = "desk", takeOverOldName = "nas"))
        draw { StorageCopiesFrame(ui, SidecarHostState.Online, copiesActions) {} }
        has(words(R.string.storage_copy_took_over, "desk"))
        has(words(R.string.storage_copy_lost_stays, "nas"))
        hasNot(words(R.string.other_device_signs_out))
        compose.runOnIdle { ui = ui.copy(signOutHintId = Sdk.SidecarSignOutHintEnds) }
        has(words(R.string.other_device_signs_out))
        compose.onNode(hasText(words(R.string.storage_copy_lost_remove, "nas")) and hasClickAction()).performClick()
        assertAsked("remove lost")
        compose.runOnIdle { ui = ui.copy(takeOverId = Sdk.SidecarStorageTakeOverDone, takeOverOldName = "") }
        has(words(R.string.storage_copy_took_over, "desk"))
        hasNot(words(R.string.storage_copy_lost_stays, "nas"))
    }

    /** An enclave that may only be locked keeps its place: that is said, and where the storage was before can be used later. */
    @Test
    fun aLockedHolderIsNotReplaced() {
        val left = StorageCopyRow("c", Sdk.SidecarStorageCopyGroupCopies, "desk", stateId = Sdk.SidecarStorageCopyLeft)
        var ui by mutableStateOf(copies.copy(holderLocked = true, rows = listOf(left)))
        draw { StorageCopiesFrame(ui, SidecarHostState.Online, copiesActions) {} }
        has(words(R.string.storage_copy_holder_locked, "nas"))
        has(words(R.string.storage_copy_left))
        hasNot(words(R.string.storage_copy_take_over))
        change { ui = ui.copy(holderLocked = false, rows = listOf(left.copy(actionId = Sdk.SidecarStorageCopyActionTakeOver))) }
        hasNot(words(R.string.storage_copy_holder_locked, "nas"))
        button(R.string.storage_copy_take_over).performClick()
        assertAsked("ask take over c")
    }

    /** What this device's copy has more than the storage in use is said without a time, and of no device that holds the storage. */
    @Test
    fun aCopyThatIsAheadStays() {
        val ahead = StorageCopyRow(
            "c", Sdk.SidecarStorageCopyGroupCopies, "Pixel 9", thisDevice = true, stateId = Sdk.SidecarStorageCopyAhead, doneByteCount = 5, totalByteCount = 9, currentAtMillis = AT,
        )
        var ui by mutableStateOf(StorageCopiesUi(content, offered = true, holderName = "nas", rows = listOf(ahead)))
        draw { StorageCopiesFrame(ui, SidecarHostState.Online, copiesActions) {} }
        has(words(R.string.storage_copy_ahead))
        has(words(R.string.storage_copy_about, "nas"))
        change { ui = ui.copy(holderName = "URnetwork", holderKindId = Sdk.SidecarStorageHolderHosted) }
        has(words(R.string.storage_copy_ahead))
        hasNot(words(R.string.storage_copy_about, "URnetwork"))
    }

    /** The device that had the storage before a move still has it, and an enclave that may only be locked is not lost yet. */
    @Test
    fun whatStaysOfAStorageThatMovedIsSaid() {
        val left = StorageCopyRow("d", Sdk.SidecarStorageCopyGroupCopies, "old-desk", stateId = Sdk.SidecarStorageCopyLeft)
        var ui by mutableStateOf(copies.copy(holderName = "vault", awaySinceMillis = AT, rows = listOf(left)))
        draw { StorageCopiesFrame(ui, SidecarHostState.Online, copiesActions) {} }
        has(words(R.string.storage_copy_left))
        hasNot(words(R.string.storage_copy_holder_locked, "vault"))
        change { ui = ui.copy(holderLocked = true) }
        has(words(R.string.storage_copy_holder_locked, "vault"))
    }

    /** Nobody can bring back what an own copy has more, so it goes only after the question that says so. */
    @Test
    fun anOwnCopyThatIsAheadIsDeletedAfterItsQuestion() {
        val ahead = StorageCopyRow(
            "c", Sdk.SidecarStorageCopyGroupCopies, "Pixel 9", thisDevice = true, stateId = Sdk.SidecarStorageCopyAhead, actionId = Sdk.SidecarStorageCopyActionDelete,
        )
        var ui by mutableStateOf(copies.copy(rows = listOf(ahead)))
        draw { StorageCopiesFrame(ui, SidecarHostState.Online, copiesActions) {} }
        button(R.string.storage_copy_delete).performClick()
        has(words(R.string.storage_copy_delete_title, "Pixel 9"))
        has(words(R.string.storage_copy_delete_body))
        assertAsked()
        compose.onAllNodes(hasText(words(R.string.storage_copy_delete)) and hasClickAction()).let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        assertAsked("delete c")
        // the storage has the changes by now: the copy is an ordinary one, and there is no question left to answer
        button(R.string.storage_copy_delete).performClick()
        change { ui = copies.copy(rows = listOf(ahead.copy(stateId = Sdk.SidecarStorageCopyCurrent, currentAtMillis = AT, actionId = ""))) }
        hasNot(words(R.string.storage_copy_delete_title, "Pixel 9"))
    }

    /** Of when a copy is, is all that is said of it. */
    @Test
    fun noCopyIsCalledSafe() {
        draw { StorageCopiesFrame(copies, SidecarHostState.Online, copiesActions) {} }
        for (word in listOf("safe", "backed up", "backup", "complete", "everything")) hasNot(word)
    }
}
