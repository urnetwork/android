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
 * [ended] called, when the Sidecar, the sign-in or the enrollment changes. No
 * Sidecar is opened for this.
 */
internal class MemberFollow<T : ViewController>(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    // the sdk is read here
    private val worker: ExecutorService,
    private val open: (Sidecar, Api) -> T,
    private val listen: (T, () -> Unit) -> Sub?,
    // both on the worker
    private val changed: (T) -> Unit,
    private val ended: () -> Unit,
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
            combine(host.state, access.sidecar, access.memberEnrollmentChanges, access.teamSignInChanges) { state, sidecar, _, _ ->
                sidecar?.takeIf { sidecarSurfaceRuns(state) }
            }.collect { sidecar -> worker.executeOrDrop { follow(sidecar) } }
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
