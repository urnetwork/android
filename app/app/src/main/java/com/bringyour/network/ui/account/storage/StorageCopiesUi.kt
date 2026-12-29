package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarStorageCopiesSnapshot
import com.bringyour.sdk.SidecarStorageCopiesViewController

/** The devices that keep a full copy of the network's storage (sdk, sidecar_storage_copies_view_controller.go). */
@Immutable
internal data class StorageCopiesUi(
    val read: PageRead,
    // false where URnetwork keeps the storage: there is nothing to add then
    val offered: Boolean = false,
    val holderName: String = "",
    // an Sdk.SidecarStorageHolder*
    val holderKindId: String = "",
    // 0 while the holder is online
    val awaySinceMillis: Long = 0,
    val holderRemoved: Boolean = false,
    // an enclave that may only be locked: no copy takes its place until the person said that it is gone
    val holderLocked: Boolean = false,
    val rows: List<StorageCopyRow> = emptyList(),
    // an Sdk.SidecarStorageTakeOver*, and the device that takes the holder's place
    val takeOverId: String = "",
    val takeOverName: String = "",
    // the lost device, while the storage is at takeOverName already and it is still in the network
    val takeOverOldName: String = "",
    // an Sdk.SidecarSignOutHint*: what the lost device's removal does to its app
    val signOutHintId: String = "",
    val takingOver: StorageBringing = StorageBringing(),
    // the question whether a copy takes the holder's place, null while none is asked
    val question: StorageTakeOverQuestion? = null,
    // the Sdk.SidecarStorageCopyAction* that is under way, and its row
    val actId: String = "",
    val actKey: String = "",
    // an Sdk.SidecarStorageNotice*, with the core's words
    val noticeId: String = "",
    val noticeText: String = "",
)

/** What is lost where a copy takes the holder's place. [version] is what the person's yes names. */
@Immutable
internal data class StorageTakeOverQuestion(
    val version: Long,
    val deviceName: String,
    val oldName: String,
    // the copy is as of then, 0 for one that never came to its end
    val currentAtMillis: Long = 0,
    // false while the holder's list and the copy's are being compared
    val missingKnown: Boolean = false,
    val missingCount: Long = 0,
    val missingNames: List<String> = emptyList(),
    val moreCount: Long = 0,
    val canConfirm: Boolean = false,
    // as the page's own
    val signOutHintId: String = "",
)

/** One device and its copy. [groupId] is an Sdk.SidecarStorageCopyGroup*, [stateId] an Sdk.SidecarStorageCopy*. */
@Immutable
internal data class StorageCopyRow(
    val key: String,
    val groupId: String,
    val deviceName: String,
    val thisDevice: Boolean = false,
    val stateId: String = "",
    val doneByteCount: Long = 0,
    val totalByteCount: Long = 0,
    // repositories that the device may not read, and so doesn't hold
    val unreadCount: Long = 0,
    // what the copy holds is as of then, 0 before its first pass
    val currentAtMillis: Long = 0,
    // an Sdk.SidecarStorageCopyAction*
    val actionId: String = "",
    // beside taking the holder's place, which goes first
    val canRemove: Boolean = false,
)

internal fun storageCopiesController(controller: SidecarStorageCopiesViewController) =
    object : KitController<SidecarStorageCopiesSnapshot, StorageCopiesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageCopiesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarStorageCopiesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageCopiesSnapshot, previous: StorageCopiesUi?) = StorageCopiesUi(
            read = snapshot.read.toPage(),
            offered = snapshot.offered,
            holderName = snapshot.holderName,
            holderKindId = snapshot.holderKindId,
            awaySinceMillis = snapshot.awaySinceMillis,
            holderRemoved = snapshot.holderRemoved,
            holderLocked = snapshot.holderLocked,
            rows = sdkValues(snapshot.rows.len(), snapshot.rows::get) { row ->
                StorageCopyRow(
                    row.key, row.groupId, row.deviceName, row.thisDevice, row.stateId, row.doneByteCount, row.totalByteCount,
                    row.unreadCount, row.currentAtMillis, row.actionId, row.canRemove,
                )
            },
            takeOverId = snapshot.takeOverId,
            takeOverName = snapshot.takeOverName,
            takeOverOldName = snapshot.takeOverOldName,
            signOutHintId = snapshot.signOutHintId,
            takingOver = StorageBringing(snapshot.doneByteCount, snapshot.totalByteCount, snapshot.waitsId),
            question = snapshot.takeOverQuestion?.let { asks ->
                StorageTakeOverQuestion(
                    asks.questionVersion, asks.deviceName, asks.oldName, asks.currentAtMillis, asks.missingKnown, asks.missingCount,
                    sdkValues(asks.missingNames.len(), asks.missingNames::get) { it }, asks.moreCount, asks.canConfirm, snapshot.signOutHintId,
                )
            },
            actId = snapshot.actId,
            actKey = snapshot.actKey,
            noticeId = snapshot.noticeId,
            noticeText = snapshot.noticeText,
        )
    }
