package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The SDK's admission safety number is shown as three lines of four five-digit groups (QD-039). */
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

internal data class TeamAdmission(
    val id: String,
    val deviceId: String,
    val memberId: String,
    val safetyNumber: String?,
    val canApprove: Boolean,
    val canRefuse: Boolean,
    // the first device of a person this device invited: the role approving it also signs them in at, "" otherwise
    val joinsAs: String = "",
)

/**
 * Core offers approval only to a consented device of the named member, and for
 * the first device of a person invited to the Team to the device that invited
 * them, which [joinsAs] marks: that member is new, so it is never this
 * sign-in's own.
 */
internal fun verifiedTeamAdmission(
    expected: String,
    kind: String?,
    member: String?,
    joinsAs: String = "",
    offersApproval: () -> Boolean,
): Boolean = kind == "admission" && (member == expected || joinsAs.isNotEmpty()) && offersApproval()

/** The roles an invitation gives (DESIGN 7.5), whose names the card shows before it asks. */
internal enum class TeamInviteRole(val wireName: String) {
    Member("member"),
    BillingAdmin("billing_admin"),
    Auditor("auditor"),
    ;

    companion object {
        /** The role the core named, null for one this app does not know, which nobody may sign from here. */
        fun of(wireName: String): TeamInviteRole? = entries.firstOrNull { it.wireName == wireName }
    }
}

internal enum class AdmissionDecision(val wireName: String) { Approve("approve"), Refuse("deny") }

internal interface TeamAdmissionsController {
    val current: Boolean
    suspend fun pending(): List<TeamAdmission>?
    suspend fun decide(expected: TeamAdmission, decision: AdmissionDecision): Boolean
}

internal data class TeamAdmissionsUi(
    val rows: List<TeamAdmission>? = null,
    val compared: Set<String> = emptySet(),
    val busy: Boolean = false,
    val failed: Boolean = false,
) {
    fun canApprove(row: TeamAdmission) = !busy && row.canApprove && row.safetyNumber != null && row.id in compared
    val canApproveAll: Boolean
        get() {
            val offered = rows.orEmpty().filter { it.canApprove }
            return offered.isNotEmpty() && offered.all(::canApprove)
        }
}

/** The queue, comparisons and accepted actions belong to the current entry and enrollment. */
internal class TeamAdmissionsModel {
    private var controller: TeamAdmissionsController? = null
    private var state by mutableStateOf(TeamAdmissionsUi())

    val ui: TeamAdmissionsUi
        get() {
            val snapshot = state
            return if (controller?.current == false) TeamAdmissionsUi(failed = true) else snapshot
        }

    fun clear() {
        controller = null
        state = TeamAdmissionsUi()
    }

    suspend fun open(source: TeamAdmissionsController?) {
        clear()
        controller = source
        if (source == null || !source.current) {
            state = TeamAdmissionsUi(failed = true)
            return
        }
        state = TeamAdmissionsUi(busy = true)
        val rows = source.pending()
        if (controller === source) state = result(source, rows)
    }

    fun compare(row: TeamAdmission, checked: Boolean) {
        val before = ui
        if (before.busy || before.rows?.contains(row) != true || !row.canApprove || row.safetyNumber == null) return
        state = before.copy(compared = if (checked) before.compared + row.id else before.compared - row.id)
    }

    suspend fun decide(row: TeamAdmission?, decision: AdmissionDecision) {
        val source = controller ?: return
        val before = ui
        val rows = before.rows ?: return
        if (before.busy || !source.current) return
        val targets = if (row == null) {
            if (decision != AdmissionDecision.Approve || !before.canApproveAll) return
            rows.filter { it.canApprove }
        } else {
            if (row !in rows) return
            if (decision == AdmissionDecision.Approve && !before.canApprove(row)) return
            if (decision == AdmissionDecision.Refuse && !row.canRefuse) return
            listOf(row)
        }
        state = before.copy(busy = true, compared = emptySet(), failed = false)
        var failed = false
        for (target in targets) {
            if (controller !== source || !source.current) return
            if (!source.decide(target, decision)) {
                failed = true
                break
            }
        }
        if (controller !== source || !source.current) return
        // Refresh even after a refusal: earlier approvals in a batch can have succeeded.
        val remaining = source.pending()
        if (controller === source) state = result(source, remaining, failed)
    }

    private fun result(source: TeamAdmissionsController, rows: List<TeamAdmission>?, failed: Boolean = false): TeamAdmissionsUi =
        if (rows == null || !source.current || rows.map { it.id }.distinct().size != rows.size) {
            TeamAdmissionsUi(failed = true)
        } else {
            TeamAdmissionsUi(rows = rows, failed = failed)
        }
}
