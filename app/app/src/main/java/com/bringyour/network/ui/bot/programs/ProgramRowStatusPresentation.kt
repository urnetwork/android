package com.bringyour.network.ui.bot.programs

import kotlin.math.abs

/** The foreground Programs owner will supply one already-authorized snapshot for this row. */
internal sealed interface ProgramRowStatusInput {
    data object Loading : ProgramRowStatusInput
    data object Unavailable : ProgramRowStatusInput
    data object NoRuns : ProgramRowStatusInput

    data class Active(
        val entryProgress: ProgramRunProgress? = null,
        val activity: ProgramRunActivity? = null,
        val needsYou: Int? = null,
        val runsRunning: Int? = null,
        val waitingForPerson: Boolean = false,
    ) : ProgramRowStatusInput

    data class BetweenRuns(
        val outcome: ProgramRunOutcome,
        val previousProgress: ProgramRunProgress? = null,
    ) : ProgramRowStatusInput
}

internal sealed interface ProgramRunActivity {
    data object Working : ProgramRunActivity
    data object Waiting : ProgramRunActivity
    data class Idle(val activeSecondsAgo: Long? = null) : ProgramRunActivity
    data class Offline(val seenSecondsAgo: Long? = null) : ProgramRunActivity
}

internal enum class ProgramRunOutcome { Done, Stopped, Failed, Ended }

internal sealed interface ProgramRunProgress {
    data class Finite(
        val goal: String,
        val counts: ProgramProgressCounts,
        val fraction: Double,
        val units: ProgramProgressUnits,
        val timeLeftSeconds: Long? = null,
    ) : ProgramRunProgress

    data class OpenEnded(
        val goal: String,
        val open: Int? = null,
        val doneIn24Hours: Int? = null,
    ) : ProgramRunProgress

    data class NoGoal(val agentsRunning: Int? = null) : ProgramRunProgress
}

internal data class ProgramProgressCounts(
    val done: Long,
    val failed: Long,
    val skipped: Long,
    val open: Long,
    val total: Long,
)

internal sealed interface ProgramProgressUnits {
    data class Steps(val ordered: List<ProgramStepProgress>? = null) : ProgramProgressUnits
    data class Count(val unit: String? = null) : ProgramProgressUnits
}

internal enum class ProgramStepState(val acceptsPartial: Boolean = false) {
    Todo(true), Doing(true), Blocked(true), Done, Failed, Skipped, Unknown,
}

internal data class ProgramStepProgress(val state: ProgramStepState, val fraction: Double? = null)

internal sealed interface ProgramRowStatusPresentation {
    data object Loading : ProgramRowStatusPresentation
    data object Unavailable : ProgramRowStatusPresentation
    data object NoRuns : ProgramRowStatusPresentation

    data class Summary(
        val progress: ProgramProgressPresentation?,
        val outcome: ProgramRunOutcome? = null,
        val activity: ProgramRunActivity? = null,
        val needsYou: Int? = null,
        val additionalRuns: Int? = null,
    ) : ProgramRowStatusPresentation
}

internal sealed interface ProgramProgressPresentation {
    data class Finite(
        val goal: String,
        val finished: Long,
        val total: Long,
        val failed: Long,
        val countsSteps: Boolean,
        val unit: String?,
        val fraction: Double,
        val ordered: List<ProgramStepProgress>?,
        val timeLeftSeconds: Long?,
    ) : ProgramProgressPresentation

    data class OpenEnded(
        val goal: String,
        val open: Int?,
        val doneIn24Hours: Int?,
    ) : ProgramProgressPresentation

    data class NoGoal(val agentsRunning: Int?) : ProgramProgressPresentation
}

internal data class ProgramStatusSettings(
    val segmentedStepLimit: Int = 12,
    val planStepLimit: Int = 100,
)

/** Projects only the supplied state. In particular, losing the projection supplies no prior outcome. */
internal fun presentProgramRowStatus(
    input: ProgramRowStatusInput,
    settings: ProgramStatusSettings = ProgramStatusSettings(),
): ProgramRowStatusPresentation = when (input) {
    ProgramRowStatusInput.Loading -> ProgramRowStatusPresentation.Loading
    ProgramRowStatusInput.Unavailable -> ProgramRowStatusPresentation.Unavailable
    ProgramRowStatusInput.NoRuns -> ProgramRowStatusPresentation.NoRuns
    is ProgramRowStatusInput.Active -> ProgramRowStatusPresentation.Summary(
        progress = input.entryProgress?.present(settings, mayShowTime = !input.waitingForPerson),
        activity = input.activity?.verified(),
        needsYou = input.needsYou?.takeIf { it > 0 },
        additionalRuns = input.runsRunning?.takeIf { it > 1 }?.minus(1),
    )
    is ProgramRowStatusInput.BetweenRuns -> ProgramRowStatusPresentation.Summary(
        progress = input.previousProgress?.present(settings, mayShowTime = false),
        outcome = input.outcome,
    )
}

private fun ProgramRunActivity.verified(): ProgramRunActivity = when (this) {
    is ProgramRunActivity.Idle -> copy(activeSecondsAgo = activeSecondsAgo?.takeIf { it >= 0 })
    is ProgramRunActivity.Offline -> copy(seenSecondsAgo = seenSecondsAgo?.takeIf { it >= 0 })
    else -> this
}

private fun ProgramRunProgress.present(settings: ProgramStatusSettings, mayShowTime: Boolean): ProgramProgressPresentation? =
    when (this) {
        is ProgramRunProgress.Finite -> presentFinite(settings, mayShowTime)
        is ProgramRunProgress.OpenEnded -> goal.takeIf { it.isNotBlank() }?.let {
            ProgramProgressPresentation.OpenEnded(
                goal = it,
                open = open?.takeIf { count -> count >= 0 },
                doneIn24Hours = doneIn24Hours?.takeIf { count -> count >= 0 },
            )
        }
        is ProgramRunProgress.NoGoal -> ProgramProgressPresentation.NoGoal(agentsRunning?.takeIf { it >= 0 })
    }

private fun ProgramRunProgress.Finite.presentFinite(
    settings: ProgramStatusSettings,
    mayShowTime: Boolean,
): ProgramProgressPresentation.Finite? {
    val finished = counts.verifiedFinished() ?: return null
    if (goal.isBlank() || !fraction.isFinite() || fraction !in 0.0..1.0) return null
    val completedShare = if (counts.total == 0L) 0.0 else finished.toDouble() / counts.total
    if (fraction < completedShare && !sameShare(fraction, completedShare)) return null
    if (counts.total == 0L && fraction != 0.0) return null

    val unit = when (val units = units) {
        is ProgramProgressUnits.Steps -> {
            if (counts.total > settings.planStepLimit) return null
            null
        }
        is ProgramProgressUnits.Count -> {
            if (counts.total == 0L || !sameShare(fraction, completedShare)) return null
            units.unit?.takeIf { it.isNotBlank() && it.none(Char::isISOControl) }
        }
    }
    val ordered = (units as? ProgramProgressUnits.Steps)?.ordered
        ?.takeIf { counts.total <= settings.segmentedStepLimit }
        ?.verifiedSteps(counts, fraction)
    return ProgramProgressPresentation.Finite(
        goal = goal,
        finished = finished,
        total = counts.total,
        failed = counts.failed,
        countsSteps = units is ProgramProgressUnits.Steps,
        unit = unit,
        fraction = fraction,
        ordered = ordered,
        timeLeftSeconds = timeLeftSeconds?.takeIf { mayShowTime && counts.open > 0 && it > 0 },
    )
}

private fun ProgramProgressCounts.verifiedFinished(): Long? {
    // Subtraction both detects contradictory counts and avoids overflowing on untrusted totals.
    if (done !in 0L..total || failed !in 0L..(total - done) || skipped !in 0L..(total - done - failed)) return null
    val remaining = total - done - failed - skipped
    return (total - remaining).takeIf { remaining == open }
}

private fun List<ProgramStepProgress>.verifiedSteps(
    counts: ProgramProgressCounts,
    fraction: Double,
): List<ProgramStepProgress>? {
    if (isEmpty() || size.toLong() != counts.total) return null
    if (any { step ->
            step.fraction?.let { !step.state.acceptsPartial || !it.isFinite() || it !in 0.0..1.0 } == true
        }
    ) return null
    val byState = groupingBy { it.state }.eachCount()
    val knownOpen = (byState[ProgramStepState.Todo] ?: 0) + (byState[ProgramStepState.Doing] ?: 0) +
        (byState[ProgramStepState.Blocked] ?: 0)
    if ((byState[ProgramStepState.Done] ?: 0) > counts.done ||
        (byState[ProgramStepState.Skipped] ?: 0) > counts.skipped ||
        (byState[ProgramStepState.Failed] ?: 0).toLong() != counts.failed || knownOpen > counts.open
    ) return null
    // Keep unknown states unknown. If the known fills cannot represent the total, use the aggregate.
    return takeIf { sameShare(sumOf { it.fill } / size, fraction) }?.toList()
}

internal val ProgramStepProgress.fill: Double
    get() = when (state) {
        ProgramStepState.Done, ProgramStepState.Failed, ProgramStepState.Skipped -> 1.0
        ProgramStepState.Todo, ProgramStepState.Doing, ProgramStepState.Blocked -> fraction ?: 0.0
        ProgramStepState.Unknown -> 0.0
    }

private fun sameShare(first: Double, second: Double): Boolean = abs(first - second) < 1e-9
