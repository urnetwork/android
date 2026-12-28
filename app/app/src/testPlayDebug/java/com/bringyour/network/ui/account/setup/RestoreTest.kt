package com.bringyour.network.ui.account.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.LocalRestoreExport
import com.bringyour.network.ui.kit.LocalWaiting
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitSaid
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** What "Restore from an export" says and asks. When each state stands is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class RestoreTest : ScreenshotTest() {

    private val calls = mutableListOf<String>()
    private var left = 0
    private var ui: RestoreUi? by mutableStateOf(null)
    private var wordsWrong by mutableStateOf(false)
    private var host: SidecarHostState by mutableStateOf(SidecarHostState.SetUp(asked = false))
    private val code = TypedCode()

    private val actions = object : RestoreActions {
        override fun restore() { calls += "restore" }
        override fun goOn() { calls += "go on" }
        override fun cancel() { calls += "cancel" }
        override fun giveUp() { calls += "give up" }
    }

    private fun show() = compose.setContent { URNetworkTheme { RestoreFrame(ui, host, code, wordsWrong, actions, onBack = { left += 1 }, onNewCode = { calls += "new code" }) } }

    private fun set(next: RestoreUi) = compose.runOnIdle { ui = next }

    // the list composes only what is in view
    private fun at(text: String) = kitSaid(text).let { matcher ->
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        compose.onNode(matcher)
    }

    private fun says(text: String) = at(text).assertExists()

    private fun saysNot(text: String) = compose.onNode(kitSaid(text)).assertDoesNotExist()

    private fun called() = compose.runOnIdle { calls.joinToString().also { calls.clear() } }

    // the date, the size and what it costs stand before the words, and nothing is restored before the person says that no other device is left
    @Test
    fun whatTheExportHoldsIsSaidFirst() {
        show()
        set(READY)
        says("Choose an export of your storage and enter your 12 words.")
        says("Choose the export’s folder")
        saysNot("I have no other device left")
        set(READY.copy(export = EXPORT))
        says("This export was made on December 20, 2026. Everything newer will be gone.")
        says("What was erased since then comes back.")
        says("It needs 2.1 GB. This device has 40 GB free.")
        says("Let in on")
        says("That doesn’t take three days.")
        says("Until then the VPN and your account work as always.")
        says("Mail that arrives until then may be lost.")
        compose.runOnIdle { code.text = "abandon ability" }
        at("Restore").let { compose.onNode(hasText("Restore") and hasClickAction()).assertIsNotEnabled() }
        at("I have no other device left").performClick()
        at("Choose the export’s folder")
        compose.onNode(hasText("Restore") and hasClickAction()).assertIsEnabled().performClick()
        assertEquals("restore", called())
        compose.runOnIdle { wordsWrong = true }
        says("These aren’t 12 valid words.")
    }

    /** Said before the switch that no other device is left, and only where one of them has a person's app on it. */
    @Test
    fun theAppsThatAreSignedOutTooAreSaid() {
        show()
        set(READY.copy(export = EXPORT))
        saysNot("Their apps are also signed out of URnetwork.")
        set(READY.copy(export = EXPORT.copy(signOutHintId = Sdk.SidecarSignOutHintEnds)))
        says("Their apps are also signed out of URnetwork.")
    }

    @Test
    fun anExportThatCantBeRestoredHereAsksForNoWords() {
        show()
        for ((export, line) in listOf(
            EXPORT.copy(hasRoom = false) to "This device has no room for this export.",
            EXPORT.copy(hasCode = false) to "This export was made before you had 12 words",
            EXPORT.copy(memberCount = 2) to "This export has other members.",
        )) {
            set(READY.copy(export = export))
            says(line)
            says("Choose the export’s folder")
            saysNot("Recovery code")
            saysNot("I have no other device left")
        }
        // a disk that doesn't say how much is free
        set(READY.copy(export = EXPORT.copy(freeByteCount = -1)))
        saysNot("This device has")
    }

    @Test
    fun whatRunsSaysHowFarItIsAndCanBeEnded() {
        show()
        set(READY.copy(actId = Sdk.SidecarStorageRestoreActCheck, canCancel = true))
        says("Checking the export")
        saysNot("Keep the app open")
        set(READY.copy(actId = Sdk.SidecarStorageRestoreActRestore, canCancel = true, doneByteCount = 420, totalByteCount = 1000))
        says("42%")
        says("Restoring your storage")
        says("Keep the app open until it’s done.")
        at("Cancel").performClick()
        assertEquals("cancel", called())
        set(STOPPED.copy(actId = Sdk.SidecarStorageRestoreActGiveUp, canGiveUp = false))
        says("Removing what was restored")
        saysNot("Cancel")
    }

    // the folder of a check that was cancelled isn't looked at again by itself, and a restore keeps the one it goes on with
    @Test
    fun onlyACancelledCheckLetsGoOfItsFolder() {
        assertTrue(READY.copy(actId = Sdk.SidecarStorageRestoreActCheck, canCancel = true).cancelDropsFolder)
        assertFalse(READY.copy(actId = Sdk.SidecarStorageRestoreActRestore, canCancel = true).cancelDropsFolder)
        assertFalse(READY.cancelDropsFolder)
    }

    // it asks once more, with the size
    @Test
    fun aRestoreThatStoppedGoesOnOrIsGivenUp() {
        show()
        set(STOPPED)
        says("The restore stopped. Choose the same export and it goes on.")
        says("It was from the export made on December 20, 2026.")
        at("Give up this restore").performClick()
        compose.onNodeWithText("This removes the 700 MB it has written to this device.", substring = true).assertExists()
        assertEquals("", called())
        compose.onNodeWithText("Remove").performClick()
        assertEquals("give up", called())
        set(STOPPED.copy(errorId = Sdk.SidecarStorageRestoreErrorOtherExport, export = EXPORT))
        says("A restore of another export, or with other words, stopped on this device.")
    }

    @Test
    fun theWordsGoOnWithIt() {
        show()
        for ((stateId, line) in listOf(
            Sdk.SidecarStorageRestoreUnfiled to "Enter your 12 words once more to start the three days.",
            Sdk.SidecarStorageRestoreLapsed to "This request ran out.",
            Sdk.SidecarStorageRestoreAdmitted to "This device is let in.",
        )) {
            compose.runOnIdle { code.text = "abandon ability" }
            set(READY.copy(stateId = stateId, offered = false, begun = true))
            says(line)
            at("Continue").performClick()
            assertEquals("go on", called())
            saysNot("Choose the export’s folder")
        }
    }

    // the old words open nothing any more, so none are asked for
    @Test
    fun theLastStepIsANewCode() {
        val last = READY.copy(stateId = Sdk.SidecarStorageRestoreNewCode, offered = false, begun = true)
        assertTrue(last.needsPerson)
        show()
        set(last)
        says("Your storage is back, and one step is left.")
        saysNot("Continue")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNode(hasText("Create a new code") and hasClickAction()).performClick()
        assertEquals("new code", called())
        compose.runOnIdle { assertEquals(0, left) }
    }

    // when to come back, what works until then and what doesn't
    @Test
    fun theWaitSaysWhatWorksMeanwhile() {
        show()
        set(WAITING)
        says("Your storage is restored and waiting")
        says("Open the app between")
        says("Burner, Bot and Storage open once you’ve entered your 12 words again.")
        says("Mail that arrives until then may be lost.")
        saysNot("Continue")
        saysNot("Recovery code")
        compose.runOnIdle { host = SidecarHostState.Online }
        compose.runOnIdle { assertEquals(1, left) }
    }

    @Test
    fun aDeviceWithStorageIsLeftAlone() {
        show()
        set(READY.copy(stateId = Sdk.SidecarStorageRestoreNone, offered = false))
        says("This device already holds storage")
        saysNot("Choose the export’s folder")
    }

    // the last step was done, and the host says a moment later that the storage runs
    @Test
    fun theEndOfARestoreIsNoStorageInUse() {
        host = SidecarHostState.Waiting(SidecarHostState.WAITING_RESTORE_WORDS)
        show()
        set(READY.copy(stateId = Sdk.SidecarStorageRestoreNone, offered = false))
        saysNot("This device already holds storage")
        compose.runOnIdle { host = SidecarHostState.Online }
        compose.runOnIdle { assertEquals(1, left) }
    }

    @Test
    fun eachErrorHasItsLine() {
        assertNull(restoreError(""))
        val lines = listOf(
            Sdk.SidecarStorageRestoreErrorWordsOther, Sdk.SidecarStorageRestoreErrorWordsReplaced, Sdk.SidecarStorageRestoreErrorNoWords,
            Sdk.SidecarStorageRestoreErrorMembers, Sdk.SidecarStorageRestoreErrorIndexer, Sdk.SidecarStorageRestoreErrorKnown,
            Sdk.SidecarStorageRestoreErrorInUse, Sdk.SidecarStorageRestoreErrorOtherExport, Sdk.SidecarStorageRestoreErrorFiles,
            Sdk.SidecarStorageRestoreErrorElsewhere, Sdk.SidecarStorageRestoreErrorSignedIn,
            Sdk.SidecarStorageRestoreErrorFolder, Sdk.SidecarStorageRestoreErrorNoRoom, Sdk.SidecarStorageRestoreErrorRetry,
        ).map { checkNotNull(restoreError(it)) }
        assertEquals(lines.size, lines.toSet().size)
        assertNotNull(restoreError("one the app does not know"))
    }

    // every page that waits for a restore leads to this one, and not to the page of a device that waits to be let in
    @Test
    fun aPageThatWaitsForItLeadsHere() {
        val opened = mutableListOf<String>()
        host = SidecarHostState.Waiting(SidecarHostState.WAITING_RESTORE)
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalRestoreExport provides { opened += "restore" }, LocalWaiting provides { opened += "waiting" }) {
                    val read = pageReadOf(host)
                    val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                    KitColumn { read(read.shown, words, onRetry = {}) {} }
                }
            }
        }
        compose.onNodeWithText("A restore from an export is under way.").assertExists()
        compose.onNodeWithText("Continue").performClick()
        compose.runOnIdle { host = SidecarHostState.Waiting(SidecarHostState.WAITING_RESTORE_WORDS) }
        compose.onNodeWithText("The restore from an export is waiting for you.").assertExists()
        compose.onNodeWithText("Continue").performClick()
        compose.runOnIdle { host = SidecarHostState.Waiting("device") }
        compose.onNodeWithText("Continue").performClick()
        compose.runOnIdle { assertEquals(listOf("restore", "restore", "waiting"), opened) }
    }

    private companion object {
        // at noon UTC
        const val DEC_20 = 1_797_768_000_000
        const val DEC_27 = 1_798_372_800_000
        const val DEC_31 = 1_798_718_400_000

        val READY = RestoreUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarStorageRestoreReady, offered = true)
        val STOPPED = READY.copy(
            stateId = Sdk.SidecarStorageRestoreStopped, offered = false, begun = true, stoppedExportMillis = DEC_20, stoppedByteCount = 700_000_000, canGiveUp = true,
        )
        val WAITING = READY.copy(
            stateId = Sdk.SidecarStorageRestoreWaiting, offered = false, begun = true, admitsAtMillis = DEC_27, lapsesAtMillis = DEC_31,
        )
        val EXPORT = RestoreExport(
            timeMillis = DEC_20, byteCount = 2_000_000_000, needByteCount = 2_100_000_000, freeByteCount = 40_000_000_000, hasRoom = true, hasCode = true,
            memberCount = 1, devices = listOf(RestoreDevice("0198c1d2-3e4f-7a5b-8c6d-7e8f90a1b2c3", DEC_20)), admitsAtMillis = DEC_27, lapsesAtMillis = DEC_31,
        )
    }
}
