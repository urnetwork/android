package com.bringyour.network.ui.bot.programs

/** The status object's version this app reads (sidecar.ProgramStatusVersion). */
internal const val PROGRAM_STATUS_VERSION = 1

/**
 * A row's status from its program's status read, at [nowMillis]: the
 * passive row's typed input (ProgramRowStatusInput), which checks every count
 * and fraction again when it is drawn. Nothing here guesses: a read that
 * failed, another version, or a run the object does not state is
 * unavailable; a field left out is absent, never zero; a run that ended
 * without one of the four outcomes is unavailable rather than any of them.
 */
internal fun programRowStatusInput(read: ProgramStatusRead?, nowMillis: Long): ProgramRowStatusInput {
    val report = when (read) {
        null -> return ProgramRowStatusInput.Loading
        ProgramStatusRead.Unavailable -> return ProgramRowStatusInput.Unavailable
        is ProgramStatusRead.Known -> read.report
    }
    if (report.version != PROGRAM_STATUS_VERSION || !report.runStated) return ProgramRowStatusInput.Unavailable
    // a program with no run seen: the object says so with "run": null
    if (report.run == null) return ProgramRowStatusInput.NoRuns
    val progress = report.progress
    val ended = progress?.ended
    if (progress != null && ended != null) {
        val outcome = programRunOutcome(ended) ?: return ProgramRowStatusInput.Unavailable
        val runsRunning = report.runsRunning ?: return ProgramRowStatusInput.Unavailable
        // between runs only where none runs: an entry agent's plan can end while the run's other agents work on,
        // and then the row shows the run going on, its bar frozen where the plan ended, with no outcome
        if (runsRunning == 0) {
            return ProgramRowStatusInput.BetweenRuns(outcome = outcome, previousProgress = programRunProgress(progress))
        }
    }
    return ProgramRowStatusInput.Active(
        entryProgress = progress?.let(::programRunProgress),
        activity = programRunActivity(report.busy, report.lastActiveMillis, nowMillis),
        needsYou = report.needsYou?.takeIf { it >= 0 },
        runsRunning = report.runsRunning?.takeIf { it >= 0 },
        // the object leaves time_left_s null while the run waits on the person, so the row shows no guess then
        waitingForPerson = false,
    )
}

private fun programRunOutcome(ended: String): ProgramRunOutcome? = when (ended) {
    "done" -> ProgramRunOutcome.Done
    "stopped" -> ProgramRunOutcome.Stopped
    "failed" -> ProgramRunOutcome.Failed
    "ended" -> ProgramRunOutcome.Ended
    else -> null
}

/**
 * The busiest reachable agent's state: working, waiting, idle with the time
 * since it was active, offline with the time since it was last seen. Any
 * other word, or none, is no activity: missing activity never reads as Idle
 * or Offline.
 */
private fun programRunActivity(busy: String?, lastActiveMillis: Long?, nowMillis: Long): ProgramRunActivity? {
    val ago = lastActiveMillis?.let { (nowMillis - it) / 1_000 }?.takeIf { it >= 0 }
    return when (busy) {
        "working" -> ProgramRunActivity.Working
        "waiting" -> ProgramRunActivity.Waiting
        "idle" -> ProgramRunActivity.Idle(activeSecondsAgo = ago)
        "offline" -> ProgramRunActivity.Offline(seenSecondsAgo = ago)
        else -> null
    }
}

/**
 * The entry agent's progress in the row's terms, null where the object's
 * kind is not one of the four or a field its kind needs is left out. The
 * status carries the aggregate alone, so a plan's steps are drawn as one bar.
 */
private fun programRunProgress(progress: ProgramStatusProgressReport): ProgramRunProgress? {
    val goal = progress.goal
    return when (progress.kind) {
        "steps", "count" -> {
            val counts = ProgramProgressCounts(
                done = progress.done ?: return null,
                failed = progress.failed ?: return null,
                skipped = progress.skipped ?: return null,
                open = progress.open ?: return null,
                total = progress.total ?: return null,
            )
            ProgramRunProgress.Finite(
                goal = goal ?: return null,
                counts = counts,
                fraction = progress.fraction ?: return null,
                units = if (progress.kind == "steps") {
                    ProgramProgressUnits.Steps()
                } else {
                    ProgramProgressUnits.Count(progress.unit)
                },
                timeLeftSeconds = progress.timeLeftSeconds,
            )
        }
        "open_ended" -> ProgramRunProgress.OpenEnded(
            goal = goal ?: return null,
            open = progress.open?.toIntOrNull(),
            doneIn24Hours = progress.done24h?.toIntOrNull(),
        )
        // no goal: the object carries its running agents as open
        "none" -> if (goal != null) null else ProgramRunProgress.NoGoal(agentsRunning = progress.open?.toIntOrNull())
        else -> null
    }
}

private fun Long.toIntOrNull(): Int? = takeIf { it in 0..Int.MAX_VALUE }?.toInt()
