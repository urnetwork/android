package com.bringyour.network.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.account.storage.TakeoutBeforeDelete
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType

/**
 * What the deletion takes for good, under the delete dialog's question and
 * before its button (owner decision 1167), and that an exported copy doesn't
 * outlive the account (1172), with the way to a copy that anyone can read
 * (1497). Nothing for a network with no sidecar.
 */
@Composable
internal fun DeleteAccountStorage(warning: DeleteAccountWarning, enabled: Boolean, onTakeOut: () -> Unit) {
    val lost = warning.storageRes ?: return
    Spacer(modifier = Modifier.height(KitSpace.s))
    Text(stringResource(id = lost), style = KitType.body)
    Spacer(modifier = Modifier.height(KitSpace.s))
    Text(stringResource(id = R.string.delete_account_take_out_first), style = KitType.body)
    TakeoutBeforeDelete(enabled, warning.otherNetwork, onTakeOut)
}
