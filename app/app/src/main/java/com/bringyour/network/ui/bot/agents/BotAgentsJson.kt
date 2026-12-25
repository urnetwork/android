package com.bringyour.network.ui.bot.agents

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/*
 * The JSON of Agents() and the Harness's Runs as T5 and T8 read it, through
 * SidecarJson: a field this build does not read is skipped, one the sdk
 * leaves out takes its default. Every text is an agent's, never the app's:
 * sanitized, and a text that shows on one line has its line breaks folded,
 * so no agent can draw a line of its own into the screen. A reply that
 * breaks a rule the core keeps (a blank or repeated name, a negative count)
 * fails whole rather than showing a partial list as the whole one.
 */
internal object BotAgentsJson {

    @Serializable
    private data class EntryJson(
        val name: String = "",
        val person: Boolean = false,
        val host: String = "",
        val harness: String = "",
        val model: String = "",
        val parent: String = "",
        val started: String = "",
        val retired: String = "",
        val state: String = "",
        @SerialName("status_age_seconds") val statusAgeSeconds: Long = 0,
        val activity: String = "",
        val task: String = "",
        val updated: String = "",
        val summary: String = "",
        @SerialName("summary_age_seconds") val summaryAgeSeconds: Long = 0,
        val trusted: Boolean = false,
    )

    @Serializable
    private data class ListJson(
        val agents: List<EntryJson>? = null,
        val more: Int = 0,
        val cursor: String = "",
    )

    @Serializable
    private data class InboxMessageJson(
        val thread: String = "",
        val id: String = "",
        val seq: Long = 0,
        val kind: String = "",
        val from: String = "",
        val trust: String = "",
        @SerialName("from_verified") val fromVerified: Boolean = false,
        @SerialName("sender_unread") val senderUnread: Boolean = false,
        val to: String = "",
        val subject: String = "",
        val body: String = "",
        val created: String = "",
        val withheld: Boolean = false,
    )

    @Serializable
    private data class InboxThreadJson(
        val thread: String = "",
        val closed: Boolean = false,
        @SerialName("to_all") val toAll: Boolean = false,
        val messages: List<InboxMessageJson> = listOf(),
        val latest: String = "",
    )

    @Serializable
    private data class InboxJson(val threads: List<InboxThreadJson>? = null, val more: Int = 0)

    @Serializable
    private data class ThreadMessageJson(
        val thread: String = "",
        val id: String = "",
        val seq: Long = 0,
        val kind: String = "",
        val subject: String = "",
        val body: String = "",
        @SerialName("sender_name") val senderName: String = "",
        @SerialName("sender_person") val senderPerson: Boolean = false,
        val trust: String = "",
        @SerialName("sender_unread") val senderUnread: Boolean = false,
        @SerialName("to_all") val toAll: Boolean = false,
        @SerialName("to_name") val toName: String = "",
        val created: String = "",
    )

    @Serializable
    private data class SummaryJson(
        val time: String = "",
        val text: String = "",
        val withheld: Boolean = false,
    )

    @Serializable
    private data class GraphThreadJson(
        val thread: String = "",
        val messages: Int = 0,
        val closed: Boolean = false,
    )

    @Serializable
    private data class GraphAgentJson(
        val name: String = "",
        val summaries: List<SummaryJson>? = null,
        val threads: List<GraphThreadJson>? = null,
    )

    @Serializable
    private data class GraphEdgeJson(
        val kind: String = "",
        val from: String = "",
        val to: String = "",
        val thread: String = "",
        val latest: String = "",
    )

    @Serializable
    private data class GraphJson(
        val nodes: List<EntryJson>? = null,
        val edges: List<GraphEdgeJson> = listOf(),
        val agent: GraphAgentJson? = null,
    )

    @Serializable
    private data class RunJson(
        val run: String = "",
        @SerialName("agent_label") val agentLabel: String = "",
        val model: String = "",
        @SerialName("first_millis") val firstMillis: Long = 0,
        @SerialName("last_millis") val lastMillis: Long = 0,
        @SerialName("node_count") val nodeCount: Int = 0,
        val open: Boolean = false,
    )

    @Serializable
    private data class RunsJson(val runs: List<RunJson>? = null)

    /** List, read at [nowMillis]: the member's agents not retired, the person's me apart. */
    fun roster(json: String, nowMillis: Long): BotAgentsRoster {
        val list = SidecarJson.decodeFromString<ListJson>(requireKey(json, "agents"))
        val entries = list.agents.orEmpty()
        require(0 <= list.more && entries.all { it.name.isNotBlank() })
        val me = entries.filter { it.person }
        require(me.size <= 1)
        val agents = entries.filter { !it.person && it.retired.isBlank() }.map { agentOf(it, nowMillis) }
        require(agents.map { it.name }.toSet().size == agents.size)
        return BotAgentsRoster(
            agents = agents,
            me = me.firstOrNull()?.let { botAgentsLine(it.name) }.orEmpty(),
            more = 0 < list.more || list.cursor.isNotBlank(),
        )
    }

    /** Graph with retired: the member's retired agents. */
    fun retired(json: String, nowMillis: Long): List<BotAgent> {
        val graph = SidecarJson.decodeFromString<GraphJson>(requireKey(json, "nodes"))
        val nodes = graph.nodes.orEmpty()
        require(nodes.all { it.name.isNotBlank() })
        return nodes.filter { !it.person && it.retired.isNotBlank() }.map { agentOf(it, nowMillis) }
    }

    /** Inbox: the person's threads, newest first, each one's messages oldest first. */
    fun inbox(json: String): List<BotAgentsThread> {
        val inbox = SidecarJson.decodeFromString<InboxJson>(requireKey(json, "threads"))
        val threads = inbox.threads.orEmpty()
        require(0 <= inbox.more && threads.all { it.thread.isNotBlank() })
        return threads.map { thread ->
            val latest = millisOf(thread.latest)
            BotAgentsThread(
                thread = thread.thread,
                toAll = thread.toAll,
                closed = thread.closed,
                messages = thread.messages
                    .filter { it.thread == thread.thread }
                    .mapNotNull { messageOf(it, latest) }
                    .sortedWith(compareBy({ it.seq }, { it.createdMillis })),
            )
        }
    }

    /** OnThreadMessage's thread_message; null for one the screen never shows: an ack, or one the core refused. */
    fun threadMessage(json: String): BotAgentsMessage? {
        val message = SidecarJson.decodeFromString<ThreadMessageJson>(json)
        val trust = trustOf(message.trust)
        if (message.thread.isBlank() || message.id.isBlank() || !shownKind(message.kind) || trust == BotAgentsTrust.REFUSED) {
            return null
        }
        return BotAgentsMessage(
            thread = message.thread,
            id = message.id,
            seq = message.seq,
            kind = message.kind,
            from = if (message.senderPerson) "" else botAgentsLine(message.senderName),
            fromPerson = message.senderPerson,
            fromVerified = trust != BotAgentsTrust.UNTRUSTED,
            toAll = message.toAll,
            to = if (message.toAll) "" else botAgentsLine(message.toName),
            subject = botAgentsLine(message.subject),
            body = botSanitize(message.body),
            withheld = false,
            trust = trust,
            createdMillis = millisOf(message.created) ?: 0,
            senderUnread = message.senderUnread,
        )
    }

    /**
     * Graph with agent [name], read at [nowMillis]: its card from its single
     * node, its newest summary, its threads with whom the conversation edges
     * name, and the agents it started, retired ones among them. Null where
     * the graph names no such agent, or names it twice.
     */
    fun graph(json: String, name: String, nowMillis: Long): BotAgentGraph? {
        val graph = SidecarJson.decodeFromString<GraphJson>(requireKey(json, "nodes"))
        val nodes = graph.nodes.orEmpty()
        val selected = graph.agent?.takeIf { it.name == name } ?: return null
        val node = nodes.singleOrNull { it.name == name }?.takeIf { !it.person } ?: return null
        val agent = agentOf(node, nowMillis)
        val versions = selected.summaries
        val newest = versions?.firstOrNull()
        val summary = when {
            newest?.withheld == true -> BotAgentSummary.Withheld
            newest != null -> summaryOf(newest.text, millisOf(newest.time))
            versions != null -> BotAgentSummary.NoneAvailable
            else -> summaryOf(agent.summary, agent.summaryAtMillis)
        }
        val conversations = graph.edges.filter { it.kind == EDGE_CONVERSATION && it.thread.isNotBlank() }
        val threads = selected.threads.orEmpty().filter { it.thread.isNotBlank() }.map { thread ->
            val edge = conversations.firstOrNull { it.thread == thread.thread && (it.from == name || it.to == name) }
            val other = when {
                edge == null -> ""
                edge.from == name -> edge.to
                else -> edge.from
            }
            BotAgentThreadRow(
                thread = thread.thread,
                messages = thread.messages.coerceAtLeast(0),
                closed = thread.closed,
                with = if (other == TO_ALL) "" else botAgentsLine(other),
                withAll = other == TO_ALL,
                latestMillis = edge?.let { millisOf(it.latest) },
            )
        }.sortedByDescending { it.latestMillis ?: 0 }
        val started = nodes
            .filter { !it.person && it.name.isNotBlank() && it.name != name && it.parent == name }
            .map { agentOf(it, nowMillis) }
        return BotAgentGraph(agent, summary, threads, started)
    }

    /** Runs filtered by the agent's label: its runs, newest first. */
    fun runs(
        json: String,
        name: String,
        strengths: Map<String, String> = emptyMap(),
        settings: Map<String, Map<String, String>> = emptyMap(),
    ): List<BotAgentRun> =
        SidecarJson.decodeFromString<RunsJson>(requireKey(json, "runs")).runs.orEmpty()
            .filter { it.agentLabel == name && it.run.isNotBlank() }
            .map {
                BotAgentRun(
                    run = it.run,
                    model = botAgentsLine(it.model),
                    firstMillis = it.firstMillis,
                    lastMillis = it.lastMillis.coerceAtLeast(it.firstMillis),
                    nodeCount = it.nodeCount.coerceAtLeast(0),
                    open = it.open,
                    strength = if (it.open) strengths[it.run].orEmpty() else "",
                    harnessSettings = if (it.open) settings[it.run].orEmpty() else emptyMap(),
                )
            }
            .sortedByDescending { it.firstMillis }

    fun inboxRequest(): String = "{}"

    // retired too, so a retired agent's card and the retired agents it started still show
    fun graphRequest(name: String): String = buildJsonObject {
        put("agent", name)
        put("retired", true)
    }.toString()

    fun retiredRequest(): String = buildJsonObject { put("retired", true) }.toString()

    fun runsRequest(name: String): String = buildJsonObject { put("agent_label", name) }.toString()

    // the person's message to one agent: a thread of its own (Q-UI-14)
    fun sendRequest(to: String, body: String): String = buildJsonObject {
        put("to", to)
        put("body", body)
    }.toString()

    // the person's message to every agent of the member, one thread: Broadcast's default scope
    fun broadcastRequest(body: String): String = buildJsonObject { put("body", body) }.toString()

    private fun agentOf(entry: EntryJson, nowMillis: Long): BotAgent = BotAgent(
        name = botAgentsLine(entry.name),
        host = botAgentsLine(entry.host),
        harness = botAgentsLine(entry.harness),
        model = botAgentsLine(entry.model),
        parent = botAgentsLine(entry.parent),
        startedMillis = millisOf(entry.started),
        retired = entry.retired.isNotBlank(),
        state = stateOf(entry.state),
        updatedMillis = millisOf(entry.updated),
        activity = botAgentsLine(entry.activity),
        task = botAgentsLine(entry.task),
        summary = botSanitize(entry.summary).trim(),
        summaryAtMillis = if (entry.summary.isBlank()) null else nowMillis - entry.summaryAgeSeconds.coerceAtLeast(0) * 1000,
        trusted = entry.trusted,
    )

    private fun messageOf(message: InboxMessageJson, threadLatest: Long?): BotAgentsMessage? {
        val trust = trustOf(message.trust)
        if (message.id.isBlank() || !shownKind(message.kind) || trust == BotAgentsTrust.REFUSED) return null
        val fromPerson = message.from == FROM_PERSON
        return BotAgentsMessage(
            thread = message.thread,
            id = message.id,
            seq = message.seq,
            kind = message.kind,
            from = if (fromPerson) "" else botAgentsLine(message.from),
            fromPerson = fromPerson,
            fromVerified = message.fromVerified,
            toAll = message.to == TO_ALL,
            to = if (message.to == TO_ALL) "" else botAgentsLine(message.to),
            subject = botAgentsLine(message.subject),
            body = if (message.withheld) "" else botSanitize(message.body),
            withheld = message.withheld,
            trust = trust,
            createdMillis = millisOf(message.created) ?: threadLatest ?: 0,
            senderUnread = message.senderUnread,
        )
    }

    private fun summaryOf(text: String, atMillis: Long?): BotAgentSummary {
        val shown = botSanitize(text).trim()
        return if (shown.isEmpty()) BotAgentSummary.Unavailable else BotAgentSummary.Text(shown, atMillis)
    }

    // the words the core writes, exactly; any other is unknown, never guessed
    private fun stateOf(state: String): BotAgentState = when (state) {
        "working" -> BotAgentState.WORKING
        "waiting" -> BotAgentState.WAITING
        "idle" -> BotAgentState.IDLE
        "blocked" -> BotAgentState.BLOCKED
        "offline" -> BotAgentState.OFFLINE
        else -> BotAgentState.UNKNOWN
    }

    private fun trustOf(trust: String): BotAgentsTrust = when (trust) {
        "person" -> BotAgentsTrust.PERSON
        "member_run" -> BotAgentsTrust.MEMBER_RUN
        "support" -> BotAgentsTrust.SUPPORT
        "refused" -> BotAgentsTrust.REFUSED
        // untrusted, or a class a later core adds: shown as the least trusted
        else -> BotAgentsTrust.UNTRUSTED
    }

    // an ack says a message arrived; the screen shows the messages themselves
    private fun shownKind(kind: String): Boolean = kind != KIND_ACK

    // a reply that lacks the list it answers is no answer, never an empty list
    private fun requireKey(json: String, key: String): String {
        require(key in SidecarJson.parseToJsonElement(json).jsonObject)
        return json
    }

    private fun millisOf(time: String): Long? {
        if (time.isBlank()) return null
        return runCatching { OffsetDateTime.parse(time).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(time).toEpochMilli() }.getOrNull()
    }

    // §20.7's to for every agent
    private const val TO_ALL = "*"

    // Inbox's from for the person
    private const val FROM_PERSON = "person"

    private const val KIND_ACK = "ack"

    private const val EDGE_CONVERSATION = "conversation"
}

/** An agent's text for a place that holds one line: sanitized, its line breaks and tabs folded to spaces. */
internal fun botAgentsLine(text: String): String =
    botSanitize(text).replace('\n', ' ').replace('\t', ' ').trim()
