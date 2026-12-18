package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.intent.QuestionSource
import com.bringyour.network.ui.bot.intent.RunQuestion
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness
import com.bringyour.sdk.SidecarHarnessWork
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
    private val account: SidecarSignInBinding<Api>,
    private val enrollment: SidecarMemberEnrollment,
    private val hostChanges: Flow<Unit>,
) : BotRunWorkSource {
    private val retired = AtomicBoolean(false)

    override val questions = object : QuestionSource {
        private val released = AtomicBoolean(false)

        override fun current(): Boolean = !released.get() && this@BotLocalWorkSource.current()

        override fun release() {
            released.set(true)
        }

        override fun pending(done: (List<RunQuestion>?) -> Unit) {
            scope.launch(Dispatchers.IO) {
                val reply = runCatching {
                    check(verified() && current())
                    RunQuestion.pending(pair, harness.pendingQuestions(pair.agent, pair.run))
                }.getOrNull()
                if (isActive) done(reply?.takeIf { verified() })
            }
        }

        override fun answer(card: RunQuestion, response: String, done: (Boolean) -> Unit) {
            scope.launch(Dispatchers.IO) {
                val accepted = runCatching {
                    check(card.pair == pair && verified() && current())
                    val pending = RunQuestion.pending(pair, harness.pendingQuestions(pair.agent, pair.run))
                    check(card in pending && verified() && isActive && current())
                    harness.respondQuestion(pair.agent, pair.run, response)
                    verified()
                }.getOrDefault(false)
                if (isActive) done(accepted)
            }
        }
    }

    private fun inScope(): Boolean = !retired.get() && account.current && onOriginalSession()

    override fun current(): Boolean = runCatching {
        inScope() && enrollment.current && inScope()
    }.getOrDefault(false)

    private fun verified(): Boolean = runCatching {
        inScope() && enrollment.verifiedForRead() && inScope()
    }.getOrDefault(false)

    override val pages = object : BotWorkPages {
        override suspend fun items(reference: BotWorkPlanRef, query: String) =
            readPage(reference) { it.items(query) }

        override suspend fun earlierGoals(before: String) = readPage(null) { it.earlierGoals(before) }
    }

    // Items is a read of a step in the current plan. A later plan may reuse both the step and its title.
    private suspend fun readPage(reference: BotWorkPlanRef?, read: (SidecarHarnessWork) -> String?): String? =
        withContext(Dispatchers.IO) {
            if (!verified() || !scope.isActive) return@withContext null
            try {
                val source = harness.work(pair.agent, pair.run) ?: return@withContext null
                fun matches(): Boolean {
                    if (reference == null) return true
                    val snapshot = (decodeBotWorkMessage(source.state().orEmpty()) as? BotWorkMessage.Snapshot)?.value
                        ?: return false
                    val report = snapshot.work ?: return false
                    return pair == reference.pair && snapshot.pair == pair &&
                        snapshot.revision == reference.reportRevision &&
                        report.goalRevision == reference.goalRevision && report.revision == reference.reportRevision
                }
                if (!matches() || !verified()) return@withContext null
                read(source)?.takeIf { isActive && scope.isActive && verified() && matches() && verified() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    override fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable = observe { update, _ -> deliver(update) }

    /** T25's own observation: the states as the sdk wrote them, under the same checks as the bar's. */
    override fun subscribeStates(onState: (String) -> Unit, onWithdraw: () -> Unit): AutoCloseable =
        observe { update, raw ->
            when (update) {
                BotWorkMessage.Refused -> onWithdraw()
                // a failure the sdk did not write reads as one too
                else -> onState(raw ?: "null")
            }
        }

    // the subscription with each admitted update and the state it was read from, null for one of the app's own
    private fun observe(deliver: (BotWorkMessage, String?) -> Unit): AutoCloseable {
        // a refusal retires the source, and each observation of it hears its own once
        val refused = AtomicBoolean(false)
        fun refuse() {
            retired.set(true)
            if (refused.compareAndSet(false, true)) deliver(BotWorkMessage.Refused, null)
        }
        val ownerCancellation = watchBotWorkOwnerCancellation(scope, ::refuse)
        val job = scope.launch(Dispatchers.IO) {
            val pending = BotWorkInbox(pair)
            // the states the pending snapshot and the pending end were read from
            val states = arrayOfNulls<String>(2)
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
                    if (retired.get()) return@SidecarHarnessWorkListener
                    val update = decodeBotWorkMessage(json.orEmpty())
                    val offered = synchronized(states) {
                        pending.offer(update).also { offered ->
                            if (offered) states[if (update is BotWorkMessage.Snapshot) 0 else 1] = json
                        }
                    }
                    if (offered) changed.trySend(Unit)
                }))
                if (!admit()) return@launch
                for (signal in changed) {
                    val drained = synchronized(states) {
                        pending.drain().map { update ->
                            update to states[if (update is BotWorkMessage.Snapshot) 0 else 1]
                        }.also { states.fill(null) }
                    }
                    for ((update, state) in drained) {
                        if (!admit()) return@launch
                        deliver(update, state)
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
                deliver(BotWorkMessage.Failed, null)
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

    companion object {
        /**
         * T1's session Work: [pair] of the Harness T1 opened on [sidecar], read while that Sidecar is the open
         * one, the sidecar runs, the sign-in and member enrollment that opened it hold, and [held] says T1 still
         * holds the Harness and the session. Null where any of them does not hold now.
         */
        suspend fun open(
            sidecar: Sidecar,
            harness: SidecarHarness,
            pair: BotWorkPair,
            host: SidecarHost,
            access: SidecarSdkAccess,
            scope: CoroutineScope,
            held: () -> Boolean,
        ): BotLocalWorkSource? = withContext(Dispatchers.IO) {
            val current = {
                scope.isActive && runCatching(held).getOrDefault(false) &&
                    access.sidecar.value === sidecar && sidecarSurfaceRuns(host.state.value)
            }
            if (!pair.valid() || !current()) return@withContext null
            val account = access.teamSignIn(sidecar) ?: return@withContext null
            val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
            val changes = combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                    _, _, _, _ -> Unit
            }
            BotLocalWorkSource(pair, harness, scope, current, account, enrollment, changes).takeIf { it.verified() }
        }
    }
}
