package com.bringyour.network.ui.settings.privacy.erase

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.navigation.toRoute
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarRecordEraseLineList
import com.bringyour.sdk.SidecarRecordErasePlan
import com.bringyour.sdk.SidecarRecordEraseSnapshot
import com.bringyour.sdk.SidecarRecordEraseViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.serialization.Serializable

/**
 * Erasing from the record. With a [runId] it opens at that session, with its [entryIds] too at one message of it, with
 * a [logId] at an entry of the Team's, and else where a session is found. Opening it erases nothing.
 */
@Serializable
internal data class RecordEraseRoute(val runId: String = "", val entryIds: String = "", val logId: String = "", val entryId: String = "") {
    /** It was opened from a menu, for one thing: its way back leaves the page. */
    val isForOne: Boolean get() = runId.isNotEmpty() || logId.isNotEmpty()

    fun openIn(controller: SidecarRecordEraseViewController) = when {
        logId.isNotEmpty() -> controller.openTeamEntry(logId, entryId)
        entryIds.isNotEmpty() -> controller.openMessage(runId, entryIds)
        runId.isNotEmpty() -> controller.openSession(runId)
        else -> Unit
    }
}

/** The page of the sdk's SidecarRecordEraseViewController (sidecar_record_erase_view_controller.go). */
@Immutable
internal data class RecordEraseUi(
    // an Sdk.SidecarRecordEraseStep*
    val step: String,
    val read: PageRead,
    val query: String = "",
    // an Sdk.SidecarSessionSearch*
    val search: String = "",
    val rows: List<RecordEraseRow> = emptyList(),
    val moreCount: Long = 0,
    val plan: RecordErasePlan? = null,
    // of the last act: what is erased, on its way, and as it was
    val erasedCount: Long = 0,
    val pendingCount: Long = 0,
    val leftCount: Long = 0,
    // an Sdk.SidecarRecordEraseError*, or why the vault or the storage can't be used
    val errorId: String = "",
    val canErase: Boolean = false,
    val canRetry: Boolean = false,
)

/** A session, or with [isEntry] the entry whose id was typed. */
@Immutable
internal data class RecordEraseRow(
    val key: String,
    val isEntry: Boolean = false,
    // a person's or a model's text
    val label: String = "",
    val deviceName: String = "",
    val lastMillis: Long = 0,
    val byteCount: Long = 0,
    val inUse: Boolean = false,
    val helper: Boolean = false,
)

/** What goes and what stays. The person's yes is to its [revision] and to no other. */
@Immutable
internal data class RecordErasePlan(
    val revision: Long,
    // an Sdk.SidecarRecordEraseSession, Message or Entry
    val subject: String,
    val label: String = "",
    val deviceName: String = "",
    val lastMillis: Long = 0,
    val team: Boolean = false,
    // an Sdk.SidecarRecordEraseScope*
    val scopeId: String = "",
    val canChooseScope: Boolean = false,
    val helperCount: Long = 0,
    val withHelpers: Boolean = false,
    val othersCount: Long = 0,
    val beforeCount: Long = 0,
    val goes: List<RecordEraseLine> = emptyList(),
    val stays: List<RecordEraseLine> = emptyList(),
    val canTakeSession: Boolean = false,
    val canTakeTeam: Boolean = false,
)

/** One line of what goes or stays. A [count] of 0 counts nothing. */
@Immutable
internal data class RecordEraseLine(val id: String, val count: Long = 0)

internal fun recordEraseController(controller: SidecarRecordEraseViewController) = object : KitController<SidecarRecordEraseSnapshot, RecordEraseUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarRecordEraseSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarRecordEraseSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarRecordEraseSnapshot, previous: RecordEraseUi?) = RecordEraseUi(
        step = snapshot.step,
        read = snapshot.read.toPage(),
        query = snapshot.query,
        search = snapshot.search,
        rows = sdkValues(snapshot.rows.len(), snapshot.rows::get) {
            RecordEraseRow(it.key, it.kind == Sdk.SidecarRecordEraseEntry, it.label, it.deviceName, it.lastMillis, it.byteCount, it.inUse, it.helper)
        },
        moreCount = snapshot.moreCount,
        plan = snapshot.plan?.let(::recordErasePlan),
        erasedCount = snapshot.erasedCount,
        pendingCount = snapshot.pendingCount,
        leftCount = snapshot.leftCount,
        errorId = snapshot.errorId,
        canErase = snapshot.canErase,
        canRetry = snapshot.canRetry,
    )
}

private fun recordErasePlan(plan: SidecarRecordErasePlan) = RecordErasePlan(
    revision = plan.revision,
    subject = plan.subject,
    label = plan.label,
    deviceName = plan.deviceName,
    lastMillis = plan.lastMillis,
    team = plan.team,
    scopeId = plan.scopeId,
    canChooseScope = plan.canChooseScope,
    helperCount = plan.helperCount,
    withHelpers = plan.withHelpers,
    othersCount = plan.othersCount,
    beforeCount = plan.beforeCount,
    goes = plan.goes.lines(),
    stays = plan.stays.lines(),
    canTakeSession = plan.canTakeSession,
    canTakeTeam = plan.canTakeTeam,
)

private fun SidecarRecordEraseLineList.lines(): List<RecordEraseLine> = sdkValues(len(), this::get) { RecordEraseLine(it.id, it.count) }

@HiltViewModel
internal class RecordEraseViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess, saved: SavedStateHandle) : ViewModel() {
    val route = saved.toRoute<RecordEraseRoute>()
    val hostState = host.state

    // no isLoading: what an earlier controller counted is never shown over this one, whose revisions start anew
    val page = sidecarPage(host, access, { sidecar, api -> sidecar.openRecordEraseViewController(api)?.also(route::openIn) }, ::recordEraseController)
}
