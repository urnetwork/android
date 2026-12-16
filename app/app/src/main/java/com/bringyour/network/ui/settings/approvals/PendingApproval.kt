package com.bringyour.network.ui.settings.approvals

import com.bringyour.network.ui.account.team.isTeamMemberId

/** Values copied from one native read. Equality includes warnings, the complete render and event order. */
internal data class PendingApproval(
    val id: String?, val kind: String, val device: String?, val member: String?,
    val position: Long, val raisedMillis: Long, val proposal: String?, val number: String?,
    val action: String, val template: Boolean, val uses: Long, val channel: String,
    val text: String, val refusal: String, val offered: List<String>, val calendar: ApprovalCalendar?,
) {
    fun canAdmit(owner: String) = kind == "admission" && id != null && isTeamMemberId(id) &&
        device != null && isTeamMemberId(device) && member == owner && number != null &&
        refusal.isBlank() && "approve" in offered

    val canSelectEvents get() = kind == "request" && action == "calendar_write" && channel == "device" &&
        id != null && isTeamMemberId(id) && device != null && isTeamMemberId(device) &&
        text.isNotBlank() && refusal.isBlank() && "approve" in offered &&
        (if (template) uses >= 2 else uses == 1L) && calendar?.canSelect == true

}

internal data class ApprovalCalendar(
    val label: String, val host: String, val name: String, val account: String, val audience: String,
    val changed: String, val flags: List<String>, val events: List<ApprovalEvent>,
) {
    val canSelect get() = changed.isEmpty() && label.isNotBlank() && host.isNotBlank() && name.isNotBlank() &&
        audience.isNotBlank() && events.isNotEmpty() && events.withIndex().all { (offset, event) ->
            event.index == offset.toLong() && event.on && event.operation in setOf("add", "change", "remove") && event.uid.isNotBlank() &&
                (event.operation == "add" || event.expected.isNotBlank()) && (event.operation != "change" || event.before != null)
        }
}

internal data class ApprovalEvent(
    val index: Long, val on: Boolean, val operation: String, val uid: String, val occurrence: String,
    val expected: String, val fields: ApprovalEventFields, val before: ApprovalEventFields?,
    val mails: List<String>, val source: String, val sender: String, val subject: String,
    val snippet: String, val flags: List<String>,
)

internal data class ApprovalEventFields(
    val title: String, val start: String, val end: String, val zone: String, val allDay: Boolean,
    val recurrence: String, val location: String, val reminders: List<String>, val attendees: List<String>,
    val description: String,
)

internal data class ApprovalReview(
    val item: PendingApproval, val selected: Set<Long> = item.calendar?.events.orEmpty().filter { it.on }.map { it.index }.toSet(),
    val compared: Boolean = false,
) {
    fun canAdmit(owner: String) = compared && item.canAdmit(owner)
}

/** A positive ownership offer is issued only to a consented device of its signed subject member.
 * The subject of an arbitrary item, or an admission's universal dismiss offer, proves nothing. */
internal fun List<PendingApproval>.hasMemberWitness(member: String): Boolean {
    val subjects = filter { it.kind in setOf("admission", "admission_alarm") && "approve" in it.offered &&
        it.id != null && isTeamMemberId(it.id) && it.device != null && isTeamMemberId(it.device) && it.refusal.isEmpty() }
        .map { it.member }.toSet()
    return subjects == setOf(member)
}

internal fun List<PendingApproval>.matches(reviewed: PendingApproval): Boolean =
    reviewed.id != null && singleOrNull { it.id == reviewed.id } == reviewed
