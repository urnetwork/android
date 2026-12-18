package com.bringyour.network.ui.account.bridge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog

@Composable
internal fun BridgePublishingControls(publishing: BridgePublishing) {
    when (publishing.state) {
        BridgePublishingState.Off, BridgePublishingState.Loading -> TextButton(
            onClick = publishing::review, enabled = !publishing.busy,
        ) { Text(stringResource(R.string.bridge_live_updates)) }
        BridgePublishingState.Live -> TextButton(onClick = publishing::dismiss) {
            Text(stringResource(R.string.bridge_stop_live_updates))
        }
        BridgePublishingState.Unavailable -> Column {
            Text(stringResource(R.string.bridge_publish_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = publishing::review) { Text(stringResource(R.string.retry)) }
        }
        is BridgePublishingState.Review -> Unit
    }
}

/** Mounted by the route so the signed text also appears over device, endpoint and scrolled lists. */
@Composable
internal fun BridgePublishingDialog(publishing: BridgePublishing) {
    val state = publishing.state as? BridgePublishingState.Review ?: return
    val shown = state.shown
    LaunchedEffect(shown) { if (!state.opened) publishing.opened(shown) }
    FoldSafeAlertDialog(
        onDismissRequest = publishing::dismiss,
        title = { Text(stringResource(R.string.bridge_live_updates)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.support_notice_version, shown.id, shown.version.toString()))
                if (shown.labelText.isNotBlank()) Text(shown.labelText)
                Text(shown.asksText)
                Text(shown.summary)
                if (shown.exposed.isNotEmpty()) Text(stringResource(R.string.bot_run_exposed), style = MaterialTheme.typography.titleSmall)
                shown.exposed.forEach { Text(it) }
                if (shown.privateLines.isNotEmpty()) Text(stringResource(R.string.bot_run_private), style = MaterialTheme.typography.titleSmall)
                shown.privateLines.forEach { Text(it) }
                if (!shown.mayEnable) Text(stringResource(R.string.bridge_publish_unavailable))
                Button(
                    onClick = { publishing.enable(shown) },
                    enabled = state.opened && !publishing.busy && shown.mayEnable,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Text(stringResource(if (shown.currentAcknowledgment) R.string.bridge_live_updates else R.string.bot_run_understand))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = publishing::dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
