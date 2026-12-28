package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageExport
import com.bringyour.sdk.SidecarStorageSnapshot
import com.bringyour.sdk.SidecarStorageViewController
import com.bringyour.sdk.SidecarStorageWhere

/** Account > Storage (sdk, sidecar_storage_view_controller.go). */
@Immutable
internal data class StorageUi(
    val read: PageRead,
    // null when the storage does not say enough of it
    val where: StoragePlace? = null,
    // the plan isn't known yet, so nothing failed
    val whereNotKnown: Boolean = false,
    // the changes made here that the storage didn't take, which wait for the person
    val unsentCount: Long = 0,
    // an Sdk.SidecarStorageJoin*: where bringing in the files that this phone has beside its network's storage stands, "" for none
    val joinStateId: String = "",
    // which device holds the network's storage, an Sdk.SidecarStorageHolder* and its name
    val joinHolderKindId: String = "",
    val joinHolderName: String = "",
    val canBringBack: Boolean = false,
    val canKeepCopies: Boolean = false,
    val copyCount: Long = 0,
    // an Sdk.SidecarStorageNotOpen*: why the storage that this phone is to hold isn't open, "" for none
    val notOpenId: String = "",
    // this phone started over and goes on in the storage of the device that where names
    val joinedAfterStartOver: Boolean = false,
    val part: StoragePart? = null,
    // null while something else says more, as that this phone changes over to the network's store
    val sync: StorageSync? = null,
    val moving: StorageMoving? = null,
    val fullHolderName: String = "",
    // null where this phone's store goes into no backup, which is then not spoken of
    val backup: StorageBackup? = null,
    val keysMissing: Boolean = false,
    val canPair: Boolean = false,
    val pairedCount: Long = 0,
    val canChooseIndexer: Boolean = false,
    // a person on Pro may move it to URnetwork, and what of the plan's size there it takes, 0 while none is known
    val canMoveToHosted: Boolean = false,
    // from URnetwork to this phone, and from the device that holds it to another one
    val canMoveHome: Boolean = false,
    val canMoveToDevice: Boolean = false,
    // what becomes of the files at URnetwork since the plan ended, null while there is nothing to say
    val planEnd: StoragePlanEnd? = null,
    val hostedByteCount: Long = 0,
    val includedByteCount: Long = 0,
    val canExport: Boolean = false,
    val exportWaitsForName: String = "",
    val export: StorageExport? = null,
    val partsUnread: Boolean = false,
    // the git repositories, which this page reads and makes by themselves
    val repositories: RepositoriesUi? = null,
    // an Sdk.SidecarStorageAct*, being saved
    val actId: String = "",
    // an Sdk.SidecarStorageNotice*, with the core's words
    val noticeId: String = "",
    val noticeText: String = "",
    // an Sdk.SidecarStorageApart*, why this device is apart from its network's storage, "" for no reason
    val apartId: String = "",
    // of SidecarStorageApartSomeLeft: what wasn't added, and how many more
    val apartNames: List<String> = emptyList(),
    val apartMoreCount: Long = 0,
)

/** Where the network's data lives. [id] is an Sdk.SidecarStorageWhere*. */
@Immutable
internal data class StoragePlace(
    val id: String,
    val holderName: String = "",
    val providerName: String = "",
    val cloudId: String = "",
    val accountName: String = "",
    val endsAtMillis: Long = 0,
    val graceEndsAtMillis: Long = 0,
)

/** This phone changes over to the network's store. [stateId] is an Sdk.SidecarStorageMoving*. */
@Immutable
internal data class StorageMoving(val stateId: String, val holderName: String = "")

/** What of it this device holds. [id] is an Sdk.SidecarStoragePart*; a cap of 0 is none. */
@Immutable
internal data class StoragePart(
    val id: String,
    val usedByteCount: Long = 0,
    val capByteCount: Long = 0,
    val diskByteCount: Long = 0,
    val diskFreeByteCount: Long = 0,
    // the caps to choose from, smallest first and none before them (ST4)
    val capChoices: List<Long> = emptyList(),
    // a cache's own size can be had back, which is Sdk.SidecarStorageCapUsual
    val hasUsualCap: Boolean = false,
)

@Immutable
internal data class StorageSync(
    val stateId: String,
    val holderName: String,
    val queuedCount: Long,
    // an Sdk.SidecarStorageWaits*, where one cause holds all of them up
    val waitsId: String = "",
)

@Immutable
internal data class StorageBackup(val on: Boolean, val applied: Boolean)

/** The export this app runs or the last it ran. [stateId] is an Sdk.SidecarStorageExport*. */
@Immutable
internal data class StorageExport(
    val stateId: String,
    val objectCount: Long = 0,
    val byteCount: Long = 0,
    val errorText: String = "",
    // what the store's own disk didn't give, which the export lacks
    val leftOutCount: Long = 0,
)

internal fun storageController(controller: SidecarStorageViewController) =
    object : KitController<SidecarStorageSnapshot, StorageUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarStorageSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageSnapshot, previous: StorageUi?) = StorageUi(
            read = snapshot.read.toPage(),
            where = snapshot.where?.let(::storagePlace),
            part = snapshot.part?.let { part ->
                val choices = part.capChoices
                StoragePart(
                    part.id, part.usedByteCount, part.capByteCount, part.diskByteCount, part.diskFreeByteCount,
                    sdkValues(choices.len(), choices::get) { it }, part.hasUsualCap,
                )
            },
            sync = snapshot.sync?.let { StorageSync(it.stateId, it.holderName, it.queuedCount, it.waitsId) },
            moving = snapshot.moving?.let { StorageMoving(it.stateId, it.holderName) },
            fullHolderName = snapshot.fullHolderName,
            backup = snapshot.backup?.let { StorageBackup(it.on, it.applied) },
            keysMissing = snapshot.keysMissing,
            canPair = snapshot.canPair,
            pairedCount = snapshot.pairedCount,
            whereNotKnown = snapshot.whereNotKnown,
            unsentCount = snapshot.conflictCount,
            joinStateId = snapshot.joinStateId,
            joinHolderKindId = snapshot.joinHolderKindId,
            joinHolderName = snapshot.joinHolderName,
            canBringBack = snapshot.canBringBack,
            canKeepCopies = snapshot.canKeepCopies,
            copyCount = snapshot.copyCount,
            notOpenId = snapshot.notOpenId,
            joinedAfterStartOver = snapshot.joinedAfterStartOver,
            canChooseIndexer = snapshot.canChooseIndexer,
            canMoveToHosted = snapshot.canMoveToHosted,
            canMoveHome = snapshot.canMoveHome,
            canMoveToDevice = snapshot.canMoveToDevice,
            planEnd = storagePlanEnd(snapshot.planEnd),
            hostedByteCount = snapshot.hostedByteCount,
            includedByteCount = snapshot.includedByteCount,
            canExport = snapshot.canExport,
            exportWaitsForName = snapshot.exportWaitsForName,
            export = snapshot.export?.let(::storageExport),
            partsUnread = snapshot.unreadPartIds.len() != 0L,
            repositories = snapshot.repositories?.let(::repositoriesUi),
            actId = snapshot.actId,
            noticeId = snapshot.noticeId,
            noticeText = snapshot.noticeText,
            apartId = snapshot.apartId,
            apartNames = snapshot.apartNames?.let { names -> sdkValues(names.len(), names::get) { it } }.orEmpty(),
            apartMoreCount = snapshot.apartMoreCount,
        )
    }

private fun storagePlace(where: SidecarStorageWhere) = StoragePlace(
    id = where.id,
    holderName = where.holderName,
    providerName = where.providerName,
    cloudId = where.cloudId,
    accountName = where.accountName,
    endsAtMillis = where.endsAtMillis,
    graceEndsAtMillis = where.graceEndsAtMillis,
)

private fun storageExport(export: SidecarStorageExport): StorageExport {
    // an export that is over says what it wrote and what was in the folder already, and no longer what it listed
    val byteCount = if (export.stateId == Sdk.SidecarStorageExportDone) export.writtenByteCount + export.keptByteCount else export.byteCount
    return StorageExport(export.stateId, export.objectCount, byteCount, export.errorText, export.leftOutCount)
}
