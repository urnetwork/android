package com.bringyour.network.ui.account.team

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** One captured Team enrollment and the admissions the Core offers this device. */
internal class SdkTeamAdmissions(
    private val sidecar: Sidecar,
    private val expectedMember: String,
    private val stillObserved: () -> Boolean,
    private val verifyOnWorker: () -> Boolean,
    private val format: TeamSafetyNumberSettings = TeamSafetyNumberSettings.default(),
) : TeamAdmissionsController {
    override val current: Boolean get() = stillObserved()

    override suspend fun pending(): List<TeamAdmission>? = withContext(Dispatchers.IO) { read() }

    private fun read(): List<TeamAdmission>? {
        if (!verifyOnWorker()) return null
        return try {
            val pending = sidecar.approvals.pending ?: return null
            val rows = mutableListOf<TeamAdmission>()
            for (index in 0L until pending.len()) {
                val item = pending.get(index) ?: return null
                // An admission alarm concerns an already-admitted device. Approving it signs an OwnerConfirm.
                if (item.kind != "admission") continue
                val member = item.memberId?.idStr ?: continue
                val joinsAs = item.joinsAs.orEmpty()
                val owned = verifiedTeamAdmission(expectedMember, item.kind, member, joinsAs) {
                    val offered = item.decisions
                    offered != null && (0L until offered.len()).any { offered.get(it) == AdmissionDecision.Approve.wireName }
                }
                // A deny-only row cannot establish that this application sign-in owns the admission.
                if (!owned) continue
                val id = item.approvalId?.idStr?.takeIf(::isTeamMemberId) ?: return null
                val device = item.sidecarId?.idStr?.takeIf(::isTeamMemberId) ?: return null
                rows += TeamAdmission(
                    id, device, member, teamSafetyNumber(item.safetyNumber.orEmpty(), format),
                    // a role this app cannot name is one it cannot ask about
                    canApprove = joinsAs.isEmpty() || TeamInviteRole.of(joinsAs) != null, canRefuse = false,
                    joinsAs = joinsAs,
                )
            }
            rows.takeIf { verifyOnWorker() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun decide(expected: TeamAdmission, decision: AdmissionDecision): Boolean = withContext(Dispatchers.IO) {
        // Re-read from the same Core and compare the exact card the person saw before each decision in a batch.
        val fresh = read()?.singleOrNull { it.id == expected.id } ?: return@withContext false
        if (fresh != expected || !verifyOnWorker()) return@withContext false
        // Core checks this member's consent again when signing approve. Its deny branch
        // can dismiss for any member; it needs a member-bound SDK operation before use here.
        if (decision != AdmissionDecision.Approve || !fresh.canApprove || fresh.safetyNumber == null) {
            return@withContext false
        }
        suspendCancellableCoroutine { continuation ->
            try {
                if (!continuation.isActive || !verifyOnWorker()) {
                    if (continuation.isActive) continuation.resume(false)
                    return@suspendCancellableCoroutine
                }
                sidecar.approvals.decide(Sdk.parseId(fresh.id), decision.wireName) { result, error ->
                    if (continuation.isActive) continuation.resume(stillObserved() && sidecarAnswerOf(result, error) is SidecarAnswer.Done)
                }
            } catch (_: Exception) {
                if (continuation.isActive) continuation.resume(false)
            }
        }
    }
}
