package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarStoragePairingRow
import com.bringyour.sdk.SidecarStoragePairingSnapshot
import com.bringyour.sdk.SidecarStoragePairingViewController

/** Paired devices (sdk, sidecar_storage_pairing_view_controller.go). */
@Immutable
internal data class StoragePairUi(
    val read: PageRead,
    val canPair: Boolean = true,
    // why not, an Sdk.SidecarPairingReason*
    val reasonId: String = "",
    // devices can be picked now
    val open: Boolean = false,
    val opening: Boolean = false,
    val rows: KitWindow<PairedDevice>,
    // the row whose act is out
    val actingKey: String = "",
    // the number both devices show
    val number: PairNumber? = null,
    val noticeId: String = "",
    val noticeText: String = "",
)

/** One pairing, or a device to pair with. [groupId] is an Sdk.SidecarPairingGroup*, [actionId] an Sdk.SidecarPairingAction*. */
@Immutable
internal data class PairedDevice(
    override val key: String,
    val groupId: String,
    val name: String,
    val stateId: String = "",
    val actionId: String = "",
    val sinceMillis: Long = 0,
    val confirmed: Boolean = false,
    val receivesMail: Boolean = false,
    val endingWaits: Boolean = false,
) : KitRowValue {
    override val group: String get() = groupId
}

/** [version] is what a confirmation names: the number that was shown, and no other. */
@Immutable
internal data class PairNumber(val version: Long, val key: String, val deviceName: String, val text: String)

internal fun storagePairController(controller: SidecarStoragePairingViewController) =
    object : KitController<SidecarStoragePairingSnapshot, StoragePairUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStoragePairingSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarStoragePairingSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStoragePairingSnapshot, previous: StoragePairUi?): StoragePairUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, ::pairedDevice)
            return StoragePairUi(
                read = snapshot.read.toPage(),
                canPair = snapshot.canPair,
                reasonId = snapshot.reasonId,
                open = snapshot.open,
                opening = snapshot.opening,
                rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                actingKey = snapshot.actingKey,
                number = snapshot.number?.let { PairNumber(it.version, it.key, it.deviceName, it.numberText) },
                noticeId = snapshot.noticeId,
                noticeText = snapshot.noticeText,
            )
        }
    }

private fun pairedDevice(row: SidecarStoragePairingRow) = PairedDevice(
    key = row.key,
    groupId = row.groupId,
    name = row.deviceName,
    stateId = row.stateId,
    actionId = row.actionId,
    sinceMillis = row.sinceMillis,
    confirmed = row.confirmed,
    receivesMail = row.receivesMail,
    endingWaits = row.endingWaits,
)
