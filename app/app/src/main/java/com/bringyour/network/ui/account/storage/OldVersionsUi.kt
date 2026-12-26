package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.run.values
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarOldVersionsChoice
import com.bringyour.sdk.SidecarOldVersionsDeletion
import com.bringyour.sdk.SidecarOldVersionsFolder
import com.bringyour.sdk.SidecarOldVersionsPlace
import com.bringyour.sdk.SidecarOldVersionsRow
import com.bringyour.sdk.SidecarOldVersionsSnapshot
import com.bringyour.sdk.SidecarOldVersionsViewController

/**
 * The versions that each change of a file left (ST19; sdk,
 * sidecar_old_versions_view_controller.go). What deleting them does is
 * checked and said there. Names and paths are other people's words too.
 */
@Immutable
internal data class OldVersionsUi(
    // the places
    val read: PageRead,
    val places: List<OldVersionsPlace> = emptyList(),
    // one may be missing
    val placesUnread: Boolean = false,
    val hasGit: Boolean = false,
    // null while the places are shown
    val folder: OldVersionsFolder? = null,
    // the check of what the person chose, null for none
    val choice: OldVersionsChoice? = null,
    val done: OldVersionsDone? = null,
    // the open place's, the newest first
    val deletions: List<OldVersionsDeletion> = emptyList(),
    val deletionsUnread: Boolean = false,
)

@Immutable
internal data class OldVersionsPlace(val key: String, val name: String, val shortId: String = "", val locked: Boolean = false)

@Immutable
internal data class OldVersionsFolder(
    val place: OldVersionsPlace,
    // counting can take minutes
    val read: PageRead,
    // else the rows are what is there now, without counts
    val counted: Boolean = true,
    // "" is the top
    val path: String = "",
    val parentPath: String = "",
    val byteCount: Long = 0,
    val rows: List<OldVersionsRow> = emptyList(),
    val hasMore: Boolean = false,
)

/** A file or a folder. A count of 0 says nothing. */
@Immutable
internal data class OldVersionsRow(
    val path: String,
    val name: String,
    val isFolder: Boolean = false,
    val fileCount: Long = 0,
    val versionCount: Long = 0,
    // the most that they take
    val byteCount: Long = 0,
    val removed: Boolean = false,
    val dropping: Boolean = false,
)

/** What deleting the old versions of [path] would do. Without a [checkKey] there is no answer, or none that still holds. */
@Immutable
internal data class OldVersionsChoice(
    val path: String,
    val isFolder: Boolean = false,
    val checking: Boolean = false,
    // an Sdk.SidecarOldVersionsError*
    val errorId: String = "",
    // a part was deleted, or waits to be, before the error
    val partly: Boolean = false,
    val checkKey: String = "",
    val files: List<OldVersionsFile> = emptyList(),
    val fileCount: Long = 0,
    val versionCount: Long = 0,
    // 0 for not known
    val oldestAtMillis: Long = 0,
    val newestAtMillis: Long = 0,
    val freedByteCount: Long = 0,
    val sharedByteCount: Long = 0,
    val keptByteCount: Long = 0,
    // changes to deleted files that this device alone has, and that go too
    val unsentCount: Long = 0,
    // Sdk.SidecarOldVersionsStay* values
    val stayIds: List<String> = emptyList(),
    // an Sdk.SidecarOldVersionsWhen*, "" until the person said
    val whenId: String = "",
    // what they type, and besides for now
    val confirmName: String = "",
    val confirmWord: String = "",
    val deleting: Boolean = false,
)

@Immutable
internal data class OldVersionsFile(val path: String, val versionCount: Long, val removed: Boolean = false)

/** The last deletion that was asked for. */
@Immutable
internal data class OldVersionsDone(val path: String, val now: Boolean, val runsAtMillis: Long = 0, val smallFilesStay: Boolean = false)

@Immutable
internal data class OldVersionsDeletion(
    val key: String,
    // an Sdk.SidecarOldVersionsState*
    val stateId: String,
    val runsAtMillis: Long = 0,
    val canStop: Boolean = false,
    // 0 until it ran
    val freedByteCount: Long = 0,
    val paths: List<String> = emptyList(),
    val morePathCount: Long = 0,
    val stopping: Boolean = false,
    val errorId: String = "",
)

/** What the page asks for: each only ever a person's own tap. */
internal interface OldVersionsActions {
    fun refresh() = Unit
    fun openPlace(key: String) = Unit
    fun closePlace() = Unit
    fun openFolder(path: String) = Unit
    fun showMore() = Unit

    /** Checks what deleting would do. It deletes nothing. */
    fun choose(path: String, isFolder: Boolean) = Unit
    fun clearChoice() = Unit
    fun setWhen(whenId: String) = Unit

    /** Whether what was typed, as it was typed, is what the check asks for. */
    fun canDelete(checkKey: String, typedName: String, typedWord: String): Boolean = false

    /** Deletes what the check of [checkKey] listed. */
    fun delete(checkKey: String, typedName: String, typedWord: String) = Unit
    fun clearDone() = Unit
    fun stopDeletion(key: String) = Unit
}

internal fun oldVersionsController(controller: SidecarOldVersionsViewController) = object : KitController<SidecarOldVersionsSnapshot, OldVersionsUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarOldVersionsSnapshot? = controller.snapshot.takeIf { it.version != version }
    override fun version(snapshot: SidecarOldVersionsSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarOldVersionsSnapshot, previous: OldVersionsUi?): OldVersionsUi {
        val places = snapshot.places
        val deletions = snapshot.deletions
        return OldVersionsUi(
            read = snapshot.read.toPage(),
            places = sdkValues(places.len(), places::get) { it.toUi() },
            placesUnread = snapshot.placesUnread,
            hasGit = snapshot.hasGit,
            folder = snapshot.folder?.toUi(),
            choice = snapshot.choice?.toUi(),
            done = snapshot.done?.let { OldVersionsDone(it.path, it.now, it.runsAtMillis, it.smallFilesStay) },
            deletions = sdkValues(deletions.len(), deletions::get) { it.toUi() },
            deletionsUnread = snapshot.deletionsUnread,
        )
    }
}

private fun SidecarOldVersionsPlace.toUi() = OldVersionsPlace(key, name, shortId, locked)

private fun SidecarOldVersionsFolder.toUi(): OldVersionsFolder {
    val found = rows
    return OldVersionsFolder(
        place.toUi(), read.toPage(), counted, path, parentPath, byteCount, sdkValues(found.len(), found::get) { it.toUi() }, hasMore,
    )
}

private fun SidecarOldVersionsRow.toUi() = OldVersionsRow(path, name, isFolder, fileCount, versionCount, byteCount, removed, dropping)

private fun SidecarOldVersionsChoice.toUi(): OldVersionsChoice {
    val checked = files
    return OldVersionsChoice(
        path = path,
        isFolder = isFolder,
        checking = checking,
        errorId = errorId,
        partly = partly,
        checkKey = checkKey,
        files = sdkValues(checked.len(), checked::get) { OldVersionsFile(it.path, it.versionCount, it.removed) },
        fileCount = fileCount,
        versionCount = versionCount,
        oldestAtMillis = oldestAtMillis,
        newestAtMillis = newestAtMillis,
        freedByteCount = freedByteCount,
        sharedByteCount = sharedByteCount,
        keptByteCount = keptByteCount,
        unsentCount = unsentCount,
        stayIds = stayIds.values(),
        whenId = whenId,
        confirmName = confirmName,
        confirmWord = confirmWord,
        deleting = deleting,
    )
}

private fun SidecarOldVersionsDeletion.toUi() =
    OldVersionsDeletion(key, stateId, runsAtMillis, canStop, freedByteCount, paths.values(), morePathCount, stopping, errorId)
