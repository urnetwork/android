package com.bringyour.network.ui.bot.agents

/*
 * T5, T6 and T8's pure rules (DESIGN-UI T5, T6, T8; Q-UI-12, Q-UI-14): the
 * feed in time order from what the screen read and heard, the @mention
 * picker and who a message goes to, and the agents' strip. Nothing here
 * reads a clock or the sdk.
 */

/** T5's and T8's limits, a settings object rather than constants (QD-702). */
internal data class BotAgentsSettings(
    // the replies a thread's item shows under its first message, newest last; the rest are counted
    val repliesShown: Int,
    // the person's messages with the same words, written to several agents within this many milliseconds of each
    // other, show once in the feed (Q-UI-14: one message to each agent named, shown once)
    val sentTogetherMillis: Long,
    // the most items the feed holds, the newest
    val feedMaxCount: Int,
    // the most status changes and summaries of one agent the feed keeps from what it heard while it showed
    val heardMaxCount: Int,
    // the most agents the @mention picker lists at once
    val pickerMaxCount: Int,
    // the most bytes of UTF-8 one message holds: the core's SkillSettings.BodyByteCount, mirrored until the sdk
    // answers it (AN-108)
    val bodyMaxByteCount: Int,
    // the most runs an agent's card lists, the newest
    val runsShown: Int,
    // how often the times the pages show ("2 min. ago") are told again
    val clockTickMillis: Long,
    // the most lines an item's words take in the feed, and each reply's under it; the card shows a summary whole
    val bodyMaxLines: Int,
    val replyMaxLines: Int,
    // the most lines the composer grows to, and the most height the picker takes over it
    val composerMaxLines: Int,
    val pickerMaxHeightDp: Int,
) {
    companion object {
        fun default() = BotAgentsSettings(
            repliesShown = 2,
            sentTogetherMillis = 60_000,
            feedMaxCount = 200,
            heardMaxCount = 20,
            pickerMaxCount = 50,
            bodyMaxByteCount = 32 * 1024,
            runsShown = 20,
            clockTickMillis = 30_000,
            bodyMaxLines = 4,
            replyMaxLines = 2,
            composerMaxLines = 6,
            pickerMaxHeightDp = 240,
        )
    }
}

/** One item of the feed, newest first. Every text in it is an agent's or the person's, never the app's. */
internal sealed interface BotAgentsFeedItem {
    val key: String
    val atMillis: Long

    /** An agent's status as it wrote it: its state and what it does. */
    data class Status(
        override val key: String,
        override val atMillis: Long,
        val agent: String,
        val host: String,
        val state: BotAgentState,
        val activity: String,
    ) : BotAgentsFeedItem

    /** An agent's summary, as it or its harness wrote it. */
    data class Summary(
        override val key: String,
        override val atMillis: Long,
        val agent: String,
        val host: String,
        val text: String,
    ) : BotAgentsFeedItem

    /** An agent another agent started, with its task. */
    data class Launch(
        override val key: String,
        override val atMillis: Long,
        val agent: String,
        val host: String,
        val parent: String,
        val task: String,
    ) : BotAgentsFeedItem

    /** An agent's request waiting for the person. */
    data class Approval(
        override val key: String,
        override val atMillis: Long,
        val approval: BotAgentsApproval,
    ) : BotAgentsFeedItem

    /**
     * A thread: who wrote its first message to whom, and its newest replies.
     * The person's message to several agents is one item over their threads.
     */
    data class Conversation(
        override val key: String,
        override val atMillis: Long,
        // the first message's sender: an agent's name, "" for the person
        val from: String,
        val fromPerson: Boolean,
        val fromVerified: Boolean,
        val toAll: Boolean,
        // the agents it went to, one per thread
        val to: List<String>,
        val body: String,
        val withheld: Boolean,
        val closed: Boolean,
        val replies: List<BotAgentsMessage>,
        val moreReplies: Int,
        val threads: List<String>,
    ) : BotAgentsFeedItem
}

private val ACTIVE_STATES = setOf(BotAgentState.WORKING, BotAgentState.WAITING, BotAgentState.IDLE, BotAgentState.BLOCKED)

/**
 * Whether an agent counts as active (Q-UI-12): not retired, its status under
 * the core's OfflineAfter (15 minutes), on every harness. The core writes
 * offline past it, so a state it wrote is the rule; none written counts as
 * none.
 */
internal fun botAgentActive(agent: BotAgent): Boolean = !agent.retired && agent.state in ACTIVE_STATES

/** The agents' strip: the active ones, the newest status first; with [all], then the offline and retired ones. */
internal fun botAgentsStrip(roster: List<BotAgent>, retired: List<BotAgent>, all: Boolean): List<BotAgent> {
    val newest = compareByDescending<BotAgent> { it.updatedMillis ?: Long.MIN_VALUE }.thenBy { it.name }
    val active = roster.filter(::botAgentActive).sortedWith(newest)
    if (!all) return active
    val names = roster.map { it.name }.toSet()
    return active + roster.filterNot(::botAgentActive).sortedWith(newest) +
        retired.filter { it.name !in names }.sortedWith(newest)
}

/**
 * What a read of List says of an agent, as the feed's items: its status
 * where it wrote one, at its time; its newest summary; and its launch where
 * another agent started it, not the person ([me]), who did it themselves. An
 * offline agent's status shows only with [all], since its state then says
 * how old the status is rather than what the agent does.
 */
internal fun botAgentsHeard(agent: BotAgent, all: Boolean, me: String): List<BotAgentsFeedItem> {
    val items = mutableListOf<BotAgentsFeedItem>()
    val updated = agent.updatedMillis
    if (updated != null && agent.state != BotAgentState.UNKNOWN && (all || agent.state != BotAgentState.OFFLINE)) {
        items += BotAgentsFeedItem.Status(
            key = "status:${agent.name}:$updated:${agent.state}",
            atMillis = updated,
            agent = agent.name,
            host = agent.host,
            state = agent.state,
            activity = agent.activity,
        )
    }
    val summaryAt = agent.summaryAtMillis
    if (agent.summary.isNotEmpty() && summaryAt != null) {
        items += BotAgentsFeedItem.Summary(
            key = "summary:${agent.name}:${agent.summary.hashCode()}",
            atMillis = summaryAt,
            agent = agent.name,
            host = agent.host,
            text = agent.summary,
        )
    }
    val started = agent.startedMillis
    if (agent.parent.isNotEmpty() && agent.parent != me && started != null) {
        items += BotAgentsFeedItem.Launch(
            key = "launch:${agent.name}",
            atMillis = started,
            agent = agent.name,
            host = agent.host,
            parent = agent.parent,
            task = agent.task,
        )
    }
    return items
}

/**
 * A thread with [message] in it: a new one, or the message added in order.
 * An id it holds already is kept once, as first shown; one shown while its
 * sender's card was not read gives way to a read that has it.
 */
internal fun botAgentsWith(thread: BotAgentsThread?, message: BotAgentsMessage): BotAgentsThread {
    val held = thread ?: BotAgentsThread(message.thread, message.toAll, closed = false, messages = listOf())
    if (held.messages.any { it.id == message.id }) {
        return held.copy(messages = held.messages.map { if (it.id == message.id && it.senderUnread) message else it })
    }
    return held.copy(
        closed = held.closed || message.kind == KIND_CLOSE,
        messages = (held.messages + message).sortedWith(compareBy({ it.seq }, { it.createdMillis })),
    )
}

/**
 * The threads as the feed's items. A thread shows its first message with
 * its newest replies; the person's first messages with the same subject and
 * words, each to one agent and written within [BotAgentsSettings.sentTogetherMillis]
 * of each other, are one item (Q-UI-14), placed at its newest message.
 */
internal fun botAgentsConversations(threads: Collection<BotAgentsThread>, settings: BotAgentsSettings): List<BotAgentsFeedItem.Conversation> {
    val opened = threads.mapNotNull { thread -> thread.messages.firstOrNull()?.let { thread to it } }
        .sortedWith(compareBy({ it.second.createdMillis }, { it.first.thread }))
    val groups = mutableListOf<MutableList<Pair<BotAgentsThread, BotAgentsMessage>>>()
    for (pair in opened) {
        val (_, first) = pair
        val group = if (first.fromPerson && !first.toAll) {
            groups.firstOrNull { group ->
                val (_, held) = group.first()
                held.fromPerson && !held.toAll && held.subject == first.subject && held.body == first.body &&
                    !held.withheld && !first.withheld && group.none { it.second.to == first.to } &&
                    first.createdMillis - held.createdMillis <= settings.sentTogetherMillis
            }
        } else {
            null
        }
        if (group != null) group += pair else groups += mutableListOf(pair)
    }
    return groups.map { group ->
        val (_, first) = group.first()
        val replies = group.flatMap { (thread, _) -> thread.messages.drop(1) }
            .filter { it.kind != KIND_CLOSE }
            .sortedWith(compareBy({ it.createdMillis }, { it.seq }))
        val shown = replies.takeLast(settings.repliesShown.coerceAtLeast(0))
        BotAgentsFeedItem.Conversation(
            key = "thread:${group.first().first.thread}",
            atMillis = group.maxOf { (thread, _) -> thread.messages.maxOf { it.createdMillis } },
            from = first.from,
            fromPerson = first.fromPerson,
            fromVerified = first.fromVerified,
            toAll = first.toAll,
            to = if (first.toAll) listOf() else group.map { it.second.to }.filter { it.isNotEmpty() }.distinct(),
            body = first.body,
            withheld = first.withheld,
            closed = group.all { it.first.closed },
            replies = shown,
            moreReplies = replies.size - shown.size,
            threads = group.map { it.first.thread },
        )
    }
}

/** The feed: everything in time order, newest first, at most [BotAgentsSettings.feedMaxCount] items. */
internal fun botAgentsFeed(
    heard: Collection<BotAgentsFeedItem>,
    threads: Collection<BotAgentsThread>,
    approvals: List<BotAgentsFeedItem.Approval>,
    settings: BotAgentsSettings,
): List<BotAgentsFeedItem> =
    (heard + botAgentsConversations(threads, settings) + approvals)
        .distinctBy { it.key }
        .sortedWith(compareByDescending<BotAgentsFeedItem> { it.atMillis }.thenBy { it.key })
        .take(settings.feedMaxCount.coerceAtLeast(0))

/** The @word the cursor is in: an @ at the start or after a space, and the part of a name typed after it. */
internal data class BotMentionQuery(val start: Int, val end: Int, val prefix: String)

/** The @word being typed at [cursor] in [text], null where the cursor is in none. */
internal fun botMentionQuery(text: String, cursor: Int): BotMentionQuery? {
    if (cursor < 0 || text.length < cursor) return null
    var start = cursor
    while (0 < start && botNameChar(text[start - 1])) start -= 1
    if (start == 0 || text[start - 1] != MENTION) return null
    val at = start - 1
    if (0 < at && !text[at - 1].isWhitespace()) return null
    var end = cursor
    while (end < text.length && botNameChar(text[end])) end += 1
    return BotMentionQuery(at, end, text.substring(start, cursor))
}

/** One row of the @mention picker: an agent, or every agent. */
internal sealed interface BotMentionChoice {
    data class Agent(val agent: BotAgent) : BotMentionChoice

    data object Everyone : BotMentionChoice
}

/** The picker's rows for [prefix]: the agents whose names start with it, the active first, then @all where it fits. */
internal fun botMentionChoices(agents: List<BotAgent>, prefix: String, settings: BotAgentsSettings): List<BotMentionChoice> {
    val matching = agents
        .filter { !it.retired && it.name.startsWith(prefix) }
        .sortedWith(compareByDescending<BotAgent> { botAgentActive(it) }.thenBy { it.name })
        .take(settings.pickerMaxCount.coerceAtLeast(0))
        .map { BotMentionChoice.Agent(it) }
    return if (MENTION_ALL.startsWith(prefix)) matching + BotMentionChoice.Everyone else matching
}

/** [text] with the @word [query] replaced by the chosen [name]'s mention and a space, and where the cursor goes. */
internal fun botMentionApply(text: String, query: BotMentionQuery, name: String): Pair<String, Int> {
    val mention = "$MENTION$name "
    val after = text.substring(query.end).trimStart(' ')
    return text.substring(0, query.start) + mention + after to query.start + mention.length
}

/** Who a message goes to (Q-UI-14), as the label beside the input says. */
internal sealed interface BotAgentsRecipients {
    // no mention, or @all: every agent of the member, one thread
    data object All : BotAgentsRecipients

    // one message to each agent named, each its own thread
    data class Named(val names: List<String>) : BotAgentsRecipients

    // a mention names no agent the member has: nothing is sent until the person changes it
    data class Unknown(val names: List<String>) : BotAgentsRecipients
}

/** Who [text] goes to among the member's agents [names]. */
internal fun botAgentsRecipients(text: String, names: Set<String>): BotAgentsRecipients {
    val mentioned = MENTIONS.findAll(text).map { it.groupValues[2] }.distinct().toList()
    if (MENTION_ALL in mentioned) return BotAgentsRecipients.All
    val unknown = mentioned.filter { it !in names }
    if (unknown.isNotEmpty()) return BotAgentsRecipients.Unknown(unknown)
    return if (mentioned.isEmpty()) BotAgentsRecipients.All else BotAgentsRecipients.Named(mentioned)
}

/** An agent's initials for its avatar: the first letters of its name's first two parts. */
internal fun botAgentInitials(name: String): String {
    val parts = name.split('-').filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> ""
        parts.size == 1 -> parts[0].take(2)
        else -> "${parts[0].first()}${parts[1].first()}"
    }.uppercase()
}

private fun botNameChar(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9' || c == '-'

private const val MENTION = '@'

// T6's @all: every agent, in one thread
private const val MENTION_ALL = "all"

private const val KIND_CLOSE = "close"

// an @ at the start or after a space, then an agent's name as the core takes it (agents_name.go)
private val MENTIONS = Regex("(^|\\s)@([a-z0-9][a-z0-9-]*)")
