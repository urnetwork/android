package com.bringyour.network.ui.bot.programs

import android.icu.text.ListFormatter
import android.icu.text.MeasureFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.BidiFormatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.R
import java.text.NumberFormat
import java.util.Locale

private data class ProgramStatusWords(val visible: String, val accessible: String = visible)

internal data class ProgramRowSummaryWords(
    val goal: String?,
    val progress: String,
    val activity: String?,
    val attention: String?,
    val additionalRuns: String?,
    val spoken: String,
)

private data class ProgramTimeUnits(val minute: Long = 60L, val hour: Long = 3600L, val day: Long = 86400L)

@Composable
internal fun programRowSummaryWords(status: ProgramRowStatusPresentation.Summary, locale: Locale): ProgramRowSummaryWords {
    val progress = status.progress
    val goal = when (progress) {
        is ProgramProgressPresentation.Finite -> progress.goal
        is ProgramProgressPresentation.OpenEnded -> progress.goal
        else -> null
    }
    val words = programProgressWords(progress, status.outcome, locale)
    val activity = status.activity?.let { programActivityWords(it, locale) }
    val attention = status.needsYou?.let {
        if (status.activity == ProgramRunActivity.Working) {
            programAttentionWords(it, locale).copy(visible = stringResource(R.string.bot_wait_waiting_on_you, it))
        } else {
            programAttentionWords(it, locale)
        }
    }
    val additional = status.additionalRuns?.let {
        pluralStringResource(R.plurals.program_status_extra_runs, it, it)
    }
    val noEnd = if (progress is ProgramProgressPresentation.OpenEnded || progress is ProgramProgressPresentation.NoGoal) {
        stringResource(R.string.program_status_no_end)
    } else null
    val details = formatProgramList(listOfNotNull(words.accessible.takeIf { it.isNotEmpty() }, noEnd), locale)
    val spokenProgress = if (progress == null) details else {
        stringResource(R.string.program_status_progress_label, details)
    }
    return ProgramRowSummaryWords(
        goal = goal,
        progress = words.visible,
        activity = activity?.visible,
        attention = attention?.visible,
        additionalRuns = additional,
        spoken = formatProgramList(listOfNotNull(goal, spokenProgress, activity?.accessible, attention?.accessible, additional), locale),
    )
}

@Composable
private fun programProgressWords(
    progress: ProgramProgressPresentation?,
    outcome: ProgramRunOutcome?,
    locale: Locale,
): ProgramStatusWords {
    if (outcome != null && progress !is ProgramProgressPresentation.Finite) {
        return ProgramStatusWords(programOutcomeWord(outcome))
    }
    return when (progress) {
        null -> ProgramStatusWords(stringResource(R.string.program_status_progress_unavailable))
        is ProgramProgressPresentation.Finite -> finiteProgramWords(progress, outcome, locale)
        is ProgramProgressPresentation.OpenEnded -> {
            val open = progress.open?.let { stringResource(R.string.program_status_open_steps, locale.integer(it)) }
            val done = progress.doneIn24Hours?.let {
                stringResource(R.string.program_status_recent_steps, locale.integer(it), locale.integer(24))
            }
            combineProgramWords(listOfNotNull(open, done), locale)
        }
        is ProgramProgressPresentation.NoGoal -> {
            val goal = stringResource(R.string.program_status_no_goal)
            val agents = progress.agentsRunning?.let {
                pluralStringResource(R.plurals.program_status_agents_running, it, it)
            }
            combineProgramWords(listOfNotNull(goal, agents), locale)
        }
    }
}

@Composable
private fun finiteProgramWords(
    progress: ProgramProgressPresentation.Finite,
    outcome: ProgramRunOutcome?,
    locale: Locale,
): ProgramStatusWords {
    val finished = locale.integer(progress.finished)
    val total = locale.integer(progress.total)
    val count = stringResource(R.string.program_status_progress_count, finished, total)
    val unit = progress.unit
    val countWithUnit = if (unit == null) count else {
        val bidi = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
        stringResource(R.string.program_status_count_with_unit, count, bidi.unicodeWrap(unit))
    }
    val failure = progress.failed.takeIf { it > 0 }?.let {
        stringResource(R.string.program_status_failed_count, locale.integer(it))
    }

    if (outcome != null) {
        val result = programOutcomeWord(outcome)
        val label = if (outcome == ProgramRunOutcome.Done) result else {
            stringResource(R.string.program_status_outcome_at_count, result, countWithUnit)
        }
        return combineProgramWords(listOfNotNull(label, failure), locale)
    }

    val stepSpeech = if (progress.countsSteps) {
        val totalSteps = progress.total.toInt()
        pluralStringResource(R.plurals.program_status_steps_done, totalSteps, finished, totalSteps)
    } else countWithUnit
    val estimate = progress.timeLeftSeconds
    val visualEta = estimate?.let {
        stringResource(R.string.program_status_time_left, estimatedProgramDuration(it, locale, MeasureFormat.FormatWidth.SHORT))
    }
    val spokenEta = estimate?.let {
        stringResource(R.string.program_status_time_left, estimatedProgramDuration(it, locale, MeasureFormat.FormatWidth.WIDE))
    }
    return ProgramStatusWords(
        visible = listOfNotNull(countWithUnit, failure, visualEta).joinToString(" · "),
        accessible = ListFormatter.getInstance(locale).format(listOfNotNull(stepSpeech, failure, spokenEta)),
    )
}

@Composable
private fun programOutcomeWord(outcome: ProgramRunOutcome): String = stringResource(
    when (outcome) {
        ProgramRunOutcome.Done -> R.string.program_status_completed
        ProgramRunOutcome.Stopped -> R.string.program_status_stopped
        ProgramRunOutcome.Failed -> R.string.program_status_failed
        ProgramRunOutcome.Ended -> R.string.program_status_ended
    },
)

@Composable
private fun programActivityWords(activity: ProgramRunActivity, locale: Locale): ProgramStatusWords {
    val title = stringResource(
        when (activity) {
            ProgramRunActivity.Working -> R.string.program_status_working
            ProgramRunActivity.Waiting -> R.string.program_status_waiting
            is ProgramRunActivity.Idle -> R.string.program_status_idle
            is ProgramRunActivity.Offline -> R.string.program_status_offline
        },
    )
    val relative = when (activity) {
        is ProgramRunActivity.Idle -> activity.activeSecondsAgo?.let {
            stringResource(R.string.program_status_active_time, relativeProgramTime(it, locale))
        }
        is ProgramRunActivity.Offline -> activity.seenSecondsAgo?.let {
            stringResource(R.string.manage_devices_last_seen, relativeProgramTime(it, locale))
        }
        else -> null
    }
    return combineProgramWords(listOfNotNull(title, relative), locale)
}

@Composable
private fun programAttentionWords(count: Int, locale: Locale) = ProgramStatusWords(
    visible = stringResource(R.string.program_status_needs_you, locale.integer(count)),
    accessible = pluralStringResource(R.plurals.program_status_attention_requests, count, count),
)

private fun combineProgramWords(parts: List<String>, locale: Locale): ProgramStatusWords = ProgramStatusWords(
    visible = parts.joinToString(" · "),
    accessible = formatProgramList(parts, locale),
)

private fun formatProgramList(parts: List<String>, locale: Locale): String =
    if (parts.isEmpty()) "" else ListFormatter.getInstance(locale).format(parts)

private fun Locale.integer(value: Number): String = NumberFormat.getIntegerInstance(this).format(value)

private fun estimatedProgramDuration(seconds: Long, locale: Locale, width: MeasureFormat.FormatWidth): String {
    val units = ProgramTimeUnits()
    // The authorized estimate is already rounded. Preserve that quantity while choosing its display unit.
    val measure = when {
        seconds % units.hour == 0L -> Measure(seconds / units.hour, MeasureUnit.HOUR)
        seconds % units.minute == 0L -> Measure(seconds / units.minute, MeasureUnit.MINUTE)
        else -> Measure(seconds, MeasureUnit.SECOND)
    }
    return MeasureFormat.getInstance(locale, width).format(measure)
}

private fun relativeProgramTime(secondsAgo: Long, locale: Locale): String {
    val units = ProgramTimeUnits()
    val (elapsed, unit) = when {
        secondsAgo >= units.day -> secondsAgo / units.day to RelativeDateTimeFormatter.RelativeUnit.DAYS
        secondsAgo >= units.hour -> secondsAgo / units.hour to RelativeDateTimeFormatter.RelativeUnit.HOURS
        secondsAgo >= units.minute -> secondsAgo / units.minute to RelativeDateTimeFormatter.RelativeUnit.MINUTES
        else -> secondsAgo to RelativeDateTimeFormatter.RelativeUnit.SECONDS
    }
    return RelativeDateTimeFormatter.getInstance(locale)
        .format(elapsed.toDouble(), RelativeDateTimeFormatter.Direction.LAST, unit)
}
