package com.bringyour.network.ui.bot.plan

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkInbox
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkMessage
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkProgress
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.BotWorkUi
import com.bringyour.network.ui.bot.decodeBotWorkMessage
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull

/** A read handle for a Work producer already admitted by the selected-session owner. */
internal class BotWorkPlanOwner private constructor(val pair: BotWorkPair) {
    private val inbox = BotWorkInbox(pair)
    private val current = MutableStateFlow<BotWorkPlanObservation>(PublishedObservation(this, BotWorkUi.Loading, null))
    val live = current.asStateFlow()

    companion object {
        /** The original producer holds both callbacks and owns its native subscription and withdrawal. */
        fun bind(
            pair: BotWorkPair,
            register: (onState: (String) -> Unit, onWithdraw: () -> Unit) -> Unit,
        ): BotWorkPlanOwner = BotWorkPlanOwner(pair).also { owner ->
            register(owner::receive, owner::withdraw)
        }
    }

    fun supplied(observation: BotWorkPlanObservation): Boolean =
        observation is PublishedObservation && observation.owner === this

    private fun receive(raw: String) = synchronized(this) {
        if (!inbox.offer(decodeBotWorkMessage(raw))) return@synchronized
        val previous = current.value
        val next = when (val update = inbox.drain().single()) {
            is BotWorkMessage.Snapshot -> PublishedObservation(
                this, BotWorkUi.Current(update.value), reportedBotWorkGrowth(raw, update.value),
            )
            is BotWorkMessage.Closed -> PublishedObservation(
                this,
                BotWorkUi.Closed((previous.state as? BotWorkUi.Current)?.snapshot, update.finalStateAvailable),
                previous.added,
            )
            BotWorkMessage.Failed -> PublishedObservation(this, BotWorkUi.Failed, null)
            BotWorkMessage.Refused -> PublishedObservation(this, BotWorkUi.Hidden, null)
        }
        current.value = next
    }

    private fun withdraw() = synchronized(this) {
        inbox.close()
        current.value = PublishedObservation(this, BotWorkUi.Hidden, null)
    }
}

/** An observation retains the producer whose original callback received it. */
internal sealed interface BotWorkPlanObservation {
    val owner: BotWorkPlanOwner
    val state: BotWorkUi
    val added: Int?
}

private class PublishedObservation(
    override val owner: BotWorkPlanOwner,
    override val state: BotWorkUi,
    override val added: Int?,
) : BotWorkPlanObservation

private fun reportedBotWorkGrowth(raw: String, snapshot: BotWorkSnapshot): Int? {
    val report = snapshot.work ?: return null
    val payload = runCatching { SidecarJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val work = payload["work"] as? JsonObject ?: return null
    val nested = work["progress"] as? JsonObject
    val nestedProgress = nested?.let { runCatching { SidecarJson.decodeFromJsonElement<BotWorkProgress>(it) }.getOrNull() }
    if (work["open_ended"] == JsonPrimitive(true) || snapshot.progress?.kind == BotWorkKind.OpenEnded ||
        nestedProgress?.kind == BotWorkKind.OpenEnded) return null

    val progressAdd = (payload["progress"] as? JsonObject)?.get("added").takeIf { snapshot.progress.countsGrowth() }
    val nestedAdd = nested?.get("added").takeIf { nestedProgress.countsGrowth() }
    val values = listOfNotNull(work["added"], progressAdd, nestedAdd).map { field ->
        val number = field as? JsonPrimitive ?: return null
        if (number.isString) return null
        number.intOrNull ?: return null
    }
    return values.distinct().singleOrNull()?.takeIf { it in 1..report.steps.size }
}

private fun BotWorkProgress?.countsGrowth(): Boolean =
    (this?.kind == BotWorkKind.Steps || this?.kind == BotWorkKind.Count) &&
        (this?.sampledAt?.let { runCatching { Instant.parse(it) }.isSuccess } != false)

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
        val lastObserved: Boolean,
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
    if (owner !== currentOwner || !pair.valid() || (retained != null && !owner.supplied(retained))) {
        return BotWorkPlanUi.Retired
    }
    val live = owner.live.value
    if (live.state == BotWorkUi.Hidden) return BotWorkPlanUi.Retired

    val reference = request.reference
    if (reference != null && (reference.pair != pair ||
            reference.goalRevision == 0uL || reference.goalRevision > reference.reportRevision)) {
        return BotWorkPlanUi.Unavailable
    }

    val observation = retained.takeIf { reference != null } ?: live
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

    val isLive = observation === live && state is BotWorkUi.Current
    val activity = snapshot.activity.takeIf { isLive }
    val progress = snapshot.progress?.takeUnless { work != null && it.kind == BotWorkKind.NoGoal }
    val streamClosed = live.state as? BotWorkUi.Closed
    val finalUnavailable = closed?.uncertainFor(snapshot) == true || streamClosed?.uncertainFor(snapshot) == true
    val allowEta = isLive && progress?.ended == null &&
        (progress?.kind == BotWorkKind.Steps || progress?.kind == BotWorkKind.Count) &&
        !(activity?.displayBusy == BotWorkBusy.Waiting && (activity?.needsYou ?: 0) > 0)
    val displayedProgress = progress?.copy(timeLeftSeconds = progress.timeLeftSeconds.takeIf { allowEta })
    return BotWorkPlanUi.Ready(
        snapshot.copy(progress = displayedProgress, activity = activity),
        finalStateUnavailable = finalUnavailable,
        lastObserved = observation !== live || finalUnavailable,
        added = observation.added,
    )
}

private fun BotWorkUi.Closed.uncertainFor(snapshot: BotWorkSnapshot): Boolean =
    !finalStateAvailable || last != snapshot || snapshot.progress?.ended == null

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
