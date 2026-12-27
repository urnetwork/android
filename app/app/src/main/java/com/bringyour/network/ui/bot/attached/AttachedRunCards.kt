package com.bringyour.network.ui.bot.attached

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog

@Composable
internal fun AttachedRunCards(
    page: AttachPage,
    model: String,
    now: Long,
    pending: Boolean,
    send: (AttachAction) -> Unit,
    progress: @Composable (AttachedRun) -> Unit = {},
) {
    val rows = page.rows
    var allModels by remember(model) { mutableStateOf(false) }
    val offers = rows.choices(if (allModels) "" else model, now)
    val needs = rows.needsYou(now).filterNot { it.prompt?.id in page.answered }
    val status = stringResource(when (rows.activity(now)) {
        HarnessActivity.WORKING -> R.string.bot_agent_status_working
        HarnessActivity.WAITING -> R.string.bot_agent_status_waiting
        HarnessActivity.IDLE -> R.string.bot_agent_status_idle
        HarnessActivity.OFFLINE -> R.string.bot_agent_status_offline
    })
    var show by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(page.sent) { page.sent?.let { focused = it } }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { focused = null; show = true }) {
            Text(stringResource(R.string.attached_title) + " · " + status)
        }
        if (needs.isNotEmpty()) {
            OutlinedButton(onClick = { focused = needs.first().id; show = true }) {
                Text(stringResource(R.string.bot_work_needs_you, needs.size))
            }
        }
    }
    if (!show) return
    FoldSafeAlertDialog(
        onDismissRequest = { show = false },
        title = { Text(stringResource(R.string.attached_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page.failed) Text(stringResource(R.string.attached_failed), color = MaterialTheme.colorScheme.error)
                val selected = rows.runs.singleOrNull { it.id == focused }
                if (selected != null) key(selected.id) {
                    RunReceipt(selected, now, pending, page.answered, send, progress)
                }
                if (model.isNotBlank()) {
                    TextButton(enabled = !pending, onClick = { allModels = !allModels }) {
                        Text(if (allModels) model else stringResource(R.string.models_title))
                    }
                }
                key(allModels) { SelectSession(offers, page, if (allModels) "" else model, now, pending, send) }
                rows.runs.filterNot { it.id == selected?.id }.forEach { run ->
                    key(run.id) { RunReceipt(run, now, pending, page.answered, send, progress) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { show = false }) { Text(stringResource(R.string.close)) } },
    )
}

/** Show just the caller's current offer, or its one receipt. No alternate session is selected here. */
@Composable
internal fun AttachedTaskReview(
    page: AttachPage?,
    offerId: String,
    now: Long,
    reading: Boolean,
    pending: Boolean,
    onBack: () -> Unit,
    send: (AttachAction) -> Unit,
) {
    FoldSafeAlertDialog(
        onDismissRequest = onBack,
        title = { Text(stringResource(R.string.attached_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    reading -> Text(stringResource(R.string.bot_sessions_loading))
                    page == null || !page.current() || page.matches.isNotEmpty() ->
                        Text(stringResource(R.string.attached_failed))
                    page.sent != null -> {
                        val run = page.rows.runs.singleOrNull { it.id == page.sent }
                        if (page.failed || run == null) Text(stringResource(R.string.attached_failed))
                        if (run != null) RunReceipt(run, now, pending, page.answered, send)
                    }
                    else -> {
                        val choice = page.rows.listedOffer(offerId, now)
                        val shown = remember(offerId, page.owner) { choice }
                        if (page.failed || choice == null || choice != shown) {
                            Text(stringResource(R.string.attached_failed))
                        } else {
                            SelectSession(listOf(choice), page, "", now, pending, send, choice)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun SelectSession(
    choices: List<HarnessOffer>,
    page: AttachPage,
    model: String,
    now: Long,
    pending: Boolean,
    send: (AttachAction) -> Unit,
    initial: HarnessOffer? = null,
) {
    var selected by remember(page.sent, page.matches) { mutableStateOf(initial) }
    var task by remember(page.sent) { mutableStateOf("") }
    var filter by remember(page.matches) { mutableStateOf(page.matches.isNotEmpty()) }
    val visible = choices.filter { !filter || it.id in page.matches }
    val offer = selected?.takeIf { it in visible && it.available(now) }
    if (model.isNotBlank()) Text(model, style = MaterialTheme.typography.titleMedium)
    if (filter) {
        TextButton(onClick = { selected = null; filter = false }) { Text(stringResource(R.string.close)) }
    }
    if (visible.none { it.available(now) }) {
        if (model.startsWith("harness/")) Text(model.removePrefix("harness/").substringBefore('/'))
        Text(stringResource(R.string.attached_no_session))
    }
    visible.forEach { row ->
        val status = stringResource(when {
            !row.available(now) -> R.string.bot_agent_status_offline
            row.busy -> R.string.attached_busy
            else -> R.string.bot_agent_status_idle
        })
        FilterChip(
            selected = row == offer,
            onClick = { selected = row },
            enabled = !pending && row.available(now),
            label = {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (model.isBlank()) Text(row.model)
                    Text(summary(row.device, row.project, row.session))
                    Text(summary(row.harness, row.effort, status, row.permission, row.plan))
                }
            },
        )
    }
    if (offer == null) return
    val notice = requireNotNull(offer.disclosure)
    var reviewed by remember(offer) { mutableStateOf(false) }
    var busy by remember(offer) { mutableStateOf(offer.whenBusy) }
    if (offer.busy) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HarnessOffer.BUSY_CHOICES.forEach { choice ->
                FilterChip(
                    selected = busy == choice,
                    enabled = !pending,
                    onClick = { busy = choice },
                    label = { Text(stringResource(when (choice) {
                        "queue" -> R.string.bot_run_queue
                        "new_session" -> R.string.bot_run_new_session
                        else -> R.string.auto
                    })) },
                )
            }
        }
    }
    Text(summary(notice.id, notice.version.toString(), notice.revision.takeIf { it > 0 }?.toString().orEmpty(), notice.locale),
        style = MaterialTheme.typography.labelLarge)
    Text(notice.text)
    if (!notice.acknowledged) {
        Row {
            Checkbox(checked = reviewed, onCheckedChange = { reviewed = it }, enabled = !pending)
            Text(stringResource(R.string.bot_run_understand), modifier = Modifier.padding(top = 12.dp))
        }
    }
    OutlinedTextField(
        value = task,
        onValueChange = { task = it },
        enabled = !pending,
        label = { Text(stringResource(R.string.bot_agent_task)) },
    )
    Button(
        enabled = !pending && task.isNotBlank() && (reviewed || notice.acknowledged),
        onClick = { send(AttachAction.Start(offer, task, busy, reviewed)) },
    ) { Text(stringResource(R.string.send)) }
}

@Composable
internal fun RunReceipt(
    run: AttachedRun,
    now: Long,
    pending: Boolean,
    answered: Set<String>,
    send: (AttachAction) -> Unit,
    progress: @Composable (AttachedRun) -> Unit = {},
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(summary(run.device, run.session, run.harness), style = MaterialTheme.typography.titleMedium)
            if (run.project.isNotBlank() || run.plan.isNotBlank()) Text(summary(run.project, run.plan))
            Text(stringResource(when (run.state) {
                "queued" -> R.string.attached_queued
                "started" -> R.string.bot_run_tool_running
                "waiting" -> R.string.bot_agent_status_waiting
                "finished" -> R.string.bot_work_step_done
                "failed" -> R.string.bot_run_tool_failed
                "stopped" -> R.string.bot_run_stopped
                else -> R.string.bot_agent_status_unknown
            }))
            if (run.reason.isNotBlank()) Text(run.reason)
            if (run.state == "queued") {
                if (run.position > 0) Text(stringResource(R.string.attached_position, run.position))
                if (run.away(now)) Text(stringResource(R.string.attached_away, run.device))
            }
            if (run.active && (run.afterTurn || run.steer == "after_turn")) Text(stringResource(R.string.attached_turn))
            if (run.canSwitch) {
                OutlinedButton(onClick = { send(AttachAction.Switch(run)) }, enabled = !pending) {
                    Text(stringResource(if (run.switchTo == "queue") R.string.attached_switch_queue else R.string.attached_switch_now))
                }
            }
            if (run.tool.isNotBlank()) Text(run.tool, style = MaterialTheme.typography.labelLarge)
            if (run.lastWords.isNotBlank()) Text(run.lastWords)
            progress(run)
            val question = run.question(now)
            when {
                !run.active -> {
                    if (run.result.isNotBlank()) {
                        Text(stringResource(R.string.bot_run_untrusted_text), style = MaterialTheme.typography.labelLarge)
                        Text(run.result)
                    }
                    if (run.stopped.isNotBlank()) Text(run.stopped)
                    if (run.open.isNotEmpty()) Text(stringResource(R.string.attached_left_open))
                    run.open.forEach { Text(it) }
                }
                question != null && question.id in answered -> Text(stringResource(R.string.bot_run_request_answered))
                question != null -> key(question.id) {
                    Text(question.text)
                    Row {
                        Button(onClick = { send(AttachAction.Answer(run, true)) }, enabled = !pending) {
                            Text(stringResource(R.string.hotspot_proxy_allow))
                        }
                        TextButton(onClick = { send(AttachAction.Answer(run, false)) }, enabled = !pending) {
                            Text(stringResource(R.string.bot_run_deny))
                        }
                    }
                }
                run.prompt?.relayed == true && !run.prompt.local -> Text(stringResource(R.string.bot_run_request_elsewhere))
                run.prompt?.relayed == true -> Text(stringResource(R.string.bot_work_waiting))
                run.state == "waiting" || run.prompt != null ->
                    Text(stringResource(R.string.attached_wait, run.prompt?.device?.ifBlank { run.device } ?: run.device))
            }
            if (run.canSteer) {
                var text by remember(run.id) { mutableStateOf("") }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.bot_run_placeholder)) },
                    enabled = !pending,
                )
                TextButton(enabled = !pending && text.isNotBlank(), onClick = {
                    send(AttachAction.Steer(run, text))
                    text = ""
                }) {
                    Text(stringResource(if (run.steer == "immediate") R.string.bot_run_steer else R.string.send))
                }
            }
            if (run.active) {
                if (run.stoppable) {
                    OutlinedButton(onClick = { send(AttachAction.Stop(run)) }, enabled = !pending) {
                        Text(stringResource(if (run.state == "queued") R.string.attached_withdraw else R.string.bot_run_stop))
                    }
                } else Text(stringResource(R.string.attached_no_stop))
            }
        }
    }
}

private fun summary(vararg parts: String) = parts.filter(String::isNotBlank).joinToString(" · ")
