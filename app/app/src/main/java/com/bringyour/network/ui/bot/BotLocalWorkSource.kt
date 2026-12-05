package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness
import com.bringyour.sdk.SidecarHarnessWorkListener
import com.bringyour.sdk.Sub
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads a selected session's Work from its existing local Harness and owns only the subscription. */
internal class BotLocalWorkSource private constructor(
    override val pair: BotWorkPair,
    private val harness: SidecarHarness,
    private val scope: CoroutineScope,
    private val onOriginalSession: () -> Boolean,
    private val account: SidecarSignInBinding<Api>,
    private val enrollment: SidecarMemberEnrollment,
    private val hostChanges: Flow<Unit>,
) : BotWorkSource {
    private val retired = AtomicBoolean(false)

    private fun inScope(): Boolean = !retired.get() && account.current && onOriginalSession()

    override fun current(): Boolean = runCatching {
        inScope() && enrollment.current && inScope()
    }.getOrDefault(false)

    private fun verified(): Boolean = runCatching {
        inScope() && enrollment.verifiedForRead() && inScope()
    }.getOrDefault(false)

    override fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable {
        fun refuse() {
            if (retired.compareAndSet(false, true)) deliver(BotWorkMessage.Refused)
        }
        val ownerCancellation = watchBotWorkOwnerCancellation(scope, ::refuse)
        val job = scope.launch(Dispatchers.IO) {
            val pending = BotWorkInbox(pair)
            val changed = Channel<Unit>(Channel.CONFLATED)
            fun closePending() {
                pending.close()
                changed.cancel()
            }
            fun admit(): Boolean {
                if (!isActive) return false
                if (verified()) return true
                refuse()
                return false
            }
            val watch = launch {
                hostChanges.firstOrNull { !verified() }
                refuse()
                closePending()
            }
            var subscription: Sub? = null
            var accountNotice: Sub? = null
            try {
                if (!admit()) return@launch
                val api = account.api() ?: run {
                    refuse()
                    return@launch
                }
                accountNotice = checkNotNull(api.addAccountSignInRequiredListener {
                    refuse()
                    closePending()
                })
                if (!admit()) return@launch
                val work = checkNotNull(harness.work(pair.agent, pair.run))
                if (!admit()) return@launch
                // The installed listener supplies the initial snapshot. Delivery can start before subscribe returns.
                subscription = checkNotNull(work.subscribe(SidecarHarnessWorkListener { json ->
                    if (!retired.get() && pending.offer(json)) changed.trySend(Unit)
                }))
                if (!admit()) return@launch
                for (signal in changed) {
                    for (update in pending.drain()) {
                        if (!admit()) return@launch
                        deliver(update)
                        if (update is BotWorkMessage.Closed) {
                            runCatching { subscription?.close() }
                            subscription = null
                            closePending()
                            // The terminal view is still private while it remains on this screen.
                            watch.join()
                            return@launch
                        }
                        if (update == BotWorkMessage.Failed) return@launch
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                deliver(BotWorkMessage.Failed)
            } finally {
                watch.cancel()
                closePending()
                runCatching { subscription?.close() }
                runCatching { accountNotice?.close() }
            }
        }
        job.invokeOnCompletion { ownerCancellation.close() }
        return AutoCloseable {
            ownerCancellation.close()
            job.cancel()
        }
    }

    /** T1 must eventually publish this tuple from the same held local session. */
    private class HeldSelection(val sidecar: Sidecar, val harness: SidecarHarness, val pair: BotWorkPair)

    private companion object {
        /** The live factory remains private until T1 owns the matching Sidecar and local Harness. */
        private suspend fun bind(
            selection: StateFlow<HeldSelection?>,
            host: SidecarHost,
            access: SidecarSdkAccess,
            scope: CoroutineScope,
        ): BotLocalWorkSource? = withContext(Dispatchers.IO) {
            val held = selection.value ?: return@withContext null
            val current = {
                scope.isActive && botWorkOwnerMatches(held, selection.value, held.sidecar, access.sidecar.value) &&
                    sidecarSurfaceRuns(host.state.value)
            }
            if (!held.pair.valid() || !current()) return@withContext null
            val account = access.teamSignIn(held.sidecar) ?: return@withContext null
            val enrollment = access.memberEnrollment(held.sidecar) ?: return@withContext null
            val changes = combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, selection) {
                    _, _, _, _, _ -> Unit
            }
            BotLocalWorkSource(held.pair, held.harness, scope, current, account, enrollment, changes).takeIf { it.verified() }
        }
    }
}
