package com.bringyour.network.ui.account.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.team.teamProjectsController
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageJoinViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
internal class StorageViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    @ApplicationContext context: Context,
) : ViewModel() {
    val hostState = host.state
    val storage = sidecarPage(
        host, access, { sidecar, api -> sidecar.openStorageViewController(api) }, ::storageController, isLoading = { it.read.isLoading },
    )

    // who may open one of the person's repositories, once the page of one was opened
    val projects by lazy {
        sidecarPage(host, access, { sidecar, api -> sidecar.openTeamProjectsViewController(api) }, ::teamProjectsController, isLoading = { it.read.isLoading })
    }

    // what an earlier sign-out left here
    val left = sidecarPage(host, access, { sidecar, _ -> sidecar.openKeptStorageViewController() }, ::leftStorageController, enrolled = false)
    private val resolver: ContentResolver = context.contentResolver

    // the readable copy, for the row's line: this counts nothing
    val takeout = takeoutPage(host, access, resolver)

    /** Exports into the folder the person picked, which the app may write until they take it back. */
    fun export(folder: Uri) {
        val grant = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(folder, grant) }
        access.sidecar.value?.storage()?.setFolders(DocumentFolders(resolver))
        storage.controller?.startExport(folder.toString())
    }
}

@HiltViewModel
internal class OldVersionsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state

    // nothing is kept over a background: a check that was left is made again
    val versions = sidecarPage(host, access, { sidecar, api -> sidecar.openOldVersionsViewController(api) }, ::oldVersionsController)
}

@HiltViewModel
internal class StoragePairViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val pairings = sidecarPage(
        host, access, { sidecar, api -> sidecar.openStoragePairingViewController(api) }, ::storagePairController,
    )
}

@HiltViewModel
internal class StorageMoveViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val moves = sidecarPage(
        host, access, { sidecar, api -> sidecar.openStorageMoveViewController(api) }, ::storageMoveController, isLoading = { it.read.isLoading },
    )
}

@HiltViewModel
internal class StorageJoinViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val join = sidecarPage(
        host, access, { sidecar, api -> sidecar.openStorageJoinViewController(api) }, ::storageJoinController, isLoading = { it.read.isLoading },
    )
}

/**
 * The first time the app opens and Storage asks for the files that this phone
 * has of its own, the page of it opens by itself, once for a network on this
 * phone. After that Account > Storage has its row.
 */
@HiltViewModel
internal class StorageJoinFirstViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val shown = context.getSharedPreferences("storage_join_first", Context.MODE_PRIVATE)

    /** The open page, null while nothing is asked. */
    var join: SidecarPage<*, SidecarStorageJoinViewController, StorageJoinUi>? by mutableStateOf(null)
        private set

    init {
        viewModelScope.launch {
            val asks = sidecarPage(
                viewModelScope, host, access, { sidecar, api -> sidecar.openStorageViewController(api) }, ::storageController, isLoading = { it.read.isLoading },
            ).use { storage ->
                // it is watched only while it may still come to a question
                snapshotFlow { storage.current }.filterNotNull()
                    .first { it.joinFirst || it.read.shown.body == KitBody.Content && it.joinStateId !in unsettled }
                    .joinFirst
            }
            val network = access.sidecar.value?.let(access::teamNetworkId) ?: return@launch
            if (!asks || shown.getBoolean(network, false)) return@launch
            shown.edit().putBoolean(network, true).apply()
            join = sidecarPage(
                viewModelScope, host, access, { sidecar, api -> sidecar.openStorageJoinViewController(api) }, ::storageJoinController,
                isLoading = { it.read.isLoading },
            )
        }
    }

    fun close() {
        join?.close()
        join = null
    }

    override fun onCleared() = close()

    private companion object {
        val unsettled = setOf(Sdk.SidecarStorageJoinLooking, Sdk.SidecarStorageJoinAway)
    }
}

@HiltViewModel
internal class StorageCopiesViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val copies = sidecarPage(
        host, access, { sidecar, api -> sidecar.openStorageCopiesViewController(api) }, ::storageCopiesController, isLoading = { it.read.isLoading },
    )
}

@HiltViewModel
internal class StorageBringBackViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    @ApplicationContext context: Context,
    private val saved: SavedStateHandle,
) : ViewModel(), StorageBringBackActions {
    val hostState = host.state
    val code = TypedCode()

    /** What was typed isn't a recovery code. Which word is wrong isn't said. */
    var wordsWrong by mutableStateOf(false)
        private set

    val back = sidecarPage(
        host, access, { sidecar, api -> sidecar.openStorageBringBackViewController(api) }, ::storageBringBackController, isLoading = { it.read.isLoading },
    )
    private val picked = PickedFiles(context)

    // what the open controller still has to check. A picker is a background, which closes the Sidecar and what it had
    // checked with it, so the next one checks the same again
    private var unchecked: String? by mutableStateOf(null)

    init {
        viewModelScope.launch {
            snapshotFlow { back.controller }.distinctUntilChanged().collect { if (it != null) unchecked = saved[PICKED] }
        }
        viewModelScope.launch {
            snapshotFlow { Triple(back.controller, back.current, unchecked) }.collect { (controller, ui, dir) ->
                if (controller != null && ui != null && dir != null && ui.read.shown.body == KitBody.Content && ui.actId.isEmpty()) {
                    unchecked = null
                    // one that it still has open goes on by itself
                    if (ui.stateId == Sdk.SidecarStorageBringBackPick && ui.canPick) controller.check(dir)
                }
            }
        }
        viewModelScope.launch {
            // the words did their part, or are asked for anew
            snapshotFlow { back.snapshot?.stateId }.distinctUntilChanged().drop(1).collect { if (it != Sdk.SidecarStorageBringBackWords) code.clear() }
        }
        viewModelScope.launch {
            // what is still to be checked again keeps its access, though nothing holds it now
            snapshotFlow { back.current?.takeIf { it.read.shown.body == KitBody.Content }?.holdsFolder }.collect { letGoOf(it) }
        }
        viewModelScope.launch { snapshotFlow { code.text }.drop(1).collect { wordsWrong = false } }
    }

    override fun pickFolder(folder: Uri) = pick(folder.toString())

    override fun pickFiles(files: List<Uri>) = pick(filesDir(files))

    private fun letGoOf(held: Boolean?) {
        if (held == false && saved.get<String>(PICKED) == null) picked.letGo()
    }

    /** The person is done with what they picked. One that is still read is let go of once it isn't. */
    private fun forget() {
        saved.remove<String>(PICKED)
        letGoOf(back.current?.holdsFolder)
    }

    private fun pick(dir: String) {
        picked.take(dir)
        saved[PICKED] = dir
        unchecked = dir
    }

    override fun open() {
        back.controller?.let { wordsWrong = !it.open(code.text) }
    }

    override fun choose(key: String, on: Boolean) {
        back.controller?.choose(key, on)
    }

    override fun chooseAll(on: Boolean) {
        back.controller?.chooseAll(on)
    }

    override fun bring() {
        back.controller?.bring()
    }

    override fun cancel() {
        forget()
        back.controller?.cancel()
    }

    override fun giveUp() {
        forget()
        back.controller?.giveUp()
    }

    override fun done() {
        forget()
        back.controller?.done()
    }

    override fun refresh() {
        back.controller?.refresh()
    }

    override fun dismissNotice() {
        back.controller?.dismissNotice()
    }

    override fun onCleared() = code.clear()

    private companion object {
        const val PICKED = "picked"
    }
}
