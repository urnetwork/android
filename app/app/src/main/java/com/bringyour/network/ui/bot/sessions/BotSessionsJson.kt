package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.burner.burnerLine
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

internal data class BotSessionMatch(
    val runId: String,
    val agentId: String?,
    val agentLabel: String?,
    val lastMillis: Long,
    val filePaths: List<String> = emptyList(),
) {
    override fun toString(): String = "BotSessionMatch"
}

internal enum class BotSessionsCoverage { Complete, Partial, Unavailable }

internal sealed interface BotSessionsResult {
    data class Matches(val rows: List<BotSessionMatch>, val coverage: BotSessionsCoverage) : BotSessionsResult
    data object Refused : BotSessionsResult
    data object Failed : BotSessionsResult
}

@Serializable
private class BotSessionsQuery(val query: String)

/** Include NEL, which Go TrimSpace treats as whitespace and Char.isWhitespace does not. */
internal fun hasBotSessionsQuery(text: String): Boolean =
    text.any { !it.isWhitespace() && it != '\u0085' }

internal fun encodeBotSessionsQuery(text: String): String? =
    if (hasBotSessionsQuery(text)) {
        SidecarJson.encodeToString(BotSessionsQuery.serializer(), BotSessionsQuery(text))
    } else null

@Serializable
private class BotSessionsSearchFields(
    val runs: List<BotSessionsRunFields>,
    val incomplete: BotSessionsIncompleteFields? = null,
)

@Serializable
private class BotSessionsRunFields(
    val run: String,
    val agent: String? = null,
    @SerialName("agent_label") val agentLabel: String? = null,
    @SerialName("last_millis") val lastMillis: Long,
    @SerialName("file_paths") val filePaths: List<String> = emptyList(),
)

@Serializable
private class BotSessionsIncompleteFields(
    @SerialName("not_searched") val notSearched: List<JsonElement> = emptyList(),
    @SerialName("partially_searched") val partiallySearched: List<JsonElement> = emptyList(),
    @SerialName("stopped_early") val stoppedEarly: Boolean = false,
    @SerialName("history_unavailable") val historyUnavailable: Boolean = false,
) {
    val partial: Boolean get() =
        notSearched.isNotEmpty() || partiallySearched.isNotEmpty() || stoppedEarly || historyUnavailable
}

/** Discard bodies, writer and predecessor identifiers, open state and all other unshown fields. */
internal fun decodeBotSessions(reply: BotSessionsReply): BotSessionsResult {
    if (reply !is BotSessionsReply.Json) return BotSessionsResult.Refused
    return try {
        val fields = SidecarJson.decodeFromString<BotSessionsSearchFields>(reply.value)
        val seen = HashSet<String>()
        val rows = fields.runs.map { run ->
            require(isSessionId(run.run) && seen.add(run.run) && run.lastMillis >= 0)
            require(run.agent == null || isSessionId(run.agent))
            BotSessionMatch(
                runId = run.run,
                agentId = run.agent,
                agentLabel = run.agentLabel?.let(::burnerLine)?.takeIf { it.isNotBlank() },
                lastMillis = run.lastMillis,
                filePaths = run.filePaths.filter { path ->
                    botSessionFileName(path, run.agent != null)
                }.distinct(),
            )
        }
        val coverage = when {
            fields.incomplete?.historyUnavailable == true && rows.isEmpty() -> BotSessionsCoverage.Unavailable
            fields.incomplete?.partial == true -> BotSessionsCoverage.Partial
            else -> BotSessionsCoverage.Complete
        }
        BotSessionsResult.Matches(rows, coverage)
    } catch (_: IllegalArgumentException) {
        BotSessionsResult.Failed
    }
}

private fun isSessionId(value: String): Boolean =
    UUID.fromString(value).let { it.toString() == value && (it.mostSignificantBits != 0L || it.leastSignificantBits != 0L) }
