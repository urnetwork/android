package com.bringyour.network.ui.account.bridge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BridgeLocalControls(page: BridgeLocalPage) {
    val device = page.device
    if (page.failed) {
        Column {
            Text(stringResource(R.string.sidecar_state_unavailable))
            TextButton(onClick = page::reload) { Text(stringResource(R.string.retry)) }
        }
    }
    if (device == null) return
    var confirmation by remember(device) { mutableStateOf<BridgeLocalAction?>(null) }
    val hide = stringResource(R.string.bittensor_key_hide)
    val show = stringResource(R.string.burner_category_show)
    val name = stringResource(R.string.bridge_port_label)
    val all = stringResource(R.string.bridge_all_endpoints)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(enabled = !page.busy, onClick = { confirmation = BridgeLocalAction.Device(device.id, !device.hidden) }) {
            Text("${if (device.hidden) show else hide} · $all")
        }
        device.ports.forEach { row ->
            Text(row.port.toString())
            FlowRow {
                if (!row.hidden) TextButton(enabled = !page.busy, onClick = {
                    confirmation = BridgeLocalAction.Label(device.id, row, "", "")
                }) { Text(name) }
                TextButton(enabled = !page.busy, onClick = { confirmation = BridgeLocalAction.HidePort(device.id, row, !row.hidden) }) {
                    Text(if (row.hidden) show else hide)
                }
            }
        }
    }
    val action = confirmation ?: return
    val label = action as? BridgeLocalAction.Label
    var text by remember(action) { mutableStateOf("") }
    var serviceType by remember(action) { mutableStateOf("") }
    var replace by remember(action) { mutableStateOf(false) }
    val subject = when (action) {
        is BridgeLocalAction.Device -> all
        is BridgeLocalAction.HidePort -> action.local.port.toString()
        is BridgeLocalAction.Label -> action.local.port.toString()
    }
    val verb = when (action) {
        is BridgeLocalAction.Device -> if (action.hide) hide else show
        is BridgeLocalAction.HidePort -> if (action.hide) hide else show
        is BridgeLocalAction.Label -> name
    }
    FoldSafeAlertDialog(
        onDismissRequest = { confirmation = null },
        title = { Text("$verb · $subject") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (label == null) Text(stringResource(R.string.bridge_visibility_scope))
                else {
                    Text(stringResource(R.string.bridge_label_scope))
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text(name) })
                    OutlinedTextField(value = serviceType, onValueChange = { serviceType = it }, singleLine = true,
                        label = { Text(stringResource(R.string.bridge_service_type)) })
                    Row(Modifier.toggleable(value = replace, role = Role.Checkbox, onValueChange = { replace = it }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = replace, onCheckedChange = null)
                        Text(stringResource(R.string.bridge_replace_label))
                    }
                }
            }
        },
        confirmButton = {
            val final = label?.copy(text = text.trim(), serviceType = serviceType.trim()) ?: action
            TextButton(enabled = !page.busy && device.permits(final) && (label == null || replace), onClick = {
                confirmation = null
                page.apply(final)
            }) { Text(if (label == null) verb else stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = { confirmation = null }) { Text(stringResource(R.string.cancel)) } },
    )
}
