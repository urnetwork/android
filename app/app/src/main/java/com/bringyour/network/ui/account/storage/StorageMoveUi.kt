package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageMove
import com.bringyour.sdk.SidecarStorageMoveClash
import com.bringyour.sdk.SidecarStorageMoveDeviceRow
import com.bringyour.sdk.SidecarStorageMovePlace
import com.bringyour.sdk.SidecarStorageMoveRepoRow
import com.bringyour.sdk.SidecarStorageMoveSnapshot
import com.bringyour.sdk.SidecarStorageMoveViewController
import com.bringyour.sdk.StringList

// a move's reason and why one failed, as the core names them (SidecarStorageMove.ReasonId, ErrorId)
internal const val MOVE_REASON_UPGRADE = "upgrade"
internal const val MOVE_ERROR_NO_ROOM = "STORAGE_NO_ROOM"
internal const val MOVE_ERROR_REFUSED = "STORAGE_REFUSED"

/** Moving storage (sdk, sidecar_storage_move_view_controller.go). */
@Immutable
internal data class StorageMoveUi(
    val read: PageRead,
    // the moves that stand: more than one is chosen among
    val moves: List<MoveChoice> = emptyList(),
    val move: Move? = null,
    val clash: MoveClash? = null,
    val repos: KitWindow<MoveRepo>,
    // an Sdk.SidecarStorageMoveAct*
    val actId: String = "",
    val noticeId: String = "",
    val noticeText: String = "",
)

/** A store as a move names it. [storeId] is an Sdk.SidecarStorageStore*. */
@Immutable
internal data class MovePlace(val key: String, val storeId: String, val name: String)

@Immutable
internal data class MoveChoice(val key: String, val from: MovePlace, val to: MovePlace?, val byteCount: Long)

/** The move that is shown. [stepId] is an Sdk.SidecarStorageMoveStep*, and [planVersion] what a yes names. */
@Immutable
internal data class Move(
    val key: String,
    val stepId: String,
    val from: MovePlace,
    val to: MovePlace? = null,
    val places: List<MovePlace> = emptyList(),
    val planVersion: Long = 0,
    val repoCount: Long = 0,
    val byteCount: Long = 0,
    // -1 when not known
    val roomByteCount: Long = -1,
    val noRoom: Boolean = false,
    val remainingMillis: Long = 0,
    val movedRepoCount: Long = 0,
    val movedByteCount: Long = 0,
    val nowRepoName: String = "",
    val nowFreeing: Boolean = false,
    val skippedRepoCount: Long = 0,
    val elsewhereRepoCount: Long = 0,
    val openClashCount: Long = 0,
    val readmitCount: Long = 0,
    // the device that does the moving, "" for this one, and when our servers last heard from it, 0 when not known
    val doneByName: String = "",
    val doneByPhone: Boolean = false,
    val heardAtMillis: Long = 0,
    // what it waits for, an Sdk.SidecarStorageMoveWaitsFor*, and the credit that is missing
    val waitsForId: String = "",
    // the session it waits for among so many, or the removed device it asks about
    val waitsForName: String = "",
    val waitsForCount: Long = 0,
    val needNanoUsd: Long = 0,
    val canUseMobileData: Boolean = false,
    // this app does the moving, so it goes on only while the app is open
    val keepOpen: Boolean = false,
    // each device that brings a storage in, this one first, and at the offer each that gets full access
    val devices: List<MoveDevice> = emptyList(),
    // what is done while files move, an Sdk.SidecarStorageMovePhase*
    val phaseId: String = "",
    // at the offer the plan it is for, an Sdk.SidecarStorageMovePlan*
    val planId: String = "",
    // why a move to URnetwork can't be begun, an Sdk.SidecarStorageMoveBlocked*, and the device that is about
    val blockedId: String = "",
    val blockedName: String = "",
    // the space this device lacks for it, 0 when not known
    val needByteCount: Long = 0,
    // another admin has to approve it too
    val needsSecond: Boolean = false,
    // what the plan includes there, and what the storage above it costs a month, 0 for nothing or not known
    val includedByteCount: Long = 0,
    val monthNanoUsd: Long = 0,
    // what this device's trash loses by it, and which of its agents have to be connected again
    val trashNames: List<String> = emptyList(),
    val reconnectNames: List<String> = emptyList(),
    // those of them that can't deliver into this device's folders until then
    val depositingNames: List<String> = emptyList(),
    // step ask: who can read this device's folders once they're there, by the network's rules
    val readerNames: List<String> = emptyList(),
    // while it waits: the repo whose changes wait too, "" for none
    val closedName: String = "",
    // step lost: what the device brought that can't be kept, which the next yes gives up
    val left: List<MoveLeft> = emptyList(),
    // step lost: the devices that have to be on before the core can say what can't be kept
    val turnOn: List<MoveTurnOn> = emptyList(),
    // what stays here because it couldn't be read or compared
    val keptByteCount: Long = 0,
    // why Support is offered, "" where the person or time can help it
    val supportId: String = "",
    // going on without the device could lose changes to the network too
    val lostChanges: Boolean = false,
    val graceEndsAtMillis: Long = 0,
    val canStart: Boolean = false,
    val canPause: Boolean = false,
    val canResume: Boolean = false,
    // why this device can't run it, an Sdk.SidecarStorageMoveNotHere*, "" where it can
    val notHereId: String = "",
    val reasonId: String = "",
    val errorId: String = "",
    val errorText: String = "",
)

/** One device's part of a move to URnetwork. [stateId] is an Sdk.SidecarStorageMoveDevice*, and [name] "" for this phone. */
@Immutable
internal data class MoveDevice(
    val key: String,
    val name: String = "",
    val stateId: String = "",
    // an Sdk.SidecarStorageMoveWaitsFor*
    val waitsForId: String = "",
    // 0 for not known
    val byteCount: Long = 0,
    val movedByteCount: Long = 0,
    val isThisDevice: Boolean = false,
    // the person's yes gives this paired device full access, and when it was paired, 0 for not known
    val letsIn: Boolean = false,
    val pairedAtMillis: Long = 0,
)

/** A repo that can't be kept without the lost device: [keyless] where that alone can read it. [name] is "" for one not known here. */
@Immutable
internal data class MoveLeft(val key: String, val name: String = "", val keyless: Boolean = false)

/** A device to turn on, or to remove. [name] is "" and [heardAtMillis] 0 where they aren't known. */
@Immutable
internal data class MoveTurnOn(val name: String = "", val phone: Boolean = false, val heardAtMillis: Long = 0)

/** A repo that meets one of the destination's. [version] is what an answer names. */
@Immutable
internal data class MoveClash(
    val version: Long,
    val number: Long = 1,
    val count: Long = 1,
    val repoName: String,
    val kindId: String = "",
    val reasonId: String = "",
    val byteCount: Long = 0,
    val choiceIds: List<String> = emptyList(),
    val keepBothName: String = "",
    val text: String = "",
)

@Immutable
internal data class MoveRepo(
    override val key: String,
    val name: String,
    val kindId: String = "",
    // an Sdk.SidecarStorageMoveRepo*
    val stateId: String = "",
    val byteCount: Long = 0,
    val text: String = "",
    // changes to it wait until all of it has arrived
    val wholeArrival: Boolean = false,
) : KitRowValue

internal fun storageMoveController(controller: SidecarStorageMoveViewController) =
    object : KitController<SidecarStorageMoveSnapshot, StorageMoveUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageMoveSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarStorageMoveSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageMoveSnapshot, previous: StorageMoveUi?): StorageMoveUi {
            val rows = snapshot.list.rows(previous?.repos?.rows, snapshot.rows::get, ::moveRepo)
            return StorageMoveUi(
                read = snapshot.read.toPage(),
                moves = sdkValues(snapshot.moves.len(), snapshot.moves::get) {
                    MoveChoice(it.key, movePlace(it.from), it.to?.let(::movePlace), it.byteCount)
                },
                move = snapshot.move?.let(::move),
                clash = snapshot.clash?.let(::moveClash),
                repos = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                actId = snapshot.actId,
                noticeId = snapshot.noticeId,
                noticeText = snapshot.noticeText,
            )
        }
    }

private fun movePlace(place: SidecarStorageMovePlace) = MovePlace(place.key, place.storeId, place.name)

private fun move(move: SidecarStorageMove) = Move(
    key = move.key,
    stepId = move.stepId,
    from = movePlace(move.from),
    to = move.to?.let(::movePlace),
    places = sdkValues(move.places.len(), move.places::get, ::movePlace),
    planVersion = move.planVersion,
    repoCount = move.repoCount,
    byteCount = move.byteCount,
    roomByteCount = move.roomByteCount,
    noRoom = move.noRoom,
    remainingMillis = move.remainingMillis,
    movedRepoCount = move.movedRepoCount,
    movedByteCount = move.movedByteCount,
    nowRepoName = move.nowRepoName,
    nowFreeing = move.nowRepoState == Sdk.SidecarStorageMoveRepoFreeing,
    skippedRepoCount = move.skippedRepoCount,
    elsewhereRepoCount = move.elsewhereRepoCount,
    openClashCount = move.openClashCount,
    readmitCount = move.readmitCount,
    doneByName = move.doneByName,
    doneByPhone = move.doneByPhone,
    heardAtMillis = move.heardAtMillis,
    waitsForId = move.waitsForId,
    waitsForName = move.waitsForName,
    waitsForCount = move.waitsForCount,
    needNanoUsd = move.needNanoUsd,
    canUseMobileData = move.canUseMobileData,
    keepOpen = move.keepOpen,
    blockedId = move.blockedId,
    blockedName = move.blockedName,
    needByteCount = move.needByteCount,
    devices = move.devices?.let { devices -> sdkValues(devices.len(), devices::get, ::moveDevice) }.orEmpty(),
    phaseId = move.phaseId,
    planId = move.planId,
    needsSecond = move.needsSecond,
    includedByteCount = move.includedByteCount,
    monthNanoUsd = move.monthNanoUsd,
    trashNames = moveNames(move.trashNames),
    reconnectNames = moveNames(move.reconnectNames),
    depositingNames = moveNames(move.depositingNames),
    readerNames = moveNames(move.readerNames),
    closedName = move.closedName,
    left = move.left?.let { left -> sdkValues(left.len(), left::get) { MoveLeft(it.key, it.name, it.keyless) } }.orEmpty(),
    turnOn = move.turnOn?.let { devices -> sdkValues(devices.len(), devices::get) { MoveTurnOn(it.name, it.phone, it.heardAtMillis) } }.orEmpty(),
    keptByteCount = move.keptByteCount,
    supportId = move.supportId,
    lostChanges = move.lostChanges,
    graceEndsAtMillis = move.graceEndsAtMillis,
    canStart = move.canStart,
    canPause = move.canPause,
    canResume = move.canResume,
    notHereId = move.notHereId,
    reasonId = move.reasonId,
    errorId = move.errorId,
    errorText = move.errorText,
)

private fun moveNames(names: StringList?): List<String> = names?.let { sdkValues(it.len(), it::get) { name -> name } }.orEmpty()

private fun moveDevice(row: SidecarStorageMoveDeviceRow) = MoveDevice(
    key = row.key,
    name = row.name,
    stateId = row.stateId,
    waitsForId = row.waitsForId,
    byteCount = row.byteCount,
    movedByteCount = row.movedByteCount,
    isThisDevice = row.thisDevice,
    letsIn = row.letsIn,
    pairedAtMillis = row.pairedAtMillis,
)

private fun moveClash(clash: SidecarStorageMoveClash) = MoveClash(
    version = clash.version,
    number = clash.number,
    count = clash.count,
    repoName = clash.repoName,
    kindId = clash.kindId,
    reasonId = clash.reasonId,
    byteCount = clash.byteCount,
    choiceIds = sdkValues(clash.choiceIds.len(), clash.choiceIds::get) { it },
    keepBothName = clash.keepBothName,
    text = clash.text,
)

private fun moveRepo(row: SidecarStorageMoveRepoRow) = MoveRepo(row.key, row.name, row.kindId, row.stateId, row.byteCount, row.text, row.wholeArrival)
