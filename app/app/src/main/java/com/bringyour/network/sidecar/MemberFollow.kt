package com.bringyour.network.sidecar

import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * One controller of the app's own open Sidecar for the member enrolled on it,
 * as the system's notifications follow what waits for them. It is closed, and
 * [ended] called, when the Sidecar, the sign-in or the enrollment changes: as
 * the app goes to the background too, so what is to stay in the system's shade
 * then goes by its [owner] instead. No Sidecar is opened for this.
 */
internal class MemberFollow<T : ViewController>(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    // the sdk is read here
    private val worker: ExecutorService,
    private val open: (Sidecar, Api) -> T,
    private val listen: (T, () -> Unit) -> Sub?,
    // all on the worker
    private val changed: (T) -> Unit,
    private val ended: () -> Unit = {},
    private val owner: NoticeOwner? = null,
) {
    private class Followed<T>(val sidecar: Sidecar, val enrollment: SidecarMemberEnrollment, val controller: T) {
        var sub: Sub? = null

        fun isOf(sidecar: Sidecar, enrollment: SidecarMemberEnrollment) = this.sidecar === sidecar && this.enrollment.observationCurrent &&
            this.enrollment.generation == enrollment.generation && this.enrollment.expectedMemberId == enrollment.expectedMemberId
    }

    // set on the worker
    @Volatile
    private var followed: Followed<T>? = null

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(host.state, host.forgets, access.sidecar, access.memberEnrollmentChanges, access.teamSignInChanges) { state, forgets, sidecar, _, _ ->
                Triple(state, forgets, sidecar?.takeIf { sidecarSurfaceRuns(state) })
            }.collect { (state, forgets, sidecar) ->
                worker.executeOrDrop {
                    follow(sidecar)
                    owner?.host(state, forgets)
                }
            }
        }
    }

    /** Whether [controller] is still the member's. Any thread. */
    fun isCurrent(controller: T): Boolean = followed?.let { it.controller === controller && it.enrollment.observationCurrent } == true

    private fun follow(sidecar: Sidecar?) {
        val enrollment = sidecar?.let { runCatching { access.memberEnrollment(it) }.getOrNull() }
        val api = sidecar?.let(access::teamSignIn)?.api()
        val held = followed
        if (sidecar != null && enrollment != null && api != null && held?.isOf(sidecar, enrollment) == true) return
        if (held != null) end(held)
        if (sidecar == null || enrollment == null || api == null) return
        val next = runCatching { Followed(sidecar, enrollment, open(sidecar, api)) }.getOrNull() ?: return
        followed = next
        owner?.member(access.teamNetworkId(sidecar).orEmpty(), enrollment.expectedMemberId)
        runCatching {
            next.sub = listen(next.controller) {
                worker.executeOrDrop { if (followed === next) changed(next.controller) }
            }
            next.controller.start()
        }.onFailure { end(next) }
    }

    private fun end(of: Followed<T>) {
        followed = null
        runCatching { of.sub?.close() }
        runCatching { of.controller.close() }
        ended()
    }
}
