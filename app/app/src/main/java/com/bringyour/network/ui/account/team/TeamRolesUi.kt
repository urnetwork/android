package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitTier
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitTier
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarListWindow
import com.bringyour.sdk.SidecarTeamAccessHolderRow
import com.bringyour.sdk.SidecarTeamAccessRoleRow
import com.bringyour.sdk.SidecarTeamAccessRuleRow
import com.bringyour.sdk.SidecarTeamRolesSnapshot
import com.bringyour.sdk.SidecarTeamRolesViewController

/**
 * The Team's roles and the one whose page is open (TM5 and TM6,
 * sidecar_team_roles_view_controller.go), as the Team's signed policy has them.
 * Names, notes and selectors in it are other people's words.
 */
@Immutable
internal data class TeamRolesUi(
    val read: PageRead,
    // somebody wrote the policy, else it is the one every Team starts with
    val hasPolicy: Boolean,
    val addresses: TeamAddressesUi?,
    val query: String,
    val showSearch: Boolean,
    val roles: KitWindow<TeamRoleRow>,
    // every row the sdk gave, which the next snapshot's edits count from: [roles] leaves out a kind that this app doesn't know
    val held: List<TeamRoleRow>,
    val role: TeamRoleUi?,
    // who and what holds the open role
    val holderQuery: String,
    val showHolderSearch: Boolean,
    val holders: KitWindow<TeamRoleHolder>,
    // why the person can't make or change the Team's own roles, "" where they can
    val editReasonId: String = Sdk.SidecarViewNotBuilt,
    // the draft of the access rules, which holds the roles too
    val draft: TeamDraftUi = TeamDraftUi(),
    val change: TeamRulesChangeUi? = null,
)

/** The Team's own block of addresses, and what of it no device takes. */
@Immutable
internal data class TeamAddressesUi(val block: String, val services: String, val deviceLimit: Long, val takenCount: Long)

@Immutable
internal data class TeamRoleRow(
    override val key: String,
    // Sdk.SidecarTeamAccessBuiltIn, KIND_OWN, or a group or a tag of the policy, which is never called a role
    val kindId: String,
    // a built-in role's Sdk.SidecarTeamRole*
    val roleId: String = "",
    // a group's or a tag's
    val name: String = "",
    // the identity provider keeps the group
    val directory: Boolean = false,
    val personCount: Long = 0,
    val deviceCount: Long = 0,
    val ruleCount: Long = 0,
    // Sdk.SidecarTeamRangeNone while it has no addresses of its own, RANGE_OWN with the three below
    val rangeId: String = "",
    val range: String = "",
    val rangeSize: Long = 0,
    val rangeTaken: Long = 0,
    // MARK_*: what the person's draft does with it
    val markId: String = "",
    // the Team has roles of its own, so the built-in ones have a heading too
    val headed: Boolean = false,
) : KitRowValue {
    val known: Boolean get() = kindId in KNOWN_KINDS
    val own: Boolean get() = kindId == KIND_OWN

    override val group: String
        get() = when {
            own -> OWN_GROUP
            kindId != Sdk.SidecarTeamAccessBuiltIn -> POLICY_GROUP
            headed -> BUILT_IN_GROUP
            else -> ""
        }
}

/** A role that the Team made itself, and one with addresses of its own (plan/TEAM-ROLE-PAGES.md, section 3). */
internal const val KIND_OWN = "own"
internal const val RANGE_OWN = "range"

private const val OWN_GROUP = "own"
private const val BUILT_IN_GROUP = "built_in"
private const val POLICY_GROUP = "policy"
private val KNOWN_KINDS = setOf(Sdk.SidecarTeamAccessBuiltIn, KIND_OWN, Sdk.SidecarTeamAccessGroup, Sdk.SidecarTeamAccessTag)

/** The rows that this app has a name for, in the controller's order: the Team's own roles, the built-in ones, then the policy's groups and tags. */
internal fun teamRolesShown(held: List<TeamRoleRow>): List<TeamRoleRow> {
    val known = held.filter { it.known }
    return if (known.any { it.own }) known.map { it.copy(headed = true) } else known
}

/** The words over a group of the list. */
@StringRes
internal fun teamRolesHeading(group: String): Int = when (group) {
    OWN_GROUP -> R.string.team_own_roles
    BUILT_IN_GROUP -> R.string.team_roles_built_in
    else -> R.string.team_roles_policy_groups
}

/** The open role; [row] is null once the policy has it no more. */
@Immutable
internal data class TeamRoleUi(
    val key: String,
    val row: TeamRoleRow?,
    // Sdk.SidecarTeamManages*, of a built-in role
    val manages: List<String>,
    // RIGHT_*, of one that the Team made
    val rights: List<String> = emptyList(),
    // whether groups of the identity provider can give it
    val canFollow: Boolean = false,
    // why it can't be taken out: ROLE_HAS_RIGHTS
    val errorId: String = "",
    // who may give a tag, as the policy writes them
    val owners: List<String>,
    // the first of the row's ruleCount
    val rules: List<TeamRuleRow>,
)

/** One access rule, its lists as the policy writes them. */
@Immutable
internal data class TeamRuleRow(
    override val key: String,
    val number: Long,
    val name: String = "",
    val note: String = "",
    val from: List<String> = emptyList(),
    val to: List<String> = emptyList(),
    val allow: List<String> = emptyList(),
    // none for every port
    val ports: List<String> = emptyList(),
    // what stands between the two
    val via: List<String> = emptyList(),
    // it opens nothing by itself: somebody approves a request first
    val request: Boolean = false,
    // who may, how many of them it takes, and for how long at most
    val approvers: List<String> = emptyList(),
    val approverCount: Long = 0,
    val maxDurationMillis: Long = 0,
    // 0 for a rule without an end
    val expiresMillis: Long = 0,
    val expired: Boolean = false,
    // MARK_*: what the person's draft does with it
    val markId: String = "",
    // of a conflict: what the person wanted, MARK_CHANGED or MARK_REMOVED
    val wantedId: String = "",
    val canMoveUp: Boolean = false,
    val canMoveDown: Boolean = false,
) : KitRowValue {
    override val group: String get() = if (request) REQUEST_GROUP else ""
}

private const val REQUEST_GROUP = "request"

/** A person who has a role or is in a group, or a device with a tag. */
@Immutable
internal data class TeamRoleHolder(
    override val key: String,
    val isPerson: Boolean,
    val memberId: String = "",
    // the person's, or of a device's person
    val email: String = "",
    val me: Boolean = false,
    val inTeam: Boolean = true,
    // false for one the policy names, whom the rules don't hold yet
    val inForce: Boolean = true,
    val deviceCount: Long = 0,
    val deviceId: String = "",
    val deviceName: String = "",
    val address: String = "",
    val ephemeral: Boolean = false,
    // Sdk.SidecarTeamAccessDevice*, "" for a device that may be used
    val stateId: String = "",
) : KitRowValue

internal fun teamRolesController(controller: SidecarTeamRolesViewController) =
    object : KitController<SidecarTeamRolesSnapshot, TeamRolesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamRolesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamRolesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamRolesSnapshot, previous: TeamRolesUi?): TeamRolesUi {
            val roles = snapshot.list.rows(previous?.held, snapshot.rows::get, ::teamRoleRow)
            val holders = snapshot.holders.rows(previous?.holders?.rows, snapshot.holderRows::get, ::teamRoleHolder)
            return TeamRolesUi(
                read = snapshot.read.toPage(),
                hasPolicy = snapshot.hasPolicy,
                addresses = snapshot.addresses?.let { TeamAddressesUi(it.block, it.services, it.deviceLimit, it.takenCount) },
                query = snapshot.query,
                showSearch = snapshot.list.hasSearch(snapshot.query),
                roles = snapshot.list.toWindow(teamRolesShown(roles), KitNewest.First, snapshot.version),
                held = roles,
                role = snapshot.role?.let { page ->
                    TeamRoleUi(
                        key = page.key,
                        row = page.row?.let(::teamRoleRow),
                        manages = page.manages.texts(),
                        rights = if (page.row?.kindId == KIND_OWN) page.manages.texts() else emptyList(),
                        canFollow = page.canFollow,
                        owners = page.owners.texts(),
                        rules = sdkValues(page.rules.len(), page.rules::get, ::teamRuleRow),
                    )
                },
                holderQuery = snapshot.holderQuery,
                showHolderSearch = snapshot.holders.hasSearch(snapshot.holderQuery),
                holders = snapshot.holders.toWindow(holders, KitNewest.First, snapshot.version),
                editReasonId = snapshot.editReasonId,
                draft = teamDraft(snapshot.draft),
                change = snapshot.change?.let(::teamRulesChange),
            )
        }
    }

/** A large list has a field to search it, which stays while it is searched. */
internal fun SidecarListWindow.hasSearch(query: String): Boolean =
    query.isNotEmpty() || totalCount < 0 || kitTier(totalCount.toInt()) == KitTier.Large

private fun teamRoleRow(row: SidecarTeamAccessRoleRow) = TeamRoleRow(
    key = row.key,
    kindId = row.kindId,
    roleId = row.roleId,
    name = row.name,
    directory = row.directory,
    personCount = row.personCount,
    deviceCount = row.deviceCount,
    ruleCount = row.ruleCount,
    rangeId = row.rangeId,
    range = row.range,
    rangeSize = row.rangeSize,
    rangeTaken = row.rangeTaken,
    markId = row.markId,
)

internal fun teamRuleRow(row: SidecarTeamAccessRuleRow) = TeamRuleRow(
    key = row.key,
    number = row.number,
    name = row.name,
    note = row.note,
    from = row.from.texts(),
    to = row.to.texts(),
    allow = row.allow.texts(),
    ports = row.ports.texts(),
    via = row.via.texts(),
    approvers = row.approvers.texts(),
    approverCount = row.approverCount,
    maxDurationMillis = row.maxDurationMillis,
    request = row.kindId == Sdk.SidecarTeamAccessRuleRequest,
    expiresMillis = row.expiresMillis,
    expired = row.expired,
    markId = row.markId,
    wantedId = row.wantedId,
    canMoveUp = row.canMoveUp,
    canMoveDown = row.canMoveDown,
)

private fun teamRoleHolder(row: SidecarTeamAccessHolderRow) = TeamRoleHolder(
    key = row.key,
    isPerson = row.isPerson,
    memberId = row.memberId,
    email = row.email,
    me = row.me,
    inTeam = row.inTeam,
    inForce = row.inForce,
    deviceCount = row.deviceCount,
    deviceId = row.deviceId,
    deviceName = row.deviceName,
    address = row.address,
    ephemeral = row.ephemeral,
    stateId = row.stateId,
)

/** What a role manages, named as its place in the Team is; null for one that this app has no name for, which stays out. */
@StringRes
internal fun teamManages(id: String): Int? = when (id) {
    Sdk.SidecarTeamManagesPeople -> R.string.team_people
    Sdk.SidecarTeamManagesDevices -> R.string.devices
    Sdk.SidecarTeamManagesAccessRules -> R.string.team_scope_policy
    Sdk.SidecarTeamManagesAuthKeys -> R.string.team_auth_keys
    Sdk.SidecarTeamManagesSignIn -> R.string.team_identity_provider
    Sdk.SidecarTeamManagesDomains -> R.string.team_custom_domain
    Sdk.SidecarTeamManagesBilling -> R.string.team_billing
    Sdk.SidecarTeamManagesAuditLog -> R.string.team_audit_log
    Sdk.SidecarTeamManagesAuditSending -> R.string.team_webhooks
    Sdk.SidecarTeamManagesDeletion -> R.string.team_delete_action
    else -> null
}
