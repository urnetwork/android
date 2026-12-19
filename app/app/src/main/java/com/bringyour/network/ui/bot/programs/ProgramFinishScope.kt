package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val finishFields = mapOf(
    "repository" to R.string.programs_repository,
    "branch" to R.string.programs_branch,
    "target" to R.string.programs_target,
    "remote" to R.string.remote,
    "destination" to R.string.bridge_destination,
)
private val practices = mapOf("merge" to R.string.programs_merge, "pull_request" to R.string.programs_pull_request)

private fun branchRef(value: String): Boolean {
    if (value == "HEAD" || value == "@" || value.startsWith('-') || value.endsWith('.')) return false
    if (".." in value || value.any { it in " :\\^~" }) return false
    return value.split('/').none { it.isEmpty() || it.startsWith('.') || it.endsWith(".lock") }
}

private fun visibleDestination(value: String): Boolean {
    if (value.startsWith('-') || value.any { it.isWhitespace() || it in "@#%\\" }) return false
    if ("://" in value && value.substringBefore("://") !in setOf("ur", "ssh", "https")) return false
    return value.substringAfter("://").split('/').none { it.isEmpty() || it == "." || it == ".." }
}

private fun literal(row: JsonObject): Boolean {
    if (row.keys != finishFields.keys + "practice" || row.exact("practice") !in practices) return false
    for (key in finishFields.keys) {
        val value = row.exact(key) ?: return false
        if (value.trim() != value || value.any { it in "*?[]{}" }) return false
        if (value.codePoints().anyMatch {
            Character.getType(it) == Character.FORMAT.toInt() || it == 0x2028 || it == 0x2029
        }) return false
        when (key) {
            "repository" -> if (value.endsWith('/') || value.split('/').any { it == "." || it == ".." }) return false
            "branch", "target" -> if (!branchRef(value)) return false
            "remote" -> if (!branchRef(value) || '/' in value) return false
            "destination" -> if (!visibleDestination(value)) return false
        }
    }
    return row["branch"] != row["target"]
}

private fun bytes(a: String, b: String): Int {
    val first = a.toByteArray()
    val other = b.toByteArray()
    for (index in 0 until minOf(first.size, other.size)) {
        val different = (first[index].toInt() and 255) - (other[index].toInt() and 255)
        if (different != 0) return different
    }
    return first.size - other.size
}

internal fun orderedFinishes(rows: List<JsonObject>): List<JsonObject>? {
    if (rows.any { !literal(it) }) return null
    if (rows.distinctBy { it["repository"] to it["branch"] }.size != rows.size) return null
    return rows.sortedWith { first, other ->
        val order = bytes(requireNotNull(first.exact("repository")), requireNotNull(other.exact("repository")))
        if (order != 0) order else bytes(requireNotNull(first.exact("branch")), requireNotNull(other.exact("branch")))
    }
}

/** Unknown grants cannot be omitted from the review. A host cannot add or discard a Finish choice. */
internal fun matchesStandingScope(scope: JsonObject, requested: JsonObject?): Boolean {
    val keys = setOf("mail_recipients", "mail_domains", "fetch_hosts", "calendars", "connections", "finish_threads")
    if (!keys.containsAll(scope.keys) || !keys.containsAll(requested?.keys.orEmpty())) return false
    for ((key, value) in scope) {
        if (value == JsonNull && key != "finish_threads") continue
        val items = value as? JsonArray ?: return false
        for (item in items) {
            when (key) {
                "calendars" -> if (item !is JsonObject || item.keys != setOf("link", "target", "label")) return false
                "connections" -> if (item !is JsonObject || item.keys != setOf("label", "methods")) return false
                "finish_threads" -> if (item !is JsonObject) return false
                else -> if (item !is JsonPrimitive || !item.isString) return false
            }
        }
    }
    if (requested?.get("finish_threads") != scope["finish_threads"]) return false
    if ("finish_threads" !in scope) return true
    val rows = scope.objects("finish_threads")
    return rows.isNotEmpty() && rows == orderedFinishes(rows)
}

@Composable
private fun FinishRow(item: JsonObject) {
    finishFields.forEach { (key, label) -> Text(stringResource(label) + " · " + item.exact(key)) }
    Text(stringResource(practices.getValue(requireNotNull(item.exact("practice")))))
}

@Composable
internal fun FinishScopeForm(): List<JsonObject>? {
    var enabled by remember { mutableStateOf(false) }
    val rows = remember { mutableStateListOf<JsonObject>() }
    val fields = remember { mutableStateMapOf<String, String>() }
    Row {
        Checkbox(checked = enabled, onCheckedChange = {
            enabled = it
            rows.clear()
            fields.clear()
        })
        Text(stringResource(R.string.programs_allow_finish))
    }
    if (!enabled) return emptyList()
    rows.forEach { row ->
        FinishRow(row)
        TextButton(onClick = { rows.remove(row) }) { Text(stringResource(R.string.remove)) }
    }
    finishFields.forEach { (key, label) ->
        OutlinedTextField(
            value = fields[key].orEmpty(),
            onValueChange = { if (it.isEmpty()) fields.remove(key) else fields[key] = it },
            singleLine = true,
            label = { Text(stringResource(label)) },
        )
    }
    practices.forEach { (mode, label) ->
        Row {
            RadioButton(selected = fields["practice"] == mode, onClick = { fields["practice"] = mode })
            Text(stringResource(label))
        }
    }
    val candidate = JsonObject(fields.mapValues { JsonPrimitive(it.value) })
    Button(enabled = orderedFinishes(rows + candidate) != null, onClick = {
        rows.add(candidate)
        fields.clear()
    }) { Text(stringResource(R.string.add)) }
    if (fields.isNotEmpty() || rows.isEmpty()) return null
    return orderedFinishes(rows)
}

@Composable
internal fun FinishScopeReview(scope: JsonObject): Boolean {
    val rows = scope.objects("finish_threads")
    if (rows.isEmpty()) return true
    var allowed by remember(scope) { mutableStateOf(false) }
    rows.forEach { FinishRow(it) }
    Row {
        Checkbox(checked = allowed, onCheckedChange = { allowed = it })
        Text(stringResource(R.string.programs_allow_finish))
    }
    return allowed
}
