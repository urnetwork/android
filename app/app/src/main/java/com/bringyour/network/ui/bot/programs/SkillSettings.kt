package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize
import java.math.BigDecimal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val skillName = Regex("[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])?")
internal fun validSkillName(name: String): Boolean = skillName.matches(name)

internal fun skillUsd(value: String): Long? {
    if (!value.matches(Regex("[0-9]{1,10}(?:\\.[0-9]{1,9})?"))) return null
    return runCatching { BigDecimal(value).movePointRight(9).longValueExact() }.getOrNull()?.takeIf { it > 0 }
}

private enum class ImportField(val title: Int, val lines: Boolean = false) {
    Name(R.string.name_label),
    Harness(R.string.bot_agent_harness),
    Model(R.string.bot_agent_model),
    Size(R.string.skills_size),
    Setup(R.string.skills_setup, true),
    Network(R.string.network),
    Hosts(R.string.skills_runtime, true),
    Env(R.string.settings, true),
    Repo(R.string.programs_repository),
    Idle(R.string.skills_idle),
    SetupMinutes(R.string.skills_setup_minutes),
    Limit(R.string.skills_limit),
}

/** Edits produce options for a new review. No authority or token survives Change. */
private class ImportForm(private val page: SkillPage.Edit) {
    private val previous = page.shown.values
    private val firstCopy = page.original === page.shown
    val fields = mutableStateMapOf(
        ImportField.Name to if (firstCopy) "" else page.shown.name,
        ImportField.Harness to previous.harness,
        ImportField.Model to previous.model,
        ImportField.Size to previous.size,
        ImportField.Setup to if (firstCopy) "" else previous.setupHosts.joinToString("\n"),
        ImportField.Network to if (firstCopy) "default" else previous.egress,
        ImportField.Hosts to if (firstCopy) "" else previous.runtimeHosts.joinToString("\n"),
        ImportField.Env to if (firstCopy) "" else previous.env.joinToString("\n") { it.name + "=" + it.value },
        ImportField.Repo to if (firstCopy) "ask" else previous.repo,
        ImportField.Idle to previous.idleMinutes.toString(),
        ImportField.SetupMinutes to previous.setupMinutes.toString(),
        ImportField.Limit to BigDecimal.valueOf(previous.budget, 9).stripTrailingZeros().toPlainString(),
    )

    private fun lines(field: ImportField) = fields.getValue(field).lines().filter { it.isNotEmpty() }
        .map { SkillReplies.identity(it) }

    fun choices(): JsonObject = buildJsonObject {
        val name = fields.getValue(ImportField.Name)
        require(validSkillName(name) && name != page.original?.name)
        put("name", name)
        val harness = fields.getValue(ImportField.Harness)
        require(harness in setOf("codex", "claude"))
        put("harness", harness)
        put("model", SkillReplies.identity(fields.getValue(ImportField.Model)))
        put("size", SkillReplies.identity(fields.getValue(ImportField.Size)))
        put("egress", SkillReplies.identity(fields.getValue(ImportField.Network)))
        put("repo", SkillReplies.identity(fields.getValue(ImportField.Repo)))
        put("setup_hosts", JsonArray(lines(ImportField.Setup).map { JsonPrimitive(it) }))
        put("runtime_hosts", JsonArray(lines(ImportField.Hosts).map { JsonPrimitive(it) }))
        put("env", buildJsonObject {
            val seen = mutableSetOf<String>()
            for (line in lines(ImportField.Env)) {
                val key = line.substringBefore('=')
                require('=' in line && key.isNotBlank() && seen.add(key))
                put(key, line.substringAfter('='))
            }
        })
        val idle = fields.getValue(ImportField.Idle).toInt()
        val setup = fields.getValue(ImportField.SetupMinutes).toInt()
        val budget = requireNotNull(skillUsd(fields.getValue(ImportField.Limit)))
        require(idle > 0 && setup > 0)
        put("idle_stop", idle)
        put("setup_minutes", setup)
        put("budget_month", budget)
        // Changing fields never turns on an executable. Only a new switch gesture can do that.
        if (!firstCopy) put("items", buildJsonObject {
            previous.on.forEach { put(it, true) }
            previous.off.forEach { put(it, false) }
        })
    }
}

@Composable
internal fun SkillSettings(page: SkillPage.Edit, owner: SkillPageModel) {
    val form = remember(page) { ImportForm(page) }
    Column {
        if (page.original != null) Text(stringResource(R.string.skills_copy))
        Text(botSanitize(page.shown.values.source))
        Text(botSanitize(page.shown.values.commit))
        for (key in ImportField.entries) {
            OutlinedTextField(
                value = form.fields.getValue(key),
                onValueChange = { if (it.length <= 4096) form.fields[key] = it },
                label = {
                    val units = when (key) {
                        ImportField.Env -> " · KEY=VALUE"
                        ImportField.Limit -> " · USD"
                        else -> ""
                    }
                    Text(stringResource(key.title) + units)
                },
                singleLine = !key.lines,
                modifier = Modifier.fillMaxWidth().testTag("skill-" + key.name),
            )
        }
        val choices = runCatching { form.choices() }.getOrNull()
        Button(onClick = { if (choices != null) owner.act(page) { revise(page, choices) } },
            enabled = choices != null, modifier = Modifier.testTag("skill-revise")) {
            Text(stringResource(R.string.migration_bar_review))
        }
    }
}
