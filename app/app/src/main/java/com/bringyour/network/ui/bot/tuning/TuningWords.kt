package com.bringyour.network.ui.bot.tuning

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.programTime
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.writtenIn
import com.bringyour.sdk.Sdk
import java.text.DecimalFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Another computer's name. */
@Composable
internal fun tuningDeviceName(device: TuningDeviceUi): String = device.name.ifEmpty { stringResource(R.string.remote_harnesses_unnamed) }

/** How another computer is, in the words of the page that lists them all. */
@Composable
internal fun tuningDeviceStatus(status: String): String = stringResource(
    when (status) {
        Sdk.SidecarHarnessWorking -> R.string.bot_harnesses_working
        Sdk.SidecarHarnessReady -> R.string.remote_harnesses_state_reachable
        Sdk.SidecarHarnessDenied -> R.string.bot_run_denied
        Sdk.SidecarHarnessNotAnswering -> R.string.remote_harnesses_state_not_answering
        Sdk.SidecarHarnessStopped -> R.string.bot_harnesses_not_ready
        else -> R.string.remote_harnesses_state_unknown
    },
)

/** Why another computer's tunings can't be read, null where it has no such reason. */
@Composable
internal fun tuningAwayWords(errorId: String, device: TuningDeviceUi?): String? {
    val name = tuningDeviceName(device ?: return null)
    return when (errorId) {
        Sdk.SidecarTuningOldDevice -> stringResource(R.string.tuning_old_device, name)
        Sdk.SidecarThreadLinkNotAnswering -> stringResource(R.string.sidecar_thread_link_not_answering, name)
        Sdk.SidecarThreadLinkStopped -> stringResource(R.string.sidecar_thread_link_stopped, name)
        Sdk.SidecarThreadLinkStoppedCredit -> stringResource(R.string.sidecar_thread_link_stopped_credit, name)
        Sdk.SidecarThreadLinkStoppedHold -> stringResource(R.string.compute_hold)
        Sdk.SidecarThreadLinkDenied -> stringResource(R.string.bot_run_denied)
        else -> null
    }
}

/** The name over the models that stand together. A plan's is its own, and so is a computer's that they run on. */
@Composable
internal fun tuningGroupWords(group: TuningGroupUi, device: TuningDeviceUi?): String = when (group.id) {
    Sdk.SidecarTuningGroupActive -> stringResource(R.string.tuning_group_active)
    Sdk.SidecarTuningGroupYours -> stringResource(R.string.tuning_group_yours)
    Sdk.SidecarTuningGroupPlan -> group.planName.ifEmpty { stringResource(R.string.picker_group_plans) }
    Sdk.SidecarTuningGroupKey -> stringResource(R.string.tuning_group_key)
    Sdk.SidecarTuningGroupComputer -> device?.let { tuningDeviceName(it) } ?: stringResource(R.string.picker_group_device)
    Sdk.SidecarTuningGroupCannot -> stringResource(R.string.tuning_group_cannot)
    else -> stringResource(R.string.tuning_group_balance)
}

/** A model's one line in the list: how its tuning stands, then whose settings it uses. */
@Composable
internal fun tuningRowWords(row: TuningRowUi, device: TuningDeviceUi?, locale: Locale): String? = kitFacts(
    when (row.state) {
        Sdk.SidecarTuningRunning -> tuningRunsWords(row.runs, row.likelyAll)
        Sdk.SidecarTuningPaused -> tuningPauseWords(row.pauseId, row.untilMillis, device, locale)
        Sdk.SidecarTuningBetter -> stringResource(R.string.tuning_better)
        Sdk.SidecarTuningNoBetter -> stringResource(R.string.tuning_no_better)
        Sdk.SidecarTuningCantTell -> stringResource(R.string.tuning_cant_tell)
        Sdk.SidecarTuningEnded -> stringResource(R.string.tuning_ended)
        Sdk.SidecarTuningCannot -> tuningWhyNotWords(row.whyNotId, row.whyNot, row.pays)
        else -> null
    },
    when {
        row.inUseDay.isEmpty() -> null
        row.staleId.isEmpty() -> stringResource(R.string.tuning_yours, tuningDay(row.inUseDay, locale))
        else -> tuningStaleWords(row.staleId, row.name)
    },
    row.providerName.ifEmpty { null },
)

/** "Runs: 84 of about 300". */
@Composable
internal fun tuningRunsWords(runs: Int, likelyAll: Int): String =
    stringResource(R.string.tuning_runs, kitCount(runs), kitCount(likelyAll))

/** "Runs: 84 of about 300 · Used $4.10 of $25 · about 90 min left". A run that was cut off counts as used too. */
@Composable
internal fun tuningProgressWords(progress: TuningProgressUi, running: Boolean, locale: Locale): String = kitFacts(
    tuningRunsWords(progress.runs, progress.runs + progress.likelyRuns),
    if (progress.charged) {
        stringResource(R.string.tuning_used, kitMoney(progress.used, KitMoney.Balance, locale), kitMoney(progress.limit, KitMoney.Balance, locale))
    } else {
        stringResource(R.string.tuning_used, kitCount(progress.used), kitCount(progress.limit))
    },
    if (running && 0 < progress.likelySeconds) {
        stringResource(R.string.program_status_time_left, workDuration(progress.likelySeconds, locale))
    } else {
        null
    },
).orEmpty()

/** Why a tuning stands still, and when it goes on where that is known. */
@Composable
internal fun tuningPauseWords(pauseId: String, untilMillis: Long, device: TuningDeviceUi?, locale: Locale): String = when (pauseId) {
    Sdk.SidecarTuningPauseStopped -> stringResource(R.string.tuning_pause_stopped)
    Sdk.SidecarTuningPauseAway -> stringResource(R.string.tuning_pause_away)
    Sdk.SidecarTuningPauseRestarted -> stringResource(R.string.tuning_pause_restarted)
    Sdk.SidecarTuningPauseLimit -> stringResource(R.string.tuning_pause_limit)
    Sdk.SidecarTuningPausePlanLimit -> if (0 < untilMillis) {
        stringResource(R.string.tuning_pause_plan_until, programTime(untilMillis, locale))
    } else {
        stringResource(R.string.tuning_pause_plan)
    }
    Sdk.SidecarTuningPauseBalance -> stringResource(R.string.tuning_pause_balance)
    Sdk.SidecarTuningPauseKeyLimit -> stringResource(R.string.tuning_pause_key_limit)
    Sdk.SidecarTuningPauseRefused -> stringResource(R.string.tuning_pause_refused)
    Sdk.SidecarTuningPauseOutage -> stringResource(R.string.tuning_pause_outage)
    Sdk.SidecarTuningPauseLost -> stringResource(R.string.tuning_pause_lost)
    Sdk.SidecarTuningPauseTurn -> stringResource(R.string.tuning_pause_turn)
    Sdk.SidecarTuningPauseComputer ->
        device?.let { stringResource(R.string.tuning_pause_device, tuningDeviceName(it)) } ?: stringResource(R.string.tuning_pause_computer)
    else -> stringResource(R.string.burner_paused)
}

/** Why a model can't be tuned. The core's own words stand where a reason has none here. */
@Composable
internal fun tuningWhyNotWords(whyNotId: String, whyNot: String, pays: String): String = when (whyNotId) {
    Sdk.SidecarTuningWhyNotProgram -> stringResource(R.string.tuning_why_program)
    Sdk.SidecarTuningWhyNotTools -> stringResource(R.string.tuning_why_tools)
    Sdk.SidecarTuningWhyNotPrice ->
        stringResource(if (pays == Sdk.SidecarTuningPaysKey) R.string.tuning_why_price_key else R.string.tuning_why_price)
    Sdk.SidecarTuningWhyNotGone -> stringResource(R.string.picker_group_gone)
    else -> whyNot.ifEmpty { stringResource(R.string.sidecar_state_unavailable) }
}

/** Why the person's settings don't count now. */
@Composable
internal fun tuningStaleWords(staleId: String, name: String): String = when (staleId) {
    Sdk.SidecarTuningStaleDevice -> stringResource(R.string.tuning_stale_device, name)
    Sdk.SidecarTuningStaleOther -> stringResource(R.string.tuning_stale_other)
    else -> stringResource(R.string.tuning_stale)
}

/** What pays for a tuning, said before it starts and on the model's page. */
@Composable
internal fun tuningPaysWords(pays: String, planName: String, device: TuningDeviceUi?): String? = when (pays) {
    Sdk.SidecarTuningPaysPlan -> stringResource(R.string.tuning_pays_plan, planName)
    Sdk.SidecarTuningPaysKey -> stringResource(R.string.tuning_pays_key)
    Sdk.SidecarTuningPaysBalance -> stringResource(R.string.tuning_pays_balance)
    Sdk.SidecarTuningPaysComputer ->
        device?.let { stringResource(R.string.tuning_pays_device, tuningDeviceName(it)) } ?: stringResource(R.string.tuning_pays_computer)
    else -> null
}

/** What one setting does, null for one that this app doesn't know. */
@Composable
internal fun tuningSettingWords(name: String): String? = when (name) {
    "effort" -> stringResource(R.string.models_effort)
    "parse_gates" -> stringResource(R.string.tuning_set_parse_gates)
    "fresh_retries" -> stringResource(R.string.tuning_set_fresh_retries)
    "guards" -> stringResource(R.string.tuning_set_guards)
    "batch_reminders" -> stringResource(R.string.tuning_set_batch_reminders)
    "teacher_pack" -> stringResource(R.string.tuning_set_teacher_pack)
    "tuned_prompt" -> stringResource(R.string.tuning_set_tuned_prompt)
    else -> null
}

/** Why the last act wasn't done. */
@Composable
internal fun tuningFailedWords(ui: ModelTuningUi): String = when (ui.failedReason) {
    Sdk.SidecarTuningOffline -> stringResource(R.string.bot_thr_offline)
    Sdk.SidecarTuningChanged -> stringResource(R.string.tuning_failed_changed)
    Sdk.SidecarTuningUnreachable -> stringResource(R.string.tuning_failed_unreachable, ui.device?.let { tuningDeviceName(it) }.orEmpty())
    Sdk.SidecarTuningLimitInvalid -> stringResource(tuningLimitWords(ui.start?.charged ?: (ui.progress?.charged == true)))
    else -> kitFacts(stringResource(R.string.tuning_failed), ui.failedDetail.ifEmpty { null }).orEmpty()
}

/** What a limit has to be: money is written with a point in every language, as the sdk reads it. */
@StringRes
internal fun tuningLimitWords(charged: Boolean): Int = if (charged) R.string.tuning_failed_limit_money else R.string.tuning_failed_limit_runs

/** A day that comes as 2026-12-24, as the person's calendar writes it. */
internal fun tuningDay(day: String, locale: Locale): String = runCatching { LocalDate.parse(day) }.getOrNull()
    ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).writtenIn(locale)) ?: day

/** "−25%", "+13%": a change always has its sign. */
internal fun tuningChange(percent: Int, locale: Locale): String {
    val format = NumberFormat.getPercentInstance(locale)
    if (format is DecimalFormat && 0 < percent) format.positivePrefix = "+" + format.positivePrefix
    return format.format(percent / 100.0)
}
