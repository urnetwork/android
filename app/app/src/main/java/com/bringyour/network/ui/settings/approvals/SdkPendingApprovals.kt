package com.bringyour.network.ui.settings.approvals

import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarPendingApprovalsReview

internal class SdkPendingApprovals(
    private val sidecar: Sidecar,
    private val api: Api,
    private val networkId: String,
    private val enrollment: SidecarMemberEnrollment,
    private val owning: () -> Boolean,
) : PendingApprovalsSource {
    @Volatile private var retired = false
    fun close() { retired = true }
    private var previous: SidecarPendingApprovalsReview? = null
    private val member get() = enrollment.expectedMemberId
    override fun current(): Boolean {
        if (!retired && owning() && enrollment.observationCurrent &&
            runCatching { !api.hasAccountSignInNotice() }.getOrDefault(false) && !retired) return true
        close()
        return false
    }

    fun observeSignOut(onSignOut: () -> Unit) = checkNotNull(api.addAccountSignInRequiredListener {
        close()
        onSignOut()
    })

    private fun verify(): Boolean {
        if (current() && enrollment.verifiedForRead() && current()) return true
        close()
        return false
    }

    override fun read(): PendingApprovalSnapshot? {
        if (!verify()) return null
        val review = sidecar.getPendingForMemberWithApi(api, networkId, member) ?: return null
        val wire = review.json()
        val inventory = pendingApprovalInventory(wire)
        // The previous handle also covers the opening native sign-in epoch and authority journal.
        // An identical row from a replacement actor or journal must be opened again.
        val sameReview = previous?.let { runCatching { it.json() }.isSuccess } ?: false
        if (!verify() || review.json() != wire || !current()) return null
        previous = review
        return PendingApprovalSnapshot(inventory, sameReview) {
            current() && runCatching { review.json() == wire }.getOrDefault(false) && current()
        }
    }
}
