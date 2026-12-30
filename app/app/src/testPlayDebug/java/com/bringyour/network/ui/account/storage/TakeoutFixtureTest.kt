package com.bringyour.network.ui.account.storage

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNote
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

/** Taking everything out, over what the page asked for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TakeoutFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val ready = TakeoutUi(
        PageRead(KitShown(KitBody.Content)),
        stateId = Sdk.SidecarTakeoutStateReady,
        parts = listOf(TakeoutPart(Sdk.SidecarTakeoutPartFiles, count = 12, byteCount = 3 * GB), TakeoutPart("made_up", count = 4)),
        byteCount = 3 * GB,
        canLogins = true,
        left = listOf(
            TakeoutLeft(Sdk.SidecarTakeoutLeftPasskeys), TakeoutLeft(Sdk.SidecarTakeoutLeftLogins), TakeoutLeft(Sdk.SidecarTakeoutLeftCalendars),
            TakeoutLeft(Sdk.SidecarTakeoutLeftMailElsewhere), TakeoutLeft(Sdk.SidecarTakeoutLeftMembers, 3), TakeoutLeft(Sdk.SidecarTakeoutLeftDrafts, 1),
            TakeoutLeft(Sdk.SidecarTakeoutLeftTeamClosed, 2), TakeoutLeft(Sdk.SidecarTakeoutLeftGroups, 1), TakeoutLeft("made_up"),
        ),
    )
    private var ui by mutableStateOf<TakeoutUi?>(ready)
    private var press by mutableStateOf(TakeoutPress())
    private val asked = mutableListOf<String>()

    private val actions = object : TakeoutActions {
        override fun setLogins(include: Boolean) = say("logins $include")
        override fun measure() = say("count")
        override fun pick(word: String) = say("pick $word".trim())
        override fun pickAgain(word: String) = say("pick again $word".trim())
        override fun goOn(word: String) = say("go on $word".trim())
        override fun startOver() = say("start over")
        override fun cancel() = say("cancel")
        override fun closeDone() = say("close")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun page() = compose.setContent { URNetworkTheme { TakeoutFrame(ui, SidecarHostState.Online, press, actions, onBack = {}) } }

    private fun show(next: TakeoutUi, pressed: TakeoutPress = TakeoutPress()) {
        compose.runOnIdle {
            ui = next
            press = pressed
        }
        compose.waitForIdle()
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun noButton(name: String) = button(name).assertDoesNotExist()

    // a bar's words and what it does now are what a screen reader is told of it, and no text of their own
    private fun has(name: String) = assertNotEquals(name, 0, compose.onAllNodes(kitSaid(name)).fetchSemanticsNodes().size)

    private fun hasNot(name: String) = compose.onAllNodes(kitSaid(name)).assertCountEquals(0)

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    /** The logins are never chosen ahead, and that anybody can read the copy is said whether they are in it or not. */
    @Test
    fun whatIsInItAndWhatIsNotStandBeforeTheButton() {
        page()
        has(words(R.string.takeout_part_files))
        hasNot("made_up")
        compose.onNode(isToggleable()).assertIsOff().performClick()
        has(words(R.string.takeout_plain))
        has(words(R.string.takeout_logins_warning))
        hasNot(words(R.string.takeout_left_mail_elsewhere))
        button(words(R.string.bot_run_show_more)).performClick()
        has(words(R.string.takeout_left_mail_elsewhere))
        // what others in the Team keep to themselves, and the work of single devices
        has(application.resources.getQuantityString(R.plurals.takeout_left_members, 3, 3))
        has(application.resources.getQuantityString(R.plurals.takeout_left_drafts, 1, 1))
        has(application.resources.getQuantityString(R.plurals.takeout_left_team_closed, 2, 2))
        has(application.resources.getQuantityString(R.plurals.takeout_left_groups, 1, 1))
        button(words(R.string.takeout_begin)).assertIsEnabled().performClick()
        assertAsked("logins true", "pick")
    }

    @Test
    fun nothingBeginsWhileItIsCountedOrWhileTheLastPressRuns() {
        page()
        show(ready.copy(stateId = Sdk.SidecarTakeoutStateCounting))
        has(words(R.string.takeout_measuring))
        button(words(R.string.takeout_begin)).assertIsNotEnabled()
        show(ready, TakeoutPress(busy = true))
        // a save makes nothing look unavailable: the switch stays as it is and takes no press
        button(words(R.string.takeout_begin)).assertIsNotEnabled()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        assertAsked()
    }

    @Test
    fun aRefusalSaysWhyAndLeavesTheButton() {
        page()
        show(ready, TakeoutPress(refused = true))
        has(words(R.string.takeout_error_unlock))
        show(ready.copy(place = "content://x", freeByteCount = GB, hasRoom = false, needByteCount = 3 * GB))
        hasNot(words(R.string.takeout_error_unlock))
        button(words(R.string.takeout_begin)).assertIsEnabled()
        show(ready.copy(errorId = "made_up"))
        has(words(R.string.takeout_error_failed))
    }

    /** What couldn't be counted is counted again, and no copy begins of what the page doesn't say. */
    @Test
    fun whatWasNotCountedIsCountedAgain() {
        page()
        show(ready.copy(stateId = Sdk.SidecarTakeoutStateIdle, parts = emptyList(), errorId = Sdk.SidecarTakeoutErrorNetwork))
        has(words(R.string.takeout_error_network))
        button(words(R.string.takeout_begin)).assertIsNotEnabled()
        button(words(R.string.try_again)).performClick()
        assertAsked("count")
    }

    /** It begins by itself once what is needed is known: there is nothing to press again. */
    @Test
    fun oneThatWillBeginIsGettingReady() {
        page()
        show(ready.copy(willBegin = true))
        compose.onNode(isToggleable()).assertIsNotEnabled()
        compose.onAllNodes(hasText(words(R.string.takeout_begin)) and hasClickAction() and isEnabled()).assertCountEquals(0)
    }

    /** A phone without a screen lock asks for a typed word, and has no logins to offer. */
    @Test
    fun withoutALockTheWordIsTypedFirst() {
        page()
        show(ready.copy(canLogins = false, asksWord = "takeout"))
        compose.onNode(isToggleable()).assertDoesNotExist()
        has(words(R.string.takeout_type_word_phone, "takeout"))
        val begin = button(words(R.string.takeout_begin))
        begin.assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("takeout")
        begin.assertIsEnabled().performClick()
        show(ready.copy(stateId = Sdk.SidecarTakeoutStateStopped, canGoOn = true, asksWord = "takeout"))
        button(words(R.string.takeout_go_on)).performClick()
        assertAsked("pick takeout", "go on takeout")
    }

    @Test
    fun aCopyThatRunsCanBeStopped() {
        page()
        show(
            ready.copy(
                stateId = Sdk.SidecarTakeoutStateRunning, runningPartId = Sdk.SidecarTakeoutPartFiles, doneByteCount = GB, totalByteCount = 3 * GB, canCancel = true,
            ),
        )
        has(words(R.string.takeout_running, words(R.string.takeout_part_files)))
        noButton(words(R.string.takeout_begin))
        button(words(R.string.cancel)).performClick()
        assertAsked("cancel")
    }

    /** The folder is asked for again only where the copy can't go on without. */
    @Test
    fun aStoppedCopyGoesOn() {
        page()
        val stopped = ready.copy(stateId = Sdk.SidecarTakeoutStateStopped, canGoOn = true)
        val choose = words(R.string.storage_export_choose)
        show(stopped)
        noButton(choose)
        button(words(R.string.takeout_go_on)).performClick()
        button(words(R.string.takeout_start_over)).performClick()
        show(stopped, TakeoutPress(placeGone = true))
        has(words(R.string.takeout_error_folder_gone))
        button(choose).performClick()
        show(stopped.copy(errorId = Sdk.SidecarTakeoutErrorFolderOther))
        button(choose).assertIsEnabled()
        // one that can't go on can only be begun anew
        show(stopped.copy(canGoOn = false))
        noButton(words(R.string.takeout_go_on))
        button(words(R.string.takeout_start_over)).performClick()
        assertAsked("go on", "start over", "pick again", "start over")
    }

    @Test
    fun aCopyThatIsDoneSaysWhatItCouldNotRead() {
        page()
        val done = ready.copy(stateId = Sdk.SidecarTakeoutStateDone, done = TakeoutDone("USB drive", 3 * GB, unreadCount = 2))
        show(done)
        noButton(words(R.string.takeout_open_folder))
        show(done, TakeoutPress(place = "content://x"))
        button(words(R.string.takeout_open_folder)).assertIsEnabled()
        has(words(R.string.takeout_done))
        has("USB drive")
        has(application.resources.getQuantityString(R.plurals.takeout_left_unread, 2, 2))
        button(words(R.string.done)).performClick()
        assertAsked("close")
    }

    private val lacking = listOf(TakeoutMissing(Sdk.SidecarTakeoutPartMail)) +
        List(6) { TakeoutMissing(Sdk.SidecarTakeoutPartFiles, "Folder $it", count = 3, byteCount = GB) }

    /** What can't be read is said before the button, and never folded away as a whole. */
    @Test
    fun whatACopyMadeNowGoesWithoutStandsBeforeTheButton() {
        page()
        hasNot(words(R.string.takeout_missing_now))
        show(ready.copy(missing = lacking, missingCount = 7))
        has(words(R.string.takeout_missing_now))
        has(words(R.string.takeout_part_mail))
        has("Folder 0")
        has(application.resources.getQuantityString(R.plurals.takeout_missing_count, 3, 3))
        hasNot("Folder 5")
        compose.onAllNodes(hasText(words(R.string.bot_run_show_more)) and hasClickAction())[0].performClick()
        has("Folder 5")
        hasNot("index.csv")
        button(words(R.string.takeout_begin)).assertIsEnabled()
    }

    /** A copy that isn't whole is never called ready, on its page or in the row that leads there. */
    @Test
    fun aCopyThatIsNotWholeIsNeverCalledReady() {
        val done = ready.copy(stateId = Sdk.SidecarTakeoutStateDone, done = TakeoutDone("USB drive", 3 * GB), missing = lacking, missingCount = 40)
        var row by mutableStateOf(false)
        compose.setContent {
            URNetworkTheme { if (row) KitNote(takeoutLine(ui)) else TakeoutFrame(ui, SidecarHostState.Online, press, actions, onBack = {}) }
        }
        show(done, TakeoutPress(place = "content://x"))
        has(words(R.string.takeout_missing_done))
        hasNot(words(R.string.takeout_done))
        has("Folder 0")
        // those that have no row are in the copy's own list
        has(application.resources.getQuantityString(R.plurals.takeout_missing_more, 35, 35))
        button(words(R.string.bot_run_show_more)).performClick()
        has(application.resources.getQuantityString(R.plurals.takeout_missing_more, 33, 33))
        button(words(R.string.takeout_open_folder)).assertIsEnabled()
        compose.runOnIdle { row = true }
        compose.waitForIdle()
        hasNot(words(R.string.takeout_done))
        show(done.copy(missing = emptyList(), missingCount = 0))
        has(words(R.string.takeout_done))
    }

    /** From a Team the account's deletion takes the personal network: a copy made here would be the Team's. */
    @Test
    fun beforeADeletionOfAnotherNetworkItSaysWhereToMakeTheCopy() {
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalTakeout provides { say("open") }) { TakeoutBeforeDelete(enabled = true, otherNetwork = true) { say("closed") } }
            }
        }
        has(words(R.string.takeout_before_delete_personal))
        noButton(words(R.string.takeout_before_delete))
        assertAsked()
    }

    /** Before a deletion it opens the page, and the question is gone. Without a Sidecar there is nothing to take out. */
    @Test
    fun beforeADeletionItLeadsToThePage() {
        var hasSidecar by mutableStateOf(true)
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalTakeout provides if (hasSidecar) ({ say("open") }) else null) { TakeoutBeforeDelete(enabled = true) { say("closed") } }
            }
        }
        button(words(R.string.takeout_before_delete)).performClick()
        assertAsked("closed", "open")
        compose.runOnIdle { hasSidecar = false }
        compose.waitForIdle()
        noButton(words(R.string.takeout_before_delete))
    }
}
