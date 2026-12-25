package com.bringyour.network.ui.bot.files

/** A card is a description, never permission to open or modify the file. */
internal data class BotFileCard(
    val path: String,
    val name: String,
    val location: String,
    val size: Long,
    val modifiedSeconds: Long,
    val writer: String,
    val preview: String,
    val why: String,
    val readOnly: String,
    val drafts: List<String>,
    /** The editor can't take the file, so Share and Export stand on its card. */
    val handOver: Boolean = false,
    /** The person's own editor that has the file now, and the device it is on; both empty for none. */
    val openIn: String = "",
    val openOn: String = "",
)

/** A selection carries the workspace only for a relative path. */
internal data class BotFileSelection(
    val path: String = "",
    val query: String = "",
    val agent: String = "",
    val host: String = "",
    val draft: String = "",
)

/** The SDK returns an opaque session and the text for that exact revision. */
internal data class BotFileRevision(
    val session: String,
    val path: String,
    val version: String,
    val text: String,
    val state: String,
    val readOnly: String,
    val editByteCount: Int,
    val intervalMillis: Long = 0,
    val writer: String = "",
    val changedSeconds: Long = 0,
    val waiter: String = "",
)

/** A conflict always keeps the original edit separate from the proposed merge. */
internal enum class BotFileChoice(val wire: String) {
    Save(""),
    Mine("mine"),
    Theirs("theirs"),
    Copy("copy"),
    Resolve("resolve"),
}

/** Only a hard line break starts a numbered line. The Compose layout
 * reports soft wraps separately, with no entry in this table.
 */
internal fun botFileLines(text: String): IntArray {
    val starts = IntArray(text.count { it == '\n' } + 1)
    var line = 0
    text.forEachIndexed { index, character ->
        if (character == '\n') starts[++line] = index + 1
    }
    return starts
}

/** Only a person can follow a mention. The hint itself cannot select a
 * host, open a file, run a command or bypass the SDK's card checks.
 */
internal fun botFileMentions(text: String, limit: Int): List<String> {
    if (limit <= 0) return emptyList()
    val result = linkedSetOf<String>()
    for (line in text.lineSequence()) {
        val clean = line.trim()
        val tokens = clean.split('`').flatMapIndexed { index, part ->
            when {
                index % 2 == 1 -> listOf(part)
                part == clean && part.none(Char::isWhitespace) -> listOf(part)
                else -> part.split(' ', '\t').map { it.trimStart('(', '[', '"').trimEnd(')', ']', ',', ';', '.', '"') }
                    .filter { token -> '/' in token && !token.startsWith('/') }
            }
        }
        for (token in tokens) {
            val path = token.trim()
            if (path.isBlank() || path.startsWith('/') || path.startsWith('-')) continue
            if (path.any { it.isISOControl() || it in "\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069" }) continue
            val parts = path.removePrefix("ur://").split('/')
            if (parts.any { it.isBlank() || it == "." || it == ".." || it.equals(".git", ignoreCase = true) }) continue
            if (path.startsWith("ur://") && parts.size < 3) continue
            if (!path.startsWith("ur://")) {
                if (':' in path || '\\' in path) continue
                if ('/' !in path && path.substringAfterLast('.', "").isBlank()) continue
                if (path == clean && path.any(Char::isWhitespace)) continue
            }
            result.add(path)
            if (result.size == limit) return result.toList()
        }
    }
    return result.toList()
}
