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
    // when this phone signed out of it or started over, 0 for another person's
    val leftAtMillis: Long = 0,
    // Sdk.SidecarKeptStorageSignOut, SidecarKeptStorageStartOver, or SidecarKeptStorageLeftSignedIn for another person's
    val reasonId: String = Sdk.SidecarKeptStorageSignOut,
    // when another person's was used last, 0 where that isn't known
    val lastUsedAtMillis: Long = 0,
    // the recovery code can still open it
    val canUse: Boolean = false,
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
                it.key, it.keptAtMillis, it.reasonId, it.lastUsedAtMillis, it.canUse, it.canDelete, it.byteCount, it.deleting, failed = it.errorId.isNotEmpty(),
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
    // another person's stand on a card of their own, so that what is said of them is of no other row
    val (theirs, own) = left.partition { it.reasonId == Sdk.SidecarKeptStorageLeftSignedIn }
    title(words.title, key = "left-title")
    rows(own, key = { "left:${it.key}" }) { LeftStorageRow(it) { onDelete(it.key) } }
    // this device started over, and why there are two storages here
    if (own.any { it.isOldDevices() && it.canDelete }) note(words.startedOwn)
    rows(theirs, key = { "left:${it.key}" }) { LeftStorageRow(it) {} }
    if (theirs.isNotEmpty()) note(words.person)
}

private fun LeftStorage.isOldDevices() = reasonId == Sdk.SidecarKeptStorageStartOver

// it names nobody: whoever is signed in now may be somebody else
@Composable
private fun LeftStorageRow(left: LeftStorage, onDelete: () -> Unit) {
    var asks by remember { mutableStateOf(false) }
    val delete = stringResource(R.string.delete)
    KitRow(
        title = stringResource(if (left.isOldDevices()) R.string.storage_old_row else R.string.storage_left_row),
        supporting = kitFacts(
            when {
                left.lastUsedAtMillis != 0L -> stringResource(R.string.sessions_last_used, pageDate(left.lastUsedAtMillis))
                left.leftAtMillis != 0L -> pageDate(left.leftAtMillis)
                else -> null
            },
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
            stringResource(if (left.isOldDevices()) R.string.storage_old_delete_body else R.string.storage_left_delete_body),
            if (left.canUse) stringResource(R.string.storage_old_delete_final) else null,
        ).joinToString("\n\n"),
        confirm = KitAction(delete, danger = true) {
            asks = false
            onDelete()
        },
        onDismiss = { asks = false },
    )
}
