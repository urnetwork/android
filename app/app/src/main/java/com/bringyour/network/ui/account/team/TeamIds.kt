package com.bringyour.network.ui.account.team

private val idPattern = Regex("(?:[a-fA-F0-9]{32}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12})")
private val idParts = Regex("(.{8})(.{4})(.{4})(.{4})(.{12})")

/**
 * An id's one text, lower case with dashes, from 32 hex digits or the dashed form in either case; null for anything
 * else and for the zero id. Ids are compared and kept by it, so two spellings of one id are one.
 */
internal fun idTextOf(value: String?): String? =
    value?.takeIf(idPattern::matches)?.replace("-", "")?.lowercase()?.takeIf { id -> id.any { it != '0' } }
        ?.replace(idParts, "$1-$2-$3-$4-$5")

internal data class TeamSafetyNumberSettings(val groups: Int, val groupSize: Int, val groupsPerLine: Int) {
    companion object {
        fun default() = TeamSafetyNumberSettings(groups = 12, groupSize = 5, groupsPerLine = 4)
    }
}

internal fun teamSafetyNumber(digits: String, settings: TeamSafetyNumberSettings): String? {
    if (digits.length != settings.groups * settings.groupSize || digits.any { it !in '0'..'9' }) return null
    return digits.chunked(settings.groupSize).chunked(settings.groupsPerLine)
        .joinToString("\n") { it.joinToString(" ") }
}
