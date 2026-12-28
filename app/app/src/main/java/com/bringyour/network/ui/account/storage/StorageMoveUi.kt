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
internal data class MovePlace(
    val key: String,
    val storeId: String,
    val name: String = "",
    val thisDevice: Boolean = false,
    val phone: Boolean = false,
    // the person's cloud computer
    val enclave: Boolean = false,
    // an Sdk.SidecarStorageMoveBlocked*: why it can't be chosen, "" where it can
    val blockedId: String = "",
    // 0 for not known, or for one that is on
    val heardAtMillis: Long = 0,
)

@Immutable
internal data class MoveChoice(val key: String, val from: MovePlace, val to: MovePlace?, val byteCount: Long)

/** The move that is shown. [stepId] is an Sdk.SidecarStorageMoveStep*, and [planVersion] what a press names. */
@Immutable
internal data class Move(
    val key: String,
    val stepId: String,
    val from: MovePlace,
    val to: MovePlace? = null,
    // where it can go, for the person to choose
    val places: List<MovePlace> = emptyList(),
    val planVersion: Long = 0,
    // home, to another device or to URnetwork, an Sdk.SidecarStorageMoveDirection*, "" for two storages that become one
    val directionId: String = "",
    // what the page says and offers, chosen by the sdk
    val lines: List<StorageLine> = emptyList(),
    val buttons: List<StorageButton> = emptyList(),
    val byteCount: Long = 0,
    // -1 when not known
    val roomByteCount: Long = -1,
    val noRoom: Boolean = false,
    val remainingMillis: Long = 0,
    // the device that does the moving, "" for this one
    val doneByName: String = "",
    // what it waits for, an Sdk.SidecarStorageMoveWaitsFor*
    val waitsForId: String = "",
    // this app does the moving, so it goes on only while the app is open
    val keepOpen: Boolean = false,
    // each device that brings a storage in, this one first
    val devices: List<MoveDevice> = emptyList(),
    // the plan it is for, an Sdk.SidecarStorageMovePlan*
    val planId: String = "",
    // step lost: what the device brought that can't be kept, which the next yes gives up
    val left: List<MoveLeft> = emptyList(),
    // step lost: the devices that have to be on before the core can say what can't be kept
    val turnOn: List<MoveTurnOn> = emptyList(),
    // why Support is offered, "" where the person or time can help it
    val supportId: String = "",
    val graceEndsAtMillis: Long = 0,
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

private fun movePlace(place: SidecarStorageMovePlace) = MovePlace(
    key = place.key,
    storeId = place.storeId,
    name = place.name,
    thisDevice = place.thisDevice,
    phone = place.phone,
    enclave = place.enclave,
    blockedId = place.blockedId,
    heardAtMillis = place.heardAtMillis,
)

private fun move(move: SidecarStorageMove) = Move(
    key = move.key,
    stepId = move.stepId,
    from = movePlace(move.from),
    to = move.to?.let(::movePlace),
    places = sdkValues(move.places.len(), move.places::get, ::movePlace),
    planVersion = move.planVersion,
    directionId = move.directionId,
    lines = storageLines(move.lines),
    buttons = storageButtons(move.buttons),
    byteCount = move.byteCount,
    roomByteCount = move.roomByteCount,
    noRoom = move.noRoom,
    remainingMillis = move.remainingMillis,
    doneByName = move.doneByName,
    waitsForId = move.waitsForId,
    keepOpen = move.keepOpen,
    devices = move.devices?.let { devices -> sdkValues(devices.len(), devices::get, ::moveDevice) }.orEmpty(),
    planId = move.planId,
    left = move.left?.let { left -> sdkValues(left.len(), left::get) { MoveLeft(it.key, it.name, it.keyless) } }.orEmpty(),
    turnOn = move.turnOn?.let { devices -> sdkValues(devices.len(), devices::get) { MoveTurnOn(it.name, it.phone, it.heardAtMillis) } }.orEmpty(),
    supportId = move.supportId,
    graceEndsAtMillis = move.graceEndsAtMillis,
)

private fun moveDevice(row: SidecarStorageMoveDeviceRow) = MoveDevice(
    key = row.key,
    name = row.name,
    stateId = row.stateId,
    waitsForId = row.waitsForId,
    byteCount = row.byteCount,
    movedByteCount = row.movedByteCount,
    isThisDevice = row.thisDevice,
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

private fun moveRepo(row: SidecarStorageMoveRepoRow) = MoveRepo(row.key, row.name, row.kindId, row.stateId, row.byteCount, row.text)
