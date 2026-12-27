package com.bringyour.network.ui.account.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.team.teamProjectsController
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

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

    // the join of the network's store, which the sdk's page doesn't say yet
    val join = sidecarPage(host, access, { sidecar, _ -> StorageJoinController(sidecar) }, { it })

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
