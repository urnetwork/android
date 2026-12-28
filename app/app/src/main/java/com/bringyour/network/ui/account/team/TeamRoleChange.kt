package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.settings.approvals.presenceText
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.settings.devices.InboxKeysLosses
import com.bringyour.sdk.Sdk

/** A person's built-in role being changed (TM1), or what became of it (plan of the sdk's people controller). */
@Immutable
internal data class TeamRoleChangeUi(
    val id: Long,
    val memberId: String,
    val email: String,
    // who that is, beside an address that could be somebody else's: their devices' names, and ADDRESS_UNCONFIRMED
    val devices: List<String> = emptyList(),
    val addressId: String = "",
    // Sdk.SidecarTeamStep*
    val stateId: String,
    // Sdk.SidecarTeamRole*, all but the present one
    val choices: List<String>,
    val fromRoleId: String,
    // "" until one is chosen
    val toRoleId: String = "",
    // how many admins sign it, this device among them
    val signaturesNeeded: Long = 0,
    // no Owner has signed yet, with this person's own signature counted, and one has to
    val needsOwner: Boolean = false,
    // how many sign every later change of the admins, before and after; 0 where that stays
    val neededBefore: Long = 0,
    val neededAfter: Long = 0,
    // another change of the admins waits, whose place it takes
    val replacesWaiting: Boolean = false,
    // the group at the provider that the new role follows, "" for none
    val followsGroup: String = "",
    val endsInvites: Boolean = false,
    // of one that waits for others: when it ends by itself
    val endsMillis: Long = 0,
    // Sdk.SidecarTeamSignature*
    val signatureId: String = "",
    val errorId: String = "",
    // why the person's check didn't pass
    val presenceId: String = "",
    val canConfirm: Boolean = false,
    // what may lose its keys with the role, and whether the change waits for a yes of its own to that
    val losses: List<InboxKeysLoss> = emptyList(),
    val asksLoseKeys: Boolean = false,
    val losesKeys: Boolean = false,
) {
    val asks: Boolean get() = stateId == Sdk.SidecarTeamStepConfirm || sending

    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending
}

/** What a role's change asks for. Only [confirm] signs. */
internal interface TeamRoleChangeActions {
    fun choose(id: Long, roleId: String) = Unit
    fun losesKeys(id: Long, loses: Boolean) = Unit
    fun confirm(id: Long) = Unit
    fun close(id: Long) = Unit
}

/** The roles to choose from, what the chosen one does, and then what became of it. */
@Composable
internal fun TeamRoleChangeSheet(change: TeamRoleChangeUi, actions: TeamRoleChangeActions) {
    val asked = if (!change.asks) null else rememberKitAsked(remember(change) { change.copy(stateId = "", losesKeys = false, canConfirm = false).toString() })
    KitSheet(
        title = teamRoleChangeTitle(change),
        onDismiss = { actions.close(change.id) },
        foot = { TeamRoleChangeFoot(change, read = asked?.read == true, actions) },
        asked = asked,
        content = { TeamRoleChangeContent(change, actions) },
    )
}

/** Whose role it is; for a person without an address, whose id stands under it, what is done. */
@Composable
internal fun teamRoleChangeTitle(change: TeamRoleChangeUi): String =
    if (change.email.isEmpty()) stringResource(R.string.team_role_change) else pageAddress(change.email)

@Composable
internal fun TeamRoleChangeFoot(change: TeamRoleChangeUi, read: Boolean, actions: TeamRoleChangeActions) {
    val close = { actions.close(change.id) }
    if (change.stateId == Sdk.SidecarTeamStepDone || change.stateId == Sdk.SidecarTeamStepFailed) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !change.sending, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(R.string.team_role_change),
                    enabled = change.canConfirm && read,
                    onClick = { actions.confirm(change.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = change.sending,
            )
        },
    )
}

@Composable
internal fun TeamRoleChangeContent(change: TeamRoleChangeUi, actions: TeamRoleChangeActions) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        listOfNotNull(teamPersonId(change.email, change.memberId), teamDeviceNames(change.devices)).ifEmpty { null }?.let { KitNote(it.joinToString("\n")) }
        if (change.stateId != Sdk.SidecarTeamStepDone) teamAddressWarning(change.addressId)?.let { KitMessage(it) }
        if (change.stateId == Sdk.SidecarTeamStepDone) {
            TeamSignedWords(change.signatureId, stringResource(R.string.team_role_change_done), change.endsMillis)
            return@Column
        }
        // they stay after a refusal too: another one may go through
        KitGroup {
            change.choices.forEach { role ->
                KitRow(
                    title = stringResource(teamRole(role)),
                    titleLines = KIT_WHOLE,
                    end = KitEnd.Choice(role == change.toRoleId),
                    enabled = !change.sending,
                    onClick = { actions.choose(change.id, role) },
                )
            }
        }
        when {
            change.stateId == Sdk.SidecarTeamStepChecking -> KitSkeleton(1)
            change.stateId == Sdk.SidecarTeamStepFailed -> KitMessage(teamSignRefusal(change.errorId, change.presenceId))
            change.asks -> {
                TeamRoleChangeEffects(change)
                TeamKeysLoss(change.losses, change.asksLoseKeys, change.losesKeys, stringResource(R.string.team_role_change_anyway), enabled = !change.sending) {
                    actions.losesKeys(change.id, it)
                }
            }
        }
    }
}

/** What the person agrees to: each line only where it holds. */
@Composable
private fun TeamRoleChangeEffects(change: TeamRoleChangeUi) {
    KitGroup {
        KitFacts(
            listOf(
                KitFact(
                    stringResource(R.string.team_change_role),
                    stringResource(R.string.team_change_from_to, stringResource(teamRole(change.fromRoleId)), stringResource(teamRole(change.toRoleId))),
                ),
            ),
        )
    }
    if (1 < change.signaturesNeeded) KitNote(stringResource(R.string.team_role_change_signatures, kitCount(change.signaturesNeeded)))
    if (change.needsOwner) KitNote(stringResource(R.string.team_sign_owner_needed))
    if (change.endsInvites) KitNote(stringResource(R.string.team_role_change_invites))
    if (change.replacesWaiting) KitNote(stringResource(R.string.team_role_change_replaces))
    TeamFollowsGroupNote(stringResource(teamRole(change.toRoleId)), change.followsGroup)
    if (0 < change.neededAfter) {
        KitNote(stringResource(R.string.team_role_change_needed, kitCount(change.neededBefore), kitCount(change.neededAfter)))
    }
}

/**
 * What may be lost for good with a person's devices, whole and before the yes.
 * Where the sdk [asks] for it, a yes of its own stands under it, and the button
 * waits for that one.
 */
@Composable
internal fun TeamKeysLoss(losses: List<InboxKeysLoss>, asks: Boolean, loses: Boolean, yes: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    if (losses.isEmpty() && !asks) return
    KitSectionTitle(stringResource(R.string.team_loses_title))
    InboxKeysLosses(losses)
    if (asks) KitGroup { KitRow(title = yes, end = KitEnd.Switch(loses, onChange), enabled = enabled) }
}

/** What a signature made on this device did: the change is in force ([done]), or it waits for other admins or for a connection. */
@Composable
internal fun TeamSignedWords(signatureId: String, done: String, endsMillis: Long = 0) {
    when (signatureId) {
        Sdk.SidecarTeamSignatureProposed -> {
            KitMessage(stringResource(R.string.team_sign_waits))
            if (0 < endsMillis) KitNote(stringResource(R.string.team_change_ends, pageDate(endsMillis, time = true)))
        }
        Sdk.SidecarTeamSignaturePending -> KitMessage(stringResource(R.string.team_sign_pending))
        else -> KitMessage(done)
    }
}

// the ids of plan/TEAM-ROLE-PAGES.md that the sdk names from its next binding on
private const val ERROR_LAST_OWNER = "last_owner"
private const val ERROR_MEMBER_FIRST = "member_first"
private const val ERROR_NO_DEVICE = "no_device"
private const val ERROR_TOO_FEW_ADMINS = "too_few_admins"
internal const val ERROR_PRESENCE = "presence"
private const val ERROR_NOT_YET = "not_yet"

/** Nobody has let the person into the Team yet, or they wait for a seat: why their role stays, before a change and after one. */
internal const val NOT_ADMITTED = "not_admitted"

/** Why nothing was signed. The core's own words are for its log, and never here. */
@Composable
internal fun teamSignRefusal(errorId: String, presenceId: String): String = when (errorId) {
    ERROR_LAST_OWNER -> stringResource(R.string.team_role_change_last_owner)
    ERROR_MEMBER_FIRST -> stringResource(R.string.team_role_change_member_first)
    ERROR_NO_DEVICE -> stringResource(R.string.team_role_change_no_device)
    ERROR_TOO_FEW_ADMINS -> stringResource(R.string.team_role_change_too_few)
    Sdk.SidecarTeamErrorAddressUnconfirmed -> stringResource(R.string.team_address_unconfirmed)
    NOT_ADMITTED -> stringResource(R.string.team_role_not_let_in)
    // no answer came, so it may have been signed
    Sdk.SidecarTeamErrorUnknown -> stringResource(R.string.connections_check)
    // offline, or the server doesn't take it yet
    ERROR_NOT_YET -> stringResource(R.string.sidecar_state_unavailable)
    Sdk.SidecarTeamAccessUpgrade -> stringResource(R.string.team_roles_upgrade)
    ERROR_PRESENCE -> stringResource(presenceText(presenceId) ?: R.string.settings_approvals_presence)
    else -> teamRefusalText(TeamRefusal(errorId, message = ""))
}
