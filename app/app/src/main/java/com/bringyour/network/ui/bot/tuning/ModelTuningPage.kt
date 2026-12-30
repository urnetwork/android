package com.bringyour.network.ui.bot.tuning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.FormField
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Locale

/**
 * One model: how its tuning stands, what it found, and the settings in use.
 * The page that sends a result stands in its place while that is open. [named]
 * where no bar over it says the model's name.
 */
@Composable
internal fun ModelTuningPage(ui: ModelTuningUi, actions: ModelTuningActions, openSupport: (() -> Unit)?, host: SidecarHostState, named: Boolean) {
    if (ui.send != null) {
        TuningSendPage(ui, ui.send, actions, openSupport, host, named)
        return
    }
    val locale = LocalConfiguration.current.locales[0]
    val gone = stringResource(R.string.picker_group_gone)
    val away = tuningAwayWords(ui.read.errorId, ui.device)
    val words = pageWords(ui.read, host, empty = gone, failed = away ?: stringResource(R.string.models_unread), unavailable = away)
    val current = stringResource(R.string.overrun_active)
    KitColumn {
        if (named) title(ui.name, "name")
        if (ui.fullName.isNotEmpty()) note(ui.fullName, "full")
        ui.device?.let { group("device") { DeviceRow(it) } }
        failed(ui, actions)
        read(ui.read.shown, words, actions::refresh) {
            block("state") { TuningState(ui, actions, locale) }
            ui.result?.let { result(it, ui.state, locale) }
            title(current, "current")
            group("settings") { InUse(ui, actions, locale) }
            if (ui.canForget || ui.act == Sdk.SidecarTuningActForget) group("forget") { ForgetRow(ui, actions) }
        }
    }
}

/** The other computer that runs what the page shows, and whether it answers. */
@Composable
private fun DeviceRow(device: TuningDeviceUi) {
    val away = device.status == Sdk.SidecarHarnessNotAnswering
    KitRow(
        title = tuningDeviceName(device),
        supporting = stringResource(R.string.bot_agent_runs_on),
        end = if (away) KitEnd.Status(KitDot.Offline, tuningDeviceStatus(device.status)) else KitEnd.None,
    )
}

/** Why the last act wasn't done, until the person has read it. A form over the page says its own, and so does the limit's field. */
private fun KitColumnScope.failed(ui: ModelTuningUi, actions: ModelTuningActions) {
    if (ui.failedAct.isEmpty() || ui.start != null) return
    if (ui.needsLimit && ui.failedReason == Sdk.SidecarTuningLimitInvalid) return
    block("failed") {
        KitMessage(
            tuningFailedWords(ui),
            action = KitAction(stringResource(R.string.got_it), onClick = actions::clearFailed),
            inCard = true,
        )
    }
}

/** Where the model stands, and the one thing to do next. */
@Composable
private fun TuningState(ui: ModelTuningUi, actions: ModelTuningActions, locale: Locale) {
    var limit by rememberSaveable(ui.tuningId, ui.goOnLimitText) { mutableStateOf(ui.goOnLimitText) }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        ui.progress?.takeIf { ui.state == Sdk.SidecarTuningRunning || ui.state == Sdk.SidecarTuningPaused }?.let { ProgressCard(ui, it, locale) }
        when (ui.state) {
            Sdk.SidecarTuningElsewhere -> KitNote(stringResource(R.string.tuning_elsewhere))
            Sdk.SidecarTuningCannot -> KitMessage(tuningWhyNotWords(ui.whyNotId, ui.whyNot, ui.pays), inCard = true)
            Sdk.SidecarTuningRunning -> KeepOpen(ui.pausesAway, ui.progress?.charged == true)
            Sdk.SidecarTuningPaused -> {
                if (ui.updated) KitNote(stringResource(R.string.tuning_updated_app))
                if (ui.firstActId == Sdk.SidecarTuningActGoOn) GoOn(ui, limit, locale) { limit = it }
            }
            Sdk.SidecarTuningReady -> {
                KitNote(stringResource(R.string.tuning_line))
                tuningPaysWords(ui.pays, ui.planName, ui.device)?.let { KitNote(it) }
            }
            else -> Verdict(ui)
        }
        if (ui.busyName.isNotEmpty()) KitNote(stringResource(R.string.tuning_busy, ui.busyName))
        TuningAct(ui, ui.secondActId, KitWeight.Secondary, limit, actions)
        // Stop is never the filled one
        TuningAct(ui, ui.firstActId, if (ui.firstActId == Sdk.SidecarTuningActStop) KitWeight.Secondary else KitWeight.Primary, limit, actions)
        ui.result?.takeIf { ui.state in FOUND }?.let { Sending(it, actions) }
        // under a paused and under an ended one
        ui.unfinished?.let { Unfinished(ui.tuningId, it, actions) }
    }
}

/** What a tuning without a result measured, which can still be sent: the page that sends is the one a result has. */
@Composable
private fun Unfinished(tuningId: String, unfinished: TuningUnfinishedUi, actions: ModelTuningActions) {
    KitNote(stringResource(R.string.tuning_unfinished))
    if (unfinished.canSend) {
        KitButton(KitAction(stringResource(R.string.tuning_send_title)) { actions.openSend(tuningId) }, KitWeight.Text)
    }
    if (unfinished.sentDay.isNotEmpty()) {
        KitNote(stringResource(R.string.tuning_sent, tuningDay(unfinished.sentDay, LocalConfiguration.current.locales[0])))
    }
}

// the states that stand on a result
private val FOUND = setOf(Sdk.SidecarTuningBetter, Sdk.SidecarTuningNoBetter, Sdk.SidecarTuningCantTell, Sdk.SidecarTuningEnded)

/** One act at the page's foot, [act] a Sdk.SidecarTuningAct* value. None for one that this app doesn't know. */
@Composable
private fun TuningAct(ui: ModelTuningUi, act: String, weight: KitWeight, limit: String, actions: ModelTuningActions) {
    val action = when (act) {
        Sdk.SidecarTuningActStop -> KitAction(stringResource(R.string.bot_run_stop), enabled = ui.act.isEmpty()) { actions.stop(ui.tuningId) }
        Sdk.SidecarTuningActGoOn -> KitAction(stringResource(R.string.continue_txt), enabled = ui.canGoOn) { actions.goOn(ui.tuningId, if (ui.needsLimit) limit else "") }
        Sdk.SidecarTuningActUse -> ui.result?.let { KitAction(stringResource(R.string.tuning_use), enabled = it.canUse) { actions.use(it.tuningId) } }
        // its button opens the form, which is what begins
        Sdk.SidecarTuningActBegin -> {
            val again = ui.tuningId.isNotEmpty() || ui.inUse != null
            KitAction(stringResource(if (again) R.string.tuning_again else R.string.tuning_start), onClick = actions::openStart)
        }
        else -> null
    } ?: return
    KitButton(action, weight, fill = true, busy = act != Sdk.SidecarTuningActBegin && ui.act == act)
}

@Composable
private fun ProgressCard(ui: ModelTuningUi, progress: TuningProgressUi, locale: Locale) {
    val running = ui.state == Sdk.SidecarTuningRunning
    KitGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
            KitProgressLines(
                kitProgress(progress.runs.toLong(), 0, (progress.runs + progress.likelyRuns).toLong()),
                if (running) KitDot.Working else KitDot.Waiting,
                tuningProgressWords(progress, running, locale),
                activity = if (running) null else tuningPauseWords(ui.pauseId, ui.untilMillis, ui.device, locale),
            )
        }
    }
}

/** What going on with a paused tuning costs, and a higher limit where it reached the one it had. */
@Composable
private fun GoOn(ui: ModelTuningUi, limit: String, locale: Locale, onLimit: (String) -> Unit) {
    ui.progress?.takeIf { it.charged && 0 < it.mostNanoUsd }?.let {
        KitGroup { KitFacts(listOf(KitFact(stringResource(R.string.tuning_cost_left), aboutMostMoney(it.likelyNanoUsd, it.mostNanoUsd, locale)))) }
    }
    if (!ui.needsLimit) return
    // another suggestion is another field: this one keeps its own text
    key(ui.tuningId, ui.goOnLimitText) {
        LimitField(ui.progress?.charged == true, limit, invalid = ui.failedReason == Sdk.SidecarTuningLimitInvalid, onChange = onLimit)
    }
}

/** The most that the tuning may use: money, or runs where a plan or this device pays. */
@Composable
private fun LimitField(charged: Boolean, limit: String, invalid: Boolean, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        FormField(
            stringResource(if (charged) R.string.tuning_limit_money else R.string.tuning_limit_runs), limit, onChange,
            keyboard = if (charged) KeyboardType.Decimal else KeyboardType.Number,
            note = if (invalid) stringResource(tuningLimitWords(charged)) else null,
        )
        KitNote(stringResource(R.string.tuning_limit_line))
    }
}

/** What a finished tuning says. */
@Composable
private fun Verdict(ui: ModelTuningUi) = Text(
    stringResource(
        when (ui.state) {
            Sdk.SidecarTuningBetter -> R.string.tuning_better
            Sdk.SidecarTuningNoBetter -> R.string.tuning_no_better
            Sdk.SidecarTuningCantTell -> R.string.tuning_cant_tell
            else -> R.string.tuning_ended
        },
    ),
    style = KitType.heading, color = TextPrimary,
)

/** The sending of what was measured, or the day it was sent. */
@Composable
private fun Sending(result: TuningResultUi, actions: ModelTuningActions) {
    if (result.sentDay.isNotEmpty()) {
        KitNote(stringResource(R.string.tuning_sent, tuningDay(result.sentDay, LocalConfiguration.current.locales[0])))
    } else if (result.canSend) {
        KitButton(KitAction(stringResource(R.string.tuning_send_title)) { actions.openSend(result.tuningId) }, KitWeight.Text)
    }
}

/** What was measured, on both sides, and always what that covers. */
private fun KitColumnScope.result(result: TuningResultUi, state: String, locale: Locale) {
    if (state == Sdk.SidecarTuningEnded) return
    if (!result.nothingFound) compared(result, locale)
    block("covers") { KitNote(stringResource(R.string.tuning_covers)) }
}

private fun KitColumnScope.compared(result: TuningResultUi, locale: Locale) {
    group("facts") {
        KitFacts(
            buildList {
                add(
                    KitFact(
                        stringResource(R.string.tuning_fact_solved),
                        stringResource(R.string.program_status_progress_count, kitCount(result.solved), kitCount(result.runs)),
                    ),
                )
                add(
                    KitFact(
                        stringResource(R.string.tuning_fact_solved_before),
                        stringResource(R.string.program_status_progress_count, kitCount(result.solvedBefore), kitCount(result.runs)),
                    ),
                )
                if (result.hasChange) {
                    add(KitFact(stringResource(R.string.tuning_fact_cost), tuningChange(result.costPercent, locale), changeTone(result.costPercent)))
                    add(KitFact(stringResource(R.string.tuning_fact_time), tuningChange(result.timePercent, locale), changeTone(result.timePercent)))
                }
                result.careful?.let {
                    add(
                        KitFact(
                            stringResource(R.string.tuning_fact_careful),
                            stringResource(R.string.tuning_careful, kitCount(it.solved), kitCount(it.runs), kitCount(it.solvedBefore)),
                            if (result.carefulLost) KitTone.Caution else null,
                        ),
                    )
                }
            },
        )
        result.settings.forEach { SettingRow(it) }
    }
    if (result.carefulLost) block("careful-lost") { KitNote(stringResource(R.string.tuning_careful_lost)) }
    if (result.careful?.rough == true) {
        block("careful-rough") { KitNote(stringResource(R.string.tuning_careful_rough)) }
    }
}

private fun changeTone(percent: Int): KitTone? = when {
    percent < 0 -> KitTone.Good
    0 < percent -> KitTone.Caution
    else -> null
}

@Composable
private fun SettingRow(setting: TuningSettingUi) {
    KitRow(
        title = tuningSettingWords(setting.name) ?: setting.name,
        titleLines = KIT_WHOLE,
        end = KitEnd.Value(setting.effort.ifEmpty { stringResource(if (setting.on) R.string.on else R.string.off) }),
    )
}

/** The settings that count for the model now, and the way back to the release's. */
@Composable
private fun InUse(ui: ModelTuningUi, actions: ModelTuningActions, locale: Locale) {
    val inUse = ui.inUse
    if (inUse == null) {
        KitRow(stringResource(R.string.tuning_release_settings))
        return
    }
    KitRow(
        stringResource(R.string.tuning_yours, tuningDay(inUse.measuredDay, locale)),
        supporting = if (inUse.staleId.isEmpty()) stringResource(R.string.tuning_all_devices) else tuningStaleWords(inUse.staleId, ui.name),
    )
    if (inUse.staleId.isEmpty()) inUse.settings.forEach { SettingRow(it) }
    KitRow(
        stringResource(R.string.tuning_go_back),
        enabled = ui.act.isEmpty(),
        end = if (ui.act == Sdk.SidecarTuningActGoBack) KitEnd.Busy(stringResource(R.string.tuning_go_back)) else KitEnd.None,
        onClick = { actions.goBack(inUse.tuningId) },
    )
}

@Composable
private fun ForgetRow(ui: ModelTuningUi, actions: ModelTuningActions) {
    var asks by rememberSaveable(ui.tuningId) { mutableStateOf(false) }
    val delete = stringResource(R.string.tuning_delete)
    KitRow(
        delete,
        enabled = ui.act.isEmpty(),
        end = if (ui.act == Sdk.SidecarTuningActForget) KitEnd.Busy(delete) else KitEnd.None,
        onClick = { asks = true },
    )
    if (asks) {
        KitConfirm(
            title = delete,
            body = stringResource(R.string.tuning_delete_line),
            confirm = KitAction(stringResource(R.string.remove), danger = true) {
                asks = false
                actions.forget(ui.tuningId)
            },
            onDismiss = { asks = false },
        )
    }
}

/** What stands over the page: the form that starts a tuning. */
@Composable
internal fun ModelTuningSheets(ui: ModelTuningUi, actions: ModelTuningActions, host: SidecarHostState) {
    val start = ui.start ?: return
    // the field is the person's from its first letter on
    var typed by rememberSaveable(ui.fullName, ui.name) { mutableStateOf<String?>(null) }
    val limit = typed ?: start.limitText
    KitSheet(
        title = stringResource(R.string.tuning_start_title, ui.name),
        onDismiss = actions::closeStart,
        foot = { StartFoot(ui, start, limit, actions) },
    ) {
        StartForm(ui, start, limit, actions, host) { typed = it }
    }
}

@Composable
internal fun ColumnScope.StartFoot(ui: ModelTuningUi, start: TuningStartUi, limit: String, actions: ModelTuningActions) {
    KitButton(
        KitAction(stringResource(R.string.compute_launch_start), enabled = start.canStart) { actions.begin(limit) },
        KitWeight.Primary, fill = true, busy = ui.act == Sdk.SidecarTuningActBegin,
    )
}

/** What the tuning takes, who pays, and the most that it may use, before anything starts. */
@Composable
internal fun ColumnScope.StartForm(
    ui: ModelTuningUi,
    start: TuningStartUi,
    limit: String,
    actions: ModelTuningActions,
    host: SidecarHostState,
    onLimit: (String) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val words = pageWords(start.read, host, empty = "", failed = stringResource(R.string.tuning_estimate_failed))
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (ui.failedAct == Sdk.SidecarTuningActBegin && ui.failedReason != Sdk.SidecarTuningLimitInvalid) {
            KitMessage(tuningFailedWords(ui), action = KitAction(stringResource(R.string.got_it), onClick = actions::clearFailed))
        }
        if (start.read.isLoading) {
            KitSkeleton(3)
            return@Column
        }
        words.of(start.read.shown.body)?.let {
            KitMessage(it, action = KitAction(stringResource(R.string.retry), onClick = actions::openStart))
            return@Column
        }
        KitGroup { KitFacts(startFacts(ui, start, locale)) }
        tuningPaysWords(ui.pays, ui.planName, ui.device)?.let { KitNote(it) }
        if (start.guess) KitNote(stringResource(R.string.tuning_guess))
        LimitField(start.charged, limit, invalid = ui.failedReason == Sdk.SidecarTuningLimitInvalid, onLimit)
        KitNote(stringResource(R.string.tuning_covers))
        KeepOpen(ui.pausesAway, start.charged)
    }
}

/** On a phone a tuning runs only while the person is in the app, and a paid run that leaving cuts off waits for them. */
@Composable
private fun KeepOpen(pausesAway: Boolean, charged: Boolean) {
    if (!pausesAway) return
    KitNote(stringResource(R.string.tuning_keep_open))
    if (charged) KitNote(stringResource(R.string.tuning_away_paid))
}

/** "About $3.30, at most $9". */
@Composable
private fun aboutMostMoney(likelyNanoUsd: Long, mostNanoUsd: Long, locale: Locale): String =
    stringResource(R.string.tuning_about_most, kitMoney(likelyNanoUsd, KitMoney.Balance, locale), kitMoney(mostNanoUsd, KitMoney.Balance, locale))

@Composable
private fun startFacts(ui: ModelTuningUi, start: TuningStartUi, locale: Locale): List<KitFact> = buildList {
    ui.device?.let { add(KitFact(stringResource(R.string.bot_agent_runs_on), tuningDeviceName(it))) }
    if (start.charged) {
        add(KitFact(stringResource(R.string.cloud_cost), aboutMostMoney(start.likelyNanoUsd, start.mostNanoUsd, locale)))
    }
    if (0 < start.likelySeconds) {
        add(KitFact(stringResource(R.string.tuning_duration), stringResource(R.string.tuning_about, workDuration(start.likelySeconds, locale))))
    }
    add(
        KitFact(
            stringResource(R.string.bot_runs),
            stringResource(R.string.tuning_about_most, kitCount(start.likelyRuns), kitCount(start.mostRuns)),
        ),
    )
}
