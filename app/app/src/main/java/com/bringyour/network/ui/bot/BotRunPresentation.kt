package com.bringyour.network.ui.bot

/*
 * What T1 shows of what the sdk said, as pure functions, so the JVM tests
 * cover each one: the pills' words, the tool cards' lines and the person's
 * slash commands.
 */

/** A slash command the composer reads (T1's row: /new, /compact, /model). */
internal sealed interface BotSlash {
    // a new session: the next message starts a new agent
    data object New : BotSlash

    // compacts the session's context, with the person's focus, "" for none
    data class Compact(val focus: String) : BotSlash

    // the model of the session, or of the next one; "" opens the list
    data class Model(val name: String) : BotSlash

    // A selection is opened by the person's slash command alone.
    data class Open(val words: String) : BotSlash

    // a command this screen does not have
    data class Unknown(val command: String) : BotSlash
}

/** The command [text] names, or null where it is a message. */
internal fun botSlash(text: String): BotSlash? {
    val trimmed = text.trim()
    if (!trimmed.startsWith("/") || trimmed.length < 2 || trimmed[1].isWhitespace()) {
        return null
    }
    val command = trimmed.substringBefore(' ').substringBefore('\n')
    val rest = trimmed.removePrefix(command).trim()
    return when (command.lowercase()) {
        "/new" -> BotSlash.New
        "/open" -> BotSlash.Open(rest)
        "/compact" -> BotSlash.Compact(rest)
        "/model" -> BotSlash.Model(rest)
        else -> BotSlash.Unknown(command)
    }
}

/**
 * USD from nano-USD as the terminal renderer writes it: to the micro-dollar,
 * with at least two decimals ("$12.40", "$0.0012").
 */
internal fun botUsd(nanoUsd: Long): String {
    val negative = nanoUsd < 0
    // to the micro-dollar, rounded half up
    val micro = (Math.abs(nanoUsd) + 500) / 1_000
    val dollars = micro / 1_000_000
    val fraction = (micro % 1_000_000).toString().padStart(6, '0').trimEnd('0').padEnd(2, '0')
    return (if (negative) "-$" else "$") + dollars + "." + fraction
}

/** The model as the pill shows it: without its provider or effort (Q-UI-11). */
internal fun botModelShortName(model: String, entry: BotModelEntry?): String {
    if (entry == null) {
        return model
    }
    var name = model
    if (entry.provider.isNotEmpty() && name.startsWith(entry.provider + "-")) {
        name = name.removePrefix(entry.provider + "-")
    }
    for (effort in entry.efforts.sortedByDescending { it.length }) {
        if (effort.isNotEmpty() && name.endsWith("-$effort") && effort.length + 1 < name.length) {
            name = name.removeSuffix("-$effort")
            break
        }
    }
    return name.ifEmpty { model }
}

/** How the badge reads a model's label. */
internal enum class BotAssurance {
    // on this device
    LOCAL,

    // in a TEE the call's attestation verified (A1, A2)
    TEE,

    // the provider is trusted (AP)
    PROVIDER,

    // not in a TEE: the provider can read it
    NONE,

    // no label known yet
    UNKNOWN,
}

internal fun botAssurance(label: String): BotAssurance = when (label) {
    BotModels.LABEL_LOCAL -> BotAssurance.LOCAL
    BotModels.LABEL_A1, BotModels.LABEL_A2 -> BotAssurance.TEE
    BotModels.LABEL_AP -> BotAssurance.PROVIDER
    BotModels.LABEL_NONE -> BotAssurance.NONE
    else -> BotAssurance.UNKNOWN
}

/** The share of the window the context holds, 0 to 100, or null where either is unknown. */
internal fun botContextPercent(tokens: Long, window: Long): Int? {
    if (tokens < 0 || window <= 0) {
        return null
    }
    return ((tokens.coerceAtMost(window) * 100) / window).toInt()
}

/** The agent pill's count (Q-UI-12 as far as Agents().List marks it, until AN-14). */
internal fun botAgentCount(rows: List<BotMemberAgentRow>): BotAgentCount {
    val active = rows.filter { !it.retired && it.state.isNotEmpty() && it.state != AGENT_OFFLINE }
    return BotAgentCount(active = active.size, waiting = active.any { it.state == AGENT_WAITING })
}

/** One agent of Agents().List, as far as the pill reads it. */
internal data class BotMemberAgentRow(
    val retired: Boolean,
    // working, waiting, idle, blocked or offline (the core's AgentState)
    val state: String,
)

private const val AGENT_OFFLINE = "offline"
private const val AGENT_WAITING = "waiting"

/** A tool call's one line (the terminal renderer's summary keys, in order). */
internal fun botToolSummary(args: Map<String, String>, maxCharCount: Int): String {
    val value = TOOL_SUMMARY_KEYS.firstNotNullOfOrNull { key -> args[key]?.takeIf { it.isNotBlank() } }.orEmpty()
    val line = value.replace('\n', ' ').replace('\r', ' ').trim()
    return if (line.length <= maxCharCount) line else line.take((maxCharCount - 1).coerceAtLeast(0)) + "…"
}

private val TOOL_SUMMARY_KEYS = listOf("path", "pattern", "command", "url", "query", "objective", "agent", "name")

/** A tool's output as its card holds it: its last lines, and how many came before. */
internal data class BotOutput(val lines: List<String>, val omitted: Int)

internal fun botOutputTail(text: String, maxLineCount: Int): BotOutput {
    val lines = text.trimEnd('\n').split('\n').takeUnless { text.isBlank() }.orEmpty()
    if (lines.size <= maxLineCount) {
        return BotOutput(lines, 0)
    }
    return BotOutput(lines.takeLast(maxLineCount), lines.size - maxLineCount)
}

/** One line of an edit's diff. */
internal data class BotDiffLine(val kind: BotDiffKind, val text: String)

internal enum class BotDiffKind { ADDED, REMOVED, OTHER }

/** An edit's diff: its first lines, and the lines it added and removed in all. */
internal data class BotDiff(val lines: List<BotDiffLine>, val added: Int, val removed: Int, val omitted: Int)

/** The core's edit diff ("-<line> <text>" and "+<line> <text>" lines, harnessEditDiff). */
internal fun botDiff(diff: String, maxLineCount: Int): BotDiff {
    if (diff.isEmpty()) {
        return BotDiff(listOf(), 0, 0, 0)
    }
    val all = diff.split('\n').map { line ->
        when {
            line.startsWith("+") -> BotDiffLine(BotDiffKind.ADDED, line)
            line.startsWith("-") -> BotDiffLine(BotDiffKind.REMOVED, line)
            else -> BotDiffLine(BotDiffKind.OTHER, line)
        }
    }
    return BotDiff(
        lines = all.take(maxLineCount),
        added = all.count { it.kind == BotDiffKind.ADDED },
        removed = all.count { it.kind == BotDiffKind.REMOVED },
        omitted = (all.size - maxLineCount).coerceAtLeast(0),
    )
}

/**
 * An event's text as it may show: no control characters but line breaks and
 * tabs, and no direction overrides that could make one line read as another.
 */
internal fun botSanitize(text: String): String {
    if (text.none { it.isISOControl() || it in DIRECTION_MARKS }) {
        return text
    }
    return buildString(text.length) {
        for (c in text) {
            when {
                c == '\n' || c == '\t' -> append(c)
                c == '\r' -> Unit
                c.isISOControl() || c in DIRECTION_MARKS -> Unit
                else -> append(c)
            }
        }
    }
}

// the bidirectional embeddings, overrides, isolates and marks
private val DIRECTION_MARKS = setOf(
    '؜', '‎', '‏',
    '‪', '‫', '‬', '‭', '‮',
    '⁦', '⁧', '⁨', '⁩',
)

/** Keeps the end of a text past maxCharCount: the part still being written. */
internal fun botKeepEnd(text: String, maxCharCount: Int): String =
    if (text.length <= maxCharCount) text else text.takeLast(maxCharCount)
