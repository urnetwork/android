package com.bringyour.network.ui.bot.harnesses

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

/** What kind of remote harness a row is: one of the person's own devices, or an enclave. */
internal enum class RemoteHarnessKind { DEVICE, ENCLAVE }

/**
 * A row's state (QD-1416): unknown until a probe answers, then reachable or
 * not answering. An enclave also reports its verified current availability.
 */
internal enum class RemoteHarnessState { UNKNOWN, REACHABLE, NOT_ANSWERING, UNAVAILABLE, RUNNING }

internal enum class RemoteHarnessReach { UNKNOWN, DENIED, ALLOWED }

internal enum class RemoteAgentStatus { WORKING, WAITING, IDLE, BLOCKED, OFFLINE }

/** A verified remote card, kept only with its enrolled member's display. */
internal data class RemoteAgentRow(val name: String, val model: String, val status: RemoteAgentStatus) {
    override fun toString(): String = "RemoteAgentRow"
}

/** One remote harness as T2 shows it. [name] is the config's untrusted display text, sanitized, blank for none. */
internal data class RemoteHarnessRow(
    val id: String,
    val name: String,
    val kind: RemoteHarnessKind,
    val state: RemoteHarnessState,
    val reach: RemoteHarnessReach = RemoteHarnessReach.UNKNOWN,
    val agents: List<RemoteAgentRow> = emptyList(),
) {
    override fun toString(): String = "RemoteHarnessRow"
}

@Serializable
private data class RemoteHarnessFields(
    val id: String,
    val name: String = "",
    val kind: String,
    val state: String,
    val reach: String,
    val agents: List<RemoteAgentFields> = emptyList(),
)

@Serializable
private data class RemoteAgentFields(
    val id: String,
    val name: String,
    val model: String,
    val run: String,
    val status: String,
)

/**
 * The sdk's ListForMember answer (sdk/sidecar_remote_harnesses_member.go):
 * `{"harnesses": [...], "not_built": [...]}`, or `{"refusal": {"code":
 * "refused"}}`. A row of a kind or state the app doesn't know, a malformed or
 * repeated id, or an unrecognized reach fails the whole read: no row
 * shows that the app can't place, and no attach is ever offered on a reach
 * it can't read. [RemoteHarnessesRead.Loaded.enclavesListed] is false while
 * the sdk names enclaves as not built, so T2 keeps their row coming.
 */
internal fun decodeRemoteHarnesses(json: String): RemoteHarnessesRead = try {
    when (val answer = SidecarJson.parseToJsonElement(json)) {
        is JsonObject -> {
            val harnesses = answer["harnesses"]
            val refusal = answer["refusal"] as? JsonObject
            val code = refusal?.get("code") as? JsonPrimitive
            when {
                harnesses is JsonArray && "refusal" !in answer -> decodeRemoteHarnessRows(harnesses, answer["not_built"])
                code?.isString == true && code.content == REFUSED -> RemoteHarnessesRead.Refused
                else -> RemoteHarnessesRead.Failed
            }
        }
        else -> RemoteHarnessesRead.Failed
    }
} catch (_: IllegalArgumentException) {
    RemoteHarnessesRead.Failed
}

private fun decodeRemoteHarnessRows(answer: JsonArray, notBuilt: JsonElement?): RemoteHarnessesRead {
    val missing = (notBuilt as? JsonArray ?: return RemoteHarnessesRead.Failed).map { item ->
        val word = item as? JsonPrimitive ?: return RemoteHarnessesRead.Failed
        if (!word.isString) return RemoteHarnessesRead.Failed
        word.content
    }
    val seen = mutableSetOf<String>()
    val rows = answer.map { item ->
        val objectFields = item as? JsonObject ?: return RemoteHarnessesRead.Failed
        val fields = SidecarJson.decodeFromJsonElement<RemoteHarnessFields>(objectFields)
        val kind = when (fields.kind) {
            "device" -> RemoteHarnessKind.DEVICE
            "enclave" -> RemoteHarnessKind.ENCLAVE
            else -> return RemoteHarnessesRead.Failed
        }
        val prefix = if (kind == RemoteHarnessKind.DEVICE) "device:" else "enclave:"
        val target = fields.id.removePrefix(prefix)
        if (!fields.id.startsWith(prefix) || target.isBlank() || target != target.trim() ||
            target.any { it.isISOControl() || it.isWhitespace() } || !seen.add(fields.id)
        ) {
            return RemoteHarnessesRead.Failed
        }
        val state = when (fields.state) {
            "unknown" -> RemoteHarnessState.UNKNOWN
            "reachable" -> if (kind == RemoteHarnessKind.DEVICE) RemoteHarnessState.REACHABLE else return RemoteHarnessesRead.Failed
            "unavailable" -> if (kind == RemoteHarnessKind.ENCLAVE) RemoteHarnessState.UNAVAILABLE else return RemoteHarnessesRead.Failed
            "running" -> if (kind == RemoteHarnessKind.ENCLAVE) RemoteHarnessState.RUNNING else return RemoteHarnessesRead.Failed
            "not answering" -> RemoteHarnessState.NOT_ANSWERING
            else -> return RemoteHarnessesRead.Failed
        }
        if (kind == RemoteHarnessKind.DEVICE && !validRemoteId(target)) return RemoteHarnessesRead.Failed
        val reach = when (fields.reach) {
            "unknown" -> RemoteHarnessReach.UNKNOWN
            "denied" -> RemoteHarnessReach.DENIED
            "allowed" -> RemoteHarnessReach.ALLOWED
            else -> return RemoteHarnessesRead.Failed
        }
        val answered = state == RemoteHarnessState.REACHABLE || state == RemoteHarnessState.RUNNING
        if (answered && reach != RemoteHarnessReach.ALLOWED ||
            reach == RemoteHarnessReach.ALLOWED && state == RemoteHarnessState.UNKNOWN ||
            fields.agents.isNotEmpty() && !answered
        ) return RemoteHarnessesRead.Failed
        val agentIds = mutableSetOf<String>()
        val agents = fields.agents.map { card ->
            val status = RemoteAgentStatus.entries.firstOrNull { it.name.lowercase() == card.status }
                ?: return RemoteHarnessesRead.Failed
            if (!validRemoteId(card.id) || !agentIds.add(card.id) ||
                !validRemoteId(card.run, allowEmpty = status == RemoteAgentStatus.OFFLINE)
            ) return RemoteHarnessesRead.Failed
            val name = remoteHarnessName(card.name).ifEmpty { return RemoteHarnessesRead.Failed }
            RemoteAgentRow(name, remoteHarnessName(card.model), status)
        }
        RemoteHarnessRow(fields.id, remoteHarnessName(fields.name), kind, state, reach, agents)
    }
    return RemoteHarnessesRead.Loaded(rows, enclavesListed = "enclaves" !in missing)
}

/** Offline cards alone may omit an active run with a zero UUID. */
private fun validRemoteId(raw: String, allowEmpty: Boolean = false): Boolean = runCatching {
    val id = UUID.fromString(raw)
    id.toString() == raw && (allowEmpty || id.mostSignificantBits != 0L || id.leastSignificantBits != 0L)
}.getOrDefault(false)

/** The config's name on one line, without control or direction marks. */
private fun remoteHarnessName(name: String): String =
    botSanitize(name).replace('\n', ' ').replace('\t', ' ').trim()

private const val REFUSED = "refused"
