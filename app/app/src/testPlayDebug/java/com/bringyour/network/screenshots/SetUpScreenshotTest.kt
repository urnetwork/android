package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.setup.SetUpActions
import com.bringyour.network.ui.account.setup.SetUpFrame
import com.bringyour.network.ui.account.setup.SetUpUi
import com.bringyour.network.ui.account.setup.SetUpWords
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
                Column { ShellWarningLine(Sdk.SidecarShellWarningOnlyDevice) {} }
            }
        }
        compose.captureWindow("shell-warning-compact")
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

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noCodeYet() = draw("set-up-later-compact", SetUpUi(Sdk.SidecarSetUpDone, codeId = Sdk.SidecarSetUpCodeNone))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherWasFirst() = draw("set-up-other-first-compact", SetUpUi(Sdk.SidecarSetUpOtherFirst, starterName = "Kitchen tablet"))

    private fun draw(name: String, ui: SetUpUi, screenLock: Boolean = true) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                SetUpFrame(ui, SidecarHostState.SetUp(asked = false), object : SetUpActions {}, onBack = {}, screenLock)
            }
        }
        compose.captureWindow(name)
    }
}
