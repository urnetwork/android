package com.bringyour.network.ui.bot.plan

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bringyour.network.ui.bot.BotWorkAcceptedChange
import com.bringyour.network.ui.bot.BotWorkActivity
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkChangeCard
import com.bringyour.network.ui.bot.BotWorkChangeCounts
import com.bringyour.network.ui.bot.BotWorkItemStates
import com.bringyour.network.ui.bot.BotWorkItems
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkLabels
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkProgress
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkUi
import com.bringyour.network.ui.bot.projectBotWorkChange
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BotWorkPlanContentTest {
    @get:Rule val compose = createComposeRule()

    private val pair = BotWorkPair(
        agent = "12345678-1234-1234-1234-123456789abc", run = "12345678-1234-1234-1234-123456789abd",
    )
    private val owner = BotWorkPlanOwner(pair)
    private val request = BotWorkPlanRequest(owner, BotWorkPlanRef(pair, 1uL, 4uL))
    private val goal = "Review fixture tasks"
    private val labels = BotWorkPlanLabels(
        work = BotWorkLabels(
            loading = "Loading work",
            unavailable = "Work unavailable",
            finalStateUnavailable = "Final state unavailable",
            openPlan = "Open this plan",
            visibleProgress = {
                if (it.progress.kind == BotWorkKind.NoGoal) "${it.progress.open} agents running"
                else "${it.progress.finished} of ${it.progress.total}"
            },
            spokenProgress = {
                if (it.progress.kind == BotWorkKind.NoGoal) "${it.progress.open} agents running"
                else "${it.progress.finished} of ${it.progress.total} steps finished"
            },
            activity = { it.displayBusy.name },
            needsYou = { "Needs you, $it" },
            change = { "${it.added} added" },
            stepState = { if (it == BotWorkStepState.Todo) "To do" else it.name },
            stepCounts = {
                it.items?.let { items -> "${items.counts?.finished} of ${items.total} items finished" }
            },
        ),
        back = "Back",
        reported = "Reported by the program",
        noGoal = "No goal reported",
        progressUnavailable = "Progress unavailable",
        additions = { "$it added" },
        group = { state, count -> "${if (state == BotWorkStepState.Todo) "To do" else state.name}, $count" },
        expanded = "Expanded",
        collapsed = "Collapsed",
    )

    @Test
    fun narrowRtlHeaderKeepsTheSameMeasuredHeightAcrossLoadingReadyAndError() {
        compose.mainClock.autoAdvance = false
        val observation = mutableStateOf<BotWorkUi>(BotWorkUi.Loading)
        val current = BotWorkUi.Current(smallSnapshot())
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, 1.8f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    Box(Modifier.requiredWidth(290.dp)) {
                        BotWorkPlanContent(request, owner, observation.value, labels, onBack = {})
                    }
                }
            }
        }

        compose.onAllNodes(hasContentDescription(labels.work.loading)).assertCountEquals(1)
        compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate,
        )).assertExists()
        val loadingHeight = headerHeight()
        compose.runOnIdle { observation.value = current }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(loadingHeight, headerHeight())
        val title = compose.onNodeWithText(goal)
        val progress = compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, "2 of 3 steps finished",
        ))
        val provenance = compose.onNodeWithText(labels.reported)
        assertTrue(title.getUnclippedBoundsInRoot().top < progress.getUnclippedBoundsInRoot().top)
        assertTrue(progress.getUnclippedBoundsInRoot().top < provenance.getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("Waiting for fixture review", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("8 of 10000 items finished", useUnmergedTree = true).assertExists()

        compose.runOnIdle { observation.value = BotWorkUi.Failed }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(loadingHeight, headerHeight())
        compose.onNodeWithText(labels.work.unavailable).assertExists()
        compose.onNodeWithText(labels.reported).assertDoesNotExist()
    }

    @Test
    fun compactGroupKeepsExpansionAndTransfersFocusBetweenItsWideStepAndGroup() {
        val width = mutableStateOf(360.dp)
        val observation = BotWorkUi.Current(mediumSnapshot())
        compose.setContent {
            URNetworkTheme {
                Box(Modifier.requiredWidth(width.value)) {
                    BotWorkPlanContent(request, owner, observation, labels, onBack = {})
                }
            }
        }

        val group = compose.onNodeWithText("Done, 3")
        val firstDone = compose.onNodeWithText("Fixture task 1")
        group.assertExists()
        compose.onNodeWithText("Fixture task 7").assertExists()
        firstDone.assertDoesNotExist()
        group.performSemanticsAction(SemanticsActions.RequestFocus)
        group.assertIsFocused()
        group.performKeyInput { pressKey(Key.Spacebar) }
        firstDone.assertExists()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, labels.expanded)).assertExists()

        compose.runOnIdle { width.value = 640.dp }
        group.assertDoesNotExist()
        firstDone.assertIsFocused()
        compose.onNodeWithText("Fixture task 11").assertExists()
        compose.runOnIdle { width.value = 360.dp }
        group.assertIsFocused()
        firstDone.assertExists()
        compose.onNodeWithText("Fixture task 11").assertDoesNotExist()
    }

    @Test
    fun backPopsOnceAndSamePairOwnerReplacementDoesNotExposeTheRetiredPlan() {
        val shown = mutableStateOf(false)
        val selected = mutableStateOf(owner)
        val backCount = mutableStateOf(0)
        val snapshot = smallSnapshot()
        val observation = BotWorkUi.Current(snapshot)
        val reference = checkNotNull(request.reference)
        val change = BotWorkAcceptedChange(reference, reference, setOf("1"), BotWorkChangeCounts(done = 1))
        val card = checkNotNull(projectBotWorkChange(snapshot, change))
        var dispatcher: OnBackPressedDispatcher? = null
        compose.setContent {
            URNetworkTheme {
                val ownerDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                SideEffect { dispatcher = ownerDispatcher }
                val focus = remember { FocusRequester() }
                if (shown.value) {
                    BotWorkPlanContent(request, selected.value, observation, labels, onBack = {
                        shown.value = false
                        backCount.value += 1
                    })
                } else if (selected.value === owner) {
                    BotWorkChangeCard(
                        card,
                        labels.work,
                        modifier = Modifier.testTag("fixture-plan-opener").focusRequester(focus),
                        onOpenPlan = { target ->
                            assertEquals(reference, target)
                            shown.value = true
                        },
                    )
                    LaunchedEffect(backCount.value) { if (backCount.value > 0) focus.requestFocus() }
                }
            }
        }

        val opener = compose.onNodeWithTag("fixture-plan-opener")
        opener.performClick()
        compose.onNodeWithText(goal).assertExists()
        compose.runOnIdle { checkNotNull(dispatcher).onBackPressed() }
        opener.assertIsFocused()
        assertEquals(1, backCount.value)

        opener.performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithContentDescription(labels.back).performClick()
        opener.assertIsFocused()
        assertEquals(2, backCount.value)

        opener.performClick()
        compose.runOnIdle { selected.value = BotWorkPlanOwner(pair) }
        compose.onNodeWithText(goal).assertDoesNotExist()
        opener.assertDoesNotExist()
        assertEquals(3, backCount.value)
    }

    @Test
    fun finalUnavailableAndAnAbsentProgressFieldKeepTheirOwnMeaning() {
        val observation = mutableStateOf<BotWorkUi>(BotWorkUi.Current(smallSnapshot().copy(progress = null)))
        compose.setContent {
            URNetworkTheme { BotWorkPlanContent(request, owner, observation.value, labels, onBack = {}) }
        }
        compose.onNodeWithText(labels.progressUnavailable).assertExists()
        compose.onNodeWithText(labels.noGoal).assertDoesNotExist()
        compose.onNodeWithText(goal).assertExists()

        compose.runOnIdle { observation.value = BotWorkUi.Closed(smallSnapshot(), finalStateAvailable = false) }
        compose.onNodeWithText(labels.work.finalStateUnavailable).assertExists()
        compose.onNodeWithText("2 of 3").assertExists()
        compose.onNodeWithText("Needs you, 1").assertDoesNotExist()
    }

    private fun headerHeight(): Dp {
        val bounds = compose.onNodeWithTag("bot-work-plan-header").getUnclippedBoundsInRoot()
        return bounds.bottom - bounds.top
    }

    private fun smallSnapshot(): BotWorkSnapshot {
        val steps = listOf(
            BotWorkStep("1", "Fixture task 1", BotWorkStepState.Done),
            BotWorkStep("2", "Fixture task 2", BotWorkStepState.Failed),
            BotWorkStep(
                id = "3",
                title = "Fixture task 3",
                state = BotWorkStepState.Blocked,
                note = "Waiting for fixture review",
                items = BotWorkItems(total = 10_000, counts = BotWorkItemStates(done = 7, failed = 1)),
            ),
        )
        val progress = BotWorkProgress(
            BotWorkKind.Steps, done = 1, failed = 1, skipped = 0, open = 1, total = 3,
            fraction = (2.0 + 8.0 / 10_000) / 3,
        )
        return snapshot(steps, progress, BotWorkActivity(BotWorkBusy.Idle, needsYou = 1))
    }

    private fun mediumSnapshot(): BotWorkSnapshot {
        val rows = listOf(
            BotWorkStepState.Done, BotWorkStepState.Todo, BotWorkStepState.Failed, BotWorkStepState.Blocked,
            BotWorkStepState.Skipped, BotWorkStepState.Todo, BotWorkStepState.Doing, BotWorkStepState.Todo,
            BotWorkStepState.Todo, BotWorkStepState.Done, BotWorkStepState.Todo, BotWorkStepState.Failed,
            BotWorkStepState.Done,
        ).mapIndexed { index, state -> BotWorkStep((index + 1).toString(), "Fixture task ${index + 1}", state) }
        val progress = BotWorkProgress(
            BotWorkKind.Steps, done = 3, failed = 2, skipped = 1, open = 7, total = 13, fraction = 6.0 / 13,
        )
        return snapshot(rows, progress)
    }

    private fun snapshot(
        steps: List<BotWorkStep>,
        progress: BotWorkProgress,
        activity: BotWorkActivity? = null,
    ): BotWorkSnapshot = BotWorkSnapshot(
        pair.agent, pair.run, 4uL, 0uL, BotWorkReport(goal, 1uL, 4uL, steps), progress, activity,
    )
}
