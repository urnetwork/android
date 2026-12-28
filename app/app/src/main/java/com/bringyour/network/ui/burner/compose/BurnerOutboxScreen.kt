package com.bringyour.network.ui.burner.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class BurnerOutboxViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val outbox = sidecarPage(host, access, { sidecar, api -> sidecar.openMailOutboxViewController(api) }, ::outboxController)
}

/** The Outbox: what was written and not sent, what waits for an approval, what did not go, and what is on its way. */
@Composable
internal fun BurnerOutboxScreen(viewModel: BurnerOutboxViewModel, onBack: () -> Unit, open: (key: String) -> Unit) {
    val host by viewModel.hostState.collectAsState()
    BurnerOutboxFrame(viewModel.outbox.shown(), host, onBack, open)
}

/** The Outbox, drawn from state alone. */
@Composable
internal fun BurnerOutboxFrame(
    ui: OutboxUi?,
    host: SidecarHostState,
    onBack: () -> Unit,
    open: (key: String) -> Unit,
) {
    val read = when {
        ui == null -> pageReadOf(host)
        ui.rows.isEmpty() -> PageRead(KitShown(KitBody.Empty))
        else -> PageRead(KitShown(KitBody.Content))
    }
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_outbox_empty),
        failed = stringResource(R.string.burner_unavailable),
    )
    // on this device, or in the app alone while it is open
    val kept = stringResource(if (ui?.kept == true) R.string.burner_outbox_kept else R.string.burner_outbox_line)
    KitScreen(title = stringResource(R.string.burner_outbox), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = {}) {
                rows(ui?.rows.orEmpty(), key = { it.key }) { row ->
                    KitRow(
                        title = outboxTitle(row),
                        supporting = row.subject.ifEmpty { stringResource(R.string.burner_no_subject) },
                        supportingLines = 1,
                        end = KitEnd.Chip(outboxState(row.state), outboxTone(row.state)),
                        onClick = { open(row.key) },
                    )
                }
                note(kept, key = "kept")
            }
        }
    }
}

@Composable
private fun outboxTitle(row: OutboxRow): String {
    if (row.recipients.isEmpty()) return stringResource(R.string.burner_no_recipient)
    val more = row.recipientCount - row.recipients.size
    return row.recipients.joinToString(", ") { pageAddress(it) } + if (0 < more) ", +$more" else ""
}
