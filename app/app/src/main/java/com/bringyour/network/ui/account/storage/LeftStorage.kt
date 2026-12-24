package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarKeptStorageSnapshot
import com.bringyour.sdk.SidecarKeptStorageViewController

/**
 * A storage on this phone that isn't in use (sidecar_kept_storage_view_controller.go): an earlier sign-out left it, it is the
 * old device's from before this one started over, or somebody else's who signed in here before.
 */
@Immutable
internal data class LeftStorage(
    val key: String,
    // when this phone signed out of it or started over
    val leftAtMillis: Long,
    // Sdk.SidecarKeptStorageReason*
    val reasonId: String = Sdk.SidecarKeptStorageReasonSignOut,
    // the old device's, "" where it can't be read any more and for what may be somebody else's
    val deviceName: String = "",
    // the recovery code can still open it
    val canUse: Boolean = false,
    // false where only the person who left it can
    val canDelete: Boolean = true,
    // 0 where that isn't known
    val byteCount: Long = 0,
    val deleting: Boolean = false,
    // the last try to delete it failed, and it is still here
    val failed: Boolean = false,
)

internal fun leftStorageController(controller: SidecarKeptStorageViewController) = object : KitController<SidecarKeptStorageSnapshot, List<LeftStorage>> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarKeptStorageSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarKeptStorageSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarKeptStorageSnapshot, previous: List<LeftStorage>?): List<LeftStorage> {
        val rows = snapshot.rows ?: return emptyList()
        return sdkValues(rows.len(), rows::get) {
            LeftStorage(
                it.key, it.keptAtMillis, it.reasonId, it.deviceName, it.canUse, it.canDelete, it.byteCount, it.deleting, failed = it.errorId.isNotEmpty(),
            )
        }
    }
}

/** What the group says beside its rows, read before the column is laid out. */
@Immutable
internal class LeftStorageWords(val title: String, val startedOwn: String, val person: String)

@Composable
internal fun leftStorageWords() = LeftStorageWords(
    title = stringResource(R.string.storage_on_this_device),
    startedOwn = stringResource(R.string.storage_start_own),
    person = listOf(R.string.storage_left_person, R.string.storage_left_clear_data).map { stringResource(it) }.joinToString(" "),
)

/** The last group of Storage and of the first set-up page (D-UI-151); nothing where nothing was left. */
internal fun KitColumnScope.leftStorage(left: List<LeftStorage>, words: LeftStorageWords, onDelete: (String) -> Unit) {
    if (left.isEmpty()) return
    // another person's stand on a card of their own, so that what is said of them names no other row
    val (deletable, theirs) = left.partition { it.canDelete }
    title(words.title, key = "left-title")
    rows(deletable, key = { "left:${it.key}" }) { LeftStorageRow(it) { onDelete(it.key) } }
    // this device started over, and why there are two storages here
    if (deletable.any { it.reasonId == Sdk.SidecarKeptStorageReasonStartOver }) note(words.startedOwn)
    rows(theirs, key = { "left:${it.key}" }) { LeftStorageRow(it) {} }
    if (theirs.isNotEmpty()) note(words.person)
}

private fun LeftStorage.isOldDevices() = reasonId == Sdk.SidecarKeptStorageReasonStartOver || reasonId == Sdk.SidecarKeptStorageReasonTakeBack

// only the old device has a name: whoever is signed in now may be somebody else than the others
@Composable
private fun LeftStorageRow(left: LeftStorage, onDelete: () -> Unit) {
    var asks by remember { mutableStateOf(false) }
    val delete = stringResource(R.string.delete)
    KitRow(
        title = when {
            !left.isOldDevices() -> stringResource(R.string.storage_left_row)
            left.deviceName.isEmpty() -> stringResource(R.string.storage_old_row_unnamed)
            else -> stringResource(R.string.storage_old_row, left.deviceName)
        },
        supporting = kitFacts(
            pageDate(left.leftAtMillis),
            if (left.byteCount <= 0) null else storageSize(left.byteCount),
            if (left.failed) stringResource(R.string.storage_act_refused) else null,
        ),
        end = when {
            left.deleting -> KitEnd.Busy(delete)
            left.canDelete -> KitEnd.Act(KitAction(delete, danger = true) { asks = true })
            else -> KitEnd.None
        },
    )
    if (!asks) return
    KitConfirm(
        title = stringResource(R.string.storage_left_delete_title),
        body = listOfNotNull(
            when {
                !left.isOldDevices() -> stringResource(R.string.storage_left_delete_body)
                left.deviceName.isEmpty() -> stringResource(R.string.storage_old_delete_body_unnamed)
                else -> stringResource(R.string.storage_old_delete_body, left.deviceName)
            },
            if (left.canUse) stringResource(R.string.storage_old_delete_final) else null,
        ).joinToString("\n\n"),
        confirm = KitAction(delete, danger = true) {
            asks = false
            onDelete()
        },
        onDismiss = { asks = false },
    )
}
