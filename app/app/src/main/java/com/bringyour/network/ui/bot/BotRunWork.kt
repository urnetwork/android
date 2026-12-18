package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.intent.QuestionSource

/*
 * The session's plan in T1 (DESIGN-UI.md T1, T26; "Program progress and
 * activity"): under the session pill, the bar and busy dot of the session's
 * Work (Harness.Work(agent, run), read through [BotRunWorkSource]); in the
 * run, a card each time the agent changes its plan, made from the run's own
 * work_update events in the order they came.
 *
 * A card says only what one report changed from the one before it. The
 * first plan a run reports is a new goal, shown whole. A report seen after a
 * gap, a progress sample of the same report and a cleared plan make no card,
 * since what changed between them is not known: the bar still shows where
 * the plan stands.
 */

/** The run's Work as T1 reads it: the bar's observation, and T25's own of the same pair. */
internal interface BotRunWorkSource : BotWorkSource {
    val questions: QuestionSource? get() = null
    val pages: BotWorkPages? get() = null

    // T25's observation: each state as the sdk wrote it, the first at once, then onWithdraw once, where the
    // plan may no longer show (a sign-out, another member, the Sidecar closing). Closing it ends it
    fun subscribeStates(onState: (String) -> Unit, onWithdraw: () -> Unit): AutoCloseable
}

internal interface BotWorkPages {
    suspend fun items(reference: BotWorkPlanRef, query: String): String?
    suspend fun earlierGoals(before: String): String?
}

/** The last report a terminal saw of its agent's run: the next card's baseline. */
internal data class BotWorkCursor(val run: String, val revision: ULong, val report: BotWorkReport?)

/**
 * The card for [next], the report after [previous] in the same run ([previous] null where the run had no plan
 * before it): the whole plan for a new goal, else what changed. Null where nothing a card shows changed, where
 * the plan was cleared, and where the plan is not whole enough to show (a truncated report, a step without a
 * title, more steps than a card holds).
 */
internal fun botWorkChangeCard(
    pair: BotWorkPair,
    previous: BotWorkReport?,
    next: BotWorkReport?,
    tiers: BotWorkTierSettings,
): BotWorkChangeCardModel? {
    next ?: return null
    if (!pair.valid()) {
        return null
    }
    val before = previous?.takeIf { it.goalRevision == next.goalRevision }
    val target = BotWorkPlanRef(pair, next.goalRevision, next.revision)
    val snapshot = BotWorkSnapshot(pair.agent, pair.run, next.revision, 0uL, next)
    if (before == null) {
        val whole = BotWorkAcceptedChange(target, target, next.steps.map { it.id }.toSet(), BotWorkChangeCounts())
        return projectBotWorkChange(snapshot, whole, tiers)?.copy(goal = next.goal, newGoal = true)
    }
    val old = before.steps.associateBy { it.id }
    val moved = botWorkMovedSteps(before, next)
    val changed = next.steps.filter { step -> old[step.id] != step || step.id in moved }.map { it.id }.toSet()
    val removed = if (next.truncated) 0 else before.steps.count { step -> next.steps.none { it.id == step.id } }
    if (changed.isEmpty() && removed == 0) {
        return null
    }
    // a state a step came to in this report; a step new to the plan counts as added alone
    fun became(state: BotWorkStepState): Int? = next.steps.count { step ->
        val was = old[step.id]
        was != null && was.state != state && step.state == state
    }.takeIf { 0 < it }
    val counts = BotWorkChangeCounts(
        done = became(BotWorkStepState.Done),
        added = next.steps.count { it.id !in old }.takeIf { 0 < it },
        failed = became(BotWorkStepState.Failed),
        skipped = became(BotWorkStepState.Skipped),
        blocked = became(BotWorkStepState.Blocked),
        removed = removed.takeIf { 0 < it },
    )
    return projectBotWorkChange(snapshot, BotWorkAcceptedChange(target, target, changed, counts), tiers)
        ?.copy(goal = next.goal)
}

// the steps kept from the report before whose place among the kept steps changed (the terminal renderer's
// moved rows, cmd_harness_work.go)
private fun botWorkMovedSteps(previous: BotWorkReport, next: BotWorkReport): Set<String> {
    val kept = next.steps.map { it.id }.toSet()
    val before = previous.steps.map { it.id }.filter { it in kept }
    val keptBefore = before.toSet()
    val after = next.steps.map { it.id }.filter { it in keptBefore }
    return after.filterIndexed { index, id -> before[index] != id }.toSet()
}
