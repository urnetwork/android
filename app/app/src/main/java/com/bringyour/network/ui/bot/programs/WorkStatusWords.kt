package com.bringyour.network.ui.bot.programs

import android.icu.text.DateFormat
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.TimeZone
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitCutFacts
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitFactsLine
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitProgressBar
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

/**
 * A run's progress, then whether anything works on it now: the bar and its
 * words, and the dot and its words. One that has no run, or could not be
 * read, says so in one line. One without a plan has what it did so far in
 * place of the plan's words. [page] is the run's own page, which says all of
 * that, also beside a plan.
 */
@Composable
internal fun WorkStatusLines(status: WorkStatus, modifier: Modifier = Modifier, short: Boolean = false, page: Boolean = false) {
    val words = workProgressWords(status, page)
    val dot = workDot(status.activityId)
    val activity = workActivityWords(status)
    // a bar beside no words is called what it stands for
    val bar = words.ifEmpty { stringResource(R.string.bot_work_no_goal_reported) }
    // in a list one line, which keeps what matters most where there is no room for all
    val facts = if (status.noPlan && !page) KitCutFacts(workNoPlanFacts(status), workNoPlanFacts(status, narrow = true)) else null
    when {
        dot != null && !status.over -> KitProgressLines(status.progress, dot, words, modifier, activity, short, bar, facts)
        status.progress == null -> if (words.isNotEmpty()) Text(words, modifier, style = KitType.detail, color = TextMuted)
        // how it ended, or an activity that isn't known: no dot says either
        else -> Column(modifier, verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            KitProgressBar(status.progress, bar, Modifier.padding(vertical = KitSpace.xs))
            when {
                words.isEmpty() -> Unit
                facts != null -> KitFactsLine(facts, Modifier.clearAndSetSemantics {})
                else -> Text(words, style = KitType.detail, color = TextMuted, modifier = Modifier.clearAndSetSemantics {})
            }
        }
    }
    if (page && !status.noPlan) kitFacts(workCountWords(status.counts, page = true))?.let { KitNote(it) }
}

/**
 * Over a run without a plan (T1), one line alone and no bar: "Working · 12
 * files read · 3 written · 41 tool calls". A screen reader hears it whole and
 * as one sentence, and isn't told each time that it changes.
 */
@Composable
internal fun WorkNoPlanLine(status: WorkStatus, modifier: Modifier = Modifier) {
    val state = if (status.over) null else workActivityWord(status.activityId)
    val whole = listOfNotNull(state, if (state == null) null else workSinceWords(status)) + workNoPlanFacts(status)
    val facts = KitCutFacts(whole, listOfNotNull(state) + workNoPlanFacts(status, narrow = true))
    Row(
        modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state != null) workDot(status.activityId)?.let { KitDotMark(it) }
        KitFactsLine(facts)
    }
}

/** Whether the line over a run without a plan says anything of it: it works or waits, or it did something. */
internal fun workNoPlanShows(status: WorkStatus): Boolean =
    status.activityId == Sdk.SidecarWorkActivityWorking || status.activityId == Sdk.SidecarWorkActivityWaiting || workCountParts(status.counts).isNotEmpty()

/** "12 files read", "3 written", "41 tool calls", "1 approval waiting": none where the run's device says nothing. */
@Composable
internal fun workCountWords(counts: WorkCounts?, page: Boolean = false, narrow: Boolean = false): List<String> =
    workCountParts(counts, page, narrow).map { (counted, value) ->
        val count = value.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        pluralStringResource(
            when (counted) {
                WorkCounted.FilesRead -> R.plurals.run_counts_files_read
                WorkCounted.FilesWritten -> R.plurals.run_counts_files_written
                WorkCounted.Written -> R.plurals.run_counts_written
                WorkCounted.FilesOpen -> R.plurals.run_counts_files_open
                WorkCounted.Open -> R.plurals.run_counts_open
                WorkCounted.ToolCalls -> R.plurals.run_counts_tool_calls
                WorkCounted.ApprovalsWaiting -> R.plurals.run_counts_approvals_waiting
                WorkCounted.ApprovalsGiven -> R.plurals.run_counts_approvals_given
                WorkCounted.ApprovalsRefused -> R.plurals.run_counts_approvals_refused
            },
            count, count,
        )
    }

/** What stands for a run without a plan: how it ended once it is over, what it did, and its agents at work. */
@Composable
private fun workNoPlanFacts(status: WorkStatus, page: Boolean = false, narrow: Boolean = false): List<String> = listOfNotNull(
    workOutcomeWord(status.outcomeId),
    *workCountWords(status.counts, page, narrow).toTypedArray(),
    status.agentsRunning?.takeIf { 0 < it && !status.over }?.let { pluralStringResource(R.plurals.program_status_agents_running, it.toInt(), it.toInt()) },
)

/**
 * "12 of 20 · 1 failed · about 10 min left", "5 open · 14 done in 24 h", "Stopped at 9 of 20", "No runs yet", and
 * without a plan "12 files read · 3 written", empty before it did anything. [page] is the run's own page.
 */
@Composable
internal fun workProgressWords(status: WorkStatus, page: Boolean = false): String {
    val locale = LocalConfiguration.current.locales[0]
    when (status.stateId) {
        Sdk.SidecarWorkLoading -> return stringResource(R.string.program_status_loading)
        Sdk.SidecarWorkNoRuns -> return stringResource(R.string.program_status_no_runs)
        Sdk.SidecarWorkRun -> Unit
        else -> return stringResource(R.string.program_status_unavailable)
    }
    val outcome = workOutcomeWord(status.outcomeId)
    val failed = if (status.failed == 0L) null else {
        stringResource(R.string.program_status_failed_count, locale.count(status.failed))
    }
    return when (status.kindId) {
        Sdk.SidecarWorkKindSteps, Sdk.SidecarWorkKindCount -> {
            val counted = stringResource(R.string.program_status_progress_count, locale.count(status.finished), locale.count(status.total))
            val count = if (status.unit.isEmpty()) counted else {
                stringResource(R.string.program_status_count_with_unit, counted, untrusted(status.unit))
            }
            kitFacts(
                when {
                    outcome == null -> count
                    status.outcomeId == Sdk.SidecarWorkOutcomeDone -> outcome
                    else -> stringResource(R.string.program_status_outcome_at_count, outcome, count)
                },
                failed,
                if (status.added == 0L) null else pluralStringResource(R.plurals.bot_work_added, status.added.toInt(), status.added.toInt()),
                if (status.over) null else workTimeLeft(status.timeLeftSeconds, locale),
            ).orEmpty()
        }
        Sdk.SidecarWorkKindOpenEnded -> outcome ?: kitFacts(
            status.open?.let { stringResource(R.string.program_status_open_steps, locale.count(it)) },
            status.doneInDay?.let { stringResource(R.string.program_status_recent_steps, locale.count(it), locale.count(24)) },
        ) ?: stringResource(R.string.program_status_no_end)
        Sdk.SidecarWorkKindNoGoal -> kitFacts(workNoPlanFacts(status, page)).orEmpty()
        else -> outcome ?: stringResource(R.string.program_status_progress_unavailable)
    }
}

/** What it does now in one word; null where that isn't known, which is neither idle nor offline. */
@Composable
internal fun workActivityWord(activityId: String): String? = when (activityId) {
    Sdk.SidecarWorkActivityWorking -> stringResource(R.string.program_status_working)
    Sdk.SidecarWorkActivityWaiting -> stringResource(R.string.program_status_waiting)
    Sdk.SidecarWorkActivityIdle -> stringResource(R.string.program_status_idle)
    Sdk.SidecarWorkActivityOffline -> stringResource(R.string.program_status_offline)
    else -> null
}

/** "Waited 4 min for an approval": something it has waited for, a minute or more. */
@Composable
internal fun workWaitWords(wait: WorkWait, nowMillis: Long = System.currentTimeMillis()): String {
    val minutes = ((nowMillis - wait.startedAtMillis) / 60_000).coerceAtLeast(1)
    return waitedWords(wait.causeId, workDuration(minutes * 60, LocalConfiguration.current.locales[0]))
}

/** How long a run waited, [time], and for what: one sentence for each cause the core has, and only the time for one it doesn't have yet. */
@Composable
internal fun waitedWords(causeId: String, time: String): String = stringResource(
    when (causeId) {
        "person" -> R.string.bot_waited_person
        "approval" -> R.string.bot_waited_approval
        "job" -> R.string.bot_waited_job
        "agent" -> R.string.bot_waited_agent
        "provider" -> R.string.bot_waited_provider
        "store" -> R.string.bot_waited_store
        "session" -> R.string.bot_waited_session
        "device" -> R.string.bot_waited_device
        "key" -> R.string.bot_waited_key
        "host" -> R.string.bot_waited_host
        else -> R.string.bot_waited_other
    },
    time,
)

/** "Working · running go test · 3 running", "Offline · last seen 9 min. ago"; null where it isn't known. */
@Composable
internal fun workActivityWords(status: WorkStatus): String? {
    val word = workActivityWord(status.activityId) ?: return null
    return kitFacts(
        word,
        untrusted(status.activityText),
        workSinceWords(status),
        if (status.extraRuns == 0L) null else {
            pluralStringResource(R.plurals.program_status_extra_runs, status.extraRuns.toInt(), status.extraRuns.toInt())
        },
    )
}

/** Since when it does nothing, or isn't seen: at work, the last thing it did is now. */
@Composable
private fun workSinceWords(status: WorkStatus): String? {
    val sinceId = when (status.activityId) {
        Sdk.SidecarWorkActivityIdle -> R.string.program_status_active_time
        Sdk.SidecarWorkActivityOffline -> R.string.bot_work_seen_ago
        else -> return null
    }
    return if (status.lastActiveAtMillis == 0L) null else stringResource(sinceId, pageTime(status.lastActiveAtMillis))
}

@Composable
internal fun workOutcomeWord(outcomeId: String): String? = when (outcomeId) {
    Sdk.SidecarWorkOutcomeDone -> stringResource(R.string.program_status_completed)
    Sdk.SidecarWorkOutcomeStopped -> stringResource(R.string.program_status_stopped)
    Sdk.SidecarWorkOutcomeFailed -> stringResource(R.string.program_status_failed)
    Sdk.SidecarWorkOutcomeEnded -> stringResource(R.string.program_status_ended)
    else -> null
}

// the sdk rounds its guess: this only names the unit it is whole in
@Composable
private fun workTimeLeft(seconds: Long, locale: Locale): String? =
    if (seconds <= 0) null else stringResource(R.string.program_status_time_left, workDuration(seconds, locale))

/** "10 min", "2 h": a length of time in the largest unit it is a whole number of. */
internal fun workDuration(seconds: Long, locale: Locale): String = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(
    when {
        seconds % 86_400 == 0L -> Measure(seconds / 86_400, MeasureUnit.DAY)
        seconds % 3_600 == 0L -> Measure(seconds / 3_600, MeasureUnit.HOUR)
        seconds % 60 == 0L -> Measure(seconds / 60, MeasureUnit.MINUTE)
        else -> Measure(seconds, MeasureUnit.SECOND)
    },
)

internal fun Locale.count(value: Long): String = NumberFormat.getIntegerInstance(this).format(value)

/** Words someone else wrote inside the app's own: kept in their own direction, and never read as part of the sentence. */
internal fun untrusted(text: String): String =
    if (text.isEmpty()) text else BidiFormatter.getInstance().unicodeWrap(text, TextDirectionHeuristics.FIRSTSTRONG_LTR)

/** A moment as the person's calendar and clock write it: "Dec 29, 07:00", with the year where it is another. */
internal fun programTime(millis: Long, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String {
    val sameYear = Instant.ofEpochMilli(millis).atZone(zone).year == ZonedDateTime.now(zone).year
    return DateFormat.getInstanceForSkeleton(if (sameYear) "MMMdjm" else "yMMMdjm", locale)
        .apply { timeZone = TimeZone.getTimeZone(zone.id) }
        .format(Date(millis))
}
