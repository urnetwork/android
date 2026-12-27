package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.botUsd
import com.bringyour.network.ui.components.FoldSafeAlertDialog

@Composable
internal fun Heading(value: String) = Text(value, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun MemoryContent(memory: MemoryPage, change: (MemoryChange) -> Unit) {
    var editing by remember(memory) { mutableStateOf<MemoryEntry?>(null) }
    var erasing by remember(memory) { mutableStateOf<MemoryChange?>(null) }
    Toggle(R.string.amp_memory, !memory.disabled) { change(MemoryChange.Toggle(it)) }
    val entries = memory.entries.orEmpty()
    if (entries.isEmpty()) Text(stringResource(R.string.none))
    entries.forEach { note ->
        key(note.id) {
            HorizontalDivider()
            Text(stringResource(when (note.kind) {
                "preference" -> R.string.amp_preference
                "repair" -> R.string.amp_repair
                else -> R.string.amp_worked
            }), style = MaterialTheme.typography.labelLarge)
            Text(note.text)
            if (note.why.isNotBlank()) Text(note.why)
            if (note.how.isNotBlank()) Text(note.how)
            Text(stringResource(R.string.bot_wait_holds_run) + " · " + note.run, style = MaterialTheme.typography.labelSmall)
            Text(note.source, style = MaterialTheme.typography.labelSmall)
            Row {
                if (note.kind == "preference") {
                    TextButton(onClick = { editing = note }) { Text(stringResource(R.string.change)) }
                }
                TextButton(onClick = { erasing = MemoryChange.Entry(note) }) { Text(stringResource(R.string.amp_erase)) }
            }
        }
    }
    if (entries.isNotEmpty()) {
        OutlinedButton(onClick = { erasing = MemoryChange.EraseAll }) { Text(stringResource(R.string.amp_erase_all)) }
    }
    editing?.let { note ->
        var draft by remember(note) { mutableStateOf(note.text) }
        FoldSafeAlertDialog(
            onDismissRequest = { editing = null },
            title = { Heading(stringResource(R.string.amp_preference)) },
            text = { OutlinedTextField(value = draft, onValueChange = { draft = it }) },
            confirmButton = {
                Button(
                    enabled = draft.isNotBlank() && draft != note.text,
                    onClick = { editing = null; change(MemoryChange.Entry(note, draft)) },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    erasing?.let { operation ->
        val label = stringResource(if (operation is MemoryChange.Entry) R.string.amp_erase else R.string.amp_erase_all)
        FoldSafeAlertDialog(
            onDismissRequest = { erasing = null },
            title = { Heading(label) },
            text = { Text((operation as? MemoryChange.Entry)?.note?.text ?: stringResource(R.string.amp_memory)) },
            confirmButton = {
                Button(onClick = { erasing = null; change(operation) }) { Text(label) }
            },
            dismissButton = { TextButton(onClick = { erasing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
internal fun meterWords(meter: AmplifierMeter): List<String> = buildList {
    if (meter.mentorConsults > 0) {
        add(stringResource(R.string.amp_mentor_count, meter.mentorConsults) + " · " + botUsd(meter.mentorNanoUsd))
    }
    if (meter.attempt > 1) add(stringResource(R.string.amp_attempt, meter.attempt))
}

@Composable
internal fun RunCheckCard(
    check: RunCheck,
    retry: (() -> Unit)? = null,
    openThreadWork: ((String) -> Unit)? = null,
) {
    var expanded by remember(check) { mutableStateOf(false) }
    val status = stringResource(when (check.check) {
        "passed" -> R.string.amp_checked
        "failed", "failure" -> R.string.amp_failed
        else -> R.string.amp_unchecked
    })
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val detail = botSanitize(check.checkDetail)
            val summary = detail.lineSequence().firstOrNull().orEmpty().take(100)
            TextButton(onClick = { expanded = !expanded }) {
                Text(listOf(status, summary).filter(String::isNotBlank).joinToString(" · "))
            }
            if (expanded) {
                if (detail.isNotEmpty()) Text(detail)
                check.attempts.forEach { attempt ->
                    Text(listOf(stringResource(R.string.amp_attempt, attempt.index), botSanitize(attempt.status), botUsd(attempt.cost))
                        .joinToString(" · "))
                }
                check.remembered.filter { it.kind == "preference" }.forEach {
                    Text(stringResource(R.string.amp_memory) + " · " + botSanitize(it.text))
                }
                if (check.leftOpen.isNotEmpty()) Heading(stringResource(R.string.amp_left_open))
                check.leftOpen.forEach { item ->
                    if (item.untrusted) Text(stringResource(R.string.bot_run_untrusted_text))
                    Text(botSanitize(item.title))
                    if (item.why.isNotBlank()) Text(botSanitize(item.why))
                    if (item.next.isNotBlank()) Text(botSanitize(item.next))
                    if (item.canPreview && openThreadWork != null) {
                        OutlinedButton(onClick = { openThreadWork(item.id) }) { Text(stringResource(R.string.other_device_review)) }
                    }
                }
            }
            if (check.retry && retry != null) {
                OutlinedButton(onClick = retry) { Text(stringResource(R.string.amp_retry_model)) }
            }
        }
    }
}

@Composable
internal fun DeliveredChecks(card: BotDeadlineCard) {
    RunCheck.firstPass(card)?.let {
        Heading(stringResource(R.string.bot_deadline_first))
        RunCheckCard(it)
        card.results.filter { item -> item.index > 0 }.forEach { item ->
            if (item.stage == "tried, not kept") Text(stringResource(R.string.bot_deadline_tried))
            RunCheckCard(RunCheck(item.check, listOf(item.detail, item.review).filter(String::isNotBlank).joinToString("\n")))
        }
    }
}

@Composable
internal fun Toggle(label: Int, checked: Boolean, toggle: ((Boolean) -> Unit)?) {
    val name = stringResource(label)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (toggle == null) Text(stringResource(if (checked) R.string.on else R.string.off))
        else Switch(checked = checked, onCheckedChange = toggle, modifier = Modifier.semantics { contentDescription = name })
    }
}

/** Open the same version-bound picker for pairing and removal. The shown state follows the next SDK read. */
@Composable
internal fun ProgramModelControls(task: String, pick: String, mentorLabel: Int, choose: () -> Unit) {
    val models = ProgramModels.read(pick)
    if (models == null) {
        Text(stringResource(R.string.models_not_allowed))
        return
    }
    Text(botSanitize(task + " · " + models.worker))
    Toggle(mentorLabel, models.mentor != null) { choose() }
    models.mentor?.let { Text(botSanitize(it)) }
    val fallback = models.fallback?.let(::botSanitize) ?: stringResource(R.string.none)
    Text(stringResource(R.string.amp_fallback) + " · " + fallback)
    TextButton(onClick = choose) { Text(stringResource(R.string.change)) }
}

/** Wait for the newly read program version before changing the displayed state. */
@Composable
internal fun ProgramAttemptSwitch(setting: ProgramAttempts, confirm: () -> Unit) {
    var reviewing by remember(setting) { mutableStateOf(false) }
    LifecycleResumeEffect(setting) {
        onPauseOrDispose { reviewing = false }
    }
    Toggle(R.string.amp_parallel, setting.parallel) { next ->
        if (next == setting.requestedParallel) reviewing = true
    }
    if (reviewing) {
        FoldSafeAlertDialog(
            onDismissRequest = { reviewing = false },
            title = { Heading(stringResource(R.string.amp_parallel)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(botSanitize(setting.name + " · " + setting.entry))
                    Text(botSanitize(setting.pick.id))
                    Toggle(R.string.amp_parallel, setting.requestedParallel, null)
                    Text(stringResource(R.string.amp_future_runs))
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (reviewing) {
                        reviewing = false
                        confirm()
                    }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { reviewing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
internal fun BuiltInAmplifiers() {
    Heading(stringResource(R.string.amp_title))
    Text(stringResource(R.string.amp_checks))
    Text(stringResource(R.string.amp_retries))
    Text(stringResource(R.string.amp_parallel_line))
    Text(stringResource(R.string.amp_tuned))
    Text(stringResource(R.string.amp_guardrails))
    Text(stringResource(R.string.amp_goal))
}
