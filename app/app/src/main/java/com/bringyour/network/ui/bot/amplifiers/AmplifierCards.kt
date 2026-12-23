package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget

@Composable
private fun ChooseModel(close: () -> Unit, choice: (String) -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PickerScreen(PickerTarget(choice = true), onBack = close, onDone = { name -> close(); choice(name) })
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
        if (defaults || page.worker?.worker?.label != target.label) review = name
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
        val origin = page.worker?.worker
        AlertDialog(
            onDismissRequest = { review = null },
            title = { Heading(stringResource(R.string.amp_add)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (defaults) {
                        Text(stringResource(R.string.amp_default))
                        Text(mentor.name + " · " + mentor.label)
                    } else if (origin != null) {
                        Text(origin.name + " · " + origin.label + " → " + mentor.name + " · " + mentor.label)
                    }
                    if (mentor.disclosure.isNotBlank()) Text(mentor.disclosure)
                }
            },
            confirmButton = {
                Button(onClick = { review = null; save(MentorChoice(page.scope.agent, name, !defaults)) }) {
                    Text(stringResource(R.string.bot_run_understand))
                }
            },
            dismissButton = { TextButton(onClick = { review = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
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
