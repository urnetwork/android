package com.bringyour.network.ui.account.setup

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.LeftStorage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.LocalSetUp
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** What the set-up page says and asks before it acts. When each state stands is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class SetUpTest : ScreenshotTest() {

    private val calls = mutableListOf<String>()
    private var left = 0
    private var stored: List<LeftStorage> by mutableStateOf(emptyList())
    private var restore: RestoreUi? by mutableStateOf(null)
    private lateinit var back: OnBackPressedDispatcher
    private var ui: SetUpUi? by mutableStateOf(null)
    private var screenLock by mutableStateOf(true)
    private var host: SidecarHostState by mutableStateOf(SidecarHostState.SetUp(asked = false))

    private val actions = object : SetUpActions {
        override fun setUp() { calls += "set up" }
        override fun wroteDown() { calls += "wrote down" }
        override fun later() { calls += "later" }
        override fun notConfirmed() { calls += "not confirmed" }
        override fun createCode() { calls += "create" }
        override fun deleteLeft(key: String) { calls += "delete $key" }
    }

    private fun show() = compose.setContent {
        back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        URNetworkTheme { SetUpFrame(ui, host, actions, onBack = { left += 1 }, screenLock, stored, restore, onRestore = { calls += "restore" }) }
    }

    private fun set(next: SetUpUi) = compose.runOnIdle { ui = next }

    // a press right after the buttons changed counts for nothing
    private fun settle() = compose.mainClock.advanceTimeBy(1_100)

    private fun called() = compose.runOnIdle { calls.joinToString().also { calls.clear() } }

    // storage an earlier sign-out left stands under the first set-up, and is deleted only after a yes to that
    @Test
    fun storageThatWasLeftIsDeletedAfterAsking() {
        ui = SetUpUi(Sdk.SidecarSetUpIntro)
        show()
        compose.onNodeWithText("On this device").assertDoesNotExist()
        compose.runOnIdle { stored = listOf(LeftStorage("a", leftAtMillis = 1_735_819_200_000L, errorId = Sdk.SidecarSignOutFailed)) }
        compose.onNodeWithText("Storage from an earlier sign-in").assertExists()
        compose.onNodeWithText("That change didn’t go through.", substring = true).assertExists()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete this storage for good?").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("", called())
        compose.onNodeWithText("Delete").performClick()
        compose.onAllNodesWithText("Delete").onLast().performClick()
        assertEquals("delete a", called())
        compose.onNodeWithText("Delete this storage for good?").assertDoesNotExist()
        // once this phone is set up its rows stand on Storage
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn))
        compose.onNodeWithText("Storage from an earlier sign-in").assertDoesNotExist()
    }

    // the old device's own says what it is, and the question what goes and that no code brings it back
    @Test
    fun theOldDevicesStorageIsSaidToBeThat() {
        ui = SetUpUi(Sdk.SidecarSetUpIntro)
        val old = LeftStorage("a", 1_735_819_200_000L, Sdk.SidecarKeptStorageStartOver, canUse = true)
        stored = listOf(old)
        show()
        compose.onNodeWithText("Storage of the old device").assertExists()
        compose.onNodeWithText("so it started a new one.", substring = true).assertExists()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("It holds what this device stored before it started over", substring = true).assertExists()
        compose.onNodeWithText("your recovery code can’t bring it back.", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        // nothing opens it any more
        compose.runOnIdle { stored = listOf(old.copy(canUse = false)) }
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("It holds what this device stored before it started over", substring = true).assertExists()
        compose.onNodeWithText("your recovery code can’t bring it back.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        // where it can't be deleted yet, nothing says that it can
        compose.runOnIdle { stored = listOf(old.copy(canDelete = false)) }
        compose.onNodeWithText("Storage of the old device").assertExists()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("so it started a new one.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Only the person who left it here", substring = true).assertDoesNotExist()
    }

    // another person's is there to see, with its size and when it was used, and theirs alone to delete
    @Test
    fun anotherPersonsStorageHasNoDelete() {
        ui = SetUpUi(Sdk.SidecarSetUpIntro)
        val theirs = LeftStorage("a", reasonId = Sdk.SidecarKeptStorageLeftSignedIn, lastUsedAtMillis = 1_735_819_200_000L, canDelete = false)
        stored = listOf(theirs)
        show()
        compose.onNodeWithText("Storage from an earlier sign-in").assertExists()
        compose.onNodeWithText("Last used", substring = true).assertExists()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Only the person who left it here can open or delete it", substring = true).assertExists()
        compose.onNodeWithText("yours included.", substring = true).assertExists()
        // one that couldn't be read: that it is here is all there is to say
        compose.runOnIdle { stored = listOf(theirs.copy(lastUsedAtMillis = 0)) }
        compose.onNodeWithText("Storage from an earlier sign-in").assertExists()
        compose.onNodeWithText("Last used", substring = true).assertDoesNotExist()
    }

    // the line of the state that leads here doesn't lead here again
    @Test
    fun theHostsOwnStateIsNoDeadEnd() {
        show()
        compose.onNodeWithText("Set up").assertDoesNotExist()
        set(SetUpUi(Sdk.SidecarSetUpIntro))
        compose.onNodeWithText("URnetwork can’t read them or restore them.", substring = true).assertExists()
        compose.onNodeWithText("Set up").performClick()
        assertEquals("set up", called())
        set(SetUpUi(Sdk.SidecarSetUpReading, offline = true))
        compose.onNodeWithText("No connection. Setup continues as soon as you’re back online.").assertExists()
        set(SetUpUi(Sdk.SidecarSetUpOwnerFirst))
        compose.onNodeWithText("An Owner must set up Burner and Bot first.").assertExists()
        compose.onNodeWithText("Set up").assertDoesNotExist()
    }

    @Test
    fun theWordsStandInTheirOrderAndNothingActsOffline() {
        ui = SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS))
        show()
        for ((index, word) in WORDS.withIndex()) {
            compose.onNode(hasText("${index + 1}") and hasText(word)).assertExists()
        }
        compose.onNodeWithText("With the words alone it takes three days.", substring = true).assertExists()
        compose.onNodeWithText("I wrote them down").performClick()
        assertEquals("", called())
        settle()
        compose.onNodeWithText("I wrote them down").performClick()
        assertEquals("wrote down", called())
        set(SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), offline = true))
        compose.onNodeWithText("I wrote them down").assertIsNotEnabled()
        set(SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), errorId = Sdk.SidecarSetUpErrorPresence))
        compose.onNodeWithText("We couldn’t confirm it’s you. Try again.").assertExists()
        compose.onNodeWithText("I wrote them down").assertIsEnabled()
        assertFalse(ui.toString().contains(WORDS.first()))
    }

    // the words stay on the page while it asks
    @Test
    fun laterSaysFirstWhatItCosts() {
        ui = SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS))
        show()
        settle()
        compose.onNodeWithText("Later").performClick()
        compose.onNodeWithText("If you lose access on all your devices, nothing can be brought back without these words.").assertExists()
        compose.onNodeWithText(WORDS.last(), substring = true).assertExists()
        compose.onNodeWithText("I wrote them down").assertDoesNotExist()
        // the second tap of a double one
        compose.onNodeWithText("Continue without them").performClick()
        assertEquals("", called())
        settle()
        compose.onNodeWithText("Back").performClick()
        settle()
        compose.onNodeWithText("Later").performClick()
        settle()
        compose.onNodeWithText("Continue without them").performClick()
        assertEquals("later", called())
    }

    @Test
    fun aCodeThatCountsSaysWhenItWasMade() {
        ui = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeMadeMs = 1_772_444_460_000, codeOnly = true, canCreateCode = true)
        show()
        compose.onNodeWithText("Created ", substring = true).assertExists()
        // where that isn't known nothing is said, and least of all 1970
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeOnly = true, canCreateCode = true))
        compose.onNodeWithText("Created ", substring = true).assertDoesNotExist()
    }

    // nothing brings a store of the device's own back, so the page says so and offers no words
    @Test
    fun theFreePlanSaysWhatIsLostAndOffersNoCode() {
        ui = SetUpUi(Sdk.SidecarSetUpIntro, ownStore = true)
        show()
        compose.onNodeWithText("If you lose this device or delete the app, they’re lost.", substring = true).assertExists()
        compose.onNodeWithText("Set up").performClick()
        assertEquals("set up", called())
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeNone, ownStore = true))
        compose.onNodeWithText("If you lose this device or delete the app, its mail and sessions are lost.").assertExists()
        compose.onNodeWithText("Create a recovery code").assertDoesNotExist()
        // the page that makes one later says what it is good for
        set(SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), codeOnly = true, ownStore = true))
        compose.onNodeWithText("They can’t bring them back if you lose the device.", substring = true).assertExists()
        compose.onNodeWithText("With the words alone it takes three days.", substring = true).assertDoesNotExist()
    }

    @Test
    fun aDeviceWithoutAScreenLockIsTold() {
        ui = SetUpUi(Sdk.SidecarSetUpIntro)
        show()
        val line = "This device has no screen lock, so anyone who holds it can open Burner and Bot."
        compose.onNodeWithText(line).assertDoesNotExist()
        compose.runOnIdle { screenLock = false }
        compose.onNodeWithText(line).assertExists()
    }

    // the words go with the page, so both ways out of it ask, and "Leave" acts on nothing
    @Test
    fun leavingACodesPageAsksFirst() {
        ui = SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), codeOnly = true, offline = true)
        show()
        compose.onNodeWithText("Recovery code").assertExists()
        settle()
        compose.onNodeWithText("Later").performClick()
        compose.onNodeWithText("Leave without turning this code on?").assertExists()
        compose.onNodeWithText("Your old code stays active.").assertDoesNotExist()
        settle()
        compose.onNodeWithText("Stay").performClick()
        compose.onNodeWithText("Leave without turning this code on?").assertDoesNotExist()
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("These words won’t work.").assertExists()
        compose.runOnIdle { assertEquals(0, left) }
        settle()
        compose.onNodeWithText("Leave").performClick()
        assertEquals("", called())
        compose.runOnIdle { assertEquals(1, left) }
    }

    // the code that counts goes on counting, and the page says so at each step
    @Test
    fun aNewCodeLeavesTheOldOneUntilItCounts() {
        ui = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeOnly = true, canCreateCode = true)
        show()
        compose.onNodeWithText("Your recovery code is active.").assertExists()
        compose.onNodeWithText("Create a new code").performClick()
        assertEquals("create", called())
        set(SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), codeOnly = true, replaces = true))
        compose.onNodeWithText("Your old code works until this one is active.").assertExists()
        settle()
        compose.onNodeWithText("Later").performClick()
        compose.onNodeWithText("Your old code stays active.").assertExists()
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeApproval, codeOnly = true, replaces = true))
        compose.onNodeWithText("Your old code works until this one is active.").assertExists()
        compose.onNodeWithText("Create a new code").assertDoesNotExist()
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOff, codeOnly = true, replaces = true, canCreateCode = true))
        compose.onNodeWithText("Your old code stays active.").assertExists()
        compose.onNodeWithText("Create a new code").assertExists()
    }

    // the page says that a code is active only where the sdk does
    @Test
    fun theEndSaysWhatCountsAndOffersACodeWhereNoneDoes() {
        ui = SetUpUi(Sdk.SidecarSetUpWorking)
        show()
        compose.onNodeWithText("Done").assertDoesNotExist()
        for ((code, line, offer) in listOf(
            Triple(Sdk.SidecarSetUpCodeOn, "Your recovery code is active.", ""),
            Triple(Sdk.SidecarSetUpCodeOff, "This code isn’t active. Create a new one.", "Create a new code"),
            Triple(Sdk.SidecarSetUpCodeNone, "If you lose this device, you can’t use Burner and Bot on this account again. Create a recovery code.", "Create a recovery code"),
            Triple(Sdk.SidecarSetUpCodeApproval, "An Owner or admin must approve your code first. Until then it isn’t active.", ""),
            Triple(Sdk.SidecarSetUpCodeApproval, "An Owner or admin must approve your code first. Until then it isn’t active.", "Create a new code"),
        )) {
            set(SetUpUi(Sdk.SidecarSetUpDone, codeId = code, canCreateCode = offer.isNotEmpty()))
            compose.onNodeWithText(line).assertExists()
            for (button in listOf("Create a recovery code", "Create a new code")) {
                compose.onAllNodes(hasText(button) and hasClickAction()).assertCountEquals(if (button == offer) 1 else 0)
            }
        }
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeUnknown, words = SetUpWords(WORDS)))
        compose.onNodeWithText("Keep these words until this page says so.", substring = true).assertExists()
        compose.onNodeWithText(WORDS.last(), substring = true).assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(1, left) }
    }

    // a new one ends the one that waits, which is said before the press
    @Test
    fun aCodeThatWaitsSaysWhatANewOneDoesToIt() {
        ui = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeApproval, codeOnly = true, canCreateCode = true)
        show()
        compose.onNodeWithText("Your old code works until this one is active.").assertDoesNotExist()
        compose.onNodeWithText("If you create a new code, the one that waits never becomes active.").assertExists()
        compose.onNodeWithText("Create a new code").performClick()
        assertEquals("create", called())
        for (code in listOf(Sdk.SidecarSetUpCodeOn, Sdk.SidecarSetUpCodeOff, Sdk.SidecarSetUpCodeNone)) {
            set(SetUpUi(Sdk.SidecarSetUpDone, codeId = code, codeOnly = true, canCreateCode = true))
            compose.onNodeWithText("If you create a new code, the one that waits never becomes active.").assertDoesNotExist()
        }
    }

    // opened from a restore's last step the code that counts is not the news
    @Test
    fun aRestoreThatNeedsANewCodeSaysSoUntilItIsMade() {
        restore = RestoreUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarStorageRestoreNewCode, begun = true)
        ui = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeOnly = true, canCreateCode = true)
        show()
        compose.onNodeWithText("one step is left", substring = true).assertExists()
        compose.onNodeWithText("Your recovery code is active.").assertDoesNotExist()
        compose.onNodeWithText("Create a new code").performClick()
        assertEquals("create", called())
        // the page's own code, which the core still has to take the last step with
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeOnly = true))
        compose.onNodeWithText("Your recovery code is active.").assertExists()
        compose.onNodeWithText("one step is left", substring = true).assertDoesNotExist()
    }

    @Test
    fun aDeviceThatWasFirstIsNamedOnceItIsKnown() {
        ui = SetUpUi(Sdk.SidecarSetUpOtherFirst)
        show()
        compose.onNodeWithText("Started by", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Not yours? Don’t approve anything, and change your password.").assertExists()
        set(SetUpUi(Sdk.SidecarSetUpOtherFirst, starterName = "Kitchen tablet"))
        compose.onNodeWithText("Started by", substring = true).assertExists()
    }

    // nothing is set up on a press alone, and two presses ask once
    @Test
    fun theDevicesLockIsAskedFirst() {
        val answers = mutableListOf<CompletableDeferred<Boolean>>()
        var setUpActs = false
        val confirmed = ConfirmedSetUp(actions, CoroutineScope(Dispatchers.Unconfined), { setUpActs }) {
            CompletableDeferred<Boolean>().also { answers += it }.await()
        }
        confirmed.wroteDown()
        confirmed.wroteDown()
        assertEquals(1, answers.size)
        assertEquals(emptyList<String>(), calls)
        answers.last().complete(false)
        assertEquals(listOf("not confirmed"), calls)
        confirmed.later()
        answers.last().complete(true)
        assertEquals(listOf("not confirmed", "later"), calls)
        confirmed.wroteDown()
        answers.last().complete(true)
        assertEquals(listOf("not confirmed", "later", "wrote down"), calls)
        assertEquals(3, answers.size)
        // "Set up" only shows the words, and acts itself on the free plan
        confirmed.setUp()
        assertEquals(3, answers.size)
        assertEquals("set up", calls.last())
        calls.clear()
        setUpActs = true
        confirmed.setUp()
        assertEquals(emptyList<String>(), calls)
        answers.last().complete(true)
        assertEquals(4, answers.size)
        assertEquals(listOf("set up"), calls)
    }

    /** An export can take the place of the set-up, and one that is being restored does: the set-up isn't offered beside it. */
    @Test
    fun anExportIsRestoredInstead() {
        val ready = RestoreUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarStorageRestoreReady, offered = true)
        ui = SetUpUi(Sdk.SidecarSetUpIntro, ownStore = true)
        show()
        compose.onNodeWithText("Restore from an export").assertDoesNotExist()
        compose.runOnIdle { restore = ready }
        compose.onNodeWithText("Set up").assertExists()
        compose.onNodeWithText("Restore from an export").performScrollTo().performClick()
        assertEquals("restore", called())
        compose.runOnIdle { restore = ready.copy(stateId = Sdk.SidecarStorageRestoreStopped, offered = false, begun = true) }
        compose.onNodeWithText("The restore from an export is waiting for you.").assertExists()
        compose.onNodeWithText("Set up").assertDoesNotExist()
        compose.onNodeWithText("Continue").performClick()
        assertEquals("restore", called())
        compose.runOnIdle { restore = ready.copy(stateId = Sdk.SidecarStorageRestoreWaiting, offered = false, begun = true) }
        compose.onNodeWithText("A restore from an export is under way.").assertExists()
        // the sdk offers one still while its files are copied
        compose.runOnIdle { restore = ready.copy(actId = Sdk.SidecarStorageRestoreActRestore, begun = true) }
        compose.onNodeWithText("Continue").assertExists()
        compose.onNodeWithText("Restore from an export").assertDoesNotExist()
    }

    /** Every page that waits for the first device leads to this one, and offers nothing while it is under way. */
    @Test
    fun aPageThatWaitsLeadsHere() {
        var opened = 0
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalSetUp provides { opened += 1 }) {
                    val read = pageReadOf(host)
                    val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                    KitColumn { read(read.shown, words, onRetry = {}) {} }
                }
            }
        }
        compose.onNodeWithText("Set up Burner and Bot").assertExists()
        compose.onNodeWithText("Set up").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
        compose.runOnIdle { host = SidecarHostState.SetUp(asked = true) }
        compose.onNodeWithText("Setting up this device…").assertExists()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    private companion object {
        val WORDS = "abandon ability able about above absent absorb abstract absurd abuse access accident".split(" ")
    }
}
