package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.amplifiers.AmplifierMeter
import com.bringyour.network.ui.bot.amplifiers.RunCheck

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.intent.QuestionSignal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * The Harness's §7.6 events as T1 reads them (DESIGN-COMPUTE §7.6, the core's
 * harness_event.go and harness_event_sidecar.go): {type, agent, seq, ...}.
 * Pi's types carry the run's text, tools and turns; the Sidecar's carry the
 * gate, the badge, the cost and the person's dialogs. A type this build does
 * not read, and a member it does not know, are skipped, never refused.
 *
 * Every string an event carries is untrusted: a model, a tool's output or a
 * web page wrote it. It is shown as text, never as markup or a link the app
 * opens on its own, and botSanitize strips what could disguise it.
 */

/** One event, decoded. */
internal sealed interface BotEvent {
    // the agent it is of, "" for none
    val agent: String

    data class AgentStart(override val agent: String, val pickWarning: String = "") : BotEvent

    data class Questions(override val agent: String, val signal: QuestionSignal) : BotEvent

    // A refresh hint. The recorded reason for a cut can also be shown as text.
    data class CardChanged(
        override val agent: String,
        val firstPassRun: String = "",
        val cut: BotDeadlineCard.Cut? = null,
    ) : BotEvent

    data class Problem(val title: String, val untrusted: Boolean)

    data class Problems(
        override val agent: String,
        val issues: List<Problem>,
        val longWaits: List<BotLongWait> = emptyList(),
        val result: RunCheck? = null,
    ) : BotEvent

    // the run settled: stopped, aborted, or failed with the message
    data class Settled(
        override val agent: String,
        val aborted: Boolean,
        val errorMessage: String,
    ) : BotEvent

    // a message began: the person's prompt shows as it starts
    data class MessageStart(
        override val agent: String,
        val role: String,
        val text: String,
    ) : BotEvent

    // a delta of the message being written: dropped where the sdk's queue is full,
    // so message_end's content is what stays
    data class Delta(
        override val agent: String,
        val thinking: Boolean,
        val delta: String,
    ) : BotEvent

    data class MessageEnd(
        override val agent: String,
        val role: String,
        val text: String,
        val thinking: String,
        val model: String,
        val stopReason: String,
        val errorMessage: String,
    ) : BotEvent

    data class ToolStart(
        override val agent: String,
        val callId: String,
        val toolName: String,
        val args: Map<String, String>,
    ) : BotEvent

    data class ToolUpdate(
        override val agent: String,
        val callId: String,
        val output: String,
    ) : BotEvent

    data class ToolEnd(
        override val agent: String,
        val callId: String,
        val toolName: String,
        val output: String,
        val isError: Boolean,
        // -1 where the event gave none
        val durationMs: Long,
        // an edit's diff (the core's "-<line> " and "+<line> " lines), "" for none
        val diff: String,
        val search: BotWebSearch?,
    ) : BotEvent

    data class Queue(
        override val agent: String,
        val steering: List<String>,
        val followUp: List<String>,
    ) : BotEvent

    data class CompactionStart(override val agent: String, val reason: String) : BotEvent

    data class CompactionEnd(
        override val agent: String,
        val tokensBefore: Long,
        val tokensAfter: Long,
        val aborted: Boolean,
        val errorMessage: String,
    ) : BotEvent

    data class RetryStart(
        override val agent: String,
        val attempt: Long,
        val maxAttempts: Long,
    ) : BotEvent

    data class ApprovalPending(
        override val agent: String,
        val approvalId: String,
        val kind: String,
        // the action's canonical text as the daemon built it
        val text: String,
        val tainted: Boolean,
    ) : BotEvent

    data class ApprovalResolved(
        override val agent: String,
        val approvalId: String,
        // approved, denied, expired, cancelled ...
        val state: String,
        // the device's own check decided it, never the person
        val automatic: Boolean,
    ) : BotEvent

    data class Attestation(
        override val agent: String,
        val model: String,
        val label: String,
    ) : BotEvent

    // A completed independent check. It has no approval or dialog id.
    data class Review(
        override val agent: String,
        val model: String,
        val costNanoUsd: Long,
        val pass: Boolean,
        val severity: String,
        val reasons: List<BotReviewReason>,
    ) : BotEvent

    data class Usage(
        override val agent: String,
        val model: String,
        val chargeNanoUsd: Long,
        val runNanoUsd: Long,
        val meter: AmplifierMeter? = null,
    ) : BotEvent

    data class Spawned(override val agent: String, val child: String, val name: String) : BotEvent

    data class Exited(override val agent: String, val child: String, val name: String) : BotEvent

    data class UiRequest(override val agent: String, val request: BotUiRequest) : BotEvent

    // a request ended, here or in another view: its dialog closes
    data class UiResponse(override val agent: String, val id: String) : BotEvent

    // the agent's plan for its run at a report revision (work_update), null where the plan was cleared; a
    // progress sample of the same report carries the same revision
    data class WorkUpdate(
        override val agent: String,
        val run: String,
        val revision: ULong,
        val work: BotWorkReport?,
    ) : BotEvent
}

/** The reviewer's own reading. All three fields are untrusted text. */
internal data class BotReviewReason(val criterion: String, val finding: String, val evidence: String)

/** A dialog a run asks of the person (ui_request). */
internal data class BotUiRequest(
    val id: String,
    // select, confirm, input, connect or disclosure
    val method: String,
    val title: String,
    val message: String,
    val options: List<String>,
    val placeholder: String,
    // a disclosure's id and version: the only text its request carries
    val disclosureId: String,
    val disclosureVersion: Long,
) {
    companion object {
        const val SELECT = "select"
        const val CONFIRM = "confirm"
        const val INPUT = "input"
        const val DISCLOSURE = "disclosure"
    }
}

/** What a web_search call found (the core's WebSearchDetails), never kept. */
internal data class BotWebSearch(
    val objective: String,
    val queries: List<String>,
    val results: List<BotSearchResult>,
    val priceNanoUsd: Long,
    // the disclosure the core named; its words are read from Disclosures(), never from here
    val disclosureId: String,
    val disclosureVersion: Long,
)

internal data class BotSearchResult(
    val title: String,
    val url: String,
    val site: String,
)

/** Decodes the Harness's events. */
internal object BotEvents {
    // the core's web_search tool and its details' kind
    const val WEB_SEARCH = "web_search"

    /** One event, or null for one this build does not show or cannot read. */
    fun decode(json: String): BotEvent? {
        val event = runCatching { SidecarJson.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return null
        val agent = event.text("agent")
        return when (event.text("type")) {
            "agent_start" -> BotEvent.AgentStart(agent, event.text("pick_warning"))
            "agent_end" -> {
                val issues = (event["leftOpen"] as? JsonArray).orEmpty().mapNotNull { item ->
                    val thread = item as? JsonObject ?: return@mapNotNull null
                    if (thread.text("kind") != "problem") return@mapNotNull null
                    val title = thread.text("title").trim()
                    if (title.isEmpty()) return@mapNotNull null
                    BotEvent.Problem(title, thread.flag("untrusted"))
                }
                val waits = (event["longWaits"] as? JsonArray).orEmpty().mapNotNull { item ->
                    val wait = item as? JsonObject ?: return@mapNotNull null
                    botLongWait(wait.text("on"), wait.text("call"), wait.number("duration_ms"))
                }
                val result = RunCheck.read(event)
                if (issues.isEmpty() && waits.isEmpty() && result == null) null
                else BotEvent.Problems(agent, issues, waits, result)
            }
            "agent_settled" -> BotEvent.Settled(
                agent = agent,
                aborted = event.flag("aborted"),
                errorMessage = event.text("errorMessage"),
            )
            "message_start" -> {
                val message = event.obj("message") ?: return null
                BotEvent.MessageStart(agent, message.text("role"), contentText(message["content"], "text"))
            }
            "message_update" -> {
                val update = event.obj("assistantMessageEvent") ?: return null
                when (update.text("type")) {
                    "text_delta" -> BotEvent.Delta(agent, thinking = false, delta = update.text("delta"))
                    "thinking_delta" -> BotEvent.Delta(agent, thinking = true, delta = update.text("delta"))
                    else -> null
                }
            }
            "message_end" -> {
                val message = event.obj("message") ?: return null
                BotEvent.MessageEnd(
                    agent = agent,
                    role = message.text("role"),
                    text = contentText(message["content"], "text"),
                    thinking = contentText(message["content"], "thinking"),
                    model = message.text("model"),
                    stopReason = message.text("stopReason"),
                    errorMessage = message.text("errorMessage"),
                )
            }
            "tool_execution_start" -> BotEvent.ToolStart(
                agent = agent,
                callId = event.text("toolCallId"),
                toolName = event.cardTool(),
                // A command can carry the entire contents of a write. Never repeat that line on its card.
                args = if (event.text("toolName") == "ur") emptyMap() else event.obj("args")?.let(::flatArgs).orEmpty(),
            )
            "tool_execution_update" -> BotEvent.ToolUpdate(
                agent = agent,
                callId = event.text("toolCallId"),
                output = event.obj("partialResult")?.let { contentText(it["content"], "text") }.orEmpty(),
            )
            "tool_execution_end" -> {
                val result = event.obj("result")
                val details = result?.obj("details")
                BotEvent.ToolEnd(
                    agent = agent,
                    callId = event.text("toolCallId"),
                    toolName = event.cardTool(),
                    output = result?.let { contentText(it["content"], "text") }.orEmpty(),
                    isError = event.flag("isError"),
                    durationMs = event.number("durationMs") ?: -1,
                    diff = details?.text("diff").orEmpty(),
                    search = details?.let(::webSearch),
                )
            }
            "queue_update" -> BotEvent.Queue(agent, event.texts("steering"), event.texts("followUp"))
            "compaction_start" -> BotEvent.CompactionStart(agent, event.text("reason"))
            "compaction_end" -> {
                val result = event.obj("result")
                BotEvent.CompactionEnd(
                    agent = agent,
                    tokensBefore = result?.number("tokensBefore") ?: 0,
                    tokensAfter = result?.number("estimatedTokensAfter") ?: 0,
                    aborted = event.flag("aborted"),
                    errorMessage = event.text("errorMessage"),
                )
            }
            "auto_retry_start" -> BotEvent.RetryStart(
                agent = agent,
                attempt = event.number("attempt") ?: 0,
                maxAttempts = event.number("maxAttempts") ?: 0,
            )
            "approval_pending" -> BotEvent.ApprovalPending(
                agent = agent,
                approvalId = event.text("approvalId").ifEmpty { return null },
                kind = event.text("kind"),
                text = event.text("text"),
                tainted = event.flag("tainted"),
            )
            "approval_resolved" -> BotEvent.ApprovalResolved(
                agent = agent,
                approvalId = event.text("approvalId").ifEmpty { return null },
                state = event.text("state"),
                automatic = event.obj("auto") != null,
            )
            "attestation" -> BotEvent.Attestation(agent, event.text("model"), event.text("label"))
            "review" -> review(agent, event)
            "usage" -> BotEvent.Usage(
                agent = agent,
                model = event.text("model"),
                chargeNanoUsd = event.number("chargeNanoUsd") ?: 0,
                runNanoUsd = event.number("runNanoUsd") ?: 0,
                meter = AmplifierMeter.read(event.obj("turnMeter")),
            )
            "agent_spawned" -> BotEvent.Spawned(agent, event.text("child"), event.text("name"))
            "agent_exited" -> BotEvent.Exited(agent, event.text("child"), event.text("name"))
            "ui_request" -> BotEvent.UiRequest(
                agent = agent,
                request = BotUiRequest(
                    id = event.text("id").ifEmpty { return null },
                    method = event.text("method"),
                    title = event.text("title"),
                    message = event.text("message"),
                    options = event.texts("options"),
                    placeholder = event.text("placeholder"),
                    disclosureId = event.text("disclosureId"),
                    disclosureVersion = event.number("disclosureVersion") ?: 0,
                ),
            )
            "ui_response" -> BotEvent.UiResponse(agent, event.text("id").ifEmpty { return null })
            "work_update" -> workUpdate(agent, event)
            "question", "question_answered" -> {
                if (event.flag("withheld")) return null
                val asking = event.text("type") == "question"
                val request = if (asking) event.obj("question") else null
                val result = if (asking) null else event.obj("answer")
                val signal = QuestionSignal.read(agent, request, result, event.text("enclave")) ?: return null
                BotEvent.Questions(agent, signal)
            }
            "first_pass" -> if (event.flag("withheld") || agent.isEmpty()) null else BotEvent.CardChanged(agent, event.text("run"))
            "plan_cut" -> {
                if (event.flag("withheld") || agent.isEmpty()) return null
                val detail = event.obj("cut")
                val step = detail?.text("step").orEmpty()
                val why = detail?.text("why").orEmpty()
                val cut = if (step.isNotBlank() && why.isNotBlank()) BotDeadlineCard.Cut(step, why) else null
                BotEvent.CardChanged(agent, cut = cut)
            }
            "deadline", "later_step", "skeleton", "hosts" ->
                if (event.flag("withheld") || agent.isEmpty()) null else BotEvent.CardChanged(agent)
            else -> null
        }
    }

    // The closed §49.7 verdict emitted by harness_reviewer_event.go. Skip
    // incomplete cards, in particular if a view was denied the reasons.
    private fun review(agent: String, event: JsonObject): BotEvent? {
        if (event.flag("withheld") || agent.isBlank()) return null
        val model = event.text("model").takeUnless { it.isBlank() } ?: return null
        val cost = (event["cost"] as? JsonPrimitive)?.takeUnless { it.isString }
            ?.longOrNull?.takeIf { it >= 0 } ?: return null
        val verdict = event.obj("verdict") ?: return null
        if (verdict.keys != setOf("pass", "severity", "criteria", "reasons")) return null
        val pass = (verdict["pass"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: return null
        val severity = verdict.text("severity")
        when (severity) {
            "none", "minor" -> if (!pass) return null
            "major", "blocker" -> if (pass) return null
            else -> return null
        }
        val criteria = verdict["criteria"] as? JsonArray ?: return null
        if (criteria.size !in 1..12 || criteria.any {
                it !is JsonPrimitive || !it.isString || !criterionValid(botSanitize(it.content))
            }
        ) return null
        val reasons = verdict["reasons"] as? JsonArray ?: return null
        if (reasons.size > 10 || (!pass && reasons.isEmpty())) return null
        val readings = reasons.map {
            val reason = it as? JsonObject ?: return null
            if (reason.keys != setOf("criterion", "finding", "evidence")) return null
            val criterion = reason.text("criterion")
            val finding = reason.text("finding")
            val evidence = reason.text("evidence")
            if (!criterionValid(criterion) || finding.isBlank() || finding.codePointCount(0, finding.length) > 500 ||
                evidence.isBlank()
            ) return null
            BotReviewReason(criterion, finding, evidence)
        }
        return BotEvent.Review(agent, model, cost, pass, severity, readings)
    }

    private fun criterionValid(text: String): Boolean = text.isNotBlank() && text.codePointCount(0, text.length) <= 200

    // a plan as the core reported it (HarnessWorkUpdate): an exact report, or none. A view the person may not
    // read has it withheld, and one that does not hold together is skipped, never guessed at
    private fun workUpdate(agent: String, event: JsonObject): BotEvent? {
        val revision = event.number("revision")?.takeIf { 0 < it }?.toULong() ?: return null
        val run = event.text("run")
        if (agent.isEmpty() || run.isEmpty() || event.flag("withheld") || !event.containsKey("work")) {
            return null
        }
        val reported = event["work"]
        if (reported is JsonNull) {
            return BotEvent.WorkUpdate(agent, run, revision, null)
        }
        val work = runCatching { SidecarJson.decodeFromJsonElement<BotWorkReport>(reported as JsonObject) }.getOrNull()
            ?: return null
        if (work.revision != revision || work.goalRevision == 0uL || work.revision < work.goalRevision ||
            work.steps.map { it.id }.toSet().size != work.steps.size) {
            return null
        }
        // a model wrote the goal, the titles and the notes
        return BotEvent.WorkUpdate(
            agent = agent,
            run = run,
            revision = revision,
            work = work.copy(
                goal = botSanitize(work.goal),
                steps = work.steps.map { step ->
                    step.copy(title = step.title?.let(::botSanitize), note = step.note?.let(::botSanitize))
                },
            ),
        )
    }

    // a message's content: a string, or blocks whose type's text is joined
    private fun contentText(content: JsonElement?, type: String): String = when (content) {
        is JsonPrimitive -> if (type == "text" && content.isString) botSanitize(content.content) else ""
        is JsonArray -> content.mapNotNull { block ->
            (block as? JsonObject)?.takeIf { it.text("type") == type }?.text(type)
        }.joinToString("")
        else -> ""
    }

    // a tool call's arguments, the scalar ones, as the summary line reads them
    // Only the Harness knows which handler admitted the command.
    private fun JsonObject.cardTool(): String {
        val name = text("toolName")
        return if (name == "ur") text("commandTool").ifBlank { name } else name
    }

    private fun flatArgs(args: JsonObject): Map<String, String> = args.entries.mapNotNull { (name, value) ->
        val primitive = value as? JsonPrimitive ?: return@mapNotNull null
        if (primitive is JsonNull) null else name to botSanitize(primitive.content)
    }.toMap()

    private fun webSearch(details: JsonObject): BotWebSearch? {
        if (details.text("kind") != WEB_SEARCH) {
            return null
        }
        val disclosure = details.obj("disclosure")
        return BotWebSearch(
            objective = details.text("objective"),
            queries = details.texts("queries"),
            results = (details["results"] as? JsonArray).orEmpty().mapNotNull { result ->
                val shown = result as? JsonObject ?: return@mapNotNull null
                BotSearchResult(shown.text("title"), shown.text("url"), shown.text("site"))
            },
            priceNanoUsd = details.number("price_nano_usd") ?: 0,
            disclosureId = disclosure?.text("id").orEmpty(),
            disclosureVersion = disclosure?.number("version") ?: 0,
        )
    }

    // every string an event carries is sanitized as it is read
    private fun JsonObject.text(name: String): String =
        botSanitize((this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty())

    private fun JsonObject.texts(name: String): List<String> = (this[name] as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.let(::botSanitize)
    }

    private fun JsonObject.flag(name: String): Boolean =
        (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: false

    private fun JsonObject.number(name: String): Long? {
        val primitive = (this[name] as? JsonPrimitive)?.takeUnless { it.isString } ?: return null
        return primitive.longOrNull ?: primitive.doubleOrNull?.toLong()
    }

    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
}

/** A final result names waits that lasted at least two minutes. */
internal data class BotLongWait(val target: String, val durationMs: Long)

/** Ignore an incomplete or short wait, including one from a malformed older result. */
internal fun botLongWait(on: String, call: String, durationMs: Long?): BotLongWait? {
    val name = botSanitize(on).trim()
    if (name.isEmpty() || durationMs == null || durationMs < 120_000L) return null
    val id = botSanitize(call).trim()
    return BotLongWait(if (id.isEmpty()) name else "$name · $id", durationMs)
}
