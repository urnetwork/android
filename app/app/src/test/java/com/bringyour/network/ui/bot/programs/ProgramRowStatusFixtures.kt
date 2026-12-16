package com.bringyour.network.ui.bot.programs

internal const val PROGRAM_FIXTURE_GOAL = "<fixture goal> https://work.example/check"

internal fun ordinaryProgramProgress(goal: String = PROGRAM_FIXTURE_GOAL) = ProgramRunProgress.Finite(
    goal = goal,
    counts = ProgramProgressCounts(done = 10, failed = 1, skipped = 1, open = 8, total = 20),
    fraction = .6,
    units = ProgramProgressUnits.Steps(),
    timeLeftSeconds = 600,
)

internal fun ordinaryProgramStatus(goal: String = PROGRAM_FIXTURE_GOAL) = ProgramRowStatusInput.Active(
    entryProgress = ordinaryProgramProgress(goal),
    activity = ProgramRunActivity.Working,
    needsYou = 2,
    runsRunning = 2,
)
