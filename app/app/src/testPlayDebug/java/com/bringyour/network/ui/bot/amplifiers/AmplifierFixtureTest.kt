package com.bringyour.network.ui.bot.amplifiers

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.R
import com.bringyour.network.ui.bot.models.ModelPickerProgram
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h800dp")
class AmplifierFixtureTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun parallelAttemptsRequireANamedConfirmationThatExpiresWithThePage() {
        val pick = ModelPickerProgram(
            "00000000-0000-4000-8000-000000000101", "00000000-0000-4000-8000-000000000102",
            "files", "small+mentor:large",
        )
        val setting = mutableStateOf(requireNotNull(ProgramAttempts.forOwner(true, "Report", "writer", pick, true, trusted = false, favorite = false)))
        var confirmed = 0
        compose.setContent { URNetworkTheme { ProgramAttemptSwitch(setting.value) { confirmed++ } } }
        val control = compose.onNodeWithContentDescription("Parallel attempts")
        control.assertIsOff().performClick()
        compose.onNodeWithText("Report · writer").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        control.assertIsOff().performClick()
        compose.runOnIdle {
            val changed = pick.copy(version = "00000000-0000-4000-8000-000000000103")
            setting.value = requireNotNull(ProgramAttempts.forOwner(true, "Report", "writer", changed, true, trusted = false, favorite = false))
        }
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, confirmed) }
        control.assertIsOff().performClick()
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(1, confirmed) }
        control.assertIsOff()
    }

    @Test
    fun anObsoletePairProvidesNoSwitchOrPickerAction() {
        compose.setContent {
            URNetworkTheme {
                ProgramModelControls("build", "small+review:large", R.string.amp_add) { error("Obsolete pair") }
            }
        }
        compose.onNodeWithText("Not allowed").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add a mentor").assertDoesNotExist()
        compose.onNodeWithText("Change").assertDoesNotExist()
    }

    @Test
    fun theFallbackStaysDistinctUntilThePersonChoosesAMentor() {
        var reviews = 0
        compose.setContent {
            URNetworkTheme {
                Column {
                    ProgramModelControls("build", "small+fallback:large", R.string.amp_add) { reviews++ }
                }
            }
        }
        compose.onNodeWithText("build · small").assertIsDisplayed()
        compose.onNodeWithText("Fallback model · large").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add a mentor").assertIsOff().performClick()
        compose.runOnIdle { assertEquals(1, reviews) }
        compose.onNodeWithContentDescription("Add a mentor").assertIsOff()
    }

    @Test
    fun failedResultOpensTheEvidenceAndRequestsAnotherModelOnlyOnTap() {
        val result = RunCheck("failed", "Two tests failed\nUnexpected output",
            (1..3).map { Attempt(it, "failed", 1_000_000) },
            listOf(LeftOpen("a".repeat(32), "work", "branch", "Review the diff")))
        var retries = 0
        compose.setContent { URNetworkTheme { RunCheckCard(result, { retries++ }) } }
        compose.onNodeWithText("Check failed · Two tests failed").performClick()
        compose.onNodeWithText("Two tests failed\nUnexpected output").assertIsDisplayed()
        compose.onNodeWithText("Attempt 3 · failed · \$0.001").assertIsDisplayed()
        compose.onNodeWithText("Review the diff").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, retries) }
        compose.onNodeWithText("Retry with another model").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun interruptedRunStaysUnchecked() {
        compose.setContent { URNetworkTheme { RunCheckCard(RunCheck("none", "no tests")) } }
        compose.onNodeWithText("Not checked · no tests").assertIsDisplayed()
        compose.onNodeWithText("Retry with another model").assertDoesNotExist()
    }

    @Test
    fun checkedRunCannotBeEditedAndClearingTheVaultRequiresASecondTap() {
        val note = MemoryEntry("n", "r", "success", "A useful check", "source")
        val page = MemoryPage("v", 1, disabled = false, listOf(note))
        val changes = mutableListOf<MemoryChange>()
        compose.setContent { URNetworkTheme { Column { MemoryContent(page) { changes.add(it) } } } }
        compose.onNodeWithText("A useful check").assertIsDisplayed()
        compose.onNodeWithText("Change").assertDoesNotExist()
        compose.onNodeWithText("Erase all").performClick()
        compose.runOnIdle { assertTrue(changes.isEmpty()) }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(changes.isEmpty()) }
    }

    @Test
    fun savedPreferencesShowTheirSourceAndOfferAnExplicitEdit() {
        val page = MemoryPage("v", 1, disabled = false, listOf(MemoryEntry("n", "r", "preference", "Be brief", "message-1")))
        compose.setContent { URNetworkTheme { Column { MemoryContent(page) { error("no change approved") } } } }
        compose.onNodeWithText("message-1").assertIsDisplayed()
        compose.onNodeWithText("Change").performClick()
        compose.onNodeWithText("Cancel").performClick()
    }
}
