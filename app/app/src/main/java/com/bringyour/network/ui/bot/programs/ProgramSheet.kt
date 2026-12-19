package com.bringyour.network.ui.bot.programs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botDeadlineDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** Keep an external document picker tied to the exact session and review that opened it. */
@Composable
internal fun rememberProgramFilePicker(
    programs: ProgramActions,
    selection: ProgramSelection?,
): (ProgramSelection) -> Unit {
    var pending by remember { mutableStateOf<ProgramSelection?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        result = uri?.toString()
        if (uri == null) pending = null
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        result = uri?.toString()
        if (uri == null) pending = null
    }
    LifecycleResumeEffect(selection, result) {
        val file = result
        if (file != null) {
            if (selection != null && selection === pending) programs.submit(selection, file = file)
            pending = null
            result = null
        }
        onPauseOrDispose {}
    }
    return { shown ->
        if (pending == null && shown === programs.selection) {
            pending = shown
            try {
                if (shown.action == ProgramAction.IMPORT) read.launch(arrayOf("*/*")) else save.launch("program.agentx")
            } catch (_: Exception) {
                pending = null
                programs.failed(shown)
            }
        }
    }
}

@Composable
internal fun ProgramSheet(
    selection: ProgramSelection,
    programs: ProgramActions,
    zone: ZoneId,
    pickFile: (ProgramSelection) -> Unit,
) {
    val action = selection.action
    val title = programActionTitle(action, selection.page?.row)
    val review = selection.review
    if (action == ProgramAction.SCHEDULE && !selection.pending) ProgramDeliverySwitch(programs, selection)
    val page = selection.page
    var ready = true
    var due: Instant? = null
    var options = JsonObject(emptyMap())
    if (review != null) {
        val body = review.body
        if (selection.pending) ProgramTitle(stringResource(R.string.bot_run_approval_title))
        if (action == ProgramAction.TRUST || action == ProgramAction.IMPORT) {
            ProgramTitle(stringResource(R.string.bot_run_untrusted_text))
        }
        body.words("name")?.let { Text(it) }
        body.words("description")?.let { Text(it) }
        body.words("source")?.let { ProgramsQuiet(it) }
        body.words("sha256")?.let { ProgramsQuiet(it) }
        when (action) {
            ProgramAction.SCHEDULE -> {
                val timing: ((Boolean) -> Unit)? = if (selection.pending) null else { wait ->
                    programs.reviewTiming(selection, wait)
                }
                ready = ProgramScheduleReview(body, timing)
            }
            ProgramAction.IMPORT -> {
                body.words("template_origin")?.takeIf { it.isNotBlank() }?.let { ProgramTemplateOrigin(it) }
                val choices = ProgramImportReview(body)
                ready = choices != null
                options = choices ?: JsonObject(emptyMap())
            }
            ProgramAction.TRUST -> {
                body.objects("agents").forEach { agent ->
                    ProgramAgentLine(agent)
                    Text(agent.words("instructions").orEmpty())
                }
                ProgramsQuiet(stringResource(R.string.programs_trust_warning))
            }
            ProgramAction.EXPORT, ProgramAction.SHARE -> {
                body.objects("agents").forEach { ProgramAgentLine(it) }
                ready = ProgramArchiveContents(selection, programs)
                if (action == ProgramAction.SHARE) {
                    Text(stringResource(R.string.programs_link_warning))
                    body.strings("lines").forEach { Text(it) }
                    body.words("link")?.let { Text(it) }
                    body.words("warning")?.let { ProgramsQuiet(it) }
                }
            }
            else -> return
        }
    } else {
        when (action) {
            ProgramAction.RUN -> {
                val inputs = requireNotNull(page).inputs
                val values = remember { mutableStateMapOf<String, String>() }
                if (!page.row.trusted) ProgramsQuiet(stringResource(R.string.bot_run_untrusted_text))
                inputs.forEach { input ->
                    OutlinedTextField(
                        value = values[input.name].orEmpty(),
                        onValueChange = { values[input.name] = it },
                        label = { Text(input.name + " · " + input.kind) },
                        supportingText = { Text(input.prompt) },
                    )
                }
                ready = inputs.all { !values[it.name].isNullOrBlank() }
                options = JsonObject(values.mapValues { JsonPrimitive(it.value) })
                if (page.manualDeadline) {
                    var dueText by remember(selection, zone) { mutableStateOf<String?>(null) }
                    ProgramTitle(stringResource(R.string.programs_deadline))
                    val text = dueText
                    if (text == null) {
                        val window = page.deadlineSeconds?.let { " · $it s" }.orEmpty()
                        ProgramsQuiet(stringResource(R.string.bot_deadline_default) + window)
                        TextButton(onClick = { dueText = "" }) { Text(stringResource(R.string.change)) }
                    } else {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { dueText = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.bot_deadline_datetime, zone.id)) },
                            placeholder = { Text("2030-01-01 12:00") },
                        )
                        due = botDeadlineDate(text, zone)
                        ready = ready && due?.let(programs::canStartBy) == true
                        TextButton(onClick = { dueText = null }) { Text(stringResource(R.string.clear)) }
                    }
                }
            }
            ProgramAction.STOP -> ProgramsQuiet(stringResource(R.string.programs_stop_local))
            ProgramAction.TRUST -> ProgramsQuiet(stringResource(R.string.programs_trust_warning))
            ProgramAction.REVOKE -> Text(requireNotNull(page).shares.single { it.id == selection.shareId }.host)
            ProgramAction.SCHEDULE -> {
                val request = ProgramScheduleForm(requireNotNull(page), zone)
                ready = request != null
                options = request ?: JsonObject(emptyMap())
            }
            ProgramAction.IMPORT -> ProgramsQuiet(stringResource(R.string.programs_import_notice))
            ProgramAction.EXPORT, ProgramAction.SHARE -> {
                ProgramArchiveForm(selection, programs)
                TextButton(onClick = { programs.back(selection) }) { Text(stringResource(R.string.cancel)) }
                return
            }
            else -> Unit
        }
    }
    val choose = action == ProgramAction.IMPORT && review == null || action == ProgramAction.EXPORT && review != null
    val preview = review == null && action in setOf(ProgramAction.TRUST, ProgramAction.SCHEDULE)
    val label = when {
        preview -> stringResource(R.string.other_device_review)
        review != null && action == ProgramAction.IMPORT -> stringResource(R.string.programs_add)
        review != null && action == ProgramAction.SCHEDULE -> stringResource(R.string.save)
        else -> title
    }
    Button(enabled = ready, onClick = {
        if (choose) pickFile(selection) else programs.submit(selection, options, due = due)
    }) { Text(label) }
    TextButton(onClick = { programs.back(selection) }) { Text(stringResource(R.string.cancel)) }
}

@Composable
internal fun ProgramAgentLine(agent: JsonObject) {
    ProgramTitle(agent.words("name").orEmpty())
    Text(listOfNotNull(agent.words("role"), agent.words("model"), agent.words("profile"), agent.words("label")).joinToString(" · "))
}

@Composable
private fun ProgramImportReview(body: JsonObject): JsonObject? {
    val choices = remember { mutableStateMapOf<String, String>() }
    val models = body.strings("models")
    val agents = body.objects("agents")
    agents.forEach { agent ->
        val name = requireNotNull(agent.exact("name"))
        ProgramAgentLine(agent)
        Text(agent.strings("tools").joinToString(" · "))
        agent.strings("dropped_tools").forEach { tool -> Text("− " + tool) }
        (agent["budget"] as? JsonObject)?.let { budget -> ProgramImportBudget(budget) }
        agent.words("check_message")?.let { ProgramsQuiet(it) }
        if (agent.flag("model_refused") == true) {
            Text(stringResource(R.string.bot_agent_model))
            models.forEach { model ->
                TextButton(onClick = { choices[name] = model }) {
                    Text(if (choices[name] == model) "✓ " + model else model)
                }
            }
        }
    }
    (body["schedule"] as? JsonObject)?.let { schedule ->
        Text(listOfNotNull(schedule.words("trigger"), schedule.words("runner")).joinToString(" · "))
    }
    ProgramsQuiet(stringResource(R.string.programs_import_notice))
    val complete = agents.filter { it.flag("model_refused") == true }.all { choices[it.exact("name").orEmpty()] in models }
    return if (complete) buildJsonObject { put("models", JsonObject(choices.mapValues { JsonPrimitive(it.value) })) } else null
}

@Composable
internal fun ProgramSharedLink(link: String) {
    val clipboard = LocalClipboardManager.current
    Text(link)
    ProgramsQuiet(stringResource(R.string.programs_link_warning))
    TextButton(onClick = { clipboard.setText(AnnotatedString(link)) }) {
        Text(stringResource(R.string.vless_copy_link))
    }
}
