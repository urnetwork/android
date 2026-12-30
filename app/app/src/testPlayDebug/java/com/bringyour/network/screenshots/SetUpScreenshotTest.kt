package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.setup.RestoreUi
import com.bringyour.network.ui.account.setup.SetUpActions
import com.bringyour.network.ui.account.setup.SetUpFrame
import com.bringyour.network.ui.account.setup.SetUpUi
import com.bringyour.network.ui.account.setup.SetUpWords
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.ShellWarningLine
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The first run of Burner, Bot and Storage (INTEGRATION.md START-1), drawn from fixed states. */
class SetUpScreenshotTest : ScreenshotTest() {

    private val words = SetUpUi(
        Sdk.SidecarSetUpWords,
        words = SetUpWords("abandon ability able about above absent absorb abstract absurd abuse access accident".split(" ")),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatIsSetUp() = draw("set-up-intro-compact", SetUpUi(Sdk.SidecarSetUpIntro))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theFreePlan() = draw("set-up-free-plan-compact", SetUpUi(Sdk.SidecarSetUpIntro, ownStore = true), screenLock = false)

    /** The line on top of Burner and Storage, over a page that has nothing. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theWarningOnTop() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BURNER_CONTAINER, TopLevelTabs.open) {
                Column { ShellWarningLine(Sdk.SidecarShellWarningOnlyDevice, onCreateCode = {}) }
            }
        }
        compose.captureWindow("shell-warning-compact")
    }

    /** The last device that can unlock the enclave with the storage. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theWarningOfAnEnclave() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                Column { ShellWarningLine(Sdk.SidecarShellWarningOnlyEnclave, onCreateCode = {}) }
            }
        }
        compose.captureWindow("shell-warning-enclave-compact")
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theWords() = draw("set-up-words-compact", words)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun theWordsInTheLargestText() = draw("set-up-words-large-font", words.copy(errorId = Sdk.SidecarSetUpErrorPresence))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theWordsOnAWideWindow() = draw("set-up-words-expanded", words)

    /** "Later" asks first, with the words still there. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun laterAsks() = draw("set-up-later-asks-compact", words, press = "Later")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aNewCode() = draw("recovery-code-new-compact", words.copy(codeOnly = true, replaces = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun leavingANewCode() = draw("recovery-code-leave-large-font", words.copy(codeOnly = true, replaces = true), press = "Later")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCodeThatCounts() =
        draw("recovery-code-active-compact", SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeMadeMs = 1_772_444_460_000, codeOnly = true, canCreateCode = true))

    /** Made just now, by somebody whose code an Owner or admin has to approve. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCodeThatNeedsApproval() = draw("recovery-code-waits-made-compact", waits.copy(canCreateCode = false))

    /** The same person's page when they come back while it waits. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCodeThatStillWaits() = draw("recovery-code-waits-compact", waits)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theFirstCodeStillWaits() = draw("recovery-code-waits-first-compact", waits.copy(replaces = false))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aCodeThatStillWaitsOnAWideWindow() = draw("recovery-code-waits-expanded", waits)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun aCodeThatStillWaitsInTheLargestText() = draw("recovery-code-waits-large-font", waits)

    private val waits = SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeApproval, codeOnly = true, replaces = true, canCreateCode = true)

    /** From a restore whose last step it is. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRestoreNeedsANewCode() = draw(
        "recovery-code-restore-compact",
        SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeOn, codeOnly = true, canCreateCode = true),
        restore = RestoreUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarStorageRestoreNewCode, begun = true),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noCodeYet() = draw("set-up-later-compact", SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeNone, canCreateCode = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherWasFirst() = draw("set-up-other-first-compact", SetUpUi(Sdk.SidecarSetUpOtherFirst, starterName = "Kitchen tablet"))

    private fun draw(name: String, ui: SetUpUi, screenLock: Boolean = true, press: String? = null, restore: RestoreUi? = null) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                SetUpFrame(ui, SidecarHostState.SetUp(asked = false), object : SetUpActions {}, onBack = {}, screenLock, restore = restore)
            }
        }
        if (press != null) {
            compose.mainClock.advanceTimeBy(1_100)
            compose.onNodeWithText(press).performScrollTo().performClick()
        }
        compose.captureWindow(name)
    }
}
