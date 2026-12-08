package com.bringyour.network.ui.bot.programs

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The passive row in the Android theme, fed only by typed synthetic snapshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h800dp")
class ProgramRowStatusFixtureTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun useReducedMotion() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun disappearanceClearsOldFieldsAndLoadingSharesTheUnavailableHeight() {
        val oldGoal = "Former fixture member goal"
        var input: ProgramRowStatusInput by mutableStateOf(ordinaryProgramStatus(oldGoal))
        show({ input }, width = { 320f }, fontScale = 2f)
        compose.onNodeWithText(oldGoal).assertIsDisplayed()

        compose.runOnIdle { input = ProgramRowStatusInput.Loading }
        compose.onAllNodes(hasContentDescription("Loading program status")).assertCountEquals(1)
        compose.onNodeWithText(oldGoal).assertDoesNotExist()
        compose.onNodeWithContentDescription("Needs you, 2 requests").assertDoesNotExist()
        compose.onNodeWithText("Program status unavailable").assertDoesNotExist()
        val pendingHeight = statusHeight()
        assertTrue(pendingHeight > 0f)

        compose.runOnIdle { input = ProgramRowStatusInput.Unavailable }
        assertEquals(pendingHeight, statusHeight(), 0f)
        compose.onNodeWithText("Program status unavailable").assertIsDisplayed()
        compose.onNodeWithContentDescription("Loading program status").assertDoesNotExist()
        compose.onNodeWithText("No runs yet").assertDoesNotExist()

        compose.runOnIdle { input = ProgramRowStatusInput.Active(activity = ProgramRunActivity.Idle()) }
        compose.onNodeWithText("Progress unavailable").assertIsDisplayed()
        compose.onNodeWithText("Idle").assertIsDisplayed()
        compose.onNodeWithText("No goal").assertDoesNotExist()
        compose.onNodeWithText(oldGoal).assertDoesNotExist()
        compose.onNodeWithText("+1 run").assertDoesNotExist()

        compose.runOnIdle {
            input = ProgramRowStatusInput.Active(activity = ProgramRunActivity.Offline(seenSecondsAgo = 1200))
        }
        compose.onNodeWithContentDescription("Offline", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Last seen 20 minutes ago", substring = true).assertIsDisplayed()
        compose.runOnIdle { input = ProgramRowStatusInput.Active() }
        compose.onNodeWithContentDescription("Offline", substring = true).assertDoesNotExist()

        compose.runOnIdle { input = ProgramRowStatusInput.NoRuns }
        compose.onNodeWithText("No runs yet").assertIsDisplayed()
        compose.onNodeWithText("Idle").assertDoesNotExist()
    }

    @Test
    fun compactAndWideRtlKeepLiteralGoalAndAccessibleProgressInOrder() {
        var width by mutableStateOf(320f)
        show({ ordinaryProgramStatus() }, { width }, fontScale = 2f, direction = LayoutDirection.Rtl)

        for (size in listOf(320f, 840f)) {
            compose.runOnIdle { width = size }
            val goal = compose.onNodeWithText(PROGRAM_FIXTURE_GOAL).assertIsDisplayed()
            val words = compose.onNodeWithContentDescription("12 of 20 steps done", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("1 failed", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("about 10 minutes left", substring = true).assertIsDisplayed()
            val activity = compose.onNodeWithText("Working").assertIsDisplayed()
            val attention = compose.onNodeWithContentDescription("Needs you, 2 requests").assertIsDisplayed()
            compose.onNodeWithText("+1 run").assertIsDisplayed()
            assertTrue(goal.fetchSemanticsNode().boundsInRoot.top < words.fetchSemanticsNode().boundsInRoot.top)
            assertTrue(words.fetchSemanticsNode().boundsInRoot.top < activity.fetchSemanticsNode().boundsInRoot.top)
            assertTrue(activity.fetchSemanticsNode().boundsInRoot.top < attention.fetchSemanticsNode().boundsInRoot.top)
            compose.onNode(progressRange(0.6f)).assertIsDisplayed()
            compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        }
    }

    @Test
    fun indefinitePresentationDistinguishesNoGoalFromOpenStepsWithoutARange() {
        var input: ProgramRowStatusInput by mutableStateOf(ProgramRowStatusInput.Active(
            entryProgress = ProgramRunProgress.OpenEnded("Synthetic open goal", open = 5, doneIn24Hours = 31),
            activity = ProgramRunActivity.Waiting,
        ))
        show({ input })
        compose.onNodeWithText("Synthetic open goal").assertIsDisplayed()
        compose.onNodeWithContentDescription("5 open", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("31 done in 24 h", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)

        compose.runOnIdle {
            input = ProgramRowStatusInput.Active(ProgramRunProgress.NoGoal(agentsRunning = 2), ProgramRunActivity.Idle())
        }
        compose.onNodeWithContentDescription("No goal", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("2 agents running", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Idle").assertIsDisplayed()
        compose.onNodeWithText("Synthetic open goal").assertDoesNotExist()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
    }

    @Test
    fun terminalWordsDoNotChangeTheFinalRangeOrClaimLiveWork() {
        var outcome by mutableStateOf(ProgramRunOutcome.Done)
        show({ ProgramRowStatusInput.BetweenRuns(outcome, ordinaryProgramProgress()) })

        val labels = mapOf(
            ProgramRunOutcome.Done to "Done",
            ProgramRunOutcome.Stopped to "Stopped at 12 of 20",
            ProgramRunOutcome.Failed to "Failed at 12 of 20",
            ProgramRunOutcome.Ended to "Ended at 12 of 20",
        )
        for ((state, word) in labels) {
            compose.runOnIdle { outcome = state }
            compose.onNodeWithContentDescription(word, substring = true).assertIsDisplayed()
            compose.onNode(progressRange(0.6f)).assertIsDisplayed()
            compose.onNodeWithContentDescription("minutes left", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Working").assertDoesNotExist()
        }
    }

    private fun show(
        input: () -> ProgramRowStatusInput,
        width: () -> Float = { 599f },
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            val windowWidth = width()
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalWindowLayout provides WindowLayout(windowWidth, 800f, tabletop = false, hinge = null),
                LocalLayoutDirection provides direction,
                LocalDensity provides Density(density.density, fontScale),
            ) {
                URNetworkTheme {
                    Box(Modifier.width(windowWidth.dp)) {
                        ProgramRowStatus(input(), Modifier.tabletReadableColumn())
                    }
                }
            }
        }
    }

    private fun progressRange(fraction: Float) = SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo,
        ProgressBarRangeInfo(fraction, 0f..1f),
    )

    private fun statusHeight() =
        compose.onNodeWithTag(PROGRAM_ROW_AVAILABILITY_TAG).fetchSemanticsNode().boundsInRoot.height
}
