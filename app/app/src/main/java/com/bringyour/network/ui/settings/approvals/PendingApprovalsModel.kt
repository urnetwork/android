package com.bringyour.network.ui.settings.approvals

import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal interface PendingApprovalsSource {
    fun current(): Boolean
    fun read(): PendingApprovalSnapshot?
}

internal class PendingApprovalSnapshot(
    val inventory: PendingApprovalInventory,
    private val verify: () -> Boolean,
) {
    private var retired = false

    fun stillCurrent(): Boolean {
        if (!retired && verify()) return true
        retired = true
        return false
    }
}

internal data class PendingApprovalSettings(val refreshMillis: Long) {
    companion object {
        fun default() = PendingApprovalSettings(refreshMillis = 60_000)
    }
}

internal sealed interface ApprovalsPage {
    data class Host(val state: SidecarHostState) : ApprovalsPage
    data object Loading : ApprovalsPage
    data object Unavailable : ApprovalsPage
    data class Inbox(val inventory: PendingApprovalInventory, val detail: ApprovalReview? = null) : ApprovalsPage {
        val rows get() = inventory.authority.orEmpty()
    }
}

internal class PendingApprovalsModel(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val settings: PendingApprovalSettings = PendingApprovalSettings.default(),
) {
    private class Lease { @Volatile var active = true }
    private var origin: PendingApprovalsSource? = null
    private var session = Lease()
    private var published: PendingApprovalSnapshot? = null
    private var reads: Job? = null
    private var changes: Channel<Unit>? = null
    private var owned by mutableStateOf<ApprovalsPage>(ApprovalsPage.Loading, referentialEqualityPolicy())
    val page: ApprovalsPage get() {
        val shown = owned
        if (origin?.current() == false || shown is ApprovalsPage.Inbox && published?.stillCurrent() != true) {
            return ApprovalsPage.Unavailable
        }
        return shown
    }

    var changed by mutableStateOf(false)
        private set

    fun clear(next: ApprovalsPage) {
        session.active = false
        reads?.cancel()
        changes?.close()
        changes = null
        published = null
        origin = null
        owned = next
        changed = false
    }

    fun attach(source: PendingApprovalsSource) {
        clear(ApprovalsPage.Loading)
        origin = source
        val lease = Lease().also { session = it }
        val updates = Channel<Unit>(Channel.CONFLATED).also { changes = it }
        updates.trySend(Unit)
        reads = scope.launch {
            while (lease.active) {
                withTimeoutOrNull(settings.refreshMillis) { updates.receive() }
                if (!lease.active) break
                // The first hint can already be assigned to the suspended receive. Fold any buffered hint into this read.
                updates.tryReceive()
                val snapshot = try {
                    withContext(worker) { source.read() }
                } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
                if (!lease.active) break
                val previous = published
                published = null
                if (!source.current()) {
                    owned = ApprovalsPage.Unavailable
                    break
                }
                if (snapshot == null || !snapshot.stillCurrent()) {
                    owned = ApprovalsPage.Unavailable
                } else {
                    val inventory = snapshot.inventory
                    val rows = inventory.authority.orEmpty()
                    val detail = (owned as? ApprovalsPage.Inbox)?.detail
                    val retained = detail?.takeIf { previous?.stillCurrent() == true && rows.matches(it.item) }
                    if (detail != null && retained == null) changed = true
                    published = snapshot
                    owned = ApprovalsPage.Inbox(inventory, retained)
                }
            }
        }
    }

    fun reload() { changes?.trySend(Unit) }

    fun open(row: PendingApproval) {
        val inbox = owned as? ApprovalsPage.Inbox ?: return
        if (origin?.current() != true || inbox.rows.none { it === row }) return
        if (published?.stillCurrent() != true) {
            published = null
            owned = ApprovalsPage.Unavailable
            reload()
            return
        }
        changed = false
        owned = inbox.copy(detail = ApprovalReview(row))
    }

    fun back(): Boolean {
        val inbox = owned as? ApprovalsPage.Inbox ?: return false
        if (inbox.detail == null) return false
        owned = inbox.copy(detail = null)
        return true
    }

    fun selectEvent(item: PendingApproval, index: Long) {
        val inbox = page as? ApprovalsPage.Inbox ?: return
        val current = inbox.detail ?: return
        if (current.item != item || !inbox.rows.matches(item) ||
            !item.canSelectEvents || item.calendar?.events?.none { it.index == index } != false) return
        owned = inbox.copy(detail = current.copy(selected = if (index in current.selected) current.selected - index else current.selected + index))
    }
}
