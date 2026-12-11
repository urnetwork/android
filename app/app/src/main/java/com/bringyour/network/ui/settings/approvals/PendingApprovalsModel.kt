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
    val previousReviewCurrent: Boolean,
    val stillCurrent: () -> Boolean,
)

internal data class PendingApprovalSettings(val refreshMillis: Long) {
    companion object {
        fun default() = PendingApprovalSettings(refreshMillis = 60_000)
    }
}

internal sealed interface ApprovalsPage {
    data class Host(val state: SidecarHostState) : ApprovalsPage
    data object Loading : ApprovalsPage
    data object Unavailable : ApprovalsPage
    data class Inbox(val inventory: PendingApprovalInventory) : ApprovalsPage {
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
    val page get() = owned.takeIf { origin?.current() != false } ?: ApprovalsPage.Unavailable

    var review by mutableStateOf<ApprovalReview?>(null)
        private set
    var changed by mutableStateOf(false)
        private set

    fun clear(next: ApprovalsPage) {
        session.active = false
        back()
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
                val snapshot = try {
                    withContext(worker) { source.read() }
                } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
                if (!lease.active) break
                published = null
                if (!source.current()) {
                    back()
                    owned = ApprovalsPage.Unavailable
                    break
                }
                if (snapshot == null || !snapshot.stillCurrent()) {
                    back()
                    owned = ApprovalsPage.Unavailable
                } else {
                    val inventory = snapshot.inventory
                    val rows = inventory.authority.orEmpty()
                    val selected = review?.item
                    if (selected != null && (!snapshot.previousReviewCurrent || !rows.matches(selected))) {
                        back()
                        changed = true
                    }
                    published = snapshot
                    owned = ApprovalsPage.Inbox(inventory)
                }
            }
        }
    }

    fun reload() { changes?.trySend(Unit) }

    fun open(row: PendingApproval) {
        val inbox = page as? ApprovalsPage.Inbox ?: return
        if (inbox.rows.none { it === row }) return
        if (published?.stillCurrent() != true) {
            back()
            published = null
            owned = ApprovalsPage.Unavailable
            reload()
            return
        }
        back()
        changed = false
        review = ApprovalReview(row)
    }

    fun back(): Boolean {
        val wasOpen = review != null
        review = null
        return wasOpen
    }

    fun selectEvent(item: PendingApproval, index: Long) {
        val current = review ?: return
        val inbox = page as? ApprovalsPage.Inbox ?: return
        if (current.item != item || !inbox.rows.matches(item) ||
            !item.canSelectEvents || item.calendar?.events?.none { it.index == index } != false) return
        review = current.copy(selected = if (index in current.selected) current.selected - index else current.selected + index)
    }
}
