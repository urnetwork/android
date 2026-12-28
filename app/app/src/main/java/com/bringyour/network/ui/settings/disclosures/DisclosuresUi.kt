package com.bringyour.network.ui.settings.disclosures

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarDisclosureDetail
import com.bringyour.sdk.SidecarDisclosureRow
import com.bringyour.sdk.SidecarDisclosuresSnapshot
import com.bringyour.sdk.SidecarDisclosuresViewController

/** Settings > Disclosures (sdk, sidecar_disclosures_view_controller.go). */
@Immutable
internal data class DisclosuresUi(
    val read: PageRead,
    // the network's: not allowed for a person who may not give them, who sees no word of them
    val networkRead: PageRead,
    // the person's, then the network's
    val rows: KitWindow<DisclosureRow>,
    val detail: DisclosureDetail? = null,
    val noticeId: String = "",
)

@Immutable
internal data class DisclosureRow(
    override val key: String,
    // an Sdk.SidecarDisclosureGroup*
    override val group: String,
    val disclosureId: String,
    val labelText: String,
    val summary: String,
    // an Sdk.SidecarDisclosure* standing
    val standingId: String,
    val changed: Boolean = false,
) : KitRowValue

@Immutable
internal data class DisclosureDetail(
    // what an acknowledgment names, so that it is of the words the person read
    val version: Long,
    val key: String,
    val groupId: String,
    val standingId: String,
    val text: DisclosureUi,
    val canAcknowledge: Boolean,
    val acknowledging: Boolean = false,
    val acknowledgedAtMillis: Long = 0,
    val acknowledgedDeviceName: String = "",
)

internal fun disclosuresController(controller: SidecarDisclosuresViewController) =
    object : KitController<SidecarDisclosuresSnapshot, DisclosuresUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarDisclosuresSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarDisclosuresSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarDisclosuresSnapshot, previous: DisclosuresUi?): DisclosuresUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, ::disclosureRow)
            return DisclosuresUi(
                read = snapshot.read.toPage(),
                networkRead = snapshot.networkRead.toPage(),
                rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                detail = snapshot.detail?.let { disclosureDetail(it, previous?.detail) },
                noticeId = snapshot.noticeId,
            )
        }
    }

private fun disclosureRow(row: SidecarDisclosureRow) = DisclosureRow(
    key = row.key,
    group = row.groupId,
    disclosureId = row.disclosureId,
    labelText = row.labelText,
    summary = row.summary,
    standingId = row.standingId,
    changed = row.changed,
)

private fun disclosureDetail(detail: SidecarDisclosureDetail, previous: DisclosureDetail?): DisclosureDetail {
    val text = detail.text
    return DisclosureDetail(
        version = detail.version,
        key = detail.key,
        groupId = detail.groupId,
        standingId = detail.standingId,
        text = previous?.text?.takeIf { previous.key == detail.key && it.version == text.version } ?: text.toUi(),
        canAcknowledge = detail.canAcknowledge,
        acknowledging = detail.acknowledging,
        acknowledgedAtMillis = detail.acknowledgedAtMillis,
        acknowledgedDeviceName = detail.acknowledgedDeviceName,
    )
}
