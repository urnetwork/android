package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.BittensorKeySignOut
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamLeaveSnapshot
import com.bringyour.sdk.SidecarTeamLeaveViewController

/** A person's own leaving of the Team, as the sheet's controller has it (sidecar_team_leave_view_controller.go). */
@Immutable
internal data class TeamLeaveUi(
    // names what the sheet shows now: a confirmation with another one does nothing
    val id: Long,
    // Sdk.SidecarTeamStep*
    val stateId: String,
    val networkId: String,
    val networkName: String,
    val signsForAdmins: Boolean,
    // the changes that wait for this person's signature
    val waitingCount: Long,
    val canConfirm: Boolean,
    val error: TeamRefusal?,
)

internal fun teamLeaveController(controller: SidecarTeamLeaveViewController) = object : KitController<SidecarTeamLeaveSnapshot, TeamLeaveUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamLeaveSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarTeamLeaveSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamLeaveSnapshot, previous: TeamLeaveUi?) = TeamLeaveUi(
        id = snapshot.id,
        stateId = snapshot.stateId,
        networkId = snapshot.networkId,
        networkName = snapshot.networkName,
        signsForAdmins = snapshot.signsForAdmins,
        waitingCount = snapshot.waitingCount,
        canConfirm = snapshot.canConfirm,
        error = teamRefusal(snapshot.errorId, snapshot.errorMessage),
    )
}

/**
 * Leaves the Team (owner decision 1431): what ends and what stays, asked once.
 * What may stand in the way, that it is sent once and what became of a lost
 * answer are the controller's. [leave] is null until it has read.
 */
@Composable
internal fun TeamLeaveSheet(
    leave: TeamLeaveUi?,
    onConfirm: (TeamLeaveUi) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val networkId = leave?.networkId.orEmpty()
    val key = remember(networkId) { if (networkId.isEmpty()) null else BittensorKeySignOut.reviewDeletion(context, networkId)?.takeIf { it.needsBackup } }
    // the sign-in ends with it, wherever the person is by then
    LaunchedEffect(leave?.stateId) { if (leave?.stateId == Sdk.SidecarTeamStepDone) onClose() }
    // Cancel comes back only with the answer
    val close = { if (leave?.stateId != Sdk.SidecarTeamStepSending) onClose() }
    val asked = rememberKitAsked(remember(leave, key) { leave?.request(key != null).orEmpty() })
    KitSheet(
        title = teamLeaveTitle(leave),
        onDismiss = close,
        foot = { TeamLeaveFoot(leave, asked.read, { leave?.let(onConfirm) }, onRetry, close) },
        asked = asked,
    ) {
        TeamLeaveContent(leave, needsBackup = key != null) {
            onClose()
            BittensorKeyScreenRequests.request(key?.owner)
        }
    }
}

/** What the person agrees to: said anew, it is read anew. Nothing is asked before the Team was read. */
private fun TeamLeaveUi.request(needsBackup: Boolean): String =
    if (stateId == Sdk.SidecarTeamStepChecking) "" else listOf(id, networkId, networkName, signsForAdmins, waitingCount, needsBackup).toString()

@Composable
internal fun teamLeaveTitle(leave: TeamLeaveUi?): String {
    val name = leave?.networkName.orEmpty()
    return if (name.isEmpty()) stringResource(R.string.team_leave_action) else stringResource(R.string.team_leave_title, pageName(name))
}

@Composable
internal fun ColumnScope.TeamLeaveContent(leave: TeamLeaveUi?, needsBackup: Boolean, onBackUp: () -> Unit) {
    when (leave?.stateId) {
        null, Sdk.SidecarTeamStepChecking -> KitSkeleton(1)
        Sdk.SidecarTeamStepFailed, Sdk.SidecarTeamStepUnknown -> KitNote(stringResource(teamLeaveError(leave.error)))
        else -> {
            KitNote(stringResource(R.string.team_leave_access))
            TeamFormNote(stringResource(R.string.team_leave_keeps))
            TeamFormNote(stringResource(R.string.team_leave_keys_change))
            TeamFormNote(stringResource(R.string.team_leave_return))
            if (leave.signsForAdmins) TeamFormNote(stringResource(R.string.team_leave_signs))
            if (0 < leave.waitingCount) {
                val count = leave.waitingCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                TeamFormNote(pluralStringResource(R.plurals.team_leave_waiting, count, count))
            }
            if (needsBackup) {
                TeamFormNote(stringResource(R.string.team_leave_key_warning))
                KitButton(
                    KitAction(stringResource(R.string.bittensor_key_back_up_first), enabled = leave.stateId == Sdk.SidecarTeamStepConfirm, onClick = onBackUp),
                    KitWeight.Secondary,
                    Modifier.padding(vertical = KitSpace.s),
                    fill = true,
                )
            }
            // why the button is off
            if (leave.stateId == Sdk.SidecarTeamStepConfirm && leave.error != null) TeamFormNote(stringResource(teamLeaveError(leave.error)))
        }
    }
}

/** The buttons under it: Cancel and Leave the Team until it is sent; after a refusal another look, which sends nothing. */
@Composable
internal fun TeamLeaveFoot(leave: TeamLeaveUi?, read: Boolean, onConfirm: () -> Unit, onRetry: () -> Unit, onClose: () -> Unit) {
    val stateId = leave?.stateId ?: Sdk.SidecarTeamStepChecking
    // there is nothing to decide yet
    if (stateId == Sdk.SidecarTeamStepChecking) return
    if (stateId == Sdk.SidecarTeamStepFailed || stateId == Sdk.SidecarTeamStepUnknown) {
        val again = if (stateId == Sdk.SidecarTeamStepUnknown) R.string.team_leave_check_again else R.string.try_again
        KitButtonPair(
            secondary = { KitButton(KitAction(stringResource(R.string.close), onClick = onClose), KitWeight.Secondary, fill = true) },
            primary = { KitButton(KitAction(stringResource(again), onClick = onRetry), KitWeight.Primary, fill = true) },
        )
        return
    }
    val sending = stateId != Sdk.SidecarTeamStepConfirm
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = onClose), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(R.string.team_leave_action),
                    danger = true,
                    enabled = !sending && leave?.canConfirm == true && read,
                    onClick = onConfirm,
                ),
                KitWeight.Primary,
                fill = true,
                busy = sending,
            )
        },
    )
}

/** Why the person is still in the Team. A reason without words of its own says that alone. */
@StringRes
internal fun teamLeaveError(refusal: TeamRefusal?): Int = when (refusal?.id) {
    Sdk.SidecarTeamErrorLastOwner -> R.string.team_leave_error_last_owner
    Sdk.SidecarTeamErrorAdminsUnsigned -> R.string.team_leave_error_admins_unsigned
    Sdk.SidecarTeamErrorTooFewAdmins -> R.string.team_leave_error_too_few_admins
    Sdk.SidecarTeamErrorChanged -> R.string.team_leave_error_changed
    Sdk.SidecarTeamErrorOffline -> R.string.team_leave_error_offline
    Sdk.SidecarTeamErrorSignInAgain -> R.string.api_error_sign_in_again
    Sdk.SidecarTeamErrorUnknown -> R.string.team_leave_error_unknown
    else -> R.string.team_leave_error_failed
}
