package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.settings.devices.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamPeopleSnapshot
import com.bringyour.sdk.SidecarTeamPeopleViewController
import com.bringyour.sdk.SidecarTeamPersonRow
import com.bringyour.sdk.SidecarTeamRemoval

/** The Team's people, the person whose page is open and a removal (sidecar_team_people_view_controller.go). */
@Immutable
internal data class TeamPeopleUi(
    val read: PageRead,
    val people: KitWindow<TeamPerson>,
    val showSearch: Boolean,
    val query: String,
    // people the server removed, whose removal this person can sign
    val owedMemberIds: List<String>,
    val person: TeamPersonUi?,
    val removal: TeamRemovalUi?,
    val roleChange: TeamRoleChangeUi? = null,
    // nobody could name a new Owner if this one lost their devices, and this person can change that
    val oneOwner: Boolean = false,
    // how the Team's admins stand, an Sdk.SidecarTeamAdmins*; "" where the Team can lose one
    val adminsStandingId: String = "",
    // the end of a person's access, or its return, until it was seen
    val suspension: TeamSuspensionUi? = null,
)

/** A person's access that ends while they stay in the Team, or comes back. */
@Immutable
internal data class TeamSuspensionUi(
    val memberId: String,
    // it ends, else it comes back
    val suspends: Boolean,
    // Sdk.SidecarTeamStep*: sending, done or failed
    val stateId: String,
    val error: TeamRefusal? = null,
)

@Immutable
internal data class TeamPerson(
    // the member id
    override val key: String,
    // as the person signed in with it, "" for none known
    val email: String,
    val roleId: String,
    // the network's config signs the role; else it is the server's word
    val roleSigned: Boolean,
    // signed in through the identity provider, and waits for an admin
    val pending: Boolean,
    // joined while every seat was taken: they get access once one is free or added
    val waitingForSeat: Boolean = false,
    val me: Boolean,
    // their access was ended and they are still in the Team. Never beside pending
    val suspended: Boolean = false,
    // the identity provider removed them, and the removal goes on by itself once enough admins can sign
    val removalWaits: Boolean = false,
) : KitRowValue

/** The open person; [removeReasonId] is "" where removing them is offered. */
@Immutable
internal data class TeamPersonUi(
    val person: TeamPerson,
    val removeReasonId: String,
    // why their role can't be changed here, "" where it can
    val roleReasonId: String = Sdk.SidecarTeamNotRole,
    // their access was ended and may be given back here
    val canRestore: Boolean = false,
    // their access can be ended here, also without a removal
    val canSuspend: Boolean = false,
)

@Immutable
internal data class TeamRemovalUi(
    val id: Long,
    val memberId: String,
    val email: String,
    // Sdk.SidecarTeamStep*
    val stateId: String,
    val signaturesNeeded: Long,
    val deviceCount: Long,
    val agentCount: Long,
    val projectCount: Long,
    // Sdk.SidecarTeamSignature*
    val signatureId: String,
    val keyStillAdmits: Boolean,
    val error: TeamRefusal?,
    // no Owner has signed yet, with this person's own signature counted, and one has to
    val needsOwner: Boolean = false,
    // it failed since it has to wait: their access can be ended now all the same
    val canSuspend: Boolean = false,
    // whose removals come first
    val unsignedMemberIds: List<String> = emptyList(),
    // what may lose its keys with their devices, and whether the removal waits for a yes of its own to that
    val losses: List<InboxKeysLoss> = emptyList(),
    val asksLoseKeys: Boolean = false,
    val losesKeys: Boolean = false,
    val canConfirm: Boolean = false,
)

internal fun teamPeopleController(controller: SidecarTeamPeopleViewController) =
    object : KitController<SidecarTeamPeopleSnapshot, TeamPeopleUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamPeopleSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamPeopleSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamPeopleSnapshot, previous: TeamPeopleUi?): TeamPeopleUi {
            val rows = snapshot.list.rows(previous?.people?.rows, snapshot.rows::get, ::teamPerson)
            return TeamPeopleUi(
                read = snapshot.read.toPage(),
                people = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                showSearch = snapshot.showSearch,
                query = snapshot.query,
                owedMemberIds = sdkValues(snapshot.owedMemberIds.len(), snapshot.owedMemberIds::get) { it },
                person = snapshot.person?.let { TeamPersonUi(teamPerson(it.row), it.removeReasonId, it.roleReasonId, it.canRestore, it.canSuspend) },
                removal = snapshot.removal?.let(::teamRemoval),
                oneOwner = snapshot.oneOwner,
                adminsStandingId = snapshot.adminsStandingId,
                suspension = snapshot.suspension?.let {
                    TeamSuspensionUi(it.memberId, it.suspends, it.stateId, teamRefusal(it.errorId, it.errorMessage))
                },
                roleChange = snapshot.roleChange?.let {
                    TeamRoleChangeUi(
                        id = it.id,
                        memberId = it.memberId,
                        email = it.email,
                        devices = teamDevices(it.devices),
                        addressId = it.addressId,
                        canConfirm = it.canConfirm,
                        losses = it.inboxKeys.toUi(),
                        asksLoseKeys = it.asksLoseKeys,
                        losesKeys = it.losesKeys,
                        stateId = it.stateId,
                        choices = it.choices.texts(),
                        fromRoleId = it.fromRoleId,
                        toRoleId = it.toRoleId,
                        signaturesNeeded = it.signaturesNeeded,
                        needsOwner = it.needsOwner,
                        neededBefore = it.neededBefore,
                        neededAfter = it.neededAfter,
                        replacesWaiting = it.replacesWaiting,
                        followsGroup = it.followsGroup,
                        endsInvites = it.endsInvites,
                        endsMillis = it.endsMillis,
                        signatureId = it.signatureId,
                        errorId = it.errorId,
                        presenceId = it.presenceId,
                    )
                },
            )
        }
    }

private fun teamPerson(row: SidecarTeamPersonRow) =
    TeamPerson(row.key, row.email, row.roleId, row.roleSigned, row.pending, row.waitingForSeat, row.me, row.suspended, row.removalWaits)

private fun teamRemoval(removal: SidecarTeamRemoval) = TeamRemovalUi(
    id = removal.id,
    memberId = removal.memberId,
    email = removal.email,
    stateId = removal.stateId,
    signaturesNeeded = removal.signaturesNeeded,
    needsOwner = removal.needsOwner,
    deviceCount = removal.deviceCount,
    agentCount = removal.agentCount,
    projectCount = removal.projectCount,
    signatureId = removal.signatureId,
    keyStillAdmits = removal.keyStillAdmits,
    error = teamRefusal(removal.errorId, removal.errorMessage),
    canSuspend = removal.canSuspend,
    unsignedMemberIds = sdkValues(removal.unsignedMemberIds.len(), removal.unsignedMemberIds::get) { it },
    losses = removal.inboxKeys.toUi(),
    asksLoseKeys = removal.asksLoseKeys,
    losesKeys = removal.losesKeys,
    canConfirm = removal.canConfirm,
)
