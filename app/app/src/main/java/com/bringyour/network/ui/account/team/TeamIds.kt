package com.bringyour.network.ui.account.team

private val teamMemberId = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

internal fun isTeamMemberId(value: String): Boolean =
    value != "00000000-0000-0000-0000-000000000000" && teamMemberId.matches(value)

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
