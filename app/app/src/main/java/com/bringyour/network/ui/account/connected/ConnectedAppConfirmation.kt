package com.bringyour.network.ui.account.connected

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog

private val ConnectedAppAction.label: Int
    get() = when (this) {
        ConnectedAppAction.REVOKE -> R.string.connected_apps_revoke
        ConnectedAppAction.FORGET -> R.string.connected_apps_forget
    }

@Composable
internal fun ConnectedAppControls(site: ConnectedAppSite, now: Long, changes: ConnectedAppsChanges) {
    for (action in ConnectedAppAction.entries) {
        if (!action.offered(site, now)) continue
        TextButton(
            onClick = { changes.open(site, action) },
            enabled = changes.sending == null,
        ) {
            Text(stringResource(action.label))
        }
    }
}

@Composable
internal fun ConnectedAppConfirmation(changes: ConnectedAppsChanges, confirm: (ConnectedAppChange) -> Unit) {
    val shown = changes.prompt ?: return
    val message = when (shown.action) {
        ConnectedAppAction.REVOKE -> R.string.connected_apps_revoke_effect
        ConnectedAppAction.FORGET -> R.string.connected_apps_forget_effect
    }
    FoldSafeBasicAlertDialog(onDismissRequest = changes::cancel) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp).semantics { isSensitiveData = true },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(shown.action.label), style = MaterialTheme.typography.headlineSmall)
            Text(shown.site.origin, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr))
            Text(stringResource(message))
            Button(
                onClick = { confirm(shown) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(shown.action.label))
            }
            TextButton(onClick = changes::cancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}
