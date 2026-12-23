package com.bringyour.network.ui.burner.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.burner.records.RecordsScreen
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow

/**
 * The mail of a Team's own domains (TM10, TM11), over Team's page: whose mail
 * they receive and the records that carry it are the ones B21 shows. [current]
 * is Team's own word that this person may still change a domain; the sdk checks
 * it again for each change.
 */
@Composable
internal fun CustomDomainEntry(current: () -> Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    KitGroup {
        KitRow(
            title = stringResource(R.string.burner_records_title),
            end = KitEnd.Go(),
            onClick = { if (current()) open = true },
        )
    }
    if (open && current()) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            RecordsScreen(hiltViewModel(), onBack = { open = false })
        }
    }
}
