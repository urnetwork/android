package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import java.net.URI
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A review stays in the current page's memory. The held SDK review is the authority at commit. */
internal class ProgramReview private constructor(
    private val action: ProgramAction,
    private val programId: String?,
    private val expires: Long,
    val token: String,
    val body: JsonObject,
    private val options: JsonObject,
) {
    fun matches(action: ProgramAction, programId: String?, now: Long) =
        this.action == action && this.programId == programId && now < expires

    fun timing(wait: Boolean): JsonObject? =
        if (action == ProgramAction.SCHEDULE) programTimingDraft(options, body, wait) else null

    fun withBinary(selected: Set<String>): JsonObject? {
        if (options.flag("history") != true) return null
        if (!body.objects("binary").mapNotNull { it.exact("id") }.containsAll(selected)) return null
        return JsonObject(options + ("binary" to JsonArray(selected.sorted().map { JsonPrimitive(it) })))
    }

    fun outcome(json: String): ProgramAnswer {
        val result = SidecarJson.parseToJsonElement(json) as JsonObject
        if (action == ProgramAction.IMPORT) {
            require(result.exact("kind") == "imported" && result.flag("trusted") == false)
            require(result.exact("source") == body.exact("sha256"))
            return ProgramAnswer.Completed(requireNotNull(result.id("program_id")))
        }
        val id = requireNotNull(programId)
        if (action == ProgramAction.EXPORT) {
            require(result.id("program_id") == id && (result.number("byte_count") ?: 0) > 0)
            return ProgramAnswer.Completed(id)
        }
        if (action == ProgramAction.SHARE) {
            require(result.exact("share_id") == body.exact("share_id") && result.exact("link") == body.exact("link"))
        }
        if (result.exact("state") == "pending") {
            requireNotNull(result.id("approval_id"))
            return ProgramAnswer.Pending(this)
        }
        if (action == ProgramAction.SHARE) {
            require(result.exact("state") == "shared" && result.id("entry_id") != null)
            return ProgramAnswer.Completed(id, result.exact("link"))
        }
        val schedule = (body.getValue("approval") as JsonObject).getValue("schedule") as JsonObject
        require(result.exact("state") == "filed" && result.id("schedule_id") == schedule.id("schedule_id"))
        requireNotNull(result.id("schedule_entry_id"))
        return ProgramAnswer.Completed(id)
    }

    companion object {
        fun read(request: ProgramRequest, json: String, now: Long): ProgramReview {
            val body = SidecarJson.parseToJsonElement(json) as JsonObject
            if (request.action == ProgramAction.TRUST) {
                require(request.programId != null && body.id("program_id") == request.programId)
                require(body.flag("trusted") == false)
                val agents = body.objects("agents")
                require(agents.isNotEmpty() && agents.all { it.exact("name") != null && it.words("instructions") != null })
                return ProgramReview(request.action, request.programId, Long.MAX_VALUE, requireNotNull(body.id("version")), body, request.options)
            }
            val token = requireNotNull(body.exact("review_id"))
            val expires = requireNotNull(body.exact("expires")?.let(ProgramsJson::millisOf))
            require(expires > now)
            when (request.action) {
                ProgramAction.IMPORT -> {
                    require(request.programId == null && body.flag("trusted") == false)
                    require(body.exact("file_kind") != "import" && "reference" !in body)
                    require(body.exact("sha256")?.matches(Regex("[0-9a-f]{64}")) == true)
                    val history = body.getValue("history") as JsonObject
                    require(history.flag("untrusted") == true && history.flag("imported") == false)
                    (body["schedule"] as? JsonObject)?.let { require(it.flag("off") == true) }
                    require(body.objects("agents").isNotEmpty())
                    body.objects("agents").forEach { require(it.exact("name") != null && it.flag("model_refused") != null) }
                }
                ProgramAction.EXPORT, ProgramAction.SHARE -> {
                    require(request.programId != null && body.id("program_id") == request.programId)
                    require(body.flag("history") == (request.options.flag("history") == true) && body.number("removed_count") != null)
                    val binary = body.objects("binary")
                    require(binary.all { it.exact("id") != null && it.number("size") != null && it.flag("included") != null })
                    val included = binary.filter { it.flag("included") == true }.map { it.exact("id") }.toSet()
                    require(included == request.options.strings("binary").toSet())
                    if (body.flag("history") == true) require(body["counts"] is JsonArray)
                    require(body.objects("agents").isNotEmpty())
                    if (request.action == ProgramAction.SHARE) {
                        val shareId = requireNotNull(body.exact("share_id"))
                        val uri = URI(requireNotNull(body.exact("link")))
                        require(uri.scheme == "https" && uri.host?.startsWith("programs-") == true)
                        require(uri.rawPath == "/" + shareId && uri.port == -1 && uri.rawUserInfo == null)
                        require(uri.query == null && uri.fragment == null && body.exact("audience") in setOf("anyone", "team"))
                    }
                }
                ProgramAction.SCHEDULE -> {
                    val approval = body.getValue("approval") as JsonObject
                    val schedule = approval.getValue("schedule") as JsonObject
                    require(request.programId != null && schedule.id("program_id") == request.programId)
                    require(schedule.id("schedule_id") != null && schedule.id("program_entry_id") != null)
                    require(schedule.id("runner_sidecar_id") != null && schedule.id("runner_sidecar_id") == request.options.id("runner"))
                    require(schedule.exact("trigger") == request.options.exact("trigger") &&
                        schedule.exact("zone") == request.options.exact("zone"))
                    checkProgramTerms(request.options, body, approval, schedule)
                    approval.objects("agents").forEach {
                        require(it.exact("name") != null && it.exact("model") != null && it.exact("label") != null)
                        if (it.exact("label") == "none") {
                            require(it.exact("disclosure_id") != null && (it.number("disclosure_version") ?: 0L) > 0)
                        }
                    }
                    val scope = approval.getValue("scope") as JsonObject
                    require(matchesStandingScope(scope, request.options["scope"] as? JsonObject))
                    require((approval.getValue("run_budget") as JsonObject).number("amount") != null)
                    require((approval.getValue("month_budget") as JsonObject).number("amount") != null)
                }
                else -> error("No review for this action")
            }
            return ProgramReview(request.action, request.programId, expires, token, body, request.options)
        }
    }
}
