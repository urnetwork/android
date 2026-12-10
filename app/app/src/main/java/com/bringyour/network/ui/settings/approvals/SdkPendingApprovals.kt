package com.bringyour.network.ui.settings.approvals

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.ui.account.team.TeamSafetyNumberSettings
import com.bringyour.network.ui.account.team.teamSafetyNumber
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarApprovalItem
import com.bringyour.sdk.SidecarCalendarApprovalCard
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal interface PendingApprovalsSource {
    val member: String
    fun current(): Boolean
    fun read(): List<PendingApproval>?
    fun listen(changed: () -> Unit): () -> Unit
    suspend fun admit(review: ApprovalReview, active: () -> Boolean): SidecarAnswer?
}

internal class SdkPendingApprovals(
    private val sidecar: Sidecar,
    private val enrollment: SidecarMemberEnrollment,
    private val owning: () -> Boolean,
) : PendingApprovalsSource {
    @Volatile private var retired = false
    fun close() { retired = true }
    override val member get() = enrollment.expectedMemberId
    override fun current() = !retired && owning() && enrollment.observationCurrent && !retired

    private fun verify(): Boolean {
        if (current() && enrollment.verifiedForRead() && current()) return true
        close()
        return false
    }

    override fun read(): List<PendingApproval>? {
        if (!verify()) return null
        val pending = sidecar.approvals.pending ?: return null
        val rows = (0L until pending.len()).map { pending.get(it)?.snapshot() ?: return null }
        return rows.takeIf { verify() && (rows.isEmpty() || rows.hasMemberWitness(member)) }
    }

    override fun listen(changed: () -> Unit): () -> Unit {
        check(verify())
        val sub = checkNotNull(sidecar.approvals.addPendingListener { _ -> if (current()) changed() })
        return { sub.close() }
    }

    override suspend fun admit(review: ApprovalReview, active: () -> Boolean): SidecarAnswer? {
        if (!active() || read()?.matches(review.item) != true || !review.canAdmit(member)) return null
        val id = Sdk.parseId(review.item.id ?: return null)
        val result = suspendCancellableCoroutine<SidecarAnswer?> { continuation ->
            val approvals = sidecar.approvals
            if (!verify() || !active() || !continuation.isActive) {
                if (continuation.isActive) continuation.resume(null)
            } else {
                // Only this offer checks the captured subject member again when Core signs.
                approvals.decide(id, "approve") { result, error ->
                    if (continuation.isActive) continuation.resume(sidecarAnswerOf(result, error))
                }
            }
        }
        return result.takeIf { verify() && active() }
    }
}

private fun SidecarApprovalItem.snapshot() = PendingApproval(
    id = approvalId?.idStr, kind = kind.orEmpty(), device = sidecarId?.idStr, member = memberId?.idStr,
    position = position, raisedMillis = raisedMillis, proposal = proposalId?.joinToString("") { "%02x".format(it) },
    number = teamSafetyNumber(safetyNumber.orEmpty(), TeamSafetyNumberSettings.default()),
    action = action.orEmpty(), template = template, uses = uses, channel = channel.orEmpty(), text = text.orEmpty(),
    refusal = refused.orEmpty(), offered = sdkStringListToList(decisions),
    calendar = calendar?.let { batch ->
        ApprovalCalendar(batch.label.orEmpty(), batch.host.orEmpty(), batch.name.orEmpty(), batch.account.orEmpty(),
            batch.audience.orEmpty(), batch.changed.orEmpty(), sdkStringListToList(batch.flags),
            batch.events?.let { rows -> (0L until rows.len()).map { checkNotNull(rows.get(it)).snapshot() } }.orEmpty())
    },
)

private fun SidecarCalendarApprovalCard.snapshot() = ApprovalEvent(
    index, on, operation.orEmpty(), uid.orEmpty(), occurrence.orEmpty(), expected.orEmpty(),
    ApprovalEventFields(title.orEmpty(), start.orEmpty(), end.orEmpty(), zone.orEmpty(), allDay, recurrence.orEmpty(),
        location.orEmpty(), sdkStringListToList(reminders), sdkStringListToList(attendees), description.orEmpty()),
    before?.let { prior -> ApprovalEventFields(prior.title.orEmpty(), prior.start.orEmpty(), prior.end.orEmpty(),
        prior.zone.orEmpty(), prior.allDay, prior.recurrence.orEmpty(), prior.location.orEmpty(),
        sdkStringListToList(prior.reminders), sdkStringListToList(prior.attendees), prior.description.orEmpty()) },
    sdkStringListToList(mails), source.orEmpty(), sourceSender.orEmpty(), sourceSubject.orEmpty(), sourceSnippet.orEmpty(),
    sdkStringListToList(flags),
)
