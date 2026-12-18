package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.botUsd
import com.bringyour.network.ui.bot.models.ModelsScreen

@Composable
private fun Heading(value: String) = Text(value, style = MaterialTheme.typography.titleMedium)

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
        AlertDialog(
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
        AlertDialog(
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
private fun Toggle(label: Int, checked: Boolean, toggle: ((Boolean) -> Unit)?) {
    val name = stringResource(label)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (toggle == null) Text(stringResource(if (checked) R.string.on else R.string.off))
        else Switch(checked = checked, onCheckedChange = toggle, modifier = Modifier.semantics { contentDescription = name })
    }
}

@Composable
private fun ChooseModel(close: () -> Unit, choice: (String) -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ModelsScreen(onBack = close, onModelChosen = { name -> close(); choice(name) })
    }
}

@Composable
private fun MentorControls(page: AmplifierPage, save: (MentorChoice) -> Unit) {
    val defaults = page.scope.agent.isEmpty()
    var choosing by remember(page) { mutableStateOf(false) }
    var review by remember(page) { mutableStateOf<String?>(null) }
    val configured = page.configured
    fun choose(name: String) {
        val target = page.candidate(name)?.worker ?: return
        if (!defaults && page.worker?.worker?.label != target.label) review = name
        else save(MentorChoice(page.scope.agent, name, false))
    }
    Toggle(if (defaults) R.string.amp_default else R.string.amp_add, configured != null) { enable ->
        if (!enable) save(MentorChoice(page.scope.agent, "none", false)) else choosing = true
    }
    Text(configured ?: stringResource(R.string.none))
    Text(stringResource(R.string.amp_mentor_line))
    val pair = page.recommended
    if (pair != null) {
        val worker = requireNotNull(page.worker)
        worker.suggestion?.let { Text(botSanitize(it.reason)) }
        val name = requireNotNull(pair.mentor).name
        val badge = pair.badgeText(stringResource(R.string.picker_projected))
        Button(enabled = page.candidate(name) != null, onClick = { choose(name) }) {
            Text(botSanitize(pair.name + " · " + badge))
        }
        worker.testsFor(pair)?.let { Text(botSanitize(it)) }
    }
    Row {
        TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.change)) }
        if (configured != null) {
            TextButton(onClick = { save(MentorChoice(page.scope.agent, "none", false)) }) { Text(stringResource(R.string.none)) }
        }
    }
    if (choosing) ChooseModel({ choosing = false }, ::choose)
    review?.let { name ->
        val mentor = page.candidate(name)?.worker ?: return@let
        val origin = page.worker?.worker ?: return@let
        AlertDialog(
            onDismissRequest = { review = null },
            title = { Heading(stringResource(R.string.amp_add)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(origin.name + " · " + origin.label + " → " + mentor.name + " · " + mentor.label)
                    Text(mentor.disclosure)
                }
            },
            confirmButton = {
                Button(onClick = { review = null; save(MentorChoice(page.scope.agent, name, true)) }) {
                    Text(stringResource(R.string.bot_run_understand))
                }
            },
            dismissButton = { TextButton(onClick = { review = null }) { Text(stringResource(R.string.cancel)) } },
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

@Composable
internal fun NextSessionOptions(choices: NewAgentChoices, change: (NewAgentChoices) -> Unit) {
    var choose by remember { mutableStateOf(false) }
    Heading(stringResource(R.string.bot_run_new_session))
    Toggle(R.string.amp_parallel, choices.parallel) { change(choices.copy(parallel = it)) }
    Text(stringResource(R.string.amp_parallel_line))
    Text(stringResource(R.string.amp_fallback) + " · " + choices.fallback.ifBlank { stringResource(R.string.none) })
    Row {
        TextButton(onClick = { choose = true }) { Text(stringResource(R.string.change)) }
        if (choices.fallback.isNotBlank()) {
            TextButton(onClick = { change(choices.copy(fallback = "")) }) { Text(stringResource(R.string.none)) }
        }
    }
    if (choose) ChooseModel({ choose = false }) { name -> change(choices.copy(fallback = name)) }
}

/** The person opens these controls. A preview or test fixture never opens a native host. */
@Composable
internal fun AmplifierPanel(
    target: AmplifierScope,
    close: () -> Unit,
    viewModel: AmplifiersViewModel = hiltViewModel(),
    extra: @Composable () -> Unit = {},
) {
    LifecycleResumeEffect(viewModel, target) {
        viewModel.show(target)
        onPauseOrDispose { viewModel.show(null) }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Heading(stringResource(if (target.memoryOnly) R.string.amp_memory else R.string.amp_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val page = viewModel.page?.takeIf { it.scope == target && it.current() }
                when {
                    viewModel.failed -> {
                        Text(stringResource(R.string.sidecar_state_unavailable))
                        TextButton(onClick = { viewModel.show(target) }) { Text(stringResource(R.string.retry)) }
                    }
                    page == null -> CircularProgressIndicator()
                    target.memoryOnly -> page.memory?.let { MemoryContent(it) { viewModel.memory(page, it) } }
                    else -> key(page) {
                        page.deadline?.let { DeliveredChecks(it) }
                        if (page.mentors != null && (target.agent.isEmpty() || page.worker != null)) {
                            MentorControls(page) { viewModel.mentor(page, it) }
                        }
                        extra()
                        page.memory?.let { memory ->
                            Toggle(R.string.amp_memory, !memory.disabled) { viewModel.memory(page, MemoryChange.Toggle(it)) }
                            Text(stringResource(R.string.amp_memory_line))
                        }
                        BuiltInAmplifiers()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
internal fun AmplifierEntry(
    scope: AmplifierScope,
    choices: NewAgentChoices? = null,
    change: (NewAgentChoices) -> Unit = {},
) {
    var showing by remember(scope) { mutableStateOf(false) }
    TextButton(onClick = { showing = true }) { Text(stringResource(R.string.amp_title)) }
    if (showing) AmplifierPanel(scope, { showing = false }) {
        if (choices != null) NextSessionOptions(choices, change)
    }
}
