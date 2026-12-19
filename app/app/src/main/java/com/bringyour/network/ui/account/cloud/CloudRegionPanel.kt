package com.bringyour.network.ui.account.cloud

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.bringyour.network.R
import java.util.Locale

internal typealias CompareCloudRegions = (CloudRow, RegionChoice, (List<CloudRegionPrice>?) -> Unit) -> Unit

/** Only the explicit compare button starts a regional read. State belongs to one visible, authenticated
 * visit. A different size or disk clears it without creating a plan or sending a new read. */
@Composable
internal fun CloudRegionPanel(row: CloudRow, compare: CompareCloudRegions) {
    val offer = row.kinds.singleOrNull { it.kind != CloudKind.INDEXER } ?: return
    if (row.provider != CloudProvider.AWS) {
        Text(stringResource(R.string.cloud_region_unavailable))
        return
    }
    var size by remember(row) { mutableStateOf<String?>(null) }
    var disk by remember(row) { mutableStateOf("10") }
    val choice = RegionChoice(offer.kind, size.orEmpty(), disk.toLongOrNull() ?: 0L)
    var active by remember(row, choice) { mutableStateOf(false) }
    var finished by remember(row, choice) { mutableStateOf(false) }
    var prices by remember(row, choice) { mutableStateOf<List<CloudRegionPrice>?>(null) }
    var selected by remember(row, choice) { mutableStateOf<String?>(null) }
    Text(
        stringResource(
            if (offer.kind == CloudKind.AGENTS_ENCLAVE) R.string.cloud_kind_agents_enclave else R.string.cloud_kind_indexer_enclave,
        ),
        style = MaterialTheme.typography.titleSmall,
    )
    Column(Modifier.selectableGroup()) {
        row.shapes.filter { RegionChoice(offer.kind, it, 10).valid() }.forEach { shape ->
            RegionOption(shape, size == shape) { size = shape }
        }
    }
    OutlinedTextField(
        value = disk,
        onValueChange = { text -> if (text.length <= 5 && text.all { it in '0'..'9' }) disk = text },
        singleLine = true,
        label = { Text(stringResource(R.string.cloud_region_disk)) },
    )
    Text(stringResource(R.string.cloud_region_connection))
    Button(
        enabled = choice.valid() && !active,
        onClick = {
            active = true
            finished = false
            prices = null
            selected = null
            compare(row, choice) { result ->
                active = false
                finished = true
                prices = result
                selected = result?.singleOrNull { it.preferred }?.region
            }
        },
    ) {
        Text(stringResource(R.string.cloud_region_compare))
    }
    if (active) CircularProgressIndicator()
    if (finished && prices == null) Text(stringResource(R.string.cloud_region_unavailable))
    prices?.let { rows ->
        Text(stringResource(R.string.cloud_region_holder))
        Column(Modifier.selectableGroup()) {
            rows.forEach { region ->
                RegionOption(region.summary(Locale.getDefault()), selected == region.region) { selected = region.region }
            }
        }
    }
}

@Composable
private fun RegionOption(text: String, chosen: Boolean, choose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = chosen, role = Role.RadioButton, onClick = choose),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen, onClick = null)
        Text(text)
    }
}
