package com.bringyour.network.ui.account.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.LocalSetUp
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
    private var ui: SetUpUi? by mutableStateOf(null)
    private var screenLock by mutableStateOf(true)
    private var host: SidecarHostState by mutableStateOf(SidecarHostState.SetUp(asked = false))

    private val actions = object : SetUpActions {
        override fun setUp() { calls += "set up" }
        override fun wroteDown() { calls += "wrote down" }
        override fun later() { calls += "later" }
        override fun notConfirmed() { calls += "not confirmed" }
        override fun createCode() { calls += "create" }
    }

    private fun show() = compose.setContent {
        URNetworkTheme { SetUpFrame(ui, host, actions, onBack = { left += 1 }, screenLock) }
    }

    private fun set(next: SetUpUi) = compose.runOnIdle { ui = next }

    private fun called() = compose.runOnIdle { calls.joinToString().also { calls.clear() } }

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
        compose.onNodeWithText("I wrote it down").performClick()
        compose.onNodeWithText("Later").performClick()
        assertEquals("wrote down, later", called())
        set(SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), offline = true))
        compose.onNodeWithText("I wrote it down").assertIsNotEnabled()
        set(SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), errorId = Sdk.SidecarSetUpErrorPresence))
        compose.onNodeWithText("We couldn’t confirm it’s you. Try again.").assertExists()
        compose.onNodeWithText("I wrote it down").assertIsEnabled()
        assertFalse(ui.toString().contains(WORDS.first()))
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

    // with nothing to go on with, "Later" is the way out
    @Test
    fun laterLeavesAPageThatOnlyMakesACode() {
        ui = SetUpUi(Sdk.SidecarSetUpWords, words = SetUpWords(WORDS), codeOnly = true, offline = true)
        show()
        compose.onNodeWithText("Create a recovery code").assertExists()
        compose.onNodeWithText("Later").performClick()
        assertEquals("", called())
        compose.runOnIdle { assertEquals(1, left) }
    }

    // the page says that a code is active only where the sdk does
    @Test
    fun theEndSaysWhatCountsAndOffersACodeWhereNoneDoes() {
        ui = SetUpUi(Sdk.SidecarSetUpWorking)
        show()
        compose.onNodeWithText("Done").assertDoesNotExist()
        for ((code, line, offers) in listOf(
            Triple(Sdk.SidecarSetUpCodeOn, "Your recovery code is active.", false),
            Triple(Sdk.SidecarSetUpCodeOff, "This code isn’t active. Create a new one.", true),
            Triple(Sdk.SidecarSetUpCodeNone, "If you lose this device, you can’t use Burner and Bot on this account again. Create a recovery code.", true),
            Triple(Sdk.SidecarSetUpCodeApproval, "Another admin must approve this code. Until then it isn’t active.", false),
        )) {
            set(SetUpUi(Sdk.SidecarSetUpDone, codeId = code))
            compose.onNodeWithText(line).assertExists()
            compose.onAllNodes(hasText("Create a recovery code") and hasClickAction()).assertCountEquals(if (offers) 1 else 0)
        }
        set(SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeUnknown, words = SetUpWords(WORDS)))
        compose.onNodeWithText("Keep these words until this page says so.", substring = true).assertExists()
        compose.onNodeWithText(WORDS.last(), substring = true).assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(1, left) }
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

    /** Every page that waits for the first device leads to this one, and offers nothing while it is under way. */
    @Test
    fun aPageThatWaitsLeadsHere() {
        var opened = 0
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalSetUp provides { opened += 1 }) {
                    val read = pageReadOf(host)
                    KitColumn { read(read.shown, pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read."), onRetry = {}) {} }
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
