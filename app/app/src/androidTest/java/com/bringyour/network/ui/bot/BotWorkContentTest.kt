package com.bringyour.network.ui.bot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BotWorkContentTest {
    @get:Rule val compose = createComposeRule()

    private val pair = BotWorkPair(
        agent = "12345678-1234-1234-1234-123456789abc",
        run = "12345678-1234-1234-1234-123456789abd",
    )
    private val labels = BotWorkLabels(
        loading = "Loading work",
        unavailable = "Work unavailable",
        finalStateUnavailable = "Final state unavailable",
        openPlan = "Open this plan",
        progress = { "${it.finished} of ${it.total} steps, ${it.failed} failed" },
        activity = { if (it.displayBusy == BotWorkBusy.Working) "Working" else it.displayBusy.name },
        needsYou = { "Needs you, $it" },
        change = { "${it.done} done, ${it.added} added" },
        stepState = { if (it == BotWorkStepState.Todo) "To do" else it.name },
        stepCounts = { step ->
            step.items?.let { "${it.counts?.done} of ${it.total} items, ${it.counts?.failed} failed" }
        },
    )

    @Test
    fun loadingReadyAndFailureHaveEqualMeasuredGeometryAndMeaningfulSemantics() {
        compose.mainClock.autoAdvance = false
        val status = mutableStateOf<BotWorkUi>(BotWorkUi.Loading)
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, 1.8f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    Box(Modifier.width(290.dp).testTag("work-frame")) {
                        BotWorkInline(status.value, labels, Modifier.testTag("work-content"))
                    }
                }
            }
        }

        compose.onAllNodes(hasContentDescription("Loading work")).assertCountEquals(1)
        val reserved = compose.onNodeWithTag("work-frame").getUnclippedBoundsInRoot().height

        val report = snapshot(12)
        compose.runOnIdle { status.value = BotWorkUi.Current(report) }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(reserved, compose.onNodeWithTag("work-frame").getUnclippedBoundsInRoot().height)
        compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription,
            "4 of 12 steps, 1 failed",
        )).assertExists()
        compose.onNodeWithText("Working", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Needs you, 1", useUnmergedTree = true).assertExists()
        compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(4f / 12f, 0f..1f),
        )).assertExists()

        compose.runOnIdle { status.value = BotWorkUi.Failed }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(reserved, compose.onNodeWithTag("work-frame").getUnclippedBoundsInRoot().height)
        compose.onNodeWithText("Work unavailable", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Working", useUnmergedTree = true).assertDoesNotExist()

        compose.runOnIdle { status.value = BotWorkUi.Closed(report.copy(activity = null), finalStateAvailable = false) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Final state unavailable")).assertExists()
        compose.onNodeWithText("Needs you, 1", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun cardExposesOnlyTheMatchingTargetAndTheAuthoritativeRows() {
        val large = mutableStateOf(false)
        val target = BotWorkPlanRef(pair, 1uL, 4uL)
        val change = BotWorkAcceptedChange(target, target, setOf("step-1", "step-3", "step-4"), BotWorkChangeCounts(done = 2, added = 1))
        val opened = mutableListOf<BotWorkPlanRef>()
        compose.setContent {
            URNetworkTheme {
                val card = requireNotNull(projectBotWorkChange(snapshot(if (large.value) 13 else 12), change))
                BotWorkChangeCard(card, labels, onOpenPlan = { opened.add(it) })
            }
        }
        compose.onNodeWithText("Fixture step 12", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("2 done, 1 added", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("<Await synthetic approval>", useUnmergedTree = true).assertExists()

        compose.runOnIdle { large.value = true }
        compose.onNodeWithText("Fixture step 12", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Fixture step 4", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Blocked", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Failed", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Skipped", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("7 of 10 items, 1 failed", useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        val card = compose.onNode(hasClickAction())
        card.performSemanticsAction(SemanticsActions.RequestFocus)
        card.assertIsFocused()
        card.performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals(listOf(target), opened) }
    }

    private fun snapshot(count: Int): BotWorkSnapshot {
        val steps = List(count) { offset ->
            val number = offset + 1
            val state = when (number) {
                1 -> BotWorkStepState.Blocked
                2, 5 -> BotWorkStepState.Done
                3 -> BotWorkStepState.Failed
                4 -> BotWorkStepState.Skipped
                else -> BotWorkStepState.Todo
            }
            BotWorkStep(
                id = "step-$number",
                title = "Fixture step $number",
                state = state,
                note = if (number == 1) "<Await synthetic approval>" else null,
                items = if (number == 1) BotWorkItems(known = 8, total = 10, counts = BotWorkItemStates(done = 7, failed = 1, skipped = 0)) else null,
            )
        }
        return BotWorkSnapshot(
            agent = pair.agent,
            run = pair.run,
            revision = 4uL,
            progressRevision = 1uL,
            work = BotWorkReport("Synthetic goal", 1uL, 4uL, steps),
            progress = BotWorkProgress(BotWorkKind.Steps, done = 2, failed = 1, skipped = 1, total = count.toLong(), fraction = 4.0 / count),
            activity = BotWorkActivity(BotWorkBusy.Working, needsYou = 1),
        )
    }
}
