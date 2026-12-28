package com.bringyour.network.ui.burner.deletions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarRemovedDeletion
import com.bringyour.sdk.SidecarRemovedDeletionsSnapshot
import com.bringyour.sdk.SidecarRemovedDeletionsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * What devices that the person removed had deleted, all of it still there (sdk, sidecar_mail_unchecked_view_controller.go).
 * It names logins, so it is never printed.
 */
@Immutable
internal data class RemovedDeletionsUi(
    val read: PageRead,
    val rows: List<RemovedDeletion> = emptyList(),
    // an Sdk.SidecarRemovedDeletionsAct* being done, and the row it is of
    val actId: String = "",
    val actKey: String = "",
    // the app has the person unlock the device now, once for this number; 0 for none
    val unlockNumber: Long = 0,
    // an Sdk.SidecarRemovedDeletionsNotice*, and why nothing was done
    val noticeId: String = "",
    val noticeErrorId: String = "",
) {
    override fun toString() = "RemovedDeletionsUi"
}

/** What one removed device had deleted. [review] names what the person is shown of it, and goes with their answer. */
@Immutable
internal data class RemovedDeletion(
    val key: String,
    val review: String,
    val deviceName: String = "",
    // what tells it apart where it has no name
    val shortId: String = "",
    val loginCount: Long = 0,
    val messageCount: Long = 0,
    // what the first of them are called, and how many more there are
    val loginNames: List<String> = emptyList(),
    val loginMoreCount: Long = 0,
) {
    override fun toString() = "RemovedDeletion"
}

/** What the page lets the person do, each by their own press alone. */
internal interface RemovedDeletionsActions {
    fun refresh() = Unit

    /** Deletes all of it for good, once the person confirmed it. The device's unlock comes after that. */
    fun delete(shown: RemovedDeletion) = Unit

    /** Deletes nothing, and this device asks about it no more. */
    fun keep(shown: RemovedDeletion) = Unit
    fun dismissNotice() = Unit
}

/** The page, and nothing kept over a background: what was asked is asked again there. */
@HiltViewModel
internal class RemovedDeletionsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val deletions = sidecarPage(host, access, { sidecar, api -> sidecar.openRemovedDeletionsViewController(api) }, ::removedDeletionsController)
}

internal fun removedDeletionsController(controller: SidecarRemovedDeletionsViewController) =
    object : KitController<SidecarRemovedDeletionsSnapshot, RemovedDeletionsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }

        // few, and each whole
        override fun snapshotSince(version: Long): SidecarRemovedDeletionsSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarRemovedDeletionsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarRemovedDeletionsSnapshot, previous: RemovedDeletionsUi?): RemovedDeletionsUi {
            val rows = snapshot.rows
            return RemovedDeletionsUi(
                read = snapshot.read.toPage(),
                rows = sdkValues(rows.len(), rows::get, ::removedDeletion),
                actId = snapshot.actId,
                actKey = snapshot.actKey,
                unlockNumber = snapshot.unlockNumber,
                noticeId = snapshot.noticeId,
                noticeErrorId = snapshot.noticeErrorId,
            )
        }
    }

private fun removedDeletion(row: SidecarRemovedDeletion): RemovedDeletion {
    val names = row.loginNames
    return RemovedDeletion(
        key = row.key,
        review = row.review,
        deviceName = row.deviceName,
        shortId = row.shortId,
        loginCount = row.loginCount,
        messageCount = row.messageCount,
        loginNames = sdkValues(names.len(), names::get) { it },
        loginMoreCount = row.loginMoreCount,
    )
}
