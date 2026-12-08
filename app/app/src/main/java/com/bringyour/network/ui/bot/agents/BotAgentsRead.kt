package com.bringyour.network.ui.bot.agents

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
internal data class BotAgentRow(
    val name: String,
    val person: Boolean = false,
    val retired: String? = null,
    val host: String? = null,
    val harness: String? = null,
    val model: String? = null,
    val activity: String? = null,
    val task: String? = null,
    val summary: String? = null,
    val state: String? = null,
) {
    val canOpen: Boolean get() = name.isNotBlank() && !person && retired.isNullOrBlank()

    val status: BotAgentStatus get() = when (state) {
        "working" -> BotAgentStatus.Working
        "waiting" -> BotAgentStatus.Waiting
        "idle" -> BotAgentStatus.Idle
        "blocked" -> BotAgentStatus.Blocked
        "offline" -> BotAgentStatus.Offline
        else -> BotAgentStatus.Unknown
    }
}

internal enum class BotAgentStatus { Working, Waiting, Idle, Blocked, Offline, Unknown }

internal data class BotAgentsList(val rows: List<BotAgentRow>, val hasMore: Boolean)

internal sealed interface BotAgentSummary {
    data class Text(val value: String) : BotAgentSummary
    data object NoneAvailable : BotAgentSummary
    data object Withheld : BotAgentSummary
    data object Unavailable : BotAgentSummary
}

internal data class BotAgentCard(val row: BotAgentRow, val summary: BotAgentSummary)

internal object BotAgentsJson {
    @Serializable
    private data class ListReply(val agents: List<BotAgentRow>, val more: Int = 0, val cursor: String = "")

    @Serializable
    private data class GraphRequest(val agent: String)

    @Serializable
    private data class Summary(val text: String = "", val withheld: Boolean = false)

    @Serializable
    private data class SelectedAgent(val name: String, val summaries: List<Summary>? = null)

    @Serializable
    private data class GraphReply(val nodes: List<BotAgentRow>, val agent: SelectedAgent? = null)

    fun list(json: String): BotAgentsList {
        val result = SidecarJson.decodeFromString<ListReply>(json)
        require(result.more >= 0 && result.agents.all { it.name.isNotBlank() })
        val rows = result.agents.filter { it.canOpen }
        require(rows.map { it.name }.toSet().size == rows.size)
        return BotAgentsList(rows, result.more > 0 || result.cursor.isNotBlank())
    }

    fun graphRequest(name: String): String = SidecarJson.encodeToString(GraphRequest(name))

    fun graph(json: String, name: String): BotAgentCard? {
        val result = SidecarJson.decodeFromString<GraphReply>(json)
        val selected = result.agent?.takeIf { it.name == name } ?: return null
        val row = result.nodes.singleOrNull { it.name == name }?.takeIf { it.canOpen } ?: return null
        val versions = selected.summaries
        val newest = versions?.firstOrNull()
        return BotAgentCard(row, when {
            newest?.withheld == true -> BotAgentSummary.Withheld
            newest != null -> summaryText(newest.text)
            versions != null -> BotAgentSummary.NoneAvailable
            else -> summaryText(row.summary)
        })
    }

    private fun summaryText(text: String?): BotAgentSummary =
        if (text.isNullOrBlank()) BotAgentSummary.Unavailable else BotAgentSummary.Text(text)
}

/** Only the request still owned by the visible page can publish a result. */
internal class BotAgentsReadGate {
    private var current = Any()

    fun advance(): Any = Any().also { current = it }

    fun accepts(request: Any, ownerStillCurrent: Boolean): Boolean =
        request === current && ownerStillCurrent
}
