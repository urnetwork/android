package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.amplifiers.ProgramAttempts
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.models.ModelPickerProgram
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.longOrNull

internal fun JsonObject.words(field: String): String? =
    (get(field) as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::botSanitize)

// A label can be cleaned for display. Never change the target of a navigation or an action.
internal fun JsonObject.exact(field: String): String? =
    (get(field) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf {
        it.isNotBlank() && botSanitize(it) == it && it.none(Char::isISOControl)
    }

internal fun JsonObject.id(field: String): String? = exact(field)?.takeIf(ProgramsJson::validId)

internal fun JsonObject.number(field: String): Long? =
    (get(field) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 }

internal fun JsonObject.flag(field: String): Boolean? =
    (get(field) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

internal fun JsonObject.objects(field: String) = (get(field) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal fun JsonObject.strings(field: String): List<String> =
    (get(field) as? JsonArray).orEmpty().mapNotNull { value ->
        (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::botSanitize)
    }

internal class ProgramNode(val name: String, val role: String?, val model: String?, val state: String?)

internal class ProgramEdge(val from: String, val to: String, val launches: Boolean)

internal class ProgramInput(val name: String, val kind: String, val prompt: String)

internal class ProgramRun(
    val runId: String,
    val entry: String,
    val started: Long?,
    val status: ProgramStatusRead,
    val spend: Long?,
    val refinementSpend: ProgramRefinementSpend?,
)

internal class ProgramProblem(val id: String, val title: String, val reason: String?, val reports: Int)

internal class ProgramLink(val id: String, val host: String)

internal class ProgramDetail(
    val row: ProgramRow,
    val description: String?,
    val status: ProgramStatusRead,
    val nodes: List<ProgramNode>,
    val edges: List<ProgramEdge>,
    val inputs: List<ProgramInput>,
    val runs: List<ProgramRun>,
    val actions: Set<String>,
    val shares: List<ProgramLink>,
    val schedule: JsonObject?,
    val problems: List<ProgramProblem>,
    val pick: ModelPickerProgram?,
    val refinement: ProgramRefinement?,
    val unavailable: Set<String>,
    val deadlineSeconds: Long?,
    val itemDeadlineSeconds: Long?,
    private val work: BotWorkReport? = null,
    val templateUpdate: ProgramTemplateUpdate? = null,
    val manualDeadline: Boolean = false,
    val templateDrafts: TemplateUpgrade? = null,
    val attempts: ProgramAttempts? = null,
    val monthSavingNanoUsd: Long? = null,
    val deliveryReviewer: ProgramReviewer? = null,
) {
    var runners: List<ProgramRunner> = emptyList()
    var deadline: BotDeadlineCard? = null

    // Show lists only Run and Stop on a tagged device. No owner controls there.
    val owner get() = "favorite" in actions

    /** Programs.Show reports a plan for its selected entry run only. */
    fun reportedPlan(run: String?, current: ProgramRowStatusInput): BotWorkReport? {
        val reported = work ?: return null
        val selected = (status as? ProgramStatusRead.Known)?.report ?: return null
        if (run == null || selected.run != run || selected.version != PROGRAM_STATUS_VERSION) return null
        if (runs.singleOrNull { it.runId == run } == null || selected.progress?.goal != reported.goal) return null
        val progress = when (current) {
            is ProgramRowStatusInput.Active -> current.entryProgress
            is ProgramRowStatusInput.BetweenRuns -> current.previousProgress
            else -> null
        }
        val goal = when (progress) {
            is ProgramRunProgress.Finite -> progress.goal
            is ProgramRunProgress.OpenEnded -> progress.goal
            else -> null
        }
        return reported.takeIf { it.goal == goal }
    }

    companion object {
        private fun report(page: JsonObject): BotWorkReport? {
            val raw = page["work"] as? JsonObject ?: return null
            return runCatching {
                val work = SidecarJson.decodeFromJsonElement<BotWorkReport>(raw)
                require(work.hasCompleteSteps() && work.goal.isNotBlank())
                require(work.steps.size in 1..BotWorkTierSettings().maximumPlanSteps)
                require(work.steps.distinctBy { it.id }.size == work.steps.size && work.steps.all { it.id.isNotBlank() })
                work.copy(
                    goal = botSanitize(work.goal),
                    steps = work.steps.map { it.copy(title = it.title?.let(::botSanitize), note = it.note?.let(::botSanitize)) },
                ).also { require(it.hasCompleteSteps() && it.goal.isNotBlank()) }
            }.getOrNull()
        }

        // Only the local core publishes this field after verifying the activation.
        // A second or changed schedule cannot borrow the primary schedule's amount.
        private fun monthSaving(page: JsonObject, saved: JsonObject, schedule: JsonObject?): Long? {
            val actions = page["actions"] as? JsonArray ?: return null
            if (JsonPrimitive("favorite") !in actions || JsonPrimitive("schedule") !in actions ||
                saved.flag("trusted") != true || saved.number("spend_today_nano_usd") == null) return null
            val row = schedule ?: return null
            val listed = saved["schedule"] as? JsonObject ?: return null
            val key = "saved_by_waiting_nano_usd"
            if (row.id("schedule_id") == null || row.id("runner") == null || row.flag("paused") != false ||
                row.exact("state") != "active" || row.exact("trigger") == null || row.exact("zone") == null ||
                row - key != listed) return null
            return row.number(key)?.takeIf { it > 0 && JsonPrimitive(it) == row[key] }
        }

        fun read(programId: String, json: String): ProgramDetail {
            val page = SidecarJson.parseToJsonElement(json) as JsonObject
            val row = ProgramsJson.row(page.getValue("program"))
            require(row.programId == programId)
            val status = page["status"]?.let(ProgramsJson::status)?.takeIf { it.programId == programId }
            val nodes = page.objects("nodes").mapNotNull { node ->
                val name = node.exact("name") ?: return@mapNotNull null
                ProgramNode(name, node.words("role"), node.words("model"), node.words("state"))
            }
            val names = nodes.map { it.name }.toSet()
            val edges = page.objects("edges").mapNotNull { edge ->
                val from = edge.exact("from")?.takeIf { it in names } ?: return@mapNotNull null
                val to = edge.exact("to")?.takeIf { it in names } ?: return@mapNotNull null
                val kind = edge.exact("kind")?.takeIf { it == "messages" || it == "launches" } ?: return@mapNotNull null
                ProgramEdge(from, to, kind == "launches")
            }
            val inputs = page.objects("inputs").map { input ->
                val name = requireNotNull(input.exact("name"))
                ProgramInput(name, requireNotNull(input.exact("kind")), input.words("prompt").orEmpty())
            }
            require(inputs.distinctBy { it.name }.size == inputs.size)
            val runs = page.objects("runs").mapNotNull { run ->
                val runId = run.id("run_id") ?: return@mapNotNull null
                val entry = run.exact("entry") ?: return@mapNotNull null
                val report = ProgramStatusReport(
                    programId, PROGRAM_STATUS_VERSION, runId, true,
                    when (run.flag("running")) {
                        true -> 1
                        false -> 0
                        null -> null
                    },
                    run.exact("busy"), null, run.number("needs_you")?.takeIf { it <= Int.MAX_VALUE }?.toInt(),
                    (run["progress"] as? JsonObject)?.let(ProgramsJson::progress),
                )
                ProgramRun(
                    runId, entry, run.exact("started")?.let(ProgramsJson::millisOf),
                    ProgramStatusRead.Known(report), run.number("spend_window_nano_usd"),
                    (run["refinement_spend"] as? JsonObject)?.let { SidecarJson.decodeFromJsonElement<ProgramRefinementSpend>(it) },
                )
            }
            val problems = page.objects("problems").mapNotNull { problem ->
                if (problem.exact("kind") != "problem" || problem.id("message") != programId ||
                    problem.exact("state") !in setOf("open", "finishing", "gone unmerged")) return@mapNotNull null
                val id = problem.exact("id")?.takeIf { it.matches(Regex("[a-f0-9]{32}")) } ?: return@mapNotNull null
                ProgramProblem(id, problem.words("title").orEmpty(), problem.words("why"),
                    problem.strings("problemRunIds").filter(ProgramsJson::validId).distinct().size)
            }.distinctBy { it.id }
            val sourcePick = page["pick"] as? JsonObject
            val pick = sourcePick?.let {
                val version = it.id("version") ?: return@let null
                val id = it.exact("id") ?: return@let null
                ModelPickerProgram(programId, version, it.exact("task").orEmpty(), id)
            }
            val shares = page.objects("shares").mapNotNull { share ->
                if (share.id("program_id") != programId) return@mapNotNull null
                val id = share.exact("share_id") ?: return@mapNotNull null
                val host = share.exact("host") ?: return@mapNotNull null
                ProgramLink(id, host)
            }
            val schedule = (page["schedule"] as? JsonObject)?.takeIf { it.id("program_id") == programId }
            val refinement = (page["refinement"] as? JsonObject)?.let {
                SidecarJson.decodeFromJsonElement<ProgramRefinement>(it).also { value -> require(value.program == programId) }
            }
            val actions = page.strings("actions").toSet()
            val saved = page.getValue("program") as JsonObject
            val exactOwner = (page["actions"] as? JsonArray)?.contains(JsonPrimitive("favorite")) == true
            val recordedTask = sourcePick?.get("task") as? JsonPrimitive
            return ProgramDetail(
                row, page.words("description"), status?.let { ProgramStatusRead.Known(it) } ?: ProgramStatusRead.Unavailable,
                nodes, edges, inputs, runs, actions, shares, schedule, problems,
                pick, refinement, page.objects("unavailable").mapNotNull { it.exact("source") }.toSet(),
                page.number("deadline_seconds"), page.number("item_deadline_seconds"), report(page),
                ProgramTemplateUpdate.read(row, page),
                templateDrafts = ProgramTemplateUpdate.drafts(row, page),
                monthSavingNanoUsd = monthSaving(page, saved, schedule),
                deliveryReviewer = if (
                    exactOwner && row.trusted && "schedule" in actions && page.exact("entry") != null &&
                    saved.exact("kind") in setOf("prompt", "derived", "imported") && saved.exact("kind") == row.kind &&
                    "template_origin" !in saved && "template" !in saved &&
                    page.keys.none { it == "template" || it.startsWith("template_") }
                ) {
                    (page["delivery_reviewer"] as? JsonObject)?.let(ProgramReviewer::read)
                } else null,
                attempts = ProgramAttempts.forOwner(
                    exactOwner, saved.exact("name"), page.exact("entry"),
                    pick?.takeIf { recordedTask?.isString == true && recordedTask.content == it.task },
                    sourcePick?.flag("single_attempt"), saved.flag("trusted"), saved.flag("favorite"),
                ),
                manualDeadline = "item_deadline_seconds" !in page && when {
                    "open_ended" in page -> page.flag("open_ended") == false
                    else -> (page.number("deadline_seconds") ?: 0) > 0
                },
            )
        }
    }
}
