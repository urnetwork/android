package com.bringyour.network.ui.account.netshares

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarNetworkShare
import com.bringyour.sdk.SidecarNetworkShareDraft
import com.bringyour.sdk.SidecarNetworkShareInvite
import com.bringyour.sdk.SidecarNetworkShareList
import com.bringyour.sdk.SidecarNetworkShareLook
import com.bringyour.sdk.SidecarNetworkShareReview
import com.bringyour.sdk.SidecarNetworkShareTarget
import com.bringyour.sdk.SidecarNetworkShareTargetList
import com.bringyour.sdk.SidecarNetworkSharesListener
import com.bringyour.sdk.SidecarNetworkSharesSnapshot
import com.bringyour.sdk.SidecarNetworkSharesViewController
import com.bringyour.sdk.StringList
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController

/** What this network lets another one use, and what others let this one use (sdk, sidecar_network_shares.go). Names of networks and targets are other people's words. */
@Immutable
internal data class NetworkSharesUi(
    val read: PageRead,
    val mayShare: Boolean = false,
    // why not, an Sdk.SidecarNetworkSharesBlocked*
    val blockedId: String = "",
    val given: List<NetworkShareUi> = emptyList(),
    val taken: List<NetworkShareUi> = emptyList(),
    val isCut: Boolean = false,
    val selected: NetworkShareUi? = null,
    val selectedGone: Boolean = false,
    // at most one of these four
    val draft: NetworkShareDraftUi? = null,
    val invite: NetworkShareInviteUi? = null,
    val look: NetworkShareLookUi? = null,
    val review: NetworkShareReviewUi? = null,
    // an act waits for an approval, and the share that it is about
    val waiting: Boolean = false,
    val waitingKey: String = "",
    // an Sdk.SidecarNetworkShareOutcome*, "" for none, and the share that it is about, "" for a new one's or a code's
    val outcomeId: String = "",
    val outcomeKey: String = "",
) {
    /** Whether the open share's page tells what is about [key]. One that is gone has no key here, so that is for one that the lists have no more. */
    fun isOpen(key: String): Boolean =
        if (selected != null) key == selected.key else selectedGone && key.isNotEmpty() && (given + taken).none { it.key == key }
}

/** One share. [stateId], [reasonId] and [actIds] are Sdk.SidecarNetworkShare* values. */
@Immutable
internal data class NetworkShareUi(
    val key: String,
    val given: Boolean,
    val stateId: String,
    val reasonId: String = "",
    // "" while nobody took the invite
    val networkName: String = "",
    val networkId: String = "",
    val targets: List<NetworkShareTargetUi> = emptyList(),
    // 0 while it isn't on
    val endsAtMillis: Long = 0,
    val inviteEndsAtMillis: Long = 0,
    val checkNumber: String = "",
    val keyDeviceName: String = "",
    // 0 while that is far off
    val dueAtMillis: Long = 0,
    // that holds this network's storage, for a share that ended while it was offline; "" where its name isn't known
    val storageDeviceName: String = "",
    val actIds: List<String> = emptyList(),
    val isActing: Boolean = false,
)

/** A device, a service or a subnet. */
@Immutable
internal data class NetworkShareTargetUi(
    val key: String,
    val name: String,
    val deviceName: String = "",
    // an Sdk.SidecarNetworkShareKind*
    val kindId: String = "",
    val address: String = "",
    val protocol: String = "",
    val ports: String = "",
    // where this network's devices reach what another one shares
    val hereAddress: String = "",
    val isGone: Boolean = false,
    val isOn: Boolean = false,
)

@Immutable
internal data class NetworkShareDraftUi(
    val revision: Long,
    val candidates: List<NetworkShareTargetUi> = emptyList(),
    val large: Boolean = false,
    val query: String = "",
    val pickedCount: Long = 0,
    val canMake: Boolean = false,
    val isMaking: Boolean = false,
    val isReading: Boolean = false,
)

/** An invite just made. Its code opens a part of this network to who enters it, so it stands in no log. */
@Immutable
internal data class NetworkShareInviteUi(val code: String, val endsAtMillis: Long, val targets: List<NetworkShareTargetUi> = emptyList()) {
    override fun toString(): String = "NetworkShareInviteUi"
}

@Immutable
internal data class NetworkShareLookUi(
    val revision: Long,
    // an Sdk.SidecarNetworkShareLook*
    val stateId: String,
    val networkName: String = "",
    val networkId: String = "",
    val targets: List<NetworkShareTargetUi> = emptyList(),
    val endsAtMillis: Long = 0,
    val isAccepting: Boolean = false,
)

@Immutable
internal data class NetworkShareReviewUi(
    val revision: Long,
    // an Sdk.SidecarNetworkShareAct*
    val actId: String,
    val share: NetworkShareUi,
    // Sdk.SidecarNetworkShareLifetime*, for turning on alone
    val lifetimeIds: List<String> = emptyList(),
    val lifetimeId: String = "",
    // what URnetwork's servers learn by it, an Sdk.SidecarNetworkShareServersLearn*, "" for nothing new
    val serversLearnId: String = "",
    val isReading: Boolean = false,
)

internal class NetworkSharesController(private val controller: SidecarNetworkSharesViewController) : KitController<SidecarNetworkSharesSnapshot, NetworkSharesUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarNetworkSharesListener { changed() })
    override fun snapshotSince(version: Long): SidecarNetworkSharesSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarNetworkSharesSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarNetworkSharesSnapshot, previous: NetworkSharesUi?): NetworkSharesUi = networkSharesUi(snapshot)
    override fun close() = controller.close()
}

private fun networkSharesUi(snapshot: SidecarNetworkSharesSnapshot) = NetworkSharesUi(
    read = snapshot.read.toPage(),
    mayShare = snapshot.mayShare,
    blockedId = snapshot.blockedId,
    given = shares(snapshot.given),
    taken = shares(snapshot.taken),
    isCut = snapshot.isCut,
    selected = snapshot.selected?.let(::share),
    selectedGone = snapshot.selectedGone,
    draft = snapshot.draft?.let(::draft),
    invite = snapshot.invite?.let(::invite),
    look = snapshot.look?.let(::look),
    review = snapshot.review?.let(::review),
    waiting = snapshot.waiting != null,
    waitingKey = snapshot.waiting?.key.orEmpty(),
    outcomeId = snapshot.notice?.outcomeId.orEmpty(),
    outcomeKey = snapshot.notice?.share?.key.orEmpty(),
)

private fun shares(rows: SidecarNetworkShareList?): List<NetworkShareUi> = rows?.let { sdkValues(it.len(), it::get, ::share) }.orEmpty()

private fun targets(rows: SidecarNetworkShareTargetList?): List<NetworkShareTargetUi> = rows?.let { sdkValues(it.len(), it::get, ::target) }.orEmpty()

private fun ids(rows: StringList?): List<String> = rows?.let { sdkValues(it.len(), it::get) { id -> id } }.orEmpty()

private fun share(share: SidecarNetworkShare) = NetworkShareUi(
    key = share.key,
    given = share.sideId == Sdk.SidecarNetworkShareSideGiven,
    stateId = share.stateId,
    reasonId = share.reasonId,
    networkName = share.networkName,
    networkId = share.networkId,
    targets = targets(share.targets),
    endsAtMillis = share.endsAtMillis,
    inviteEndsAtMillis = share.inviteEndsAtMillis,
    checkNumber = share.checkNumber,
    keyDeviceName = share.keyDeviceName,
    dueAtMillis = share.dueAtMillis,
    storageDeviceName = share.storageDeviceName,
    actIds = ids(share.actIds),
    isActing = share.isActing,
)

private fun target(target: SidecarNetworkShareTarget) = NetworkShareTargetUi(
    key = target.key,
    name = target.name,
    deviceName = target.deviceName,
    kindId = target.kindId,
    address = target.address,
    protocol = target.protocol,
    ports = target.ports,
    hereAddress = target.hereAddress,
    isGone = target.isGone,
    isOn = target.isOn,
)

private fun draft(draft: SidecarNetworkShareDraft) = NetworkShareDraftUi(
    revision = draft.revision,
    candidates = targets(draft.candidates),
    large = draft.sizeId == Sdk.SidecarSizeLarge,
    query = draft.query,
    pickedCount = draft.pickedCount,
    canMake = draft.canMake,
    isMaking = draft.isMaking,
    isReading = draft.isReading,
)

private fun invite(invite: SidecarNetworkShareInvite) = NetworkShareInviteUi(invite.code, invite.endsAtMillis, targets(invite.targets))

private fun look(look: SidecarNetworkShareLook) = NetworkShareLookUi(
    revision = look.revision,
    stateId = look.stateId,
    networkName = look.networkName,
    networkId = look.networkId,
    targets = targets(look.targets),
    endsAtMillis = look.endsAtMillis,
    isAccepting = look.isAccepting,
)

private fun review(review: SidecarNetworkShareReview) = NetworkShareReviewUi(
    revision = review.revision,
    actId = review.actId,
    share = share(review.share),
    lifetimeIds = ids(review.lifetimes),
    lifetimeId = review.lifetimeId,
    serversLearnId = review.serversLearnId,
    isReading = review.isReading,
)
