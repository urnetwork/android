package com.bringyour.network.ui.bot.sessions

/** A returned name is never interpreted as a command or an arbitrary desktop path. */
internal fun botSessionFileName(path: String, hasAgent: Boolean): Boolean {
    if (path.isBlank() || path != path.trim() || '\\' in path ||
        path.any { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
    ) return false
    val remote = path.startsWith("ur://")
    if (!remote && (!hasAgent || ':' in path)) return false
    val parts = path.removePrefix("ur://").split('/')
    return (!remote || parts.size >= 3) && parts.none { it.isEmpty() || it == "." || it == ".." }
}
