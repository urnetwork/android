package com.bringyour.network.ui.bot.plan

import com.bringyour.network.ui.bot.BotWorkAcceptedChange
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.BotWorkUi
import com.bringyour.network.ui.bot.projectBotWorkChange

/** Identity of the authorized selection supplied by the host of this detail. */
internal class BotWorkPlanOwner(val pair: BotWorkPair)

internal data class BotWorkPlanRequest(
    val owner: BotWorkPlanOwner,
    /** A null reference requests the current, confirmed no-goal view for this owner. */
    val reference: BotWorkPlanRef?,
)

internal sealed interface BotWorkPlanUi {
    data object Retired : BotWorkPlanUi
    data object Loading : BotWorkPlanUi
    data object Unavailable : BotWorkPlanUi
    data object FinalStateUnavailable : BotWorkPlanUi
    data class Ready(
        val snapshot: BotWorkSnapshot,
        val finalStateUnavailable: Boolean,
        val added: Int?,
    ) : BotWorkPlanUi
}

/** The host supplies the authorized observation for the requested report, including any retained report. */
internal fun presentBotWorkPlan(
    request: BotWorkPlanRequest,
    currentOwner: BotWorkPlanOwner?,
    observation: BotWorkUi,
    acceptedChange: BotWorkAcceptedChange? = null,
    tiers: BotWorkTierSettings = BotWorkTierSettings(),
): BotWorkPlanUi {
    val pair = request.owner.pair
    if (request.owner !== currentOwner || !pair.valid() || observation == BotWorkUi.Hidden) {
        return BotWorkPlanUi.Retired
    }
    val reference = request.reference
    if (reference != null && (reference.pair != pair ||
            reference.goalRevision == 0uL || reference.goalRevision > reference.reportRevision)) {
        return BotWorkPlanUi.Unavailable
    }

    val closed = observation as? BotWorkUi.Closed
    val snapshot = when (observation) {
        BotWorkUi.Hidden -> return BotWorkPlanUi.Retired
        BotWorkUi.Loading -> return BotWorkPlanUi.Loading
        BotWorkUi.Failed -> return BotWorkPlanUi.Unavailable
        is BotWorkUi.Current -> observation.snapshot
        is BotWorkUi.Closed -> observation.last ?: return BotWorkPlanUi.FinalStateUnavailable
    }
    if (snapshot.pair != pair) return BotWorkPlanUi.Unavailable

    val work = snapshot.work
    if (reference == null) {
        if (closed != null) return BotWorkPlanUi.FinalStateUnavailable
        if (work != null || snapshot.progress?.kind != BotWorkKind.NoGoal) return BotWorkPlanUi.Unavailable
    } else if (work == null || work.goalRevision != reference.goalRevision ||
        snapshot.revision != reference.reportRevision || work.revision != reference.reportRevision ||
        work.goal.isBlank() || work.steps.size > tiers.maximumPlanSteps || !work.hasCompleteSteps() ||
        work.steps.map { it.id }.toSet().size != work.steps.size
    ) {
        return BotWorkPlanUi.Unavailable
    }

    val activity = snapshot.activity.takeIf { closed == null }
    val progress = snapshot.progress
    val finalUnavailable = closed != null && (!closed.finalStateAvailable || progress?.ended == null)
    val allowEta = closed == null && progress?.ended == null &&
        (progress?.kind == BotWorkKind.Steps || progress?.kind == BotWorkKind.Count) &&
        !(activity?.displayBusy == BotWorkBusy.Waiting && (activity?.needsYou ?: 0) > 0)
    val displayedProgress = progress?.copy(
        timeLeftSeconds = progress.timeLeftSeconds.takeIf { allowEta },
        ended = progress.ended.takeUnless { finalUnavailable },
    )
    val added = acceptedChange?.let { projectBotWorkChange(snapshot, it, tiers)?.counts?.added }
        ?.takeIf { it > 0 }
    return BotWorkPlanUi.Ready(snapshot.copy(progress = displayedProgress, activity = activity), finalUnavailable, added)
}

internal data class BotWorkPlanGroup(val state: BotWorkStepState, val steps: List<BotWorkStep>)

internal data class BotWorkPlanSteps(val first: List<BotWorkStep>, val groups: List<BotWorkPlanGroup>)

internal fun compactBotWorkPlanSteps(
    steps: List<BotWorkStep>,
    tiers: BotWorkTierSettings,
    todoLimit: Int,
): BotWorkPlanSteps {
    if (steps.size <= tiers.smallPlanSteps) return BotWorkPlanSteps(steps, emptyList())

    val byState = steps.groupBy { it.state }
    val todo = byState[BotWorkStepState.Todo].orEmpty()
    val first = byState[BotWorkStepState.Doing].orEmpty() +
        byState[BotWorkStepState.Blocked].orEmpty() + todo.take(todoLimit)
    val groups = listOf(BotWorkStepState.Todo, BotWorkStepState.Done, BotWorkStepState.Failed, BotWorkStepState.Skipped)
        .mapNotNull { state ->
            val rows = if (state == BotWorkStepState.Todo) todo.drop(todoLimit) else byState[state].orEmpty()
            rows.takeIf { it.isNotEmpty() }?.let { BotWorkPlanGroup(state, it) }
        }
    return BotWorkPlanSteps(first, groups)
}
