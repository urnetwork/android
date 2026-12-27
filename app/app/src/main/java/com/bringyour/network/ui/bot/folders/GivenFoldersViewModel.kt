package com.bringyour.network.ui.bot.folders

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarGivenFoldersSnapshot
import com.bringyour.sdk.SidecarGivenFoldersViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The folders that the person's agents may use on this phone: the sdk's SidecarGivenFoldersSnapshot. */
@Immutable
internal data class GivenFoldersUi(
    val read: PageRead,
    val folders: List<GivenFolderUi> = emptyList(),
    val busy: Boolean = false,
    // an Sdk.SidecarGivenFolders* value
    val errorId: String = "",
)

@Immutable
internal data class GivenFolderUi(
    val key: String,
    val name: String,
    // whose it is where it isn't the phone's own
    val place: String = "",
    val canWrite: Boolean = false,
    // an Sdk.SidecarGivenFolder* state
    val stateId: String = "",
    val busy: Boolean = false,
)

internal interface GivenFoldersActions {
    fun refresh() = Unit

    /** The folder that the system's picker gave, in the place of the one of [key] where that is given. */
    fun picked(folder: Uri, key: String = "") = Unit
    fun setCanWrite(key: String, canWrite: Boolean) = Unit
    fun remove(key: String) = Unit
    fun dismissError() = Unit
}

private class GivenFoldersController(override val viewController: SidecarGivenFoldersViewController) :
    KitController<SidecarGivenFoldersSnapshot, GivenFoldersUi> {
    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarGivenFoldersSnapshot? = viewController.getSnapshotSince(version)
    override fun version(snapshot: SidecarGivenFoldersSnapshot): Long = snapshot.version
    override fun close() = viewController.close()
    override fun read(snapshot: SidecarGivenFoldersSnapshot, previous: GivenFoldersUi?) = GivenFoldersUi(
        read = snapshot.read.toPage(),
        folders = (0 until snapshot.rows.len()).map { snapshot.rows.get(it) }.map { GivenFolderUi(it.key, it.name, it.place, it.canWrite, it.stateId, it.isBusy) },
        busy = snapshot.isBusy,
        errorId = snapshot.errorId,
    )
}

@HiltViewModel
internal class GivenFoldersViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    sidecarHost: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel(), GivenFoldersActions {
    val host = sidecarHost.state
    val page = sidecarPage(
        sidecarHost, access, { sidecar, api -> sidecar.openGivenFoldersViewController(api) }, ::GivenFoldersController, isLoading = { it.read.isLoading },
    )

    override fun refresh() = act { refresh() }

    override fun picked(folder: Uri, key: String) {
        viewModelScope.launch {
            // another app says what the folder is called, and may take its time
            val (name, place) = withContext(Dispatchers.IO) {
                context.contentResolver.keepGivenFolder(folder)
                Pair(nameOf(folder), placeOf(folder))
            }
            act { if (key.isEmpty()) add(name, place, givenFolderBookmark(folder)) else chooseAgain(key, name, place, givenFolderBookmark(folder)) }
        }
    }

    override fun setCanWrite(key: String, canWrite: Boolean) = act { setCanWrite(key, canWrite) }
    override fun remove(key: String) = act { remove(key) }
    override fun dismissError() = act { dismissError() }

    private inline fun act(action: SidecarGivenFoldersViewController.() -> Unit) {
        page.controller?.action()
    }

    private fun nameOf(tree: Uri): String = runCatching {
        val document = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)) else null
        }
    }.getOrNull().orEmpty()

    private fun placeOf(tree: Uri): String = if (tree.authority == GIVEN_FOLDER_PHONE) "" else runCatching {
        tree.authority?.let { context.packageManager.resolveContentProvider(it, 0) }?.loadLabel(context.packageManager)?.toString()
    }.getOrNull().orEmpty()
}
