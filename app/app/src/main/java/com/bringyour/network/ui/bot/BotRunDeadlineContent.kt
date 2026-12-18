package com.bringyour.network.ui.bot

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotDeadlineAction.Choice
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextOnBackground
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Include the date on a different day. */
@Composable
private fun botClockTime(value: Instant, at: Instant): String {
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
                AlertDialog(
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
                            BotDeadlineEvidence(card)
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
private fun BotDeadlineChanges(card: BotDeadlineCard, pending: Boolean, send: (BotDeadlineAction) -> Unit) {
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
                label = { Text("YYYY-MM-DD HH:mm · $zone") },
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
internal fun BotDeadlineEvidence(card: BotDeadlineCard) {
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
            if (step.estimate > 0) {
                Text(stringResource(R.string.bot_work_parts, title, botWaitDuration(step.estimate * 60_000)))
            } else Text(title)
        }
    }
    for (cut in card.cuts) {
        Text(stringResource(R.string.bot_work_parts, stringResource(R.string.bot_deadline_cut, cut.step), cut.why))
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
        Text(stringResource(R.string.bot_work_parts, host.id, "CPU $percent%"))
        fun bytes(n: Long): String = Formatter.formatShortFileSize(context, n)
        Text("RAM " + bytes(host.used) + " / " + bytes(host.total))
        for ((used, total) in host.volumes) Text("▤ " + bytes(used) + " / " + bytes(total))
    }
}
