package com.bringyour.network.ui.burner.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailOutboxRow
import com.bringyour.sdk.SidecarMailOutboxSnapshot
import com.bringyour.sdk.SidecarMailOutboxViewController

/** What the person wrote and is not done with (sdk, sidecar_mail_outbox.go). */
@Immutable
internal data class OutboxUi(
    val count: Int = 0,
    // the most pressing of its states, an Sdk.SidecarMailOutbox*
    val state: String = "",
    val rows: List<OutboxRow> = emptyList(),
    // what is not sent is there after the app closes
    val kept: Boolean = false,
)

@Immutable
internal data class OutboxRow(
    override val key: String,
    // an Sdk.SidecarMailOutbox*
    val state: String,
    val recipients: List<String> = emptyList(),
    val recipientCount: Int = 0,
    val subject: String = "",
    val canRemove: Boolean = false,
) : KitRowValue {
    // no word of a message in a crash report
    override fun toString() = "OutboxRow"
}

internal fun outboxController(controller: SidecarMailOutboxViewController) =
    object : KitController<SidecarMailOutboxSnapshot, OutboxUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailOutboxSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailOutboxSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailOutboxSnapshot, previous: OutboxUi?) = OutboxUi(
            count = snapshot.count.toInt(),
            state = snapshot.state,
            rows = snapshot.list.rows(previous?.rows, snapshot.rows::get, ::outboxRow),
            kept = snapshot.kept,
        )
    }

private fun outboxRow(row: SidecarMailOutboxRow) = OutboxRow(
    key = row.key,
    state = row.state,
    recipients = sdkValues(row.recipients.len(), row.recipients::get) { it },
    recipientCount = row.recipientCount.toInt(),
    subject = row.subject,
    canRemove = row.canRemove,
)

/** Where a message stands, in a word. */
@Composable
internal fun outboxState(state: String): String = stringResource(
    when (state) {
        Sdk.SidecarMailOutboxNotSent -> R.string.burner_not_sent
        Sdk.SidecarMailOutboxProblem -> R.string.burner_state_problem
        Sdk.SidecarMailOutboxUnconfirmed -> R.string.burner_state_unconfirmed
        Sdk.SidecarMailOutboxWaiting -> R.string.waiting_for_approval
        Sdk.SidecarMailOutboxOnApproval -> R.string.waiting_for_approval
        Sdk.SidecarMailOutboxDraft -> R.string.burner_state_draft
        Sdk.SidecarMailOutboxSending -> R.string.burner_state_sending
        Sdk.SidecarMailOutboxOnWay -> R.string.burner_state_on_way
        Sdk.SidecarMailOutboxCancelled -> R.string.burner_state_cancelled
        Sdk.SidecarMailOutboxSent -> R.string.burner_state_sent
        // it may have gone: never read as one that did not
        else -> R.string.burner_state_maybe_sent
    },
)

internal fun outboxTone(state: String): KitTone = when (state) {
    Sdk.SidecarMailOutboxNotSent, Sdk.SidecarMailOutboxProblem -> KitTone.Danger
    Sdk.SidecarMailOutboxDraft, Sdk.SidecarMailOutboxSending, Sdk.SidecarMailOutboxOnWay, Sdk.SidecarMailOutboxCancelled -> KitTone.Neutral
    Sdk.SidecarMailOutboxSent -> KitTone.Good
    else -> KitTone.Caution
}
