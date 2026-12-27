package com.bringyour.network.ui.settings.lastingapprovals

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStandingApproval
import com.bringyour.sdk.SidecarStandingApprovalsSnapshot
import com.bringyour.sdk.SidecarStandingApprovalsViewController

/** Settings > Lasting approvals (sdk, sidecar_standing_approvals_view_controller.go; owner decision 1277). */
@Immutable
internal data class LastingApprovalsUi(
    val read: PageRead,
    // how many stand, whatever is searched
    val count: Long = 0,
    // under the headings of its groups; so many that it has a search and filters in their place; or neither, the newest first
    val grouped: Boolean = false,
    val large: Boolean = false,
    // an Sdk.SidecarStandingGroup* with how many it has, in the sdk's order
    val groups: List<LastingGroup> = emptyList(),
    val filterId: String = "",
    val query: String = "",
    val matchCount: Long = 0,
    val approvals: List<LastingApproval> = emptyList(),
    val more: Boolean = false,
    // some kinds can't be read now, so the list isn't whole
    val someUnread: Boolean = false,
    val cut: Boolean = false,
    val ended: List<LastingEnded> = emptyList(),
    val moreEnded: Boolean = false,
    val selected: LastingApproval? = null,
    val selectedGone: Boolean = false,
    val review: LastingReview? = null,
    val notice: LastingNotice? = null,
)

@Immutable
internal data class LastingGroup(val id: String, val count: Long)

/** One approval that lasts. Its names are other people's words, an agent's among them. */
@Immutable
internal data class LastingApproval(
    val key: String,
    // another value has another version
    val version: Long = 0,
    // an Sdk.SidecarStandingKind*, or a newer one
    val kindId: String,
    val groupId: String = "",
    val name: String = "",
    val hostName: String = "",
    // the act a template repeats
    val actionId: String = "",
    val deviceName: String = "",
    val targetDeviceName: String = "",
    val agentName: String = "",
    // the agent whose spending limit it is, and the limit's Sdk.SidecarStandingPeriod*
    val forAgentName: String = "",
    val periodId: String = "",
    // an Sdk.SidecarStandingEgress*, "" for every other kind
    val egressModeId: String = "",
    val tainted: Boolean = false,
    val approvedOnName: String = "",
    // 0 where nobody asked for it: the person set it up
    val approvedAtMillis: Long = 0,
    val ownKey: Boolean = false,
    // 0 for one that lasts until it is taken back
    val expiresAtMillis: Long = 0,
    val useCount: Long = 0,
    val useLeftCount: Long = 0,
    val cloudComputers: Boolean = false,
    val canTakeBack: Boolean = false,
    // an Sdk.SidecarStandingBlocked*, "" while Take back is offered or runs
    val blockedId: String = "",
    val endsOnName: String = "",
    val takingBack: Boolean = false,
    // what came of the last Take back that left it standing, an Sdk.SidecarStandingOutcome*
    val outcomeId: String = "",
)

@Immutable
internal data class LastingEnded(val key: String, val approval: LastingApproval, val endedOnName: String, val endedAtMillis: Long)

/** The question before one is taken back. Its [revision] is what the answer names. */
@Immutable
internal data class LastingReview(val revision: String, val approval: LastingApproval)

@Immutable
internal data class LastingNotice(val outcomeId: String, val approval: LastingApproval?)

internal fun lastingApprovalsController(controller: SidecarStandingApprovalsViewController) =
    object : KitController<SidecarStandingApprovalsSnapshot, LastingApprovalsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStandingApprovalsSnapshot? = controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarStandingApprovalsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStandingApprovalsSnapshot, previous: LastingApprovalsUi?): LastingApprovalsUi {
            val held = previous?.approvals.orEmpty().associateBy { it.key }
            fun row(approval: SidecarStandingApproval) = held[approval.key]?.takeIf { it.version == approval.version } ?: lastingApproval(approval)
            return LastingApprovalsUi(
                read = snapshot.read.toPage(),
                count = snapshot.approvalCount,
                grouped = snapshot.sizeId == Sdk.SidecarSizeMedium,
                large = snapshot.sizeId == Sdk.SidecarSizeLarge,
                groups = sdkValues(snapshot.groups.len(), snapshot.groups::get) { LastingGroup(it.groupId, it.count) },
                filterId = snapshot.filterId,
                query = snapshot.query,
                matchCount = snapshot.matchCount,
                approvals = sdkValues(snapshot.approvals.len(), snapshot.approvals::get, ::row),
                more = snapshot.moreApprovals,
                someUnread = 0 < snapshot.unreadKindIds.len(),
                cut = snapshot.isCut,
                ended = sdkValues(snapshot.ended.len(), snapshot.ended::get) {
                    LastingEnded(it.key, lastingApproval(it.approval), it.endedOnName, it.endedAtMillis)
                },
                moreEnded = snapshot.moreEnded,
                selected = snapshot.selected?.let(::row),
                selectedGone = snapshot.selectedGone,
                review = snapshot.review?.let { LastingReview(it.revision, lastingApproval(it.approval)) },
                notice = snapshot.notice?.let { LastingNotice(it.outcomeId, it.approval?.let(::lastingApproval)) },
            )
        }
    }

internal fun lastingApproval(approval: SidecarStandingApproval) = LastingApproval(
    key = approval.key,
    version = approval.version,
    kindId = approval.kindId,
    groupId = approval.groupId,
    name = approval.name,
    hostName = approval.hostName,
    actionId = approval.actionId,
    deviceName = approval.deviceName,
    targetDeviceName = approval.targetDeviceName,
    agentName = approval.agentName,
    forAgentName = approval.forAgentName,
    periodId = approval.periodId,
    egressModeId = approval.egressModeId,
    tainted = approval.tainted,
    approvedOnName = approval.approvedOnDeviceName,
    approvedAtMillis = approval.approvedAtMillis,
    ownKey = approval.approvedWithOwnKey,
    expiresAtMillis = approval.expiresAtMillis,
    useCount = approval.useCount,
    useLeftCount = approval.useLeftCount,
    cloudComputers = approval.cloudComputers,
    canTakeBack = approval.canTakeBack,
    blockedId = approval.blockedId,
    endsOnName = approval.endsOnDeviceName,
    takingBack = approval.isTakingBack,
    outcomeId = approval.outcomeId,
)
