package com.bringyour.network.ui.bot.run

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotAnswerField
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTabText
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.settings.disclosures.disclosureSubject
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * T11: how much of the context is in use, what the summary is to keep, and
 * Compact. The summary takes as long as its model works, so the sheet says that
 * it is being made, and [onStop] ends it (DESIGN-COMPUTE 7.4).
 */
@Composable
internal fun BotCompactSheet(
    compact: BotRunCompact,
    // the session is at work, which Stop ends, and whether what its model still writes is paid for (BotRunUi)
    canStop: Boolean,
    stopCharged: Boolean,
    onCompact: (focus: String) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    var focus by rememberSaveable { mutableStateOf(compact.focus) }
    val busy = compact.state == Sdk.SidecarBotCompactCompacting
    KitSheet(
        title = stringResource(R.string.bot_run_compact_title),
        onDismiss = onDismiss,
        foot = {
            val start = @Composable {
                KitButton(
                    KitAction(stringResource(R.string.bot_run_compact), enabled = compact.state == Sdk.SidecarBotCompactReady && !compact.offline) { onCompact(focus) },
                    KitWeight.Primary, fill = true, busy = busy,
                )
            }
            if (busy) {
                KitButtonPair(
                    secondary = {
                        KitButton(KitAction(stringResource(R.string.bot_run_stop), danger = true, enabled = canStop, onClick = onStop), KitWeight.Secondary, fill = true)
                    },
                    primary = start,
                )
            } else {
                start()
            }
        },
    ) {
        when (compact.state) {
            Sdk.SidecarBotCompactEmpty -> KitNote(stringResource(R.string.bot_run_compact_nothing))
            Sdk.SidecarBotCompactBusy -> KitNote(stringResource(R.string.bot_work_working))
            else -> if (0 < compact.contextWindow) {
                val numbers = NumberFormat.getInstance(LocalConfiguration.current.locales[0])
                KitNote(stringResource(R.string.bot_run_compact_context, numbers.format(compact.contextTokens), numbers.format(compact.contextWindow)))
            }
        }
        BotAnswerField(focus, stringResource(R.string.bot_run_compact_focus), enabled = !busy) { focus = it }
        KitNote(stringResource(R.string.bot_run_compact_kept))
        if (busy) {
            KitNote(stringResource(R.string.bot_run_compacting))
            if (canStop && stopCharged) KitNote(stringResource(R.string.bot_run_stop_charged))
        }
        if (compact.offline) KitNote(stringResource(R.string.sidecar_state_offline))
        if (compact.failed) {
            val why = botFailedWords(compact.failedId)
            // "Nothing to compact" is the whole of it
            KitNote(if (compact.failedId == Sdk.SidecarBotFailedNothingToCompact) why.orEmpty() else withReason(stringResource(R.string.bot_run_compact_failed), why))
        }
    }
}

/** What another model costs a session that is under way: it reads the whole context once at full price. */
@Composable
internal fun BotModelChangeSheet(change: BotRunModelChange, onConfirm: (version: Long) -> Unit, onDismiss: () -> Unit) {
    val changing = change.state == Sdk.SidecarBotModelChangeChanging
    val locale = LocalConfiguration.current.locales[0]
    KitSheet(
        title = stringResource(R.string.bot_run_models_title),
        onDismiss = onDismiss,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.continue_txt), enabled = change.state == Sdk.SidecarBotModelChangeReady) { onConfirm(change.version) },
                KitWeight.Primary, fill = true, busy = changing,
            )
        },
    ) {
        KitGroup(Modifier.padding(bottom = KitSpace.s)) { KitRow(title = change.toModel, titleLines = KIT_WHOLE, supporting = change.fromModel) }
        when (change.state) {
            Sdk.SidecarBotModelChangeReading -> KitSkeleton(1)
            Sdk.SidecarBotModelChangeReady, Sdk.SidecarBotModelChangeChanging -> {
                val share = NumberFormat.getPercentInstance(locale).format(change.cachedPercent / 100.0)
                val tokens = NumberFormat.getInstance(locale).format(change.contextTokens)
                // each digit of what is charged: the person agrees to it here
                KitNote(
                    stringResource(
                        R.string.compute_tier_switch, tokens,
                        kitMoney(change.writeNanoUsd, KitMoney.Exact, locale), kitMoney(change.readNanoUsd, KitMoney.Exact, locale), share,
                    ),
                )
            }
            else -> {
                val failed = kitFacts(stringResource(R.string.bot_run_model_failed), stringResource(R.string.bot_agent_status_offline).takeIf { change.offline })
                KitNote(withReason(failed.orEmpty(), botFailedWords(change.failedId)))
            }
        }
    }
}

/** T22: the whole of what is accepted, at the version that the acknowledgment names. It is accepted once its end was on screen. */
@Composable
internal fun BotDisclosureSheet(request: BotRunRequest, actions: BotRunRequestActions, onDismiss: () -> Unit) {
    val disclosure = request.disclosure
    val asked = rememberKitAsked(
        remember(disclosure) { disclosure?.let { (listOf(it.summary, it.label, it.asks) + it.exposed + it.private).joinToString("\n") }.orEmpty() },
    )
    KitSheet(
        title = stringResource(disclosure?.let { disclosureSubject(it.id) } ?: R.string.bot_run_request_title),
        onDismiss = onDismiss,
        foot = {
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(R.string.bot_run_not_now), enabled = request.canCancel && !request.sending) { actions.cancel(request.key) },
                        KitWeight.Secondary, fill = true,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.bot_run_understand), enabled = disclosure != null && request.canAnswer && asked.read) {
                            if (disclosure != null) actions.acknowledge(request.key, disclosure)
                        },
                        KitWeight.Primary, fill = true, busy = request.sending,
                    )
                },
            )
        },
        asked = asked,
    ) { BotDisclosureText(request, actions::retry) }
}

/** What the person accepts, every line of it whole, or why it can't be read yet. */
@Composable
internal fun BotDisclosureText(request: BotRunRequest, onRetry: () -> Unit) {
    val disclosure = request.disclosure
    if (disclosure == null) {
        if (request.disclosureRead?.shown?.body == KitBody.Skeleton) {
            KitSkeleton(3)
        } else {
            KitMessage(stringResource(R.string.bot_run_notice_unread), action = KitAction(stringResource(R.string.retry), onClick = onRetry))
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (disclosure.summary.isNotEmpty()) KitText(disclosure.summary, KitType.body, TextPrimary)
        if (disclosure.label.isNotEmpty()) KitNote(disclosure.label)
        DisclosureLines(R.string.bot_run_exposed, disclosure.exposed)
        DisclosureLines(R.string.bot_run_private, disclosure.private)
        if (disclosure.asks.isNotEmpty()) KitNote(disclosure.asks)
        if (request.failedReason.isNotEmpty()) FailedLine(request.failedReason)
    }
}

@Composable
private fun DisclosureLines(title: Int, lines: List<String>) {
    if (lines.isEmpty()) return
    KitSectionTitle(stringResource(title), Modifier.padding(top = KitSpace.s))
    KitGroup { lines.forEach { KitRow(title = it, titleLines = KIT_WHOLE) } }
}

/** The run's deadline whole (T1, T33): what it understood, the passes that ended with their checks (T29), what was cut and can come back, and the devices it works on. */
@Composable
internal fun BotRunDetailsSheet(session: BotRunSession?, ui: BotRunDeadlineUi?, actions: BotRunDeadlineActions, onDismiss: () -> Unit) {
    KitSheet(title = session?.name?.ifEmpty { null } ?: stringResource(R.string.bot_run_new_session), onDismiss = onDismiss) {
        BotRunDetails(session, ui, actions)
    }
}

@Composable
internal fun BotRunDetails(session: BotRunSession?, ui: BotRunDeadlineUi?, actions: BotRunDeadlineActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        val card = ui?.card
        val context = LocalContext.current
        val strength = when (session?.strengthId) {
            "strong" -> stringResource(R.string.bot_harness_strong)
            "weak" -> stringResource(R.string.bot_harness_weak)
            else -> null
        }
        if (strength != null) KitGroup { KitRow(title = strength, supporting = stringResource(R.string.bot_harness_strength_explanation)) }
        if (session?.tainted == true) KitNote(stringResource(R.string.private_outside))
        if (card == null) return@Column
        KitGroup { KitRow(title = dueWords(card), titleLines = KIT_WHOLE) }
        card.intent?.let {
            KitSectionTitle(stringResource(R.string.plan_understood), Modifier.padding(top = KitSpace.s))
            BotRunIntentParts(it)
        }
        if (card.passes.isNotEmpty()) {
            KitGroup {
                card.passes.forEach { pass ->
                    val title = when (pass.kind) {
                        Sdk.SidecarRunResultFirstPass -> R.string.bot_deadline_first
                        Sdk.SidecarRunResultNotKept -> R.string.bot_deadline_tried
                        else -> R.string.bot_deadline_later
                    }
                    KitRow(
                        title = stringResource(title),
                        supporting = kitFacts(pass.checks, pass.detail, pass.review),
                        end = if (0 < pass.atMillis) KitEnd.Value(clockTime(pass.atMillis)) else KitEnd.None,
                    )
                }
            }
        }
        if (card.movable.isNotEmpty()) {
            KitSectionTitle(stringResource(R.string.programs_plan_steps), Modifier.padding(top = KitSpace.s))
            KitGroup {
                // the plan's later steps in their order, which the person sets by moving one up
                card.movable.forEachIndexed { index, step ->
                    val up = KitAction(stringResource(R.string.bot_deadline_move_up), enabled = ui.act.isEmpty()) {
                        actions.moveStep(card, step.id, card.movable[index - 1].id)
                    }
                    KitRow(
                        title = step.title,
                        titleLines = KIT_WHOLE,
                        supporting = if (0 < step.minutes) waitWords(step.minutes * MINUTE) else null,
                        end = if (0 < index) KitEnd.Act(up) else KitEnd.None,
                    )
                }
            }
        }
        if (card.cuts.isNotEmpty()) {
            KitSectionTitle(stringResource(R.string.bot_deadline_later), Modifier.padding(top = KitSpace.s))
            KitGroup {
                card.cuts.forEach { cut ->
                    val back = KitAction(stringResource(R.string.bot_deadline_move_back), enabled = ui.act.isEmpty()) { actions.moveBack(card, cut.id) }
                    KitRow(title = cut.title, titleLines = KIT_WHOLE, supporting = cut.why, end = if (cut.canMoveBack) KitEnd.Act(back) else KitEnd.None)
                }
            }
        }
        if (card.hosts.isNotEmpty()) {
            if (0 <= card.cpuPercent) KitSectionTitle(stringResource(R.string.bot_deadline_cpu, card.cpuPercent, card.hosts.size), Modifier.padding(top = KitSpace.s))
            KitGroup {
                card.hosts.forEach { host ->
                    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
                    KitRow(
                        title = host.name.ifEmpty { host.deviceId },
                        supporting = kitFacts(
                            stringResource(R.string.bot_deadline_processor, host.cpuPercent),
                            if (0 < host.memoryBytes) stringResource(R.string.bot_deadline_memory, size(host.memoryUsedBytes), size(host.memoryBytes)) else null,
                            if (0 < host.diskBytes) stringResource(R.string.bot_deadline_storage, size(host.diskUsedBytes), size(host.diskBytes)) else null,
                        ),
                    )
                }
            }
        }
        if (ui.failedAct.isNotEmpty()) FailedLine(ui.failedReason)
    }
}

/** What the next session starts with: whether it tries several ways at once, and the model that goes on where its own fails. */
@Composable
internal fun BotNextSessionSheet(next: BotRunNext, onSingleAttempt: (Boolean) -> Unit, onFallback: (() -> Unit)?, onNoFallback: () -> Unit, onAmplifiers: (() -> Unit)?, onDismiss: () -> Unit) {
    KitSheet(title = stringResource(R.string.bot_run_new_session), onDismiss = onDismiss) {
        KitGroup {
            KitRow(
                title = stringResource(R.string.amp_parallel),
                supporting = stringResource(R.string.amp_parallel_line),
                end = KitEnd.Switch(!next.singleAttempt) { onSingleAttempt(!it) },
            )
            val none = stringResource(R.string.none)
            KitRow(
                title = stringResource(R.string.amp_fallback),
                supporting = next.fallback.ifEmpty { none },
                end = if (next.fallback.isEmpty()) KitEnd.Go() else KitEnd.Act(KitAction(none, onClick = onNoFallback)),
                onClick = onFallback,
            )
            if (onAmplifiers != null) KitRow(title = stringResource(R.string.amp_title), end = KitEnd.Go(), onClick = onAmplifiers)
        }
    }
}

/** Another time for the deadline: a day, then an hour. The controller refuses one that is past. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotDueSheet(card: BotRunCard, onSet: (dueMillis: Long) -> Unit, onDismiss: () -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    val from = remember(card.runId) { Instant.ofEpochMilli(maxOf(card.dueMillis, System.currentTimeMillis())).atZone(zone) }
    val time = rememberTimePickerState(from.hour, from.minute, DateFormat.is24HourFormat(LocalContext.current))
    val day = rememberDatePickerState(from.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    KitSheet(
        title = stringResource(R.string.bot_deadline_datetime, zone.id),
        onDismiss = onDismiss,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.save), enabled = day.selectedDateMillis != null) {
                    val date = Instant.ofEpochMilli(checkNotNull(day.selectedDateMillis)).atZone(ZoneOffset.UTC).toLocalDate()
                    onSet(dueAt(date, LocalTime.of(time.hour, time.minute), zone))
                    onDismiss()
                },
                KitWeight.Primary, fill = true,
            )
        },
    ) {
        DatePicker(day, title = null, showModeToggle = false)
        TimeInput(time)
    }
}

internal fun dueAt(day: LocalDate, time: LocalTime, zone: ZoneId): Long = day.atTime(time).atZone(zone).toInstant().toEpochMilli()

/** A tool's whole output, a part at a time. */
@Composable
internal fun BotOutputSheet(output: BotThreadOutput, onPart: (offset: Long) -> Unit, onDismiss: () -> Unit) {
    KitSheet(
        title = stringResource(R.string.bot_run_output),
        onDismiss = onDismiss,
        foot = {
            val next = output.nextOffset
            if (output.offset <= 0 && output.byteCount <= next) return@KitSheet
            KitButtonPair(
                secondary = {
                    KitButton(KitAction(stringResource(R.string.bot_run_output_start), enabled = 0 < output.offset) { onPart(0) }, KitWeight.Secondary, fill = true)
                },
                primary = {
                    KitButton(KitAction(stringResource(R.string.next), enabled = next < output.byteCount) { onPart(next) }, KitWeight.Secondary, fill = true)
                },
            )
        },
    ) {
        when (output.state) {
            Sdk.SidecarReadLoading -> KitSkeleton(4)
            Sdk.SidecarReadContent -> SelectionContainer { KitTabText(AnnotatedString(output.text), KitType.code, TextPrimary) }
            else -> Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) { KitNote(stringResource(R.string.bot_run_gone_invalid)) }
        }
    }
}
