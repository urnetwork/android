package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A T9 search borrows T1's foreground harness. The app binding is
 * checked on both sides of the SDK's separate signed membership check.
 */
internal class BotSessionSearchOwner(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : BotSessionsOwner {
    private val current = MutableStateFlow<BotSessionsOwnerState?>(null)
    override val state = current.asStateFlow()

    private class Borrow(
        val sidecar: Sidecar,
        val harness: SidecarHarness,
        val enrollment: SidecarMemberEnrollment,
        val scope: BotSessionsScope,
        val signedIn: () -> Boolean,
    )

    @Volatile private var borrow: Borrow? = null

    /** Bind only while the app can prove this exact sign-in and enrollment. */
    fun refresh() {
        if (borrow?.let { isCurrent(it.scope) } == true) return
        clear()
        val sidecar = access.sidecar.value ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        val network = access.teamNetworkId(sidecar) ?: return
        val enrollment = access.memberEnrollment(sidecar) ?: return
        val harness = harnesses.harnessOf(sidecar) ?: return
        val scope = BotSessionsScope(sidecar, network, enrollment.expectedMemberId, enrollment.generation, harness)
        borrow = Borrow(sidecar, harness, enrollment, scope) { signIn.current }
        if (isCurrent(scope)) current.value = BotSessionsOwnerState(scope) else clear()
    }

    fun clear() {
        borrow = null
        current.value = null
    }

    override fun isCurrent(scope: BotSessionsScope): Boolean {
        val active = borrow ?: return false
        return active.scope === scope && access.sidecar.value === active.sidecar &&
            active.signedIn() && active.enrollment.observationCurrent &&
            sidecarSurfaceRuns(host.state.value) && harnesses.harnessOf(active.sidecar) === active.harness &&
            borrow === active
    }

    override fun searchVerified(scope: BotSessionsScope, queryJson: String): BotSessionsReply {
        val active = borrow ?: return BotSessionsReply.Refused
        if (active.scope !== scope || !isCurrent(scope) || !active.enrollment.verifiedForRead()) {
            return BotSessionsReply.Refused
        }
        val reply = runCatching {
            active.harness.searchRunsForMember(scope.networkId, scope.memberId, queryJson)
        }.getOrNull() ?: return BotSessionsReply.Refused
        return if (active.enrollment.verifiedForRead() && isCurrent(scope)) BotSessionsReply.Json(reply)
        else BotSessionsReply.Refused
    }
}

/** A returned name is never interpreted as a command or an arbitrary desktop path. */
internal fun botSessionFileName(path: String, hasAgent: Boolean): Boolean {
    if (path.isBlank() || path != path.trim() || '\\' in path ||
        path.any { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
    ) return false
    val remote = path.startsWith("ur://")
    if (!remote && (!hasAgent || ':' in path)) return false
    val parts = path.removePrefix("ur://").split('/')
    return (!remote || parts.size >= 3) && parts.none { it.isEmpty() || it == "." || it == ".." }
}
