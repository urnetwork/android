package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitPart
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarWorkCounts
import com.bringyour.sdk.SidecarWorkStatus

/**
 * How far along a program or an agent is, and whether it does anything right
 * now (DESIGN-UI "Program progress and activity"), as the sdk worked it out
 * (sdk, sidecar_work_status.go). A null count is one that is not known.
 */
@Immutable
internal data class WorkStatus(
    // an Sdk.SidecarWork* state; nothing else is set but for a run
    val stateId: String,
    // the program's own words, untrusted
    val goal: String = "",
    // an Sdk.SidecarWorkKind* value
    val kindId: String = "",
    val finished: Long = 0,
    val total: Long = 0,
    val failed: Long = 0,
    val unit: String = "",
    val added: Long = 0,
    val open: Long? = null,
    val doneInDay: Long? = null,
    val agentsRunning: Long? = null,
    // what the run did so far, null where its device doesn't say
    val counts: WorkCounts? = null,
    val timeLeftSeconds: Long = 0,
    // null for no bar
    val progress: KitProgress? = null,
    // an Sdk.SidecarWorkOutcome* value: the run is over
    val outcomeId: String = "",
    // an Sdk.SidecarWorkActivity* value
    val activityId: String = "",
    val activityText: String = "",
    val lastActiveAtMillis: Long = 0,
    val runningCount: Long = 0,
    val waits: List<WorkWait> = emptyList(),
    val needsYou: Long = 0,
    val devicesOffline: Long = 0,
    val extraRuns: Long = 0,
) {
    val isRun: Boolean get() = stateId == Sdk.SidecarWorkRun
    val over: Boolean get() = outcomeId != Sdk.SidecarWorkOutcomeNone

    /** It reports no plan: what it did stands in the place of the plan's words. */
    val noPlan: Boolean get() = isRun && kindId == Sdk.SidecarWorkKindNoGoal
}

/** Something the work has waited on for a minute or more. */
@Immutable
internal data class WorkWait(val key: String, val causeId: String, val startedAtMillis: Long)

internal fun SidecarWorkStatus.toWork() = WorkStatus(
    stateId = state,
    goal = goal,
    kindId = kind,
    finished = finished,
    total = total,
    failed = failed,
    unit = unit,
    added = added,
    open = if (hasOpen) open else null,
    doneInDay = if (hasDone24h) done24h else null,
    agentsRunning = if (hasAgentsRunning) agentsRunning else null,
    counts = counts?.toWork(),
    timeLeftSeconds = timeLeftSeconds,
    progress = when (bar) {
        Sdk.SidecarWorkBarFilled -> KitProgress.Filled(KitPart(fraction.toFloat(), failedFraction.toFloat()))
        Sdk.SidecarWorkBarSegments -> KitProgress.Segments(
            sdkValues(segments.len(), segments::get) { step ->
                val filled = step.fraction.toFloat()
                KitPart(filled, if (step.state == Sdk.SidecarWorkStepFailed) filled else 0f)
            },
        )
        Sdk.SidecarWorkBarStriped -> KitProgress.Indefinite
        else -> null
    },
    outcomeId = outcome,
    activityId = activity,
    activityText = activityText,
    lastActiveAtMillis = lastActiveAtMillis,
    runningCount = runningCount,
    waits = sdkValues(waits.len(), waits::get) { WorkWait(it.key, it.cause, it.startedAtMillis) },
    needsYou = needsYou,
    devicesOffline = devicesOffline,
    extraRuns = extraRuns,
)

internal fun SidecarWorkCounts.toWork() = WorkCounts(
    hasFiles = hasFiles,
    filesRead = filesRead,
    filesWritten = filesWritten,
    filesOpen = filesOpen,
    toolCalls = toolCalls,
    approvalsWaiting = approvalsWaiting,
    approvalsGiven = approvalsGiven,
    approvalsRefused = approvalsRefused,
)

/** The mark of what it does now, null where that isn't known, which is neither idle nor offline. */
internal fun workDot(activityId: String): KitDot? = when (activityId) {
    Sdk.SidecarWorkActivityWorking -> KitDot.Working
    Sdk.SidecarWorkActivityWaiting -> KitDot.Waiting
    Sdk.SidecarWorkActivityIdle -> KitDot.Idle
    Sdk.SidecarWorkActivityOffline -> KitDot.Offline
    else -> null
}
