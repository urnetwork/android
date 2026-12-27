package com.bringyour.network.ui.bot

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotDeadlineAction.Choice
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextOnBackground
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

/** Include the date on a different day. */
@Composable
internal fun botClockTime(value: Instant, at: Instant): String {
    val zone = ZoneId.systemDefault()
    val rendered = value.atZone(zone)
    val format = if (rendered.toLocalDate() == at.atZone(zone).toLocalDate()) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
    }
    return format.withLocale(LocalConfiguration.current.locales[0]).format(rendered)
}

/** A successful delivery takes precedence over a forecast. */
@Composable
private fun botDeadlineSummary(card: BotDeadlineCard): String {
    val parts = mutableListOf<String>()
    val due = card.due
    if (card.phase == "Overdue") {
        parts.add(stringResource(R.string.bot_deadline_overdue, botWaitDuration(card.overdueMinutes * 60_000)))
    }
    if (card.ready != null) {
        parts.add(stringResource(R.string.bot_deadline_ready))
        if (card.laterTotal > 0) {
            parts.add(stringResource(R.string.bot_work_batch, stringResource(R.string.bot_deadline_later), card.later, card.laterTotal))
        }
    } else {
        if (card.total > 0) {
            parts.add(stringResource(R.string.bot_work_batch, stringResource(R.string.bot_deadline_first), card.done, card.total))
        }
        if (card.estimate > 0 && card.phase != "Overdue") {
            parts.add(stringResource(R.string.bot_deadline_estimate, botWaitDuration(card.estimate * 60_000)))
        }
    }
    if (due == null) {
        parts.add(stringResource(R.string.bot_deadline_none))
    } else {
        parts.add(stringResource(R.string.bot_deadline_due, botClockTime(due, card.observed)))
    }
    return parts.joinToString(" · ")
}

/** Keep the controls attached to the observed run. A replacement run closes the sheet. */
@Composable
internal fun BotRunDeadline(
    card: BotDeadlineCard?,
    pending: Boolean,
    error: String?,
    send: (BotDeadlineAction) -> Unit,
) {
    if (card == null && error == null) return
    Column(Modifier.fillMaxWidth().tabletReadableColumn().padding(horizontal = 16.dp)) {
        if (error != null) {
            Text(if (error.isBlank()) stringResource(R.string.bot_work_unavailable) else error, color = Red)
        }
        if (card != null) {
            var show by remember(card.pair) { mutableStateOf(false) }
            val title = botDeadlineSummary(card)
            Text(
                title,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { show = true }.padding(vertical = 8.dp),
                color = if (card.phase == "Overdue") Amber else TextOnBackground,
                style = MaterialTheme.typography.labelMedium,
            )
            if (show) {
                FoldSafeAlertDialog(
                    onDismissRequest = { show = false },
                    title = { Text(title, style = MaterialTheme.typography.titleMedium) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BotDeadlineChanges(card, pending) { action ->
                                show = false
                                send(action)
                            }
                            BotDeadlineEvidence(card, pending) { action ->
                                show = false
                                send(action)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { show = false }) { Text(stringResource(R.string.close)) }
                    },
                )
            }
        }
    }
}

/** A wall clock change names its zone. A skipped or repeated time cannot be saved. */
@Composable
internal fun BotDeadlineChanges(card: BotDeadlineCard, pending: Boolean, send: (BotDeadlineAction) -> Unit) {
    val zone = ZoneId.systemDefault()
    val locale = LocalConfiguration.current.locales[0]
    val enabled = !pending && card.phase != "stop"
    var change by remember(card.pair, card.revision) { mutableStateOf(false) }
    if (card.due != null && enabled) {
        val hour = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(Measure(1, MeasureUnit.HOUR))
        Text(stringResource(R.string.bot_deadline_extend), style = MaterialTheme.typography.labelMedium)
        Row {
            TextButton(onClick = { send(card.action(Choice.ADD_QUARTER)) }) { Text("+" + botWaitDuration(900_000)) }
            TextButton(onClick = { send(card.action(Choice.ADD_HOUR)) }) { Text("+$hour") }
        }
    }
    if (enabled) {
        TextButton(onClick = { change = !change }) { Text(stringResource(R.string.change)) }
        if (change) {
            var text by remember(card.pair, card.revision, zone) {
                val format = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
                mutableStateOf(format.format((card.due ?: card.observed).atZone(zone)))
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.bot_deadline_datetime, zone.id)) },
                singleLine = true,
            )
            val instant = botDeadlineDate(text, zone)
            TextButton(
                onClick = { send(card.action(Choice.CHANGE, instant)) },
                enabled = instant != null && instant > card.observed && instant != card.due,
            ) { Text(stringResource(R.string.save)) }
            if (card.due != null) {
                TextButton(onClick = { send(card.action(Choice.REMOVE)) }) { Text(stringResource(R.string.bot_deadline_none)) }
            }
        }
        TextButton(onClick = { send(card.action(Choice.STOP)) }) { Text(stringResource(R.string.bot_deadline_stop), color = Red) }
    }
    if (card.ready != null) {
        Text(stringResource(R.string.bot_deadline_delivered, botClockTime(card.ready, card.observed)))
        TextButton(enabled = !card.reviewed && !pending, onClick = { send(card.action(Choice.REVIEW)) }) {
            Text(stringResource(R.string.bot_deadline_reviewed))
        }
    }
}

/** A check result, review or step title is evidence and has no action parser. */
@Composable
internal fun BotDeadlineEvidence(
    card: BotDeadlineCard,
    pending: Boolean = false,
    send: ((BotDeadlineAction) -> Unit)? = null,
) {
    val centers = remember(card.pair, card.workRevision) { mutableMapOf<String, Float>() }
    val movable = if (pending || send == null) emptyList() else card.movable
    val context = LocalContext.current
    if (card.skeleton) Text(stringResource(R.string.bot_deadline_skeleton))
    for (later in listOf(false, true)) {
        val steps = card.steps.filter { it.later == later }
        if (steps.isEmpty()) continue
        Text(
            stringResource(if (later) R.string.bot_deadline_later else R.string.bot_deadline_first),
            style = MaterialTheme.typography.labelLarge,
        )
        for (step in steps) {
            val title = if (step.skeleton) "◆ " + step.title else step.title
            val label = if (step.estimate > 0) {
                stringResource(R.string.bot_work_parts, title, botWaitDuration(step.estimate * 60_000))
            } else title
            val index = movable.indexOf(step)
            if (send != null && index >= 0 && movable.size > 1) {
                BotDraggableStep(card, label, movable, index, centers, send)
            } else Text(label)
        }
    }
    for (cut in card.cuts) {
        Text(stringResource(R.string.bot_work_parts, stringResource(R.string.bot_deadline_cut, cut.step), cut.why))
        val restore = card.move(cut.step)
        if (restore != null && send != null) {
            TextButton(enabled = !pending, onClick = { send(restore) }) {
                Text(stringResource(R.string.bot_deadline_move_back))
            }
        }
    }
    for (result in card.results) {
        val label = when {
            result.index == 0L -> stringResource(R.string.bot_deadline_first)
            result.stage == "tried, not kept" -> stringResource(R.string.bot_deadline_tried)
            else -> stringResource(R.string.bot_deadline_later)
        }
        Text(stringResource(R.string.bot_work_parts, label, result.check))
        if (result.detail.isNotBlank()) Text(result.detail)
        if (result.review.isNotBlank()) Text(result.review)
    }
    val cpu = card.cpu
    if (cpu != null && card.hosts.size > 1) Text(stringResource(R.string.bot_deadline_cpu, cpu, card.hosts.size))
    for (host in card.hosts) {
        val percent = Math.round(100 * host.load)
        Text(stringResource(R.string.bot_work_parts, host.id, stringResource(R.string.bot_deadline_processor, percent)))
        fun bytes(n: Long): String = Formatter.formatShortFileSize(context, n)
        Text(stringResource(R.string.bot_deadline_memory, bytes(host.used), bytes(host.total)))
        for ((used, total) in host.volumes) {
            Text(stringResource(R.string.bot_deadline_storage, bytes(used), bytes(total)))
        }
    }
}

/** Use measured row centers so wrapped titles and large fonts do not change the destination. */
@Composable
private fun BotDraggableStep(
    card: BotDeadlineCard,
    title: String,
    rows: List<BotDeadlineCard.Step>,
    index: Int,
    centers: MutableMap<String, Float>,
    send: (BotDeadlineAction) -> Unit,
) {
    val id = rows[index].id
    var offset by remember(card.pair, card.workRevision, id) { mutableStateOf(0f) }
    val actions = listOf(index - 1, index + 1).mapNotNull { destination ->
        val action = card.move(id, destination) ?: return@mapNotNull null
        val arrow = if (destination < index) "↑ " else "↓ "
        CustomAccessibilityAction(arrow + rows[destination].title) {
            send(action)
            true
        }
    }
    Text(
        "≡  $title",
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { box ->
                centers[id] = box.positionInRoot().y + box.size.height / 2f
            }
            .zIndex(if (offset == 0f) 0f else 1f)
            .semantics { customActions = actions }
            .pointerInput(card.pair, card.revision, card.workRevision, id) {
                detectDragGesturesAfterLongPress(
                    onDragCancel = { offset = 0f },
                    onDragEnd = {
                        val end = centers[id]?.plus(offset)
                        offset = 0f
                        if (end != null) {
                            val nearest = rows.indices.minByOrNull { target ->
                                centers[rows[target].id]?.let { abs(end - it) } ?: Float.MAX_VALUE
                            }
                            if (nearest != null) card.move(id, nearest)?.let(send)
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    offset += amount.y
                }
            }
            .graphicsLayer { translationY = offset }
            .padding(vertical = 12.dp),
    )
}
