package com.bringyour.network.ui.settings.networkdisclosures

import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.readSidecarCommittedEnrollment
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

// Create once for the opening navigation entry. Its thread-safe entry check must retire on exit,
// including when the same account opens Settings again.
internal class NetworkDisclosureRoute private constructor(
    val networkId: String,
    val source: NetworkDisclosureSource,
    val changes: Flow<Unit>,
    val observe: (changed: () -> Unit) -> AutoCloseable,
) {
    companion object {
        suspend fun capture(
            access: SidecarSdkAccess,
            host: SidecarHost,
            gate: SidecarAppGate,
            entryCurrent: () -> Boolean,
        ): NetworkDisclosureRoute? = withContext(Dispatchers.IO) {
            try {
                captureOnWorker(access, host, gate, entryCurrent)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

        private fun captureOnWorker(
            access: SidecarSdkAccess,
            host: SidecarHost,
            gate: SidecarAppGate,
            entryCurrent: () -> Boolean,
        ): NetworkDisclosureRoute? {
            val sidecar = access.sidecar.value ?: return null
            val signIn = access.teamSignIn(sidecar) ?: return null
            val api = signIn.api() ?: return null
            val networkId = access.teamNetworkId(sidecar) ?: return null
            val enrollment = access.memberEnrollment(sidecar) ?: return null
            val retired = AtomicBoolean(false)
            fun scopeCurrent(): Boolean {
                if (!retired.get() && entryCurrent() && gate.open.value && sidecarSurfaceRuns(host.state.value) &&
                    access.sidecar.value === sidecar && signIn.current && enrollment.observationCurrent &&
                    runCatching { !api.hasAccountSignInNotice() }.getOrDefault(false) && !retired.get()) return true
                retired.set(true)
                return false
            }
            if (!scopeCurrent() || !enrollment.verifiedForRead()) return null
            val committed = readSidecarCommittedEnrollment(sidecar.enrollment)?.takeIf {
                it.version == 1 && it.enrolled && it.generation > 0 && it.parentClientId.isNotBlank()
            } ?: return null
            fun verified() = try {
                scopeCurrent() && enrollment.verifiedForRead() &&
                    readSidecarCommittedEnrollment(sidecar.enrollment) == committed && scopeCurrent()
            } catch (_: Exception) {
                false
            }
            if (!verified()) return null
            val source = object : NetworkDisclosureSource {
                override fun current() = scopeCurrent()

                override fun open(locale: String): NetworkDisclosureReview {
                    check(verified())
                    val native = sidecar.openNetworkDisclosureReview(api, networkId, enrollment.expectedMemberId,
                        committed.generation, locale)
                    val result = native.disclosures()
                    val policy = readNetworkDisclosurePolicy(result, locale)
                    check(verified())
                    return object : NetworkDisclosureReview {
                        override val policy = policy
                        override fun stillCurrent() = verified() && native.disclosures() == result && verified()
                        override fun acknowledge(shown: NetworkDisclosure, active: () -> Boolean): NetworkDisclosureOutcome {
                            if (!active() || !verified() || !active()) return NetworkDisclosureOutcome.Refused
                            return try {
                                native.ackShown(shown.id, shown.version, shown.revision, shown.locale)
                                NetworkDisclosureOutcome.Saved
                            } catch (failure: Exception) {
                                networkDisclosureFailure(failure.message)
                            }
                        }
                    }
                }
            }
            val changes = combine(host.state, gate.open, access.sidecar, access.teamSignInChanges,
                access.memberEnrollmentChanges) { _, _, _, _, _ -> Unit }
            return NetworkDisclosureRoute(networkId, source, changes) { changed ->
                val notice = checkNotNull(api.addAccountSignInRequiredListener {
                    retired.set(true)
                    changed()
                })
                try {
                    val disclosures = checkNotNull(sidecar.addDisclosuresListener { changed() })
                    AutoCloseable { try { disclosures.close() } finally { notice.close() } }
                } catch (failure: Exception) {
                    notice.close()
                    throw failure
                }
            }
        }
    }
}
