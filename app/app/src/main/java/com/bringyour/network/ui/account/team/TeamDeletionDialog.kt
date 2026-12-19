package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import com.bringyour.network.ui.wallet.PayoutKeyDeletion
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.BittensorKeySignOut

@Composable
internal fun TeamDeletionDialog(removal: TeamDeletion) {
    val request = removal.prompt ?: return
    val context = LocalContext.current
    val keyReview = remember(request) { BittensorKeySignOut.reviewDeletion(context, request.target.networkId) }
    TeamDeletionConfirmation(removal, request, keyReview) {
        removal.cancel()
        BittensorKeyScreenRequests.request(keyReview?.owner)
    }
}

@Composable
internal fun TeamDeletionConfirmation(
    removal: TeamDeletion,
    request: TeamDeletePrompt,
    keyReview: PayoutKeyDeletion?,
    backup: () -> Unit,
) {
    var typed by remember(request) { mutableStateOf("") }
    FoldSafeBasicAlertDialog(onDismissRequest = removal::cancel) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp).semantics { isSensitiveData = true },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.team_delete_action), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.team_delete_effect, request.target.networkName))
                if (keyReview?.needsBackup == true) {
                    Text(stringResource(R.string.team_delete_key_warning))
                    Button(onClick = backup, enabled = !removal.checking, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.bittensor_key_back_up_first))
                    }
                }
                Text(stringResource(R.string.delete_account_type_network_name, request.target.networkName))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    enabled = !removal.checking,
                    label = { Text(stringResource(R.string.network_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = removal::cancel, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = { removal.confirm(request, typed, keyReview) },
                    enabled = !removal.checking && request.target.confirms(typed),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.team_delete_action))
                }
            }
        }
    }
}
