package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.SESSION_SHORT_ID_LENGTH
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.approvals.presenceText
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamSnapshot
import com.bringyour.sdk.SidecarTeamViewController

/** The Team page (TM1) and Account's card (A3), as the sdk's Team controller has them (sidecar_team_view_controller.go). */
@Immutable
internal data class TeamUi(
    val read: PageRead,
    // Sdk.SidecarTeamAccount*
    val accountId: String,
    val networkName: String,
    val roleId: String,
    val tierId: String,
    val seats: TeamSeats?,
    val attention: List<TeamWaits>,
    val sections: List<TeamSection>,
    // what the row Sdk.SidecarTeamRowCharges shows
    val charges: TeamChargesUi?,
    // what the row Sdk.SidecarTeamRowOwnKeys shows
    val ownKeys: TeamOwnKeysUi? = null,
    val showAdd: Boolean,
    val addReasonId: String,
    val showJoin: Boolean,
    val showServices: Boolean,
    // the row that leaves the Team, and why it can't be done now, "" where it can (TeamLeaveSheet)
    val showLeave: Boolean = false,
    val leaveReasonId: String = "",
    val showDelete: Boolean,
    val deleteReasonId: String,
    val deletion: TeamDeletionUi?,
    val networksRead: PageRead?,
    val networks: List<TeamNetwork>,
    val networksMore: Boolean,
    val networksClosed: List<TeamClosedNetwork>,
    val switch: TeamSwitchUi?,
    // how the Team's admins stand, an Sdk.SidecarTeamAdmins*; "" where the Team can lose one
    val adminsStandingId: String = "",
)

@Immutable
internal data class TeamSeats(val paid: Long, val used: Long)

/** What waits for the person: Sdk.SidecarTeamAttention*, and how many of it. */
@Immutable
internal data class TeamWaits(val id: String, val count: Long)

@Immutable
internal data class TeamSection(val id: String, val rows: List<TeamEntry>)

/** One place to go on the Team page: Sdk.SidecarTeamRow*. */
@Immutable
internal data class TeamEntry(val id: String, val count: Long?, val countOver: Boolean, val enabled: Boolean, val reasonId: String)

/** Whether the Team pays for its members' data on other networks' sites, and why the person can't change that, "" where they can. */
@Immutable
internal data class TeamChargesUi(val allowed: Boolean, val reasonId: String, val change: TeamChargesChange?)

@Immutable
internal data class TeamChargesChange(val id: Long, val stateId: String, val error: TeamRefusal?)

/** Whether the Team's rules let members use provider keys of their own, [some] for the keys of some providers alone. */
@Immutable
internal data class TeamOwnKeysUi(val allowed: Boolean, val some: Boolean, val reasonId: String, val change: TeamChargesChange?)

@Immutable
internal data class TeamNetwork(val id: String, val name: String, val roleId: String, val tierId: String, val current: Boolean)

/** A Team of the person's that they can't go to now: [reasonId] is Sdk.SidecarTeamClosed*. An Owner may repair its sign-in. */
@Immutable
internal data class TeamClosedNetwork(val id: String, val name: String, val reasonId: String, val canRepair: Boolean)

/** The sign-in for another network is a secret: it is in no toString. */
@Immutable
internal class TeamSwitchUi(val networkId: String, val stateId: String, val byJwt: String, val error: TeamRefusal?, val canRepair: Boolean = false)

@Immutable
internal data class TeamDeletionUi(
    val id: Long,
    val stateId: String,
    val networkId: String,
    val networkName: String,
    val canConfirm: Boolean,
    val error: TeamRefusal?,
)

/** Why the server or the core refused: its id, and its own words where it gave some. */
@Immutable
internal data class TeamRefusal(
    val id: String,
    val message: String,
    // why the phone's own unlock didn't confirm it, an Sdk.SidecarPresenceKey*, for SidecarTeamErrorPresence
    val presenceId: String = "",
)

internal fun teamRefusal(id: String, message: String, presenceId: String = ""): TeamRefusal? =
    if (id.isEmpty()) null else TeamRefusal(id, message, presenceId)

internal fun teamController(controller: SidecarTeamViewController) = object : KitController<SidecarTeamSnapshot, TeamUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarTeamSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamSnapshot, previous: TeamUi?) = TeamUi(
        read = snapshot.read.toPage(),
        accountId = snapshot.accountId,
        networkName = snapshot.networkName,
        roleId = snapshot.roleId,
        adminsStandingId = snapshot.adminsStandingId,
        tierId = snapshot.tierId,
        seats = if (snapshot.seatsKnown) TeamSeats(snapshot.seatsPaid, snapshot.seatsUsed) else null,
        attention = sdkValues(snapshot.attention.len(), snapshot.attention::get) { TeamWaits(it.id, it.count) },
        sections = sdkValues(snapshot.sections.len(), snapshot.sections::get) { section ->
            TeamSection(
                section.id,
                sdkValues(section.rows.len(), section.rows::get) { row ->
                    TeamEntry(row.id, if (row.hasCount) row.count else null, row.countOver, row.enabled, row.reasonId)
                },
            )
        },
        charges = snapshot.charges?.let { charges ->
            TeamChargesUi(
                allowed = charges.allowed,
                reasonId = charges.reasonId,
                change = charges.change?.let { TeamChargesChange(it.id, it.stateId, teamRefusal(it.errorId, it.errorMessage)) },
            )
        },
        ownKeys = snapshot.ownKeys?.let { keys ->
            TeamOwnKeysUi(
                allowed = keys.allowed,
                some = keys.some,
                reasonId = keys.reasonId,
                change = keys.change?.let { TeamChargesChange(it.id, it.stateId, teamRefusal(it.errorId, "")) },
            )
        },
        showAdd = snapshot.showAdd,
        addReasonId = snapshot.addReasonId,
        showJoin = snapshot.showJoin,
        showServices = snapshot.showServices,
        showLeave = snapshot.showLeave,
        leaveReasonId = snapshot.leaveReasonId,
        showDelete = snapshot.showDelete,
        deleteReasonId = snapshot.deleteReasonId,
        deletion = snapshot.deletion?.let {
            TeamDeletionUi(it.id, it.stateId, it.networkId, it.networkName, it.canConfirm, teamRefusal(it.errorId, it.errorMessage))
        },
        networksRead = snapshot.networksRead?.toPage(),
        networks = sdkValues(snapshot.networks.len(), snapshot.networks::get) {
            TeamNetwork(it.networkId, it.name, it.roleId, it.tierId, it.current)
        },
        networksMore = snapshot.networksMore,
        networksClosed = sdkValues(snapshot.networksClosed.len(), snapshot.networksClosed::get) {
            TeamClosedNetwork(it.networkId, it.name, it.reasonId, it.canRepair)
        },
        switch = snapshot.switching?.let {
            TeamSwitchUi(it.networkId, it.stateId, it.byJwt, teamRefusal(it.errorId, it.errorMessage), it.canRepair)
        },
    )
}

/** A role in words; one that no device has verified is said to be unavailable, never guessed. */
@StringRes
internal fun teamRole(id: String): Int = when (id) {
    Sdk.SidecarTeamRoleOwner -> R.string.team_people_role_owner
    Sdk.SidecarTeamRoleAdmin -> R.string.team_people_role_admin
    Sdk.SidecarTeamRoleNetworkAdmin -> R.string.team_people_role_network_admin
    Sdk.SidecarTeamRoleItAdmin -> R.string.team_people_role_it_admin
    Sdk.SidecarTeamRoleBillingAdmin -> R.string.team_people_role_billing_admin
    Sdk.SidecarTeamRoleAuditor -> R.string.team_people_role_auditor
    Sdk.SidecarTeamRoleMember -> R.string.team_people_role_member
    else -> R.string.team_people_role_unavailable
}

/** A person's name: their address, else that there is none. It is never an id, which stands in the second line ([teamPersonId]). */
@Composable
internal fun teamPersonName(email: String): String =
    if (email.isEmpty()) stringResource(R.string.team_person_no_email) else pageAddress(email)

/** The start of the id of a person without an address, which tells two of them apart; null for one with an address. */
@Composable
internal fun teamPersonId(email: String, id: String): String? = if (email.isEmpty()) teamShortId(id) else null

/** An id as a line of facts has room for it; null for none. */
@Composable
internal fun teamShortId(id: String): String? =
    if (id.isEmpty()) null else stringResource(R.string.sessions_id, id.take(SESSION_SHORT_ID_LENGTH))

/** A plan's name; null for one that is not known. */
@Composable
internal fun teamTier(id: String): String? = when (id) {
    "free" -> stringResource(R.string.free)
    "pro" -> stringResource(R.string.supporter)
    "team" -> stringResource(R.string.account_team)
    else -> null
}

/** What stands in the way of the button under it, or what went wrong with it, at the foot of a page. */
@Composable
internal fun TeamFootNote(text: String?) {
    if (text != null) KitNote(text, Modifier.padding(bottom = KitSpace.s))
}

/** The same among a sheet's own words, apart from what stands over it. */
@Composable
internal fun TeamFormNote(text: String?) {
    if (text != null) KitNote(text, Modifier.padding(top = KitSpace.s))
}

/** Why a thing on a Team page can't be done now, in a row's supporting line; null where nothing is in the way. */
@Composable
internal fun teamReason(id: String): String? = when (id) {
    "" -> null
    Sdk.SidecarTeamNotRole -> stringResource(R.string.team_reason_role)
    Sdk.SidecarTeamNotUnsigned -> stringResource(R.string.team_reason_unsigned)
    Sdk.SidecarTeamNotOffline -> stringResource(R.string.bot_agent_status_offline)
    Sdk.SidecarViewNotBuilt -> stringResource(R.string.coming_soon)
    Sdk.SidecarViewUpdateRequired -> stringResource(R.string.sidecar_update_required)
    else -> stringResource(R.string.sidecar_state_unavailable)
}

/** What the app says itself of a refusal of the Team's sign-in, whatever the server's words; null for any other. */
@StringRes
internal fun teamSignInRefusal(id: String): Int? = when (id) {
    Sdk.SidecarTeamErrorOwnSignInFirst -> R.string.team_provider_error_own_sign_in
    Sdk.SidecarTeamErrorProviderGone, Sdk.SidecarTeamErrorNoProvider -> R.string.team_provider_error_gone
    Sdk.SidecarTeamErrorOwnProvider -> R.string.team_sso_open
    Sdk.SidecarTeamErrorKeyGone -> R.string.team_key_error_gone
    Sdk.SidecarTeamErrorKeyWaits -> R.string.team_key_error_waits
    else -> null
}

/** What a refusal says: the app's own words of a Team's sign-in, else the server's where it gave some, else the app's. */
@Composable
internal fun teamRefusalText(refusal: TeamRefusal): String = teamSignInRefusal(refusal.id)?.let { stringResource(it) } ?: refusal.message.ifEmpty {
    stringResource(
        when (refusal.id) {
            Sdk.SidecarTeamErrorPresence -> presenceText(refusal.presenceId) ?: R.string.settings_approvals_presence
            Sdk.SidecarTeamErrorUnknown -> R.string.product_updates_email_outcome_unknown
            Sdk.SidecarTeamErrorChanged -> R.string.team_error_changed
            Sdk.SidecarTeamErrorSignedOut -> R.string.sidecar_state_not_signed_in
            Sdk.SidecarViewUpdateRequired -> R.string.sidecar_update_required
            else -> R.string.storage_act_refused
        },
    )
}
