package com.bringyour.network.ui.account.cloud

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** Resolve the host flows only for an eligible, visible listing. */
internal class CloudListingChanges<D : Any>(
    val scope: CoroutineScope,
    val main: CoroutineDispatcher,
    val state: () -> Flow<SidecarHostState>,
    val device: () -> Flow<D?>,
    val signIns: () -> Flow<Unit>,
    val enrollments: () -> Flow<Unit>,
)

/**
 * A destination supplies its authenticated network and member and a read only
 * when the capability is available. Capture the host and sign-in on main before
 * queuing enrollment. A replacement can reuse both the route and the member ID.
 */
internal class CloudListingAdmission<D : Any>(
    private val post: (() -> Unit) -> Unit,
    private val worker: Executor,
    private val state: () -> SidecarHostState,
    private val device: () -> D?,
    private val network: (D) -> String?,
    private val signIn: (D) -> SidecarSignInBinding<*>?,
    private val enrollment: (D) -> SidecarMemberEnrollment?,
    private val changes: CloudListingChanges<D>? = null,
    private val regions: ((D, RegionChoice, (String?) -> Unit) -> Unit)? = null,
) {
    private val owner = CloudListingVisitOwner(::publish, worker)
    private class Opening(val current: () -> Boolean)

    @Volatile private var pending: Opening? = null
    private var observer: Job? = null

    val ui: CloudSetupUi get() = owner.ui

    fun compare(row: CloudRow, request: RegionChoice, answer: (List<CloudRegionPrice>?) -> Unit) =
        owner.compare(row, request, answer)

    fun next(row: CloudRow): CloudNext? = owner.next(row)

    // A failed worker proof can retire the visit without a host signal. A task
    // from a previous visit must leave a newer pending admission alone.
    private fun publish(action: () -> Unit) {
        post {
            action()
            if (observer != null && pending == null && owner.ui === CloudSetupUi.Coming) hide()
        }
    }

    fun hide() {
        val previous = observer
        observer = null
        pending = null
        owner.hide()
        previous?.cancel()
    }

    private fun prepareObserver(flows: CloudListingChanges<D>): Job {
        val watching = flows.scope.launch(flows.main, start = CoroutineStart.LAZY) {
            val mine = coroutineContext.job
            combine(flows.state(), flows.device(), flows.signIns(), flows.enrollments()) { _, _, _, _ -> Unit }
                .collect { if (observer === mine) observationChanged() }
        }
        observer = watching
        // Cancellation can precede the first dispatch. Run cleanup on main even
        // if the coroutine never entered its body, without hiding a replacement.
        watching.invokeOnCompletion {
            post { if (observer === watching) hide() }
        }
        return watching
    }

    // Recheck on a host signal even when no callback or user action is pending.
    fun observationChanged() {
        val opening = pending
        if (opening != null) {
            if (!opening.current()) hide()
        } else if (owner.ui === CloudSetupUi.Coming) {
            hide()
        }
    }

    fun show(
        entry: CloudEntry,
        networkId: String,
        memberId: String,
        destinationCurrent: () -> Boolean,
        read: ((D, (String?) -> Unit) -> Unit)?,
    ) {
        hide()
        if (read == null || networkId.isBlank() || memberId.isBlank()) return
        if (changes?.scope?.isActive == false || !destinationCurrent() || !sidecarSurfaceRuns(state())) return
        val captured = device() ?: return
        val session = signIn(captured) ?: return
        fun sameHost(): Boolean = destinationCurrent() && sidecarSurfaceRuns(state()) &&
            device() === captured && session.current && network(captured) == networkId
        if (!sameHost()) return

        val watching = changes?.let(::prepareObserver)
        fun current(): Boolean = watching?.isActive != false && sameHost()
        val opening = Opening(::current)
        pending = opening
        if (watching != null && (!watching.start() || !current())) {
            if (pending === opening) hide()
            return
        }
        try {
            worker.execute {
                if (pending !== opening) return@execute
                val admitted = try {
                    val member = if (current() && pending === opening) enrollment(captured) else null
                    if (member == null || member.expectedMemberId != memberId ||
                        pending !== opening || !current() || !member.observationCurrent
                    ) {
                        null
                    } else {
                        CloudListingBinding(
                            sameObservation = { current() && member.observationCurrent && current() },
                            verifiedForRead = member::verifiedForRead,
                            read = { copied -> read(captured, copied) },
                            regionRead = regions?.let { operation ->
                                { request, copied -> operation(captured, request, copied) }
                            },
                        )
                    }
                } catch (_: Exception) {
                    null
                }
                post {
                    if (pending === opening) {
                        pending = null
                        owner.show(entry, admitted)
                        if (watching != null && owner.ui === CloudSetupUi.Coming) hide()
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            if (pending === opening) hide()
        }
    }
}
