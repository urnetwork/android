package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamInvitation

/**
 * What an invitation is for (TM2), which the page says before anybody joins with it, also without a sign-in. The names in
 * it are other people's words.
 */
@Immutable
internal data class TeamInvitationUi(
    // an Sdk.SidecarTeamInvitation* value
    val stateId: String,
    val teamName: String = "",
    // "" for a role that this build doesn't know
    val roleId: String = "",
    val inviterEmail: String = "",
    val expiresMillis: Long = 0,
    // when the name went to this team from another, 0 for not lately
    val nameChangedMillis: Long = 0,
    val accepted: Boolean = false,
    val errorId: String = "",
)

internal fun teamInvitation(invitation: SidecarTeamInvitation) = invitation.let {
    TeamInvitationUi(it.stateId, it.teamName, it.roleId, it.inviterEmail, it.expiresMillis, it.nameChangedMillis, it.accepted, it.errorId)
}

/** The invitation over the field that holds it, and [addresses] of the sign-in that joins with it. */
internal fun KitColumnScope.teamInvitation(invitation: TeamInvitationUi, addresses: List<String>, onRetry: () -> Unit) {
    when (invitation.stateId) {
        Sdk.SidecarTeamInvitationReading -> block("invitation") { KitNote(stringResource(R.string.team_invitation_reading)) }
        Sdk.SidecarTeamInvitationReady -> {
            block("invitation") { KitMessage(stringResource(R.string.team_invitation_to, pageName(invitation.teamName))) }
            // who had the name before may be the one that the person has in mind
            if (invitation.nameChangedMillis != 0L) {
                block("name-changed") { KitNote(stringResource(R.string.team_invitation_name_changed, pageDate(invitation.nameChangedMillis)), tone = KitTone.Caution) }
            }
            group("invitation-as") {
                KitRow(
                    title = stringResource(R.string.team_join_as),
                    modifier = Modifier.semantics { isSensitiveData = true },
                    supporting = (listOfNotNull(if (invitation.roleId.isEmpty()) null else stringResource(teamRole(invitation.roleId))) + addresses.map { pageAddress(it) })
                        .joinToString("\n").ifEmpty { null },
                )
                KitRow(
                    title = if (invitation.accepted) stringResource(R.string.team_invitation_accepted) else stringResource(R.string.team_invitation_until, pageDate(invitation.expiresMillis)),
                    supporting = if (invitation.inviterEmail.isEmpty()) null else stringResource(R.string.team_invitation_from, pageAddress(invitation.inviterEmail)),
                )
            }
        }
        else -> block("invitation") {
            KitMessage(
                stringResource(
                    teamInviteRefusal(invitation.errorId)
                        ?: if (invitation.errorId == Sdk.SidecarTeamErrorLimited) R.string.team_invitation_limited else R.string.team_invitation_failed,
                ),
                // one that nobody can join with is so the next time too
                action = if (invitation.stateId == Sdk.SidecarTeamInvitationFailed) KitAction(stringResource(R.string.try_again), onClick = onRetry) else null,
            )
        }
    }
}

/** Why nobody can join with an invitation, null for anything else. A join itself says the same. */
internal fun teamInviteRefusal(errorId: String): Int? = when (errorId) {
    Sdk.SidecarTeamErrorInviteInvalid -> R.string.team_invitation_invalid
    Sdk.SidecarTeamErrorInviteExpired -> R.string.team_invitation_expired
    Sdk.SidecarTeamErrorInviteOtherEmail -> R.string.team_invitation_other_email
    Sdk.SidecarTeamErrorInviteInviterSignIn -> R.string.team_invitation_inviter_sign_in
    Sdk.SidecarTeamErrorInviteAlreadyMember -> R.string.team_invitation_already_member
    Sdk.SidecarTeamErrorInviteKeysUsed -> R.string.team_invitation_keys_used
    Sdk.SidecarTeamErrorInviteHere -> R.string.team_join_here
    else -> null
}
