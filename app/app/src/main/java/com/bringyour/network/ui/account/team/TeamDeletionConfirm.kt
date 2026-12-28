package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.account.storage.TakeoutBeforeDelete
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.BittensorKeySignOut
import com.bringyour.network.ui.wallet.PayoutKeyDeletion
import com.bringyour.sdk.Sdk

/**
 * Asks once before the Team is deleted: its exact name typed, and an unsaved
 * payout key offered a way out first. The controller checks the name, the
 * role and the sign-in again as it sends.
 */
@Composable
internal fun TeamDeletionConfirm(
    deletion: TeamDeletionUi,
    onName: (String) -> Unit,
    onCancel: () -> Unit,
    onConfirm: (PayoutKeyDeletion?) -> Unit,
) {
    val context = LocalContext.current
    val keyReview = remember(deletion.id) { BittensorKeySignOut.reviewDeletion(context, deletion.networkId) }
    TeamDeletionQuestion(
        deletion = deletion,
        needsBackup = keyReview?.needsBackup == true,
        onBackUp = {
            onCancel()
            BittensorKeyScreenRequests.request(keyReview?.owner)
        },
        onName = onName,
        onCancel = onCancel,
        onConfirm = { onConfirm(keyReview) },
    )
}

/** The question from state alone. It stands while whether the person may is being checked, with its button off. */
@Composable
internal fun TeamDeletionQuestion(
    deletion: TeamDeletionUi,
    needsBackup: Boolean,
    onBackUp: () -> Unit,
    onName: (String) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val sending = deletion.stateId == Sdk.SidecarTeamStepSending || deletion.stateId == Sdk.SidecarTeamStepDone
    KitConfirm(
        title = stringResource(R.string.team_delete_action),
        body = stringResource(R.string.team_delete_effect, deletion.networkName),
        confirm = KitAction(
            stringResource(R.string.team_delete_action),
            danger = true,
            enabled = deletion.canConfirm,
            onClick = onConfirm,
        ),
        onDismiss = onCancel,
        busy = sending,
        extra = { DeletionName(deletion, needsBackup, onBackUp, onCancel, onName) },
    )
}

@Composable
private fun ColumnScope.DeletionName(
    deletion: TeamDeletionUi,
    needsBackup: Boolean,
    onBackUp: () -> Unit,
    onCancel: () -> Unit,
    onName: (String) -> Unit,
) {
    // typed again after each opening, and kept in no saved state
    var typed by remember(deletion.id) { mutableStateOf(TextFieldValue()) }
    if (deletion.stateId != Sdk.SidecarTeamStepFailed) {
        KitNote(stringResource(R.string.team_delete_storage))
        // the question is left for it, and asked anew after it
        TakeoutBeforeDelete(enabled = deletion.stateId == Sdk.SidecarTeamStepConfirm, onOpen = onCancel)
    }
    if (needsBackup) {
        KitNote(stringResource(R.string.team_delete_key_warning))
        KitButton(
            KitAction(stringResource(R.string.bittensor_key_back_up_first), onClick = onBackUp),
            KitWeight.Secondary,
            Modifier.padding(vertical = KitSpace.s),
            fill = true,
        )
    }
    if (deletion.stateId == Sdk.SidecarTeamStepFailed) {
        KitNote(stringResource(R.string.team_delete_failed))
        deletion.error?.message?.takeIf { it.isNotEmpty() }?.let { KitNote(it) }
        return
    }
    KitNote(stringResource(R.string.delete_account_type_network_name, deletion.networkName))
    URTextInput(
        value = typed,
        onValueChange = {
            typed = it
            onName(it.text)
        },
        label = stringResource(R.string.network_name_label),
        enabled = deletion.stateId == Sdk.SidecarTeamStepConfirm,
        modifier = Modifier.semantics { isSensitiveData = true },
    )
}
