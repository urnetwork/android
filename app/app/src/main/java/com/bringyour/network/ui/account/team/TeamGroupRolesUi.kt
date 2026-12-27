package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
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
import com.bringyour.sdk.SidecarTeamGroupPerson
import com.bringyour.sdk.SidecarTeamGroupPersonList
import com.bringyour.sdk.SidecarTeamGroupRolesChange
import com.bringyour.sdk.SidecarTeamGroupRolesSnapshot
import com.bringyour.sdk.SidecarTeamGroupRolesViewController
import com.bringyour.sdk.SidecarTeamProviderGroup

/**
 * The groups at the Team's identity provider and the roles that follow them
 * (TM8, sidecar_team_group_roles_view_controller.go). They are no groups of the
 * access policy, which [TeamGroupUi] has. Names and addresses in it are other
 * people's words.
 */
@Immutable
internal data class TeamGroupRolesUi(
    val read: PageRead,
    // a provider or the directory sync is connected
    val connected: Boolean = false,
    // a group is known from people's own sign-ins alone
    val signInsOnly: Boolean = false,
    val query: String = "",
    val showSearch: Boolean = false,
    val groups: KitWindow<TeamProviderGroup> = noProviderGroups,
    // the group whose page is open, and the roles it can stand for
    val group: TeamProviderGroup? = null,
    val roles: List<TeamAccessChoice> = emptyList(),
    val waiting: List<TeamGroupRolePerson> = emptyList(),
    val chosenCount: Long = 0,
    // more people wait than are listed
    val moreWaiting: Boolean = false,
    val leaving: List<TeamGroupRolePerson> = emptyList(),
    // why a group can't be given a role now, "" where it can
    val changeReasonId: String = "",
    val change: TeamGroupRolesChangeUi? = null,
)

internal val noProviderGroups = KitWindow<TeamProviderGroup>(emptyList(), KitNewest.First)

@Immutable
internal data class TeamProviderGroup(
    override val key: String,
    // as the provider calls it
    val name: String,
    val personCount: Long = 0,
    // its people who aren't in the Team
    val outsideCount: Long = 0,
    // the role that follows it, null for none
    val role: TeamAccessChoice? = null,
    // a role follows it, and the provider doesn't tell of it any more
    val gone: Boolean = false,
    // the Owners and Admins haven't signed that the role follows it. Choosing the role again does
    val unsigned: Boolean = false,
) : KitRowValue

/** Somebody whose group and role differ: they wait for the role, or left the group and still have it. */
@Immutable
internal data class TeamGroupRolePerson(
    val key: String,
    val email: String,
    val group: String,
    val role: TeamAccessChoice?,
    val chosen: Boolean = false,
    // an Sdk.SidecarTeamGroup* reason, "" for none
    val reasonId: String = "",
    // whether this person can take the role of somebody who left its group
    val canTake: Boolean = false,
    // somebody who left keeps the role at the latest until then, while its keys move. 0 for no such wait
    val keysUntilMillis: Long = 0,
)

/** What a press on these pages does, while it is asked, sent or done. */
@Immutable
internal data class TeamGroupRolesChangeUi(
    // what an action names
    val id: Long,
    // Sdk.SidecarTeamGroupFollow, …Unfollow, …Give or …Take
    val actId: String,
    // an Sdk.SidecarTeamStep*
    val stateId: String,
    val group: String = "",
    val role: TeamAccessChoice? = null,
    // the role manages the Team
    val manages: Boolean = false,
    // people of the group without the role, and people with the role outside the group
    val lackCount: Long = 0,
    val besideCount: Long = 0,
    // who loses the role as soon as it follows, and whether a sign-in that names no groups takes it too
    val losing: List<TeamGroupRolePerson> = emptyList(),
    val bySignIn: Boolean = false,
    val people: List<TeamGroupRolePerson> = emptyList(),
    val neededCount: Long = 0,
    // it is signed here, and others have to sign it too
    val waits: Boolean = false,
    // done: signed on this device, and whether it arrived isn't known
    val pending: Boolean = false,
    // what to think of twice, as the rules' review has it, and the person's yes to it
    val warnings: List<TeamWarning> = emptyList(),
    val needsUnderstood: Boolean = false,
    val understood: Boolean = false,
    // of a role given or taken: other addresses for devices, null for none
    val addresses: TeamAddressMoves? = null,
    // and what may lose its keys with it, with a yes of its own where the sdk asks for one
    val losses: List<InboxKeysLoss> = emptyList(),
    val asksLoseKeys: Boolean = false,
    val losesKeys: Boolean = false,
    val canSend: Boolean = false,
    val error: TeamRefusal? = null,
    // of a refusal for want of the device's unlock: an Sdk.SidecarPresenceKey*
    val presenceId: String = "",
) {
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending
    val done: Boolean get() = stateId == Sdk.SidecarTeamStepDone

    /** Whether it still can be agreed to, also once more after a refusal. */
    val asks: Boolean get() = !done && (stateId != Sdk.SidecarTeamStepFailed || canSend)

    /** All that the person agrees to, which is asked anew once it is something else. */
    val request: String get() = copy(stateId = "", understood = false, losesKeys = false, canSend = false, error = null, presenceId = "").toString()
}

internal fun teamGroupRolesController(controller: SidecarTeamGroupRolesViewController) =
    object : KitController<SidecarTeamGroupRolesSnapshot, TeamGroupRolesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamGroupRolesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamGroupRolesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamGroupRolesSnapshot, previous: TeamGroupRolesUi?): TeamGroupRolesUi {
            val groups = snapshot.list.rows(previous?.groups?.rows, snapshot.groups::get, ::teamProviderGroup)
            return TeamGroupRolesUi(
                read = snapshot.read.toPage(),
                connected = snapshot.connected,
                signInsOnly = snapshot.signInsOnly,
                query = snapshot.query,
                showSearch = snapshot.list.hasSearch(snapshot.query),
                groups = snapshot.list.toWindow(groups, KitNewest.First, snapshot.version),
                group = snapshot.group?.let(::teamProviderGroup),
                roles = sdkValues(snapshot.roles.len(), snapshot.roles::get, ::teamAccessChoice),
                waiting = teamGroupRolePeople(snapshot.waiting),
                chosenCount = snapshot.chosenCount,
                moreWaiting = snapshot.hasMore,
                leaving = teamGroupRolePeople(snapshot.leaving),
                changeReasonId = snapshot.changeReasonId,
                change = snapshot.change?.let(::teamGroupRolesChange),
            )
        }
    }

private fun teamProviderGroup(group: SidecarTeamProviderGroup) = TeamProviderGroup(
    key = group.key,
    name = group.name,
    personCount = group.personCount,
    outsideCount = group.outsideCount,
    role = group.role?.let(::teamAccessChoice),
    gone = group.gone,
    unsigned = group.unsigned,
)

private fun teamGroupRolePerson(person: SidecarTeamGroupPerson) = TeamGroupRolePerson(
    key = person.key,
    email = person.email,
    group = person.group,
    role = person.role?.let(::teamAccessChoice),
    chosen = person.chosen,
    reasonId = person.reasonId,
    canTake = person.canTake,
    keysUntilMillis = person.keysUntilMillis,
)

internal fun teamGroupRolePeople(people: SidecarTeamGroupPersonList) = sdkValues(people.len(), people::get, ::teamGroupRolePerson)

private fun teamGroupRolesChange(change: SidecarTeamGroupRolesChange) = TeamGroupRolesChangeUi(
    id = change.id,
    actId = change.actId,
    stateId = change.stateId,
    group = change.group,
    role = change.role?.let(::teamAccessChoice),
    manages = change.manages,
    lackCount = change.lackCount,
    besideCount = change.besideCount,
    losing = change.losing?.let(::teamGroupRolePeople).orEmpty(),
    bySignIn = change.bySignIn,
    people = change.people?.let(::teamGroupRolePeople).orEmpty(),
    neededCount = change.neededCount,
    waits = change.waits,
    pending = change.pending,
    warnings = change.warnings?.let(::teamWarnings).orEmpty(),
    needsUnderstood = change.needsUnderstood,
    understood = change.understood,
    addresses = change.addresses?.let(::teamAddressMoves),
    losses = change.inboxKeys.toUi(),
    asksLoseKeys = change.asksLoseKeys,
    losesKeys = change.losesKeys,
    canSend = change.canSend,
    error = teamRefusal(change.errorId, change.errorMessage),
    presenceId = change.presenceId,
)

/** What a person's group and role stand in the way of; null for a reason that is every Team page's. */
@StringRes
internal fun teamGroupsReason(id: String): Int? = when (id) {
    Sdk.SidecarTeamGroupNoDevice -> R.string.team_groups_reason_no_device
    Sdk.SidecarTeamGroupWaits -> R.string.team_groups_reason_waits
    Sdk.SidecarTeamGroupSignatures -> R.string.team_groups_reason_signatures
    Sdk.SidecarTeamGroupOwner -> R.string.team_groups_reason_owner
    Sdk.SidecarTeamGroupOtherRole -> R.string.team_groups_reason_other_role
    else -> null
}

/** The same in words, with the reasons of every Team page; null where nothing is in the way, or it isn't read. */
@Composable
internal fun teamGroupsReasonText(id: String): String? =
    if (id == Sdk.SidecarTeamNotUnread) null else teamGroupsReason(id)?.let { stringResource(it) } ?: teamReason(id)
