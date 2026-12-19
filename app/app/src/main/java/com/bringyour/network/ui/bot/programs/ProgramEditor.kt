package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal enum class EditorStep { REVIEW, PROPOSE, EDIT, ACCEPT, DISCARD }

internal class ProgramEditor(
    val source: String,
    val options: JsonObject,
    val body: JsonObject,
    val token: String,
    val expires: Long,
    val decision: EditorStep,
) {
    val reviewed get() = decision == EditorStep.REVIEW
    val accepted get() = decision == EditorStep.ACCEPT
    val target get() = if (accepted) body.id("program_id") else null
    val plans: Map<String, String> = body.objects("agents").filter { it.flag("plan_model") == true }.associate {
        requireNotNull(it.exact("name")) to requireNotNull(it.exact("model"))
    }

    fun next(step: EditorStep, changes: JsonObject, now: Long): JsonObject {
        require(!accepted && expires > now)
        return when (step) {
            EditorStep.PROPOSE -> {
                require(reviewed && body.flag("acknowledgment_required") == false)
                JsonObject(options + ("editor_review" to JsonPrimitive(token)))
            }
            EditorStep.EDIT -> {
                val names = body.objects("agents").mapNotNull { it.exact("name") }.toSet()
                require(!reviewed && changes.isNotEmpty() && names.containsAll(changes.keys))
                changes
            }
            EditorStep.ACCEPT -> {
                require(!reviewed && changes.keys == plans.keys)
                require(plans.all { (name, model) -> changes.exact(name) == model })
                changes
            }
            EditorStep.DISCARD -> {
                require(!reviewed && changes.isEmpty())
                changes
            }
            EditorStep.REVIEW -> error("Obtain a new review")
        }
    }

    fun archive(citations: Set<String>, now: Long): JsonObject {
        require(accepted && expires > now && target != null)
        val offered = body.objects("citations").mapNotNull { it.exact("id") }.toSet()
        require(offered.containsAll(citations))
        return buildJsonObject {
            put("proposal", token)
            put("history", citations.isNotEmpty())
            put("citations", JsonArray(citations.sorted().map { JsonPrimitive(it) }))
        }
    }

    companion object {
        fun read(request: ProgramRequest, json: String, now: Long): ProgramEditor {
            val source = requireNotNull(request.programId)
            val step = requireNotNull(request.step)
            val body = SidecarJson.parseToJsonElement(json) as JsonObject
            val expires = requireNotNull(body.exact("expires")?.let(ProgramsJson::millisOf))
            require(expires > now)
            val token = requireNotNull(body.exact(if (step == EditorStep.REVIEW) "review_id" else "proposal"))
            val previous = request.editor
            if (step == EditorStep.REVIEW) {
                require(previous == null && body.id("program_id") == source && body.exact("model") != null)
                require(body.flag("allow_history") == request.options.flag("allow_history"))
                require(!body.words("goal").isNullOrBlank() && body.flag("acknowledgment_required") != null)
            } else {
                require(previous != null && previous.source == source && previous.token != token)
                require(body.id("parent_id") == source && body.id("program_id") != source && body.id("program_id") != null)
                require(body.flag("discarded") == false && body.flag("accepted") == (step == EditorStep.ACCEPT))
                require(body.exact("model") == previous.body.exact("model") && body.words("goal") == previous.body.words("goal"))
                val agents = body.objects("agents")
                require(agents.isNotEmpty() && body.flag("untrusted") != null)
                require(agents.size == (body["agents"] as JsonArray).size)
                require(agents.map { requireNotNull(it.exact("name")) }.distinct().size == agents.size)
                require(agents.all { it.words("instructions") != null && ("plan_model" !in it || it.flag("plan_model") != null) })
                if (agents.any { it.flag("plan_model") == true }) require(body.exact("name") != null)
                if (step == EditorStep.ACCEPT) {
                    require(body["agents"] == previous.body["agents"] && body["edges"] == previous.body["edges"])
                }
                require(body.objects("citations").all { it.exact("id") != null })
                require(previous.options.flag("allow_history") == true || body.objects("citations").isEmpty())
            }
            return ProgramEditor(source, previous?.options ?: request.options, body, token, expires, step)
        }
    }
}
