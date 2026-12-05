package com.bringyour.network.ui.bot.plan

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkMessage
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.BotWorkUi
import com.bringyour.network.ui.bot.decodeBotWorkMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** The authorized selection's identity and the current observation supplied by that selection's host. */
internal class BotWorkPlanOwner(val pair: BotWorkPair) {
    private val current = MutableStateFlow<BotWorkPlanObservation?>(null)
    val live = current.asStateFlow()

    fun publish(observation: BotWorkPlanObservation) {
        if (observation.owner !== this) return
        current.update { previous ->
            if (previous?.state == BotWorkUi.Hidden) previous else observation
        }
    }
}

/** An observation remains associated with the owner whose scope produced it, including when retained. */
internal class BotWorkPlanObservation private constructor(
    val owner: BotWorkPlanOwner,
    val state: BotWorkUi,
    val added: Int?,
) {
    companion object {
        /** Accepts the already-admitted result of this owner's Work read or presentation. */
        fun capture(owner: BotWorkPlanOwner, state: BotWorkUi): BotWorkPlanObservation =
            BotWorkPlanObservation(owner, state, added = null)

        /** The host supplies the state envelope read from this owner's already-authorized native Work view. */
        fun read(owner: BotWorkPlanOwner, raw: String): BotWorkPlanObservation {
            val snapshot = (decodeBotWorkMessage(raw) as? BotWorkMessage.Snapshot)?.value
            if (snapshot == null || snapshot.pair != owner.pair) return capture(owner, BotWorkUi.Failed)
            val added = reportedBotWorkGrowth(raw)?.takeIf { it <= (snapshot.work?.steps?.size ?: 0) }
            return BotWorkPlanObservation(owner, BotWorkUi.Current(snapshot), added)
        }
    }

    fun afterClose(message: BotWorkMessage.Closed): BotWorkPlanObservation {
        if (message.pair != owner.pair || state == BotWorkUi.Hidden) return this
        val last = when (state) {
            is BotWorkUi.Current -> state.snapshot
            is BotWorkUi.Closed -> state.last
            else -> null
        }
        return BotWorkPlanObservation(owner, BotWorkUi.Closed(last, message.finalStateAvailable), added)
    }
}

private fun reportedBotWorkGrowth(raw: String): Int? {
    val payload = runCatching { SidecarJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val work = payload["work"] as? JsonObject ?: return null
    val progress = payload["progress"] as? JsonObject
    val nestedProgress = work["progress"] as? JsonObject
    val values = listOfNotNull(work["added"], progress?.get("added"), nestedProgress?.get("added")).map { field ->
        val number = field as? JsonPrimitive ?: return null
        if (number.isString) return null
        number.intOrNull?.takeIf { it >= 0 } ?: return null
    }
    return values.distinct().singleOrNull()?.takeIf { it > 0 }
}

internal data class BotWorkPlanRequest(
    val owner: BotWorkPlanOwner,
    /** A null reference requests the live, confirmed no-goal view for this owner. */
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

internal fun presentBotWorkPlan(
    request: BotWorkPlanRequest,
    currentOwner: BotWorkPlanOwner?,
    retained: BotWorkPlanObservation? = null,
    tiers: BotWorkTierSettings = BotWorkTierSettings(),
): BotWorkPlanUi {
    val owner = request.owner
    val pair = owner.pair
    if (owner !== currentOwner || !pair.valid() || (retained != null && retained.owner !== owner)) {
        return BotWorkPlanUi.Retired
    }
    val live = owner.live.value
    if (live?.state == BotWorkUi.Hidden) return BotWorkPlanUi.Retired

    val reference = request.reference
    if (reference != null && (reference.pair != pair ||
            reference.goalRevision == 0uL || reference.goalRevision > reference.reportRevision)) {
        return BotWorkPlanUi.Unavailable
    }

    val observation = (retained.takeIf { reference != null } ?: live) ?: return BotWorkPlanUi.Unavailable
    val state = observation.state
    val closed = state as? BotWorkUi.Closed
    val snapshot = when (state) {
        BotWorkUi.Hidden -> return BotWorkPlanUi.Retired
        BotWorkUi.Loading -> return BotWorkPlanUi.Loading
        BotWorkUi.Failed -> return BotWorkPlanUi.Unavailable
        is BotWorkUi.Current -> state.snapshot
        is BotWorkUi.Closed -> state.last ?: return BotWorkPlanUi.FinalStateUnavailable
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
    val progress = snapshot.progress?.takeUnless { work != null && it.kind == BotWorkKind.NoGoal }
    val finalUnavailable = closed != null && (!closed.finalStateAvailable || progress?.ended == null)
    val allowEta = closed == null && progress?.ended == null &&
        (progress?.kind == BotWorkKind.Steps || progress?.kind == BotWorkKind.Count) &&
        !(activity?.displayBusy == BotWorkBusy.Waiting && (activity?.needsYou ?: 0) > 0)
    val displayedProgress = progress?.copy(timeLeftSeconds = progress.timeLeftSeconds.takeIf { allowEta })
    return BotWorkPlanUi.Ready(snapshot.copy(progress = displayedProgress, activity = activity), finalUnavailable, observation.added)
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
