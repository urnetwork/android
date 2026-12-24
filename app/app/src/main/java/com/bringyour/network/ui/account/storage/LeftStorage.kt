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
import com.bringyour.sdk.SidecarKeptStorageSnapshot
import com.bringyour.sdk.SidecarKeptStorageViewController

/** A storage that an earlier sign-out left on this phone, since nobody could tell who uses it (sidecar_kept_storage_view_controller.go). */
@Immutable
internal data class LeftStorage(
    val key: String,
    // when this phone signed out of it
    val leftAtMillis: Long,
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
            LeftStorage(it.key, it.keptAtMillis, it.byteCount, it.deleting, failed = it.errorId.isNotEmpty())
        }
    }
}

/** The last group of Storage and of the first set-up page (D-UI-151); nothing where nothing was left. */
internal fun KitColumnScope.leftStorage(left: List<LeftStorage>, title: String, onDelete: (String) -> Unit) {
    if (left.isEmpty()) return
    title(title, key = "left-title")
    rows(left, key = { "left:${it.key}" }) { LeftStorageRow(it) { onDelete(it.key) } }
}

// it names nobody: whoever is signed in now may be somebody else
@Composable
private fun LeftStorageRow(left: LeftStorage, onDelete: () -> Unit) {
    var asks by remember { mutableStateOf(false) }
    val delete = stringResource(R.string.delete)
    KitRow(
        title = stringResource(R.string.storage_left_row),
        supporting = kitFacts(
            pageDate(left.leftAtMillis),
            if (left.byteCount <= 0) null else storageSize(left.byteCount),
            if (left.failed) stringResource(R.string.storage_act_refused) else null,
        ),
        end = if (left.deleting) KitEnd.Busy(delete) else KitEnd.Act(KitAction(delete, danger = true) { asks = true }),
    )
    if (!asks) return
    KitConfirm(
        title = stringResource(R.string.storage_left_delete_title),
        body = stringResource(R.string.storage_left_delete_body),
        confirm = KitAction(delete, danger = true) {
            asks = false
            onDelete()
        },
        onDismiss = { asks = false },
    )
}
