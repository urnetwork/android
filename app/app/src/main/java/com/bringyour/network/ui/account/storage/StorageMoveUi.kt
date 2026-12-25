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
import com.bringyour.sdk.SidecarStorageMovePlace
import com.bringyour.sdk.SidecarStorageMoveRepoRow
import com.bringyour.sdk.SidecarStorageMoveSnapshot
import com.bringyour.sdk.SidecarStorageMoveViewController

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
    val needNanoUsd: Long = 0,
    val canUseMobileData: Boolean = false,
    // this app does the moving, so it goes on only while the app is open
    val keepOpen: Boolean = false,
    // why a move to URnetwork can't be begun, an Sdk.SidecarStorageMoveBlocked*, and the device that is about
    val blockedId: String = "",
    val blockedName: String = "",
    // the space this device lacks for it, 0 when not known
    val needByteCount: Long = 0,
    // the person's devices whose own storage doesn't come along
    val stayNames: List<String> = emptyList(),
    // another admin has to approve it too
    val needsSecond: Boolean = false,
    // what the storage costs a month there, 0 for nothing or not known
    val monthNanoUsd: Long = 0,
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
    needNanoUsd = move.needNanoUsd,
    canUseMobileData = move.canUseMobileData,
    keepOpen = move.keepOpen,
    blockedId = move.blockedId,
    blockedName = move.blockedName,
    needByteCount = move.needByteCount,
    stayNames = move.stayNames?.let { names -> sdkValues(names.len(), names::get) { it } }.orEmpty(),
    needsSecond = move.needsSecond,
    monthNanoUsd = move.monthNanoUsd,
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
