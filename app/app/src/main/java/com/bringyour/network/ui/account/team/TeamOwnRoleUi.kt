package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.sdk.Sdk

/**
 * A role that the Team made itself, open to be changed (TM5, TM6). Its two
 * halves are saved apart: its name, people, devices and addresses with the
 * person's draft of the access rules, its rights by the Team's Owners and Admins.
 */
@Immutable
internal data class TeamOwnRoleUi(
    val read: PageRead,
    // "" once the policy has it no more
    val key: String = "",
    val name: String = "",
    val forPeople: Boolean = false,
    val forDevices: Boolean = false,
    // how many devices its range has room for, 0 for no range of its own
    val rangeSize: Long = 0,
    val rangeSizes: List<Long> = emptyList(),
    // it is in the draft alone
    val isNew: Boolean = false,
    // "" for a name that the policy takes
    val nameErrorId: String = "",
    // why the last act on the role wasn't done: ROLE_HAS_RIGHTS
    val errorId: String = "",
    // why the person can't change this half, "" where they can
    val editReasonId: String = "",
    val draft: TeamDraftUi = TeamDraftUi(),
    val change: TeamRulesChangeUi? = null,
    val rights: List<TeamRightUi> = emptyList(),
    val holders: List<TeamRightHolder> = emptyList(),
    val rightsChange: TeamRightsChangeUi? = null,
    val turnOn: TeamTurnOnUi? = null,
    // something on the rights' page isn't as it was signed
    val rightsDiffer: Boolean = rights.any { it.on != it.chosen } || holders.any { it.on != it.chosen },
)

/** A right that the role can give. [on] is what was signed, [chosen] what stands on the page. */
@Immutable
internal data class TeamRightUi(
    val id: String,
    val on: Boolean = false,
    val chosen: Boolean = on,
    // RIGHT_*: why this person can't change it, "" where they can
    val reasonId: String = "",
)

/** Somebody who has the role's rights, or who is in the role and could. */
@Immutable
internal data class TeamRightHolder(
    val memberId: String,
    val email: String = "",
    val me: Boolean = false,
    val on: Boolean = false,
    val chosen: Boolean = on,
    // in the role, so its access is theirs already
    val accessOnly: Boolean = false,
    // false for one who left the role, whose signed rights still count
    val inRole: Boolean = true,
    // ADDRESS_UNCONFIRMED where [email] may be another person's
    val addressId: String = "",
    val reasonId: String = "",
) {
    /** Whether their switch can be moved: a reason not to give them the rights doesn't keep the rights with them. */
    val offered: Boolean get() = reasonId.isEmpty() || reasonId in NOT_GIVEN && (on || chosen)
}

// why somebody gets no rights; any other reason is the role's
private val NOT_GIVEN = setOf(Sdk.SidecarTeamErrorAddressUnconfirmed, Sdk.SidecarTeamRightNoDevice)

/** What a person gains and loses by the open change, as right ids. */
@Immutable
internal data class TeamRightsMove(
    val memberId: String,
    val email: String = "",
    val me: Boolean = false,
    // their place in the Team now and their devices' names: an address alone could be somebody else's
    val roleId: String = "",
    val devices: List<String> = emptyList(),
    val addressId: String = "",
    val gains: List<String> = emptyList(),
    val loses: List<String> = emptyList(),
) {
    /** Whether this app has a name for each right in it: nobody signs for what the page can't say. */
    val sayable: Boolean get() = (gains + loses).let { ids -> ids.isNotEmpty() && ids.all { teamRight(it) != null } }

    /** Whether somebody gains by an address that may be another person's. The sdk refuses it, and so does the page. */
    val unconfirmed: Boolean get() = addressId.isNotEmpty() && gains.isNotEmpty()
}

/** The change of a role's rights that is being signed, or what became of it. */
@Immutable
internal data class TeamRightsChangeUi(
    val id: Long,
    // Sdk.SidecarTeamStep*
    val stateId: String,
    // what the role lets its people manage: a role that nobody has changes too
    val before: List<String> = emptyList(),
    val after: List<String> = emptyList(),
    val people: List<TeamRightsMove> = emptyList(),
    val signaturesNeeded: Long = 0,
    // no Owner has signed yet, with this person's own signature counted, and one has to
    val needsOwner: Boolean = false,
    val replacesWaiting: Boolean = false,
    // the group at the provider that the role follows, "" for none and where nobody gets anything
    val followsGroup: String = "",
    val endsMillis: Long = 0,
    // Sdk.SidecarTeamSignature*
    val signatureId: String = "",
    val errorId: String = "",
    val presenceId: String = "",
) {
    val asks: Boolean get() = stateId == Sdk.SidecarTeamStepConfirm || sending
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending

    val sayable: Boolean get() = teamRightsSayable(before, after, people)
    val unconfirmed: Boolean get() = people.any { it.unconfirmed }
}

/** Whether this app has a name for all that a change of a role's rights does, and it does something. */
internal fun teamRightsSayable(before: List<String>, after: List<String>, people: List<TeamRightsMove>): Boolean =
    (before != after || people.isNotEmpty()) && (before + after).all { teamRight(it) != null } && people.all { it.sayable }

/** Own roles being turned on in a Team that was made before them, which can't be taken back. */
@Immutable
internal data class TeamTurnOnUi(
    val id: Long,
    // Sdk.SidecarTeamStep*
    val stateId: String,
    // the devices that pause until they are updated: the first of them, and how many
    val devices: List<TeamSubject> = emptyList(),
    val deviceCount: Long = devices.size.toLong(),
    // the server cut the list: more pause than [deviceCount]
    val moreDevices: Boolean = false,
    val errorId: String = "",
    val presenceId: String = "",
) {
    val asks: Boolean get() = stateId == Sdk.SidecarTeamStepConfirm || sending
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending
}

// ---------------------------------------------------------------------- words

// The ids of plan/TEAM-ROLE-PAGES.md, section 3, that the sdk names from a later binding on.
internal const val RIGHT_READ = "read"
internal const val RIGHT_POLICY = "policy"
internal const val RIGHT_DEVICES = "devices"
internal const val RIGHT_PEOPLE = "people"
internal const val RIGHT_KEYS = "keys"
internal const val RIGHT_BILLING = "billing"

internal const val ROLE_HAS_RIGHTS = "has_rights"

/** What a right lets its holder do; null for one that this app doesn't know, which stays out. */
@StringRes
internal fun teamRight(id: String): Int? = when (id) {
    RIGHT_READ -> R.string.team_right_read
    RIGHT_POLICY -> R.string.team_right_policy
    RIGHT_DEVICES -> R.string.team_right_devices
    RIGHT_PEOPLE -> R.string.team_right_people
    RIGHT_KEYS -> R.string.team_right_keys
    RIGHT_BILLING -> R.string.team_right_billing
    else -> null
}

/** The server's list of the Team has another address for the person, or doesn't have them at all. */
internal const val ADDRESS_UNCONFIRMED = "unconfirmed"

@Composable
internal fun teamAddressWarning(addressId: String): String? =
    if (addressId.isEmpty()) null else stringResource(R.string.team_address_unconfirmed)

/** Rights in a line; null for none. */
@Composable
internal fun teamRightNames(ids: List<String>): String? {
    val names = ids.mapNotNull { teamRight(it) }.map { stringResource(it) }
    return if (names.isEmpty()) null else names.joinToString("; ")
}

/** Why this person can't give or take a right; null where nothing is in the way. */
@Composable
internal fun teamRightReason(id: String): String? = when (id) {
    "" -> null
    // said by the address already
    Sdk.SidecarTeamErrorAddressUnconfirmed -> null
    "not_yours" -> stringResource(R.string.team_right_not_yours)
    "no_admin" -> stringResource(R.string.team_right_no_admin)
    "too_few" -> stringResource(R.string.team_right_too_few)
    "needs_read" -> stringResource(R.string.team_right_needs_read)
    "no_people" -> stringResource(R.string.team_right_no_people)
    "no_device" -> stringResource(R.string.team_right_no_device)
    "off" -> stringResource(R.string.team_right_off)
    "not_saved" -> stringResource(R.string.team_right_not_saved)
    else -> teamReason(id)
}

/** Why the policy doesn't take the role's name, or the role can't be removed. */
@Composable
internal fun teamOwnRoleError(id: String): String? = when (id) {
    // an empty field says by itself what is missing
    "", "empty" -> null
    "taken" -> stringResource(R.string.team_own_role_name_taken)
    ROLE_HAS_RIGHTS -> stringResource(R.string.team_own_role_has_rights)
    else -> stringResource(R.string.team_own_role_name_bad)
}
