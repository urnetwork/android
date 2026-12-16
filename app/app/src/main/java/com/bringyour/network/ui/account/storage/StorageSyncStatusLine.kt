package com.bringyour.network.ui.account.storage

import android.text.BidiFormatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.R
import com.bringyour.network.ui.theme.TextMuted

/** Quiet ST2 footer content. The owning surface supplies a current snapshot and its placement. */
@Composable
internal fun StorageSyncStatusLine(input: StorageSyncStatusInput?, modifier: Modifier = Modifier) {
    val status = presentStorageSyncStatus(input) ?: return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val holder = BidiFormatter.getInstance(rtl).unicodeWrap(status.holderName)
    val line = when (status) {
        is StorageSyncStatusPresentation.Waiting -> pluralStringResource(
            R.plurals.storage_sync_waiting_for_holder, status.queuedCount, status.queuedCount, holder,
        )
        is StorageSyncStatusPresentation.Offline -> if (status.queuedCount == 0) {
            stringResource(R.string.burner_search_device_offline, holder)
        } else {
            pluralStringResource(
                R.plurals.storage_sync_offline_waiting, status.queuedCount, holder, status.queuedCount,
            )
        }
    }
    Text(line, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = TextMuted)
}
