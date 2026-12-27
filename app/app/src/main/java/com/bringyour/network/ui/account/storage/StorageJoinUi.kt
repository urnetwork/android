package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageJoinSnapshot
import com.bringyour.sdk.SidecarStorageJoinViewController

/** Bringing this phone's files into its network's storage (sdk, sidecar_storage_join_view_controller.go). */
@Immutable
internal data class StorageJoinUi(
    val read: PageRead,
    // an Sdk.SidecarStorageJoin*
    val stateId: String = "",
    // an Sdk.SidecarStorageHolder*, which holds the network's storage
    val holderKindId: String = "",
    val holderName: String = "",
    // both devices show the same three lines, and the answer names which of them the person saw
    val numberText: String = "",
    val numberVersion: Long = 0,
    val canAnswer: Boolean = false,
    val parts: List<StorageBroughtPart> = emptyList(),
    val names: List<StorageBroughtName> = emptyList(),
    val readers: List<StorageReaders> = emptyList(),
    val stays: List<StorageStayed> = emptyList(),
    val bringing: StorageBringing = StorageBringing(),
    // an Sdk.SidecarStorageJoinAct*, and the row it is for
    val actId: String = "",
    val actKey: String = "",
    // an Sdk.SidecarStorageNotice*, with the core's words
    val noticeId: String = "",
    val noticeText: String = "",
)

/** What comes along. [kindId] is an Sdk.SidecarStorageBrought*. */
@Immutable
internal data class StorageBroughtPart(val kindId: String, val count: Long, val byteCount: Long)

/** A thing whose name is taken there, and the name it gets. */
@Immutable
internal data class StorageBroughtName(val name: String, val asName: String)

/** The people who could read [name] there: the person says yes to them first. What has no name is an Sdk.SidecarStorageBrought*, [kindId]. */
@Immutable
internal data class StorageReaders(
    val key: String,
    val name: String,
    val people: List<String>,
    val moreCount: Long = 0,
    val kindId: String = Sdk.SidecarStorageBroughtRepositories,
)

/** [reasonId] is an Sdk.SidecarStorageStays*, and [kindId] as for [StorageReaders]. */
@Immutable
internal data class StorageStayed(
    val name: String,
    val reasonId: String,
    val key: String = "",
    val kindId: String = Sdk.SidecarStorageBroughtRepositories,
    // it can come after all, by its key
    val canBring: Boolean = false,
)

internal fun storageJoinController(controller: SidecarStorageJoinViewController) =
    object : KitController<SidecarStorageJoinSnapshot, StorageJoinUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageJoinSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarStorageJoinSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageJoinSnapshot, previous: StorageJoinUi?) = StorageJoinUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            holderKindId = snapshot.holderKindId,
            holderName = snapshot.holderName,
            numberText = snapshot.numberText,
            numberVersion = snapshot.numberVersion,
            canAnswer = snapshot.canAnswer,
            parts = sdkValues(snapshot.parts.len(), snapshot.parts::get) { StorageBroughtPart(it.kindId, it.count, it.byteCount) },
            names = sdkValues(snapshot.names.len(), snapshot.names::get) { StorageBroughtName(it.name, it.asName) },
            readers = sdkValues(snapshot.readers.len(), snapshot.readers::get) { readers ->
                StorageReaders(
                    readers.key, readers.name, sdkValues(readers.peopleNames.len(), readers.peopleNames::get) { it }, readers.moreCount, readers.kindId,
                )
            },
            stays = sdkValues(snapshot.stays.len(), snapshot.stays::get) { StorageStayed(it.name, it.reasonId, it.key, it.kindId, it.canBring) },
            bringing = StorageBringing(snapshot.doneByteCount, snapshot.totalByteCount, snapshot.waitsId),
            actId = snapshot.actId,
            actKey = snapshot.actKey,
            noticeId = snapshot.noticeId,
            noticeText = snapshot.noticeText,
        )
    }
