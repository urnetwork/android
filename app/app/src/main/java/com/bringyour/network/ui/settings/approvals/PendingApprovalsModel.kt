package com.bringyour.network.ui.settings.approvals

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface ApprovalsPage {
    data class Host(val state: SidecarHostState) : ApprovalsPage
    data object Loading : ApprovalsPage
    data object Unavailable : ApprovalsPage
    data class Inbox(val rows: List<PendingApproval>, val member: String) : ApprovalsPage
}

internal class ApprovalConfirmation(val review: ApprovalReview)

internal class PendingApprovalsModel(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val refreshMillis: Long = 60_000,
) {
    private class Lease { @Volatile var active = true }
    private var origin: PendingApprovalsSource? = null
    private var session = Lease()
    private var pageLease = Lease()
    private var reads: Job? = null
    private var listener: Job? = null
    private var action: Job? = null
    private var changes: Channel<Unit>? = null
    private var owned by mutableStateOf<ApprovalsPage>(ApprovalsPage.Loading)
    val page get() = if (origin?.current() == false) ApprovalsPage.Unavailable else owned

    var review by mutableStateOf<ApprovalReview?>(null)
        private set
    var confirmation by mutableStateOf<ApprovalConfirmation?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var answer by mutableStateOf<SidecarAnswer?>(null)
        private set
    var changed by mutableStateOf(false)
        private set

    fun clear(next: ApprovalsPage) {
        session.active = false
        back()
        action?.cancel()
        reads?.cancel()
        listener?.cancel()
        changes?.close()
        changes = null
        origin = null
        owned = next
        busy = false
        changed = false
        answer = null
    }

    fun attach(source: PendingApprovalsSource) {
        clear(ApprovalsPage.Loading)
        origin = source
        val lease = Lease().also { session = it }
        val updates = Channel<Unit>(Channel.CONFLATED).also { changes = it }
        updates.trySend(Unit)
        listener = scope.launch(worker) {
            var close: (() -> Unit)? = null
            try {
                if (lease.active && source.current()) close = source.listen { if (lease.active) updates.trySend(Unit) }
                kotlinx.coroutines.awaitCancellation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // GetPending still works independently; the foreground poll also observes failed native reads.
            } finally {
                withContext(NonCancellable) { runCatching { close?.invoke() } }
            }
        }
        reads = scope.launch {
            while (lease.active) {
                withTimeoutOrNull(refreshMillis) { updates.receive() }
                if (!lease.active) break
                val rows = try {
                    withContext(worker) { source.read() }
                } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
                if (!lease.active) break
                if (rows == null || !source.current()) {
                    back()
                    owned = ApprovalsPage.Unavailable
                } else {
                    val selected = review?.item
                    if (selected != null && selected !in rows) {
                        back()
                        changed = true
                    } else if (selected != null && selected.id != null && !rows.matches(selected)) {
                        back()
                        changed = true
                    }
                    owned = ApprovalsPage.Inbox(rows, source.member)
                }
            }
        }
    }

    fun reload() { changes?.trySend(Unit) }

    fun open(row: PendingApproval) {
        val inbox = page as? ApprovalsPage.Inbox ?: return
        if (busy || row !in inbox.rows) return
        back()
        answer = null
        changed = false
        review = ApprovalReview(row)
    }

    fun back(): Boolean {
        val wasOpen = review != null
        pageLease.active = false
        pageLease = Lease()
        review = null
        confirmation = null
        return wasOpen
    }

    fun selectEvent(item: PendingApproval, index: Long) {
        val current = review ?: return
        val inbox = page as? ApprovalsPage.Inbox ?: return
        if (busy || confirmation != null || current.item != item || !inbox.rows.matches(item) ||
            !item.canSelectEvents || item.calendar?.events?.none { it.index == index } != false) return
        review = current.copy(selected = if (index in current.selected) current.selected - index else current.selected + index)
    }

    fun compare(item: PendingApproval, compared: Boolean) {
        val current = review ?: return
        if (!busy && confirmation == null && current.item == item && page is ApprovalsPage.Inbox) review = current.copy(compared = compared)
    }

    fun ask(shown: ApprovalReview) {
        val inbox = page as? ApprovalsPage.Inbox ?: return
        if (!busy && review == shown && inbox.rows.matches(shown.item) && shown.canAdmit(inbox.member)) {
            confirmation = ApprovalConfirmation(shown)
        }
    }

    fun dismiss() { confirmation = null }

    fun confirm(shown: ApprovalConfirmation) {
        val source = origin ?: return
        val inbox = page as? ApprovalsPage.Inbox ?: return
        if (busy || confirmation !== shown || review != shown.review || !inbox.rows.matches(shown.review.item) ||
            !shown.review.canAdmit(inbox.member)) return
        confirmation = null
        busy = true
        val lease = session
        val detail = pageLease
        action = scope.launch {
            val result = try {
                withContext(worker) { source.admit(shown.review) { lease.active && detail.active && source.current() } }
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
            if (lease.active) {
                busy = false
                if (detail.active && source.current()) {
                    back()
                    changed = result == null
                    answer = result
                }
                reload()
            }
        }
    }
}
