package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal interface BridgeSignInSource : BridgeScope {
    fun verified(): Boolean
    fun listenToNames(notify: () -> Unit): () -> Unit
    fun readName(target: BridgeTarget): BridgeSignInState?
    fun saveName(request: BridgeSignInRequest): BridgeSignInResult
}

/** An open name belongs to one resumed page, sign-in and verified enrollment. */
internal class BridgeSignInPage(
    val target: BridgeTarget,
    private val source: BridgeSignInSource,
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) {
    var shown by mutableStateOf<BridgeSignInState?>(null)
        private set
    var review by mutableStateOf<BridgeSignInRequest?>(null)
        private set
    var result by mutableStateOf<BridgeSignInResult?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    private var active = true
    private var pending: BridgeSignInRequest? = null
    private val signals = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    fun observe() {
        if (!active || job != null) return
        job = scope.launch {
            var detach: (() -> Unit)? = null
            try {
                withContext(worker) {
                    check(source.verified())
                    detach = source.listenToNames { signals.trySend(Unit) }
                }
                signals.trySend(Unit)
                for (signal in signals) {
                    val change = pending
                    pending = null
                    val (reply, state) = withContext(worker) { read(change) }
                    if (!active) return@launch
                    if (!source.current() || reply == BridgeSignInResult.Lost) {
                        shown = null
                        review = null
                        saving = false
                        result = BridgeSignInResult.Lost
                        break
                    }
                    publish(state, reply)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (active) publish(null, BridgeSignInResult.Failed)
            } finally {
                withContext(NonCancellable + worker) { runCatching { detach?.invoke() } }
            }
        }
    }

    private fun read(change: BridgeSignInRequest?): Pair<BridgeSignInResult?, BridgeSignInState?> {
        if (!source.verified()) return BridgeSignInResult.Lost to null
        val current = source.readName(target)
        if (change == null) return null to current
        if (change.shown != current || !change.allowed(now())) return BridgeSignInResult.Failed to current
        if (!source.verified()) return BridgeSignInResult.Lost to null
        val reply = runCatching { source.saveName(change) }.getOrDefault(BridgeSignInResult.Failed)
        if (!source.verified()) return BridgeSignInResult.Lost to null
        return reply to source.readName(target)
    }

    private fun publish(state: BridgeSignInState?, reply: BridgeSignInResult?) {
        if (shown != state) {
            shown = state
            review = null
        }
        if (reply != null) {
            saving = false
            result = reply
        } else if (state == null) {
            result = BridgeSignInResult.Failed
        } else if (result == BridgeSignInResult.Failed) {
            result = null
        }
    }

    fun preview(change: BridgeSignInRequest) {
        if (!active || !source.current() || review != null || saving || shown !== change.shown || !change.allowed(now())) return
        review = change
    }

    fun cancel() {
        review = null
    }

    fun confirm(change: BridgeSignInRequest) {
        if (!active || saving || review !== change) return
        review = null
        if (!source.current() || shown !== change.shown || !change.allowed(now())) {
            publish(null, BridgeSignInResult.Lost)
            return
        }
        saving = true
        pending = change
        signals.trySend(Unit)
    }

    fun close() {
        active = false
        review = null
        pending = null
        shown = null
        result = null
        signals.close()
        job?.cancel()
    }
}
