package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize
import java.math.BigDecimal
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class ProgramRunner(val id: String, val name: String)

internal fun money(amount: Long) = "USD " + BigDecimal.valueOf(amount, 9).stripTrailingZeros().toPlainString()

@Composable
internal fun ProgramImportBudget(budget: JsonObject) {
    for ((key, title) in listOf(
        "run_nano_usd" to R.string.bot_wait_holds_run,
        "day_nano_usd" to R.string.programs_day,
        "month_nano_usd" to R.string.programs_month,
    )) {
        budget.number(key)?.takeIf { it > 0 }?.let { Text(stringResource(title) + " · " + money(it)) }
    }
}

/** Decimal input stays exact down to a nano-dollar. The daemon validates time and scope. */
internal fun programScheduleDraft(
    fields: Map<String, String>,
    runner: ProgramRunner?,
    schedule: String?,
    finishes: List<JsonObject> = emptyList(),
): JsonObject? {
    val ordered = orderedFinishes(finishes) ?: return null
    if (runner == null || !ProgramsJson.validId(runner.id)) return null
    val trigger = fields["trigger"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val zone = fields["zone"]?.trim()?.takeIf { it in ZoneId.getAvailableZoneIds() } ?: return null
    fun csv(field: String) = JsonArray(fields[field].orEmpty().split(',').map { it.trim() }
        .filter { it.isNotEmpty() }.distinct().map { JsonPrimitive(it) })
    fun minutes(field: String) = fields[field]?.toIntOrNull()?.takeIf { it >= 0 }
    fun amount(field: String): Long? {
        val raw = fields[field]?.takeIf { it.matches(Regex("[0-9]{1,10}([.][0-9]{1,9})?")) } ?: return null
        return runCatching { BigDecimal(raw).movePointRight(9).longValueExact() }.getOrNull()?.takeIf { it > 0 }
    }
    val run = amount("run") ?: return null
    val month = amount("month")?.takeIf { it >= run } ?: return null
    val catchUp = minutes("catch") ?: return null
    val pause = minutes("pause") ?: return null
    return buildJsonObject {
        if (schedule != null) put("schedule_id", schedule)
        put("trigger", trigger)
        put("zone", zone)
        put("runner", runner.id)
        put("runner_name", botSanitize(runner.name))
        put("catch_up_minutes", catchUp)
        put("pause_limit_minutes", pause)
        put("tools", csv("tools"))
        put("scope", buildJsonObject {
            put("mail_recipients", csv("mail"))
            put("mail_domains", csv("domains"))
            put("fetch_hosts", csv("hosts"))
            if (ordered.isNotEmpty()) put("finish_threads", JsonArray(ordered))
        })
        put("run_budget_nano_usd", run)
        put("month_budget_nano_usd", month)
    }
}

@Composable
internal fun ProgramScheduleForm(page: ProgramDetail, zone: ZoneId): JsonObject? {
    val current = page.schedule
    val fields = remember {
        mutableStateMapOf(
            "trigger" to current?.exact("trigger").orEmpty(),
            "zone" to (current?.exact("zone") ?: zone.id),
            "catch" to (current?.number("catch_up_minutes")?.toString() ?: "360"),
            "pause" to (current?.number("pause_limit_minutes")?.toString() ?: "1440"),
        )
    }
    var selected by remember { mutableStateOf(page.runners.singleOrNull { it.id == current?.id("runner") }) }
    ProgramTitle(stringResource(R.string.device))
    for (device in page.runners) {
        TextButton(onClick = { selected = device }) {
            val check = if (device == selected) "✓ " else ""
            Text(check + botSanitize(device.name) + " · " + device.id)
        }
    }
    if (page.runners.isEmpty()) ProgramsQuiet(stringResource(R.string.settings_approvals_details_unavailable))
    ProgramsQuiet("daily 07:00 due 07:30\nweekly mon,wed 23:55 due 00:20\nevery 2h due in 30m\nonce 2028-05-01 07:00 due 07:30")
    for ((field, title) in listOf(
        "trigger" to R.string.programs_schedule, "zone" to R.string.settings_calendar_zone,
        "catch" to R.string.programs_catch, "pause" to R.string.programs_pause,
        "tools" to R.string.programs_tools, "mail" to R.string.programs_recipients,
        "domains" to R.string.programs_domains, "hosts" to R.string.programs_sites,
        "run" to R.string.programs_run_budget, "month" to R.string.programs_month_budget,
    )) {
        OutlinedTextField(
            value = fields[field].orEmpty(),
            onValueChange = { fields[field] = it },
            singleLine = true,
            label = { Text(stringResource(title)) },
        )
    }
    ProgramsQuiet(stringResource(R.string.programs_schedule_notice))
    val finishes = FinishScopeForm() ?: return null
    return programScheduleDraft(fields, selected, current?.id("schedule_id"), finishes)
}

@Composable
internal fun ProgramScheduleReview(body: JsonObject, timing: ((Boolean) -> Unit)?): Boolean {
    val approval = body.getValue("approval") as JsonObject
    val schedule = approval.getValue("schedule") as JsonObject
    val scope = approval.getValue("scope") as JsonObject
    val accepted = remember(body) { mutableStateMapOf<Int, Boolean>() }
    val reviewers = remember(body) { mutableStateMapOf<Int, Boolean>() }
    ProgramTimingControl(body, schedule.flag("cheapest_by") == true, timing)
    Text(listOfNotNull(schedule.words("trigger"), schedule.words("zone")).joinToString(" · "))
    Text(listOfNotNull(schedule.words("runner_name"), schedule.id("runner_sidecar_id")).joinToString(" · "))
    Text(stringResource(R.string.programs_catch) + " · " + schedule.number("catch_up_minutes"))
    Text(stringResource(R.string.programs_pause) + " · " + schedule.number("pause_limit_minutes"))
    if (body.flag("narrows") == true) ProgramsQuiet(stringResource(R.string.programs_narrows))
    approval.strings("widens").forEach { Text(it) }
    val agents = approval.objects("agents")
    agents.forEachIndexed { index, agent ->
        ProgramAgentLine(agent)
        val reviewer = ProgramReviewer.read(agent.getValue("reviewer") as JsonObject)
        ProgramReviewCost(reviewer, accepted = reviewers[index] == true) { reviewers[index] = it }
        if (agent.exact("label") == "none") {
            Row {
                Checkbox(checked = accepted[index] == true, onCheckedChange = { accepted[index] = it })
                Text(stringResource(R.string.settings_auto_approval_review) + " · " +
                    agent.exact("disclosure_id") + " · " + agent.number("disclosure_version"))
            }
        }
    }
    Text(stringResource(R.string.programs_tools) + " · " + approval.strings("tools").joinToString())
    Text(stringResource(R.string.programs_recipients) + " · " + scope.strings("mail_recipients").joinToString())
    Text(stringResource(R.string.programs_domains) + " · " + scope.strings("mail_domains").joinToString())
    Text(stringResource(R.string.programs_sites) + " · " + scope.strings("fetch_hosts").joinToString())
    scope.objects("calendars").forEach { calendar ->
        Text(listOfNotNull(calendar.words("label"), calendar.words("link"), calendar.words("target")).joinToString(" · "))
    }
    scope.objects("connections").forEach { connection ->
        Text(connection.words("label").orEmpty() + " · " + connection.strings("methods").joinToString())
    }
    (approval["template"] as? JsonObject)?.let { template ->
        Text(listOfNotNull(template.words("id"), template.words("version"), template.words("repository"), template.words("prefix")).joinToString(" · "))
        template.strings("files").forEach { Text(it) }
        ProgramsQuiet(stringResource(R.string.programs_template))
    }
    val run = approval.getValue("run_budget") as JsonObject
    val month = approval.getValue("month_budget") as JsonObject
    Text(stringResource(R.string.programs_run_budget) + " · " + money(requireNotNull(run.number("amount"))))
    Text(stringResource(R.string.programs_month_budget) + " · " + money(requireNotNull(month.number("amount"))))
    ProgramsQuiet(stringResource(R.string.programs_schedule_notice))
    val reviewed = FinishScopeReview(scope)
    return reviewed && agents.indices.all {
        val reviewer = agents[it].getValue("reviewer") as JsonObject
        (agents[it].exact("label") != "none" || accepted[it] == true) &&
            (reviewer.exact("label") != "none" || reviewers[it] == true)
    }
}
