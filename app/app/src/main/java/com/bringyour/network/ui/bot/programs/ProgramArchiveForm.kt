package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.bringyour.network.R
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun ProgramOption(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange)) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label)
    }
}

/** Asking the editor to read history never adds that history to the archive. */
@Composable
internal fun ProgramArchiveForm(selection: ProgramSelection, programs: ProgramActions) {
    val editor = selection.editor
    if (editor == null) {
        var goal by remember { mutableStateOf("") }
        var allowHistory by remember { mutableStateOf(false) }
        var includeHistory by remember { mutableStateOf(false) }
        var description by remember { mutableStateOf("") }
        OutlinedTextField(value = goal, onValueChange = { goal = it }, label = { Text(stringResource(R.string.programs_goal)) })
        if (goal.isBlank()) {
            ProgramOption(stringResource(R.string.programs_include_history), includeHistory) { includeHistory = it }
            if (!includeHistory) ProgramsQuiet(stringResource(R.string.programs_manifest))
            val described = selection.takesDescription && !includeHistory
            if (described) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { typed ->
                        if (typed.codePointCount(0, typed.length) <= ProgramShareSettings().descriptionCharCount) description = typed
                    },
                    label = { Text(stringResource(R.string.programs_share_description)) },
                    supportingText = { Text(stringResource(R.string.programs_link_warning)) },
                )
            }
            Button(onClick = {
                programs.archive(selection, includeHistory, emptySet(), if (described) description else "")
            }) {
                Text(stringResource(R.string.other_device_review))
            }
        } else {
            ProgramOption(stringResource(R.string.programs_allow_history), allowHistory) { allowHistory = it }
            Button(onClick = {
                programs.editor(selection, EditorStep.REVIEW, buildJsonObject {
                    put("goal", goal)
                    put("allow_history", allowHistory)
                })
            }) { Text(stringResource(R.string.other_device_review)) }
        }
        return
    }
    val body = editor.body
    Text(body.words("goal").orEmpty())
    Text(body.words("model").orEmpty())
    if (editor.reviewed) {
        body.words("statement")?.takeIf { it.isNotBlank() }?.let { Text(it) }
        if (body.flag("allow_history") == true) Text(stringResource(R.string.programs_allow_history))
        if (body.flag("acknowledgment_required") == true) {
            ProgramsQuiet(stringResource(R.string.settings_auto_approval_review))
        } else {
            Button(onClick = { programs.editor(selection, EditorStep.PROPOSE) }) {
                Text(stringResource(R.string.programs_propose))
            }
        }
        return
    }
    ProgramTitle(body.words("name").orEmpty())
    body.words("description")?.let { Text(it) }
    if (body.flag("untrusted") == true) ProgramsQuiet(stringResource(R.string.bot_run_untrusted_text))
    val changes = remember(editor.token) { mutableStateMapOf<String, String>() }
    val citations = remember(editor.token) { mutableStateMapOf<String, Boolean>() }
    val selectedPlans = remember(editor.token) { mutableStateMapOf<String, String>() }
    body.objects("agents").forEach { agent ->
        val name = requireNotNull(agent.exact("name"))
        ProgramAgentLine(agent)
        if (!editor.accepted) editor.plans[name]?.let { model ->
            ProgramOption(
                stringResource(R.string.programs_choose_plan_model, model, name, body.words("name").orEmpty()),
                selectedPlans[name] == model,
            ) { checked ->
                if (checked) selectedPlans[name] = model else selectedPlans.remove(name)
            }
        }
        val instructions = agent.words("instructions").orEmpty()
        if (editor.accepted) {
            Text(instructions)
        } else {
            OutlinedTextField(
                value = changes[name] ?: instructions,
                onValueChange = { if (it == instructions) changes.remove(name) else changes[name] = it },
                label = { Text(name) },
            )
        }
    }
    body.objects("edges").forEach { edge ->
        val words = if (edge.exact("kind") == "launches") R.string.programs_launches else R.string.programs_messages
        Text(stringResource(words, edge.words("from").orEmpty(), edge.words("to").orEmpty()))
    }
    body.objects("diff").forEach { difference ->
        Text(difference.words("agent").orEmpty())
        ProgramsQuiet("− " + difference.words("before").orEmpty())
        Text("+ " + difference.words("after").orEmpty())
    }
    if (editor.accepted && body.objects("citations").isNotEmpty()) {
        ProgramTitle(stringResource(R.string.programs_include_history))
    }
    body.objects("citations").forEach { citation ->
        val id = requireNotNull(citation.exact("id"))
        val label = listOfNotNull(
            citation.words("agent"), id,
            if (citation.flag("untrusted") == true) stringResource(R.string.bot_run_untrusted_text) else null,
        ).joinToString(" · ")
        if (editor.accepted) {
            ProgramOption(label, citations[id] == true) { citations[id] = it }
        } else {
            ProgramsQuiet(label)
        }
    }
    if (editor.accepted) {
        val selected = citations.filterValues { it }.keys
        Button(onClick = { programs.archive(selection, selected.isNotEmpty(), selected) }) {
            Text(stringResource(R.string.other_device_review))
        }
    } else {
        if (changes.isNotEmpty()) {
            Button(onClick = { programs.editor(selection, EditorStep.EDIT, JsonObject(changes.mapValues { JsonPrimitive(it.value) })) }) {
                Text(stringResource(R.string.programs_edit))
            }
        } else {
            Button(
                onClick = {
                    val choices = JsonObject(selectedPlans.mapValues { JsonPrimitive(it.value) })
                    programs.editor(selection, EditorStep.ACCEPT, choices)
                },
                enabled = selectedPlans.toMap() == editor.plans,
            ) {
                Text(stringResource(R.string.programs_accept))
            }
        }
        TextButton(onClick = { programs.editor(selection, EditorStep.DISCARD) }) {
            Text(stringResource(R.string.programs_discard))
        }
    }
}

/** Changing even one binary choice requires a new review before the file can leave. */
@Composable
internal fun ProgramArchiveContents(selection: ProgramSelection, programs: ProgramActions): Boolean {
    val body = requireNotNull(selection.review).body
    if (body.flag("history") == true) {
        Text(stringResource(R.string.epoch_history))
    } else {
        ProgramsQuiet(stringResource(R.string.programs_manifest))
    }
    body.number("agentx_byte_count")?.let { ProgramsQuiet(it.toString() + " B") }
    body.objects("counts").forEach { count ->
        Text(listOfNotNull(count.words("category"), count.number("count")).joinToString(" · "))
    }
    Text(stringResource(R.string.programs_removed) + " · " + body.number("removed_count"))
    body.objects("removed").forEach { rule ->
        Text(listOfNotNull(rule.words("rule"), rule.number("count")).joinToString(" · "))
    }
    val binary = body.objects("binary")
    val included = binary.filter { it.flag("included") == true }.mapNotNull { it.exact("id") }.toSet()
    var selected by remember(selection.review) { mutableStateOf(included) }
    binary.forEach { file ->
        val id = requireNotNull(file.exact("id"))
        val label = listOfNotNull(file.words("type"), file.number("size").toString() + " B", id).joinToString(" · ")
        if (selection.pending) {
            ProgramsQuiet(if (id in included) "✓ " + label else "− " + label)
        } else {
            ProgramOption(label, id in selected) { selected = if (it) selected + id else selected - id }
        }
    }
    if (selected == included) return true
    Button(onClick = { programs.reviewBinary(selection, selected) }) { Text(stringResource(R.string.other_device_review)) }
    return false
}
