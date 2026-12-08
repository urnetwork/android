package com.bringyour.network.ui.bot

import java.time.Duration
import java.time.Instant

/*
 * The words of the session's Work, as parts a screen joins in its language
 * (DESIGN-UI.md "Program progress and activity", the bar's words): what each
 * number says is decided here, where a JVM test reads it; the sentence each
 * part becomes is the strings'.
 */

/** One part of the Work's words. */
internal sealed interface BotWorkPart {
    // finished of total, a run's steps or a count's items
    data class Of(val done: Long, val total: Long) : BotWorkPart

    data class Failed(val count: Long) : BotWorkPart

    // the Harness's guess, as the terminal renderer words it: minutes under an hour, else hours
    data class MinutesLeft(val minutes: Long) : BotWorkPart
    data class HoursLeft(val hours: Long) : BotWorkPart

    // the step working through a batch or its items: its title, finished of total
    data class Batch(val step: String, val done: Long, val total: Long) : BotWorkPart

    // an open-ended goal: its open work, and what it finished in the last day
    data class Open(val count: Long) : BotWorkPart
    data class DoneInDay(val count: Long) : BotWorkPart

    // no goal reported, and the agents still running
    data object NoGoal : BotWorkPart
    data class AgentsRunning(val count: Long) : BotWorkPart

    // a run that ended: Done, or where it stopped, failed or ended with steps left open
    data object Done : BotWorkPart
    data class EndedAt(val end: BotWorkEnd, val done: Long, val total: Long) : BotWorkPart

    // the busy dot's state, the Harness's own line of what's happening, and when it was last active
    data class Busy(val busy: BotWorkBusy) : BotWorkPart
    data class Activity(val text: String) : BotWorkPart
    data class ActiveAgo(val at: Instant) : BotWorkPart
    data class SeenAgo(val at: Instant) : BotWorkPart

    // what one plan report changed
    data class StepsDone(val count: Int) : BotWorkPart
    data class Added(val count: Int) : BotWorkPart
    data class Skipped(val count: Int) : BotWorkPart
    data class Blocked(val count: Int) : BotWorkPart
    data object Updated : BotWorkPart
}

/** The bar's words: how far along, or how the run ended. Empty where the numbers can't be read. */
internal fun botWorkProgressParts(text: BotWorkIndicatorText): List<BotWorkPart> {
    val progress = text.progress
    val finished = progress.finished
    val total = progress.total
    progress.ended?.let { end ->
        return when {
            end == BotWorkEnd.Done -> listOf(BotWorkPart.Done)
            finished != null && total != null && 0 < total -> listOf(BotWorkPart.EndedAt(end, finished, total))
            else -> listOf()
        }
    }
    return when (progress.kind) {
        BotWorkKind.Steps, BotWorkKind.Count -> buildList {
            if (finished == null || total == null) {
                return listOf()
            }
            add(BotWorkPart.Of(finished, total))
            text.activeBatch?.let { step -> botWorkBatchPart(step)?.let(::add) }
            progress.failed?.takeIf { 0 < it }?.let { add(BotWorkPart.Failed(it)) }
            progress.timeLeftSeconds?.takeIf { 0 < it }?.let { seconds ->
                val left = Duration.ofSeconds(seconds)
                add(
                    if (left < Duration.ofHours(1)) {
                        BotWorkPart.MinutesLeft(maxOf(1, left.toMinutes()))
                    } else {
                        BotWorkPart.HoursLeft(left.toHours())
                    },
                )
            }
        }
        BotWorkKind.OpenEnded -> buildList {
            add(BotWorkPart.Open(progress.open ?: 0))
            progress.done24h?.let { add(BotWorkPart.DoneInDay(it)) }
        }
        BotWorkKind.NoGoal -> buildList {
            add(BotWorkPart.NoGoal)
            progress.open?.takeIf { 0 < it }?.let { add(BotWorkPart.AgentsRunning(it)) }
        }
    }
}

// a batch step's own count, or its items' tally where the plan gives them whole
private fun botWorkBatchPart(step: BotWorkStep): BotWorkPart? {
    val title = step.title?.takeIf { it.isNotBlank() } ?: return null
    val count = step.count
    if (count?.done != null && count.total != null && 0 < count.total) {
        return BotWorkPart.Batch(title, count.done, count.total)
    }
    val finished = step.items?.counts?.finished
    val total = step.items?.total
    return if (finished != null && total != null && 0 < total) BotWorkPart.Batch(title, finished, total) else null
}

/** The line beside the busy dot: its state, what the Harness says is happening, and when it was last active. */
internal fun botWorkActivityParts(activity: BotWorkActivity): List<BotWorkPart> = buildList {
    val busy = activity.displayBusy
    add(BotWorkPart.Busy(busy))
    activity.activity?.trim()?.takeIf { it.isNotEmpty() }?.let { add(BotWorkPart.Activity(botSanitize(it))) }
    val last = activity.lastActive?.let { runCatching { Instant.parse(it) }.getOrNull() }
    if (last != null) {
        when (busy) {
            BotWorkBusy.Idle -> add(BotWorkPart.ActiveAgo(last))
            BotWorkBusy.Offline -> add(BotWorkPart.SeenAgo(last))
            else -> Unit
        }
    }
}

/** What one report changed, as a plan card's title says it: "2 done · 1 added". */
internal fun botWorkChangeParts(counts: BotWorkChangeCounts): List<BotWorkPart> {
    val parts = listOfNotNull(
        counts.done?.takeIf { 0 < it }?.let { BotWorkPart.StepsDone(it) },
        counts.added?.takeIf { 0 < it }?.let { BotWorkPart.Added(it) },
        counts.failed?.takeIf { 0 < it }?.let { BotWorkPart.Failed(it.toLong()) },
        counts.skipped?.takeIf { 0 < it }?.let { BotWorkPart.Skipped(it) },
        counts.blocked?.takeIf { 0 < it }?.let { BotWorkPart.Blocked(it) },
    )
    // a step's title, note, count or place changed, or a step went from the plan
    return parts.ifEmpty { listOf(BotWorkPart.Updated) }
}

/** A step's own numbers on a card or the plan: its batch, or its items' tally and failures. */
internal fun botWorkStepParts(step: BotWorkStep): List<BotWorkPart> {
    val count = step.count
    if (count?.done != null && count.total != null && 0 < count.total) {
        return listOf(BotWorkPart.Of(count.done, count.total))
    }
    val items = step.items ?: return listOf()
    val finished = items.counts?.finished
    val total = items.total
    if (finished == null || total == null || total <= 0) {
        return listOf()
    }
    return listOfNotNull(
        BotWorkPart.Of(finished, total),
        items.counts.failed.takeIf { 0 < it }?.let { BotWorkPart.Failed(it) },
    )
}
