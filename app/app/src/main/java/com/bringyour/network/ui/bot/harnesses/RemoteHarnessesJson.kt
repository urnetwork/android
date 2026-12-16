package com.bringyour.network.ui.bot.harnesses

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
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
 * not answering. The sdk builds no probe yet, so every row reads unknown.
 */
internal enum class RemoteHarnessState { UNKNOWN, REACHABLE, NOT_ANSWERING }

/** One remote harness as T2 shows it. [name] is the config's untrusted display text, sanitized, blank for none. */
internal data class RemoteHarnessRow(
    val id: String,
    val name: String,
    val kind: RemoteHarnessKind,
    val state: RemoteHarnessState,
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
)

/**
 * The sdk's ListForMember answer (sdk/sidecar_remote_harnesses_member.go):
 * `{"harnesses": [...], "not_built": [...]}`, or `{"refusal": {"code":
 * "refused"}}`. A row of a kind or state the app doesn't know, a malformed or
 * repeated id, or a reach other than unknown fails the whole read: no row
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
                harnesses is JsonArray -> decodeRemoteHarnessRows(harnesses, answer["not_built"])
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
            "reachable" -> RemoteHarnessState.REACHABLE
            "not answering" -> RemoteHarnessState.NOT_ANSWERING
            else -> return RemoteHarnessesRead.Failed
        }
        if (fields.reach != "unknown") return RemoteHarnessesRead.Failed
        RemoteHarnessRow(fields.id, remoteHarnessName(fields.name), kind, state)
    }
    return RemoteHarnessesRead.Loaded(rows, enclavesListed = "enclaves" !in missing)
}

/** The config's name on one line, without control or direction marks. */
private fun remoteHarnessName(name: String): String =
    botSanitize(name).replace('\n', ' ').replace('\t', ' ').trim()

private const val REFUSED = "refused"
