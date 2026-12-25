package com.bringyour.network.ui.account.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSignInAct
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** What the page of a device that waits says and asks. When each state stands is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class WaitingTest : ScreenshotTest() {

    private var entered = 0
    private var looked = 0
    private var left = 0
    private var ui: WaitingUi? by mutableStateOf(null)
    private var host: SidecarHostState by mutableStateOf(SidecarHostState.Waiting("device"))
    private val code = TypedCode()

    private val actions = object : WaitingActions {
        override fun enterCode() { entered += 1 }
        override fun lookAgain() { looked += 1 }
    }

    private fun show() = compose.setContent { URNetworkTheme { WaitingFrame(ui, host, code, actions, onBack = { left += 1 }) } }

    private fun set(next: WaitingUi) = compose.runOnIdle { ui = next }

    private fun says(text: String) = compose.onNodeWithText(text, substring = true).assertExists()

    private fun saysNot(text: String) = compose.onNodeWithText(text, substring = true).assertDoesNotExist()

    // the host's own line leads here, so it doesn't stand here again
    @Test
    fun whoLetsTheDeviceInAndWhere() {
        show()
        saysNot("Continue")
        set(WAITS)
        says("Another of your devices must let this one in.")
        says("go to Settings, Other devices")
        says(NUMBER)
        says("ur approve device")
        saysNot("Use your recovery code")
        set(WAITS.copy(byId = Sdk.SidecarWaitingByAdmin))
        says("An admin must let this device in.")
        says("Compare this number with them:")
        saysNot("ur approve device")
        set(WAITS.copy(safetyNumber = "", urCommand = "", offline = true))
        says("The number shows once you’re connected.")
        saysNot("Approve it only if")
        set(WAITS.copy(byId = Sdk.SidecarWaitingByNobody))
        says("Nobody can let this device in")
        saysNot(NUMBER)
    }

    // the wait is said before the person types anything
    @Test
    fun theCodeSaysWhatItDoesAndThenAsks() {
        ui = WAITS.copy(canEnterCode = true, codeWaitHours = 72)
        show()
        saysNot("Your recovery code lets this device in")
        compose.onNodeWithText("Use your recovery code").performClick()
        says("Your recovery code lets this device in after 72 hours. Until then your other devices can stop it.")
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.runOnIdle { code.text = "abandon ability" }
        compose.onNodeWithText("Continue").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, entered) }
        set(WAITS.copy(canEnterCode = true, codeWaitHours = 72, errorId = Sdk.SidecarWaitingErrorWords, wordPosition = 2))
        says("Word 2 isn’t on the list.")
        set(WAITS.copy(canEnterCode = true, codeWaitHours = 72, offline = true))
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        assertFalse(code.toString().contains("abandon"))
    }

    // with nothing else to let it in the field is open at once
    @Test
    fun whereOnlyTheCodeHelpsNothingElseIsSaid() {
        ui = WAITS.copy(byId = Sdk.SidecarWaitingByCode, canEnterCode = true)
        show()
        says("Your recovery code lets this device in.")
        says("Continue")
        saysNot(NUMBER)
        saysNot("Use your recovery code")
    }

    @Test
    fun aCodeThatWasTakenSaysWhereItStands() {
        ui = WAITS
        show()
        for ((id, line) in listOf(
            Sdk.SidecarWaitingCodeCounts to "The app can stay closed. Then enter your 12 words once more.",
            Sdk.SidecarWaitingCodeCountsByHolder to "Open it by Dec 30. Then enter your 12 words once more.",
            Sdk.SidecarWaitingCodeExpired to "Your network shows no answer to this request, and its seven days are over.",
            Sdk.SidecarWaitingCodeAdmin to "An admin must approve this device too.",
            Sdk.SidecarWaitingCodeSignature to "An admin or another Owner has to sign before this device gets in.",
            // somebody signed: the time is there again
            Sdk.SidecarWaitingCodeCounts to "The app can stay closed. Then enter your 12 words once more.",
            Sdk.SidecarWaitingCodeStopped to "Another device stopped this. This device is still waiting.",
            Sdk.SidecarWaitingCodeEnded to "This didn’t go through. Enter your recovery code again.",
            Sdk.SidecarWaitingCodeOtherNetwork to "don’t use Burner or Bot on this device.",
        )) {
            val again = id == Sdk.SidecarWaitingCodeStopped || id == Sdk.SidecarWaitingCodeEnded || id == Sdk.SidecarWaitingCodeExpired
            // Dec 26 and Dec 30, 2026, at noon UTC
            set(WAITS.copy(codeId = id, codeAtMillis = 1_798_286_400_000, codeUntilMillis = 1_798_632_000_000, canEnterCode = again))
            says(line)
            if (!again) saysNot("Continue")
        }
        set(WAITS.copy(stateId = Sdk.SidecarWaitingLetIn, codeId = Sdk.SidecarWaitingCodeAgain, canEnterCode = true))
        says("Enter your recovery code once more to finish.")
        says("Continue")
        saysNot("Setting it up")
    }

    // the network is asked once more, or the words start it all again
    @Test
    fun aRequestThatLooksUnansweredCanBeLookedAtAgain() {
        ui = WAITS.copy(codeId = Sdk.SidecarWaitingCodeExpired, canEnterCode = true, canLookAgain = true, codeWaitHours = 72)
        show()
        says("Look again, or enter your 12 words to ask anew. The three days start over.")
        says("Continue")
        compose.onNodeWithText("Look again").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, looked) }
        set(ui!!.copy(looking = true))
        compose.onNodeWithText("Look again").performClick()
        compose.runOnIdle { assertEquals(1, looked) }
        set(ui!!.copy(looking = false, errorId = Sdk.SidecarWaitingErrorUnread))
        says("Couldn't load. Check your connection and try again.")
        // a new request that was refused: its reason beside where the first one stands
        set(ui!!.copy(errorId = Sdk.SidecarWaitingErrorRefused))
        says("Your network shows no answer to this request")
        says("Your recovery code can’t let this device in right now.")
        saysNot("Couldn't load")
    }

    // the words can't help until the person signed in again
    @Test
    fun aRemovedDeviceAsksForANewSignIn() {
        host = SidecarHostState.Waiting(SidecarHostState.WAITING_REMOVED)
        ui = WAITS.copy(stateId = Sdk.SidecarWaitingRemoved, codeId = Sdk.SidecarWaitingCodeRemoved)
        show()
        says("This device was removed from your network. Sign in on it again, then enter your 12 words.")
        saysNot(NUMBER)
        saysNot("Continue")
        compose.onNodeWithText("Sign in").assertDoesNotExist()
        // the server said that the person can
        compose.runOnIdle { host = SidecarHostState.Waiting(SidecarHostState.WAITING_REMOVED, SidecarSignInAct.SIGN_IN_AGAIN) }
        compose.onNodeWithText("Sign in").assertExists()
    }

    // the page that led here shows what it has now
    @Test
    fun aDeviceThatIsInLeavesThePage() {
        ui = WAITS.copy(stateId = Sdk.SidecarWaitingLetIn)
        show()
        says("This device was let in. Setting it up…")
        compose.runOnIdle { assertEquals(0, left) }
        compose.runOnIdle { host = SidecarHostState.Online }
        compose.runOnIdle { assertEquals(1, left) }
    }

    private companion object {
        const val NUMBER = "12345 12345 12345 12345\n12345 12345 12345 12345\n12345 12345 12345 12345"
        val WAITS = WaitingUi(
            Sdk.SidecarWaitingToBeLetIn,
            byId = Sdk.SidecarWaitingByDevice,
            safetyNumber = NUMBER,
            urCommand = "ur approve device 0198c1d2-3e4f-7a5b-8c6d-7e8f90a1b2c3",
        )
    }
}
