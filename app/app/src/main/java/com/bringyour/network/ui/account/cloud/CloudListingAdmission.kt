package com.bringyour.network.ui.account.cloud

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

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
) {
    private val owner = CloudListingVisitOwner(post, worker)
    private class Opening(val current: () -> Boolean)

    @Volatile private var pending: Opening? = null

    val ui: CloudSetupUi get() = owner.ui

    fun next(row: CloudRow): CloudNext? = owner.next(row)

    fun hide() {
        pending = null
        owner.hide()
    }

    // Recheck on a host signal even when no callback or user action is pending.
    fun observationChanged() {
        val opening = pending
        if (opening != null) {
            if (!opening.current()) hide()
        } else if (owner.ui === CloudSetupUi.Coming) {
            owner.hide()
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
        if (!destinationCurrent() || !sidecarSurfaceRuns(state())) return
        val captured = device() ?: return
        val session = signIn(captured) ?: return
        fun current(): Boolean = destinationCurrent() && sidecarSurfaceRuns(state()) &&
            device() === captured && session.current && network(captured) == networkId
        if (!current()) return

        val opening = Opening(::current)
        pending = opening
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
                        )
                    }
                } catch (_: Exception) {
                    null
                }
                post {
                    if (pending === opening) {
                        pending = null
                        owner.show(entry, admitted)
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            if (pending === opening) hide()
        }
    }
}
