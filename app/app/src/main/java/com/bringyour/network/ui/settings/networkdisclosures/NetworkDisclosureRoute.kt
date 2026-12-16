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
            fun hostCurrent() = entryCurrent() && gate.open.value && sidecarSurfaceRuns(host.state.value) &&
                access.sidecar.value === sidecar
            if (!hostCurrent()) return null
            val signIn = access.teamSignIn(sidecar) ?: return null
            if (!hostCurrent() || !signIn.current) return null
            val api = signIn.api() ?: return null
            val networkId = access.teamNetworkId(sidecar) ?: return null
            fun signedIn() = hostCurrent() && signIn.current &&
                runCatching { !api.hasAccountSignInNotice() }.getOrDefault(false)
            if (!signedIn()) return null
            val enrollment = access.memberEnrollment(sidecar) ?: return null
            val retired = AtomicBoolean(false)
            fun scopeCurrent(): Boolean {
                if (!retired.get() && enrollment.observationCurrent && signedIn() && !retired.get()) return true
                retired.set(true)
                return false
            }
            if (!scopeCurrent() || !enrollment.verifiedForRead() || !scopeCurrent()) return null
            val committed = readSidecarCommittedEnrollment(sidecar.enrollment)?.takeIf {
                it.version == 1 && it.enrolled && it.generation > 0 && it.parentClientId.isNotBlank()
            } ?: return null
            fun verified() = try {
                scopeCurrent() && enrollment.verifiedForRead() && scopeCurrent() &&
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
                    check(verified())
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
                observeNetworkDisclosureChanges(
                    current = ::scopeCurrent,
                    observeAccount = {
                        val notice = checkNotNull(api.addAccountSignInRequiredListener {
                            retired.set(true)
                            changed()
                        })
                        AutoCloseable { notice.close() }
                    },
                    observeDisclosures = {
                        val disclosures = checkNotNull(sidecar.addDisclosuresListener { changed() })
                        AutoCloseable { disclosures.close() }
                    },
                )
            }
        }
    }
}

internal fun observeNetworkDisclosureChanges(
    current: () -> Boolean,
    observeAccount: () -> AutoCloseable,
    observeDisclosures: () -> AutoCloseable,
): AutoCloseable {
    check(current())
    val account = observeAccount()
    try {
        // Registering the account observer may immediately deliver an outstanding sign-in notice.
        check(current())
        val disclosures = observeDisclosures()
        try {
            check(current())
        } catch (failure: Exception) {
            disclosures.close()
            throw failure
        }
        return AutoCloseable { try { disclosures.close() } finally { account.close() } }
    } catch (failure: Exception) {
        account.close()
        throw failure
    }
}
