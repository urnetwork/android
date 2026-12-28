package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarStorageBringBackSnapshot
import com.bringyour.sdk.SidecarStorageBringBackViewController

/** An export or a takeout brought back into the storage in use (sdk, sidecar_storage_bring_back_view_controller.go). */
@Immutable
internal data class StorageBringBackUi(
    val read: PageRead,
    // an Sdk.SidecarStorageBringBack* of the page
    val stateId: String = "",
    // when what was picked was made, and where, "" where it doesn't say
    val madeAtMillis: Long = 0,
    val deviceName: String = "",
    // things in it from a newer app, which stay out
    val unknownCount: Long = 0,
    // what the store it came from didn't give, which it lacks
    val leftOutCount: Long = 0,
    val admitsAtMillis: Long = 0,
    val rows: List<StorageBackRow> = emptyList(),
    val chosenByteCount: Long = 0,
    val allChosen: Boolean = false,
    val freeByteCount: Long = -1,
    val hasRoom: Boolean = true,
    val canPick: Boolean = false,
    // this device keeps a copy with more than the storage in use
    val canPickCopy: Boolean = false,
    val canOpen: Boolean = false,
    val canBring: Boolean = false,
    val canCancel: Boolean = false,
    val canGiveUp: Boolean = false,
    val canDone: Boolean = false,
    val bringing: StorageBringing = StorageBringing(),
    // an Sdk.SidecarStorageBringBackAct*, and the row it is for
    val actId: String = "",
    val actKey: String = "",
    // an Sdk.SidecarStorageBringBackError*
    val errorId: String = "",
    // an Sdk.SidecarStorageNotice*, with the core's words
    val noticeId: String = "",
    val noticeText: String = "",
    // what was picked is still read, so the app keeps its access to it
    val holdsFolder: Boolean = false,
)

/** One part of what was picked. [stateId] is an Sdk.SidecarStorageBringBack* of a row. */
@Immutable
internal data class StorageBackRow(
    val key: String,
    // an Sdk.SidecarStorageBrought*
    val kindId: String,
    val name: String,
    val stateId: String,
    val count: Long = 0,
    // "" where it keeps its name
    val asName: String = "",
    val chosen: Boolean = false,
    val canChoose: Boolean = false,
    // an Sdk.SidecarStorageStays*, "" where nothing kept it out
    val stayedId: String = "",
)

internal fun storageBringBackController(controller: SidecarStorageBringBackViewController) =
    object : KitController<SidecarStorageBringBackSnapshot, StorageBringBackUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageBringBackSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarStorageBringBackSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageBringBackSnapshot, previous: StorageBringBackUi?) = StorageBringBackUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            madeAtMillis = snapshot.madeAtMillis,
            deviceName = snapshot.deviceName,
            unknownCount = snapshot.unknownCount,
            leftOutCount = snapshot.leftOutCount,
            admitsAtMillis = snapshot.admitsAtMillis,
            rows = sdkValues(snapshot.rows.len(), snapshot.rows::get) { row ->
                StorageBackRow(row.key, row.kindId, row.name, row.stateId, row.count, row.asName, row.chosen, row.canChoose, row.stayedId)
            },
            chosenByteCount = snapshot.chosenByteCount,
            allChosen = snapshot.allChosen,
            freeByteCount = snapshot.freeByteCount,
            hasRoom = snapshot.hasRoom,
            canPick = snapshot.canPick,
            canPickCopy = snapshot.canPickCopy,
            canOpen = snapshot.canOpen,
            canBring = snapshot.canBring,
            canCancel = snapshot.canCancel,
            canGiveUp = snapshot.canGiveUp,
            canDone = snapshot.canDone,
            bringing = StorageBringing(snapshot.doneByteCount, snapshot.totalByteCount, snapshot.waitsId),
            actId = snapshot.actId,
            actKey = snapshot.actKey,
            errorId = snapshot.errorId,
            noticeId = snapshot.noticeId,
            noticeText = snapshot.noticeText,
            holdsFolder = snapshot.holdsFolder,
        )
    }
