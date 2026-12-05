package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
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
    private val enrollment: SidecarMemberEnrollment,
    private val hostChanges: Flow<Unit>,
) : BotWorkSource {
    private val retired = AtomicBoolean(false)

    private fun inScope(): Boolean = !retired.get() && onOriginalSession()

    override fun current(): Boolean = runCatching {
        inScope() && enrollment.current && inScope()
    }.getOrDefault(false)

    private fun verified(): Boolean = runCatching {
        inScope() && enrollment.verifiedForRead() && inScope()
    }.getOrDefault(false)

    override fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable {
        val job = scope.launch(Dispatchers.IO) {
            val pending = Channel<String>(Channel.CONFLATED)
            fun refuse() {
                if (retired.compareAndSet(false, true)) deliver(BotWorkMessage.Refused)
            }
            fun admit(): Boolean {
                if (!isActive) return false
                if (verified()) return true
                refuse()
                return false
            }
            val watch = launch {
                if (hostChanges.firstOrNull { !verified() } != null) {
                    refuse()
                    pending.cancel()
                }
            }
            var subscription: Sub? = null
            try {
                if (!admit()) return@launch
                val work = checkNotNull(harness.work(pair.agent, pair.run))
                if (!admit()) return@launch
                // The installed listener supplies the initial snapshot. Delivery can start before subscribe returns.
                subscription = checkNotNull(work.subscribe(SidecarHarnessWorkListener { json ->
                    pending.trySend(json)
                }))
                if (!admit()) return@launch
                for (json in pending) {
                    if (!admit()) break
                    val update = decodeBotWorkMessage(json)
                    if (!admit()) break
                    deliver(update)
                    if ((update is BotWorkMessage.Closed && update.pair == pair) || update == BotWorkMessage.Failed) break
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                deliver(BotWorkMessage.Failed)
            } finally {
                watch.cancel()
                pending.cancel()
                runCatching { subscription?.close() }
            }
        }
        return AutoCloseable { job.cancel() }
    }

    companion object {
        /** The session owner supplies its held Harness and a check for the original visible selection. */
        suspend fun bind(
            pair: BotWorkPair,
            harness: SidecarHarness,
            sidecar: Sidecar,
            host: SidecarHost,
            access: SidecarSdkAccess,
            scope: CoroutineScope,
            stillSelected: () -> Boolean,
        ): BotLocalWorkSource? = withContext(Dispatchers.IO) {
            val current = {
                scope.isActive && stillSelected() && access.sidecar.value === sidecar && sidecarSurfaceRuns(host.state.value)
            }
            if (!pair.valid() || !current()) return@withContext null
            val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
            val changes = combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
            BotLocalWorkSource(pair, harness, scope, current, enrollment, changes).takeIf { it.verified() }
        }
    }
}
