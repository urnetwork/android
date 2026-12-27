package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.run.values
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageConflict
import com.bringyour.sdk.SidecarStorageConflictVersion
import com.bringyour.sdk.SidecarStorageConflictsSnapshot
import com.bringyour.sdk.SidecarStorageConflictsViewController

/**
 * What was made on this phone and the storage didn't take (T45, owner
 * decisions 1458, 1466 and 1480; sdk, sidecar_storage_conflicts.go). It is
 * nowhere else and stays until the person decides. Names, folders and texts
 * are other people's words too.
 */
@Immutable
internal data class UnsentUi(
    val read: PageRead,
    // in the order that they were made here
    val rows: List<UnsentRow> = emptyList(),
    // what the last choice did, until it is dismissed
    val done: UnsentDone? = null,
)

@Immutable
internal data class UnsentRow(
    val key: String,
    // what the person sees of it: a choice about an older one does nothing
    val versionKey: String,
    // an Sdk.SidecarStorageConflictKind*. All but a file have no name
    val kindId: String = Sdk.SidecarStorageConflictKindFile,
    val name: String = "",
    // "" at the top
    val folderPath: String = "",
    // an Sdk.SidecarStorageConflictReason*
    val reasonId: String,
    val mine: UnsentVersion,
    // null for one that the storage refused, and where it can't be read now
    val theirs: UnsentVersion? = null,
    val theirsOffline: Boolean = false,
    // what is offered, and no more, in the page's order
    val choices: List<UnsentChoice> = emptyList(),
    val canSave: Boolean = false,
    // an Sdk.SidecarStorageConflictTake* while it is done
    val takingId: String = "",
    val saving: Boolean = false,
    // an Sdk.SidecarStorageConflictError*
    val errorId: String = "",
    // the files that the last save made, where the app asked for them
    val savedPaths: List<String> = emptyList(),
)

/** What a row offers: the sdk's SidecarStorageConflictChoice. None is marked or chosen for the person. */
@Immutable
internal data class UnsentChoice(
    // an Sdk.SidecarStorageConflictTake*
    val takeId: String,
    // the same, or an Sdk.SidecarStorageConflictLabel* where a version is a deletion
    val labelId: String = takeId,
    // an Sdk.SidecarStorageConflictAsks*, "" where nothing is lost and nothing is asked
    val asksId: String = "",
    val danger: Boolean = false,
    val keepsNoOldVersions: Boolean = false,
    val theirsUnseen: Boolean = false,
    // it may be in the storage already
    val mayBeTwice: Boolean = false,
)

/** One of a file's two versions, or all there is of what was refused. */
@Immutable
internal data class UnsentVersion(
    // who wrote the one in the storage, "" for not known
    val deviceName: String = "",
    // 0 for not known
    val atMillis: Long = 0,
    // of this phone's alone
    val byteCount: Long = 0,
    // this version deletes the file
    val removed: Boolean = false,
    val byAgent: Boolean = false,
    // an Sdk.SidecarStorageConflictText*, and the text once it is shown
    val textStateId: String = "",
    val text: String = "",
)

@Immutable
internal data class UnsentDone(val name: String = "", val copyName: String = "", val waits: Boolean = false)

/** What the page asks for: each only ever a person's own tap. */
internal interface UnsentActions {
    fun refresh() = Unit
    fun compare(key: String) = Unit

    /** Writes each version there is as a file of its own into the folder that the person picked. */
    fun save(key: String, folder: android.net.Uri) = Unit

    /** What the person chose, and confirmed, for the versions of [versionKey]. */
    fun settle(key: String, versionKey: String, takeId: String) = Unit
    fun clearDone() = Unit
}

internal fun unsentController(controller: SidecarStorageConflictsViewController) = object : KitController<SidecarStorageConflictsSnapshot, UnsentUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarStorageConflictsSnapshot? = controller.snapshot.takeIf { it.version != version }
    override fun version(snapshot: SidecarStorageConflictsSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarStorageConflictsSnapshot, previous: UnsentUi?): UnsentUi {
        val rows = snapshot.rows
        return UnsentUi(
            read = snapshot.read.toPage(),
            rows = sdkValues(rows.len(), rows::get) { it.toUi() },
            done = snapshot.done?.let { UnsentDone(it.name, it.copyName, it.waits) },
        )
    }
}

private fun SidecarStorageConflict.toUi() = UnsentRow(
    key = key,
    versionKey = versionKey,
    kindId = kindId,
    name = name,
    folderPath = folderPath,
    reasonId = reasonId,
    mine = mine.toUi(),
    theirs = theirs?.toUi(),
    theirsOffline = theirsOffline,
    choices = sdkValues(choices.len(), choices::get) {
        UnsentChoice(it.takeId, it.labelId, it.asksId, it.danger, it.keepsNoOldVersions, it.theirsUnseen, it.mayBeTwice)
    },
    canSave = canSave,
    takingId = takingId,
    saving = saving,
    errorId = errorId,
    savedPaths = savedPaths.values(),
)

private fun SidecarStorageConflictVersion.toUi() = UnsentVersion(deviceName, atMillis, byteCount, removed, byAgent, textStateId, text)
