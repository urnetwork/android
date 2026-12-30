package com.bringyour.network.ui.account.setup

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.storage.DocumentFolders
import com.bringyour.network.ui.account.storage.OtherHolder
import com.bringyour.network.ui.account.storage.otherHolder
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageRestoreSnapshot
import com.bringyour.sdk.SidecarStorageRestoreViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** An export and the 12 words bring a network's storage back (sidecar_storage_restore_view_controller.go). */
@Immutable
internal data class RestoreUi(
    val read: PageRead,
    // Sdk.SidecarStorageRestore*, "" before the first answer
    val stateId: String,
    // an empty store: the first set-up page offers the way in
    val offered: Boolean = false,
    // a restore has begun and isn't over
    val begun: Boolean = false,
    // the export that was chosen and checked whole
    val export: RestoreExport? = null,
    // while it waits: from when this device may be let in, and until when. 0 for not known
    val admitsAtMillis: Long = 0,
    val lapsesAtMillis: Long = 0,
    // Sdk.SidecarStorageRestoreAct*, "" for none
    val actId: String = "",
    // Sdk.SidecarStorageRestoreError*, "" for none
    val errorId: String = "",
    // how far the check or the restore is, a total of 0 for not known
    val doneByteCount: Long = 0,
    val totalByteCount: Long = 0,
    val canCancel: Boolean = false,
    // of a restore that stopped: its export's day, 0 for not known, and what it wrote here
    val stoppedExportMillis: Long = 0,
    val stoppedByteCount: Long = 0,
    val canGiveUp: Boolean = false,
    // asked after the words at the end, null while nothing is asked
    val otherHolder: OtherHolder? = null,
) {
    val takesExport: Boolean get() = stateId == Sdk.SidecarStorageRestoreReady || stateId == Sdk.SidecarStorageRestoreStopped

    /** Cancel ends the look at a folder. Nothing was written, so no later one looks at it again; a restore goes on with its folder. */
    val cancelDropsFolder: Boolean get() = actId == Sdk.SidecarStorageRestoreActCheck

    /** The person has something to do, rather than a wait or work that runs. */
    val needsPerson: Boolean get() = begun && actId.isEmpty() && stateId != Sdk.SidecarStorageRestoreWaiting
}

@Immutable
internal data class RestoreExport(
    val timeMillis: Long,
    val byteCount: Long,
    val needByteCount: Long,
    // -1 for not known
    val freeByteCount: Long,
    val hasRoom: Boolean,
    val hasCode: Boolean,
    val memberCount: Int,
    val devices: List<RestoreDevice>,
    // if it is restored now
    val admitsAtMillis: Long,
    val lapsesAtMillis: Long,
    // an Sdk.SidecarSignOutHint*: what the restore does to the apps of these devices
    val signOutHintId: String = "",
)

/** A device the export knows. Its name is sealed until this one is let in. */
@Immutable
internal data class RestoreDevice(val id: String, val admittedMillis: Long)

internal fun restoreController(controller: SidecarStorageRestoreViewController) = object : KitController<SidecarStorageRestoreSnapshot, RestoreUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarStorageRestoreSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarStorageRestoreSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarStorageRestoreSnapshot, previous: RestoreUi?) = RestoreUi(
        read = snapshot.read.toPage(),
        stateId = snapshot.stateId,
        offered = snapshot.offered,
        begun = snapshot.begun,
        export = snapshot.export?.let { export ->
            RestoreExport(
                timeMillis = export.timeMillis,
                byteCount = export.byteCount,
                needByteCount = export.needByteCount,
                freeByteCount = export.freeByteCount,
                hasRoom = export.hasRoom,
                hasCode = export.hasCode,
                memberCount = export.memberCount.toInt(),
                devices = sdkValues(export.devices.len(), export.devices::get) { RestoreDevice(it.sidecarId, it.admittedMillis) },
                admitsAtMillis = export.admitsAtMillis,
                lapsesAtMillis = export.lapsesAtMillis,
                signOutHintId = export.signOutHintId,
            )
        },
        admitsAtMillis = snapshot.admitsAtMillis,
        lapsesAtMillis = snapshot.lapsesAtMillis,
        actId = snapshot.actId,
        // its line is said once the dialog is closed
        errorId = if (snapshot.errorId == Sdk.SidecarStorageRestoreErrorOtherHolder && snapshot.otherHolder != null) "" else snapshot.errorId,
        doneByteCount = snapshot.doneByteCount,
        totalByteCount = snapshot.totalByteCount,
        canCancel = snapshot.canCancel,
        stoppedExportMillis = snapshot.stoppedExportMillis,
        stoppedByteCount = snapshot.stoppedByteCount,
        canGiveUp = snapshot.canGiveUp,
        otherHolder = otherHolder(snapshot.otherHolder),
    )
}

@HiltViewModel
internal class RestoreViewModel @Inject constructor(
    host: SidecarHost,
    private val access: SidecarSdkAccess,
    @ApplicationContext context: Context,
    private val saved: SavedStateHandle,
) : ViewModel(), RestoreActions {
    val hostState = host.state
    val code = TypedCode()

    /** What was typed isn't a recovery code. Which word is wrong isn't said. */
    var wordsWrong by mutableStateOf(false)
        private set

    val page = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openStorageRestoreViewController(api) },
        ::restoreController,
        enrolled = false,
        followsEnrollment = false,
    )
    private val resolver: ContentResolver = context.contentResolver

    // the folder that the open controller still has to check. A background closes the Sidecar, and what it had checked is
    // gone then, so the next one checks the same folder. The folder's picker is such a background too
    private var unchecked: String? by mutableStateOf(null)

    init {
        viewModelScope.launch {
            snapshotFlow { page.controller }.distinctUntilChanged().collect { if (it != null) unchecked = saved[FOLDER] }
        }
        viewModelScope.launch {
            snapshotFlow { Triple(page.controller, page.snapshot, unchecked) }.collect { (controller, ui, folder) ->
                if (controller != null && folder != null && ui != null && ui.takesExport && ui.actId.isEmpty()) {
                    unchecked = null
                    // the Sidecar's own: a restore that stopped keeps the store closed, and goes on from this folder
                    access.sidecar.value?.setStorageFolders(DocumentFolders(resolver))
                    controller.check(folder)
                }
            }
        }
        viewModelScope.launch {
            // the words did their part, or are asked for anew
            snapshotFlow { page.snapshot?.stateId?.ifEmpty { null } }.mapNotNull { it }.distinctUntilChanged().drop(1).collect { stateId ->
                if (stateId != Sdk.SidecarStorageRestoreReady && stateId != Sdk.SidecarStorageRestoreStopped) {
                    code.clear()
                    saved.remove<String>(FOLDER)
                }
            }
        }
        viewModelScope.launch { snapshotFlow { code.text }.drop(1).collect { wordsWrong = false } }
    }

    override fun choose(folder: Uri) {
        // for the check after a background, and for the restore that goes on later
        runCatching { resolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        saved[FOLDER] = folder.toString()
        unchecked = folder.toString()
    }

    override fun restore() {
        page.controller?.let { wordsWrong = !it.restore(code.text) }
    }

    override fun goOn() {
        page.controller?.let { wordsWrong = !it.goOn(code.text) }
    }

    override fun cancel() {
        if (page.snapshot?.cancelDropsFolder == true) saved.remove<String>(FOLDER)
        page.controller?.cancel()
    }

    override fun giveUp() {
        page.controller?.giveUp()
    }

    override fun cancelHolderLost() {
        page.controller?.cancelHolderLost()
    }

    override fun confirmHolderLost(key: String) {
        page.controller?.confirmHolderLost(key)
    }

    override fun refresh() {
        page.controller?.refresh()
    }

    override fun onCleared() = code.clear()

    private companion object {
        const val FOLDER = "restore_folder"
    }
}
