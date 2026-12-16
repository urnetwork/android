package com.bringyour.network.ui.settings.networkdisclosures

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Settings transfers the same account-notice observer to the selected destination. Closing an
// opening permanently retires its SDK callbacks, including ones still running on the read worker.
internal class NetworkDisclosureOpening : AutoCloseable {
    private val active = AtomicBoolean(true)
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private var observer: AutoCloseable? = null

    fun current() = active.get()

    // observe and close run on the navigation thread. SDK readers only call current.
    fun observe(subscribe: (() -> Unit) -> AutoCloseable): Boolean {
        val subscription = runCatching { subscribe { changed.trySend(Unit) } }.getOrNull() ?: return false
        if (!current()) {
            subscription.close()
            return false
        }
        observer = subscription
        return true
    }

    override fun close() {
        if (active.getAndSet(false)) {
            runCatching { observer?.close() }
            observer = null
            changed.close()
        }
    }

    suspend fun awaitTap(
        source: NetworkDisclosureSource,
        actorChanges: Flow<Unit>,
        locale: String,
        worker: CoroutineDispatcher,
        settings: NetworkDisclosureSettings,
        visible: () -> Boolean,
        show: ((() -> Unit)?) -> Unit,
    ): Boolean = coroutineScope {
        var shown: NetworkDisclosureReview? = null
        var requested: NetworkDisclosureReview? = null
        val watchActor = launch { actorChanges.collect { changed.trySend(Unit) } }
        try {
            while (isActive && visible() && current() && source.current()) {
                val previous = shown
                val tapped = requested
                requested = null
                val proof = withContext(worker) {
                    networkDisclosureWork.withLock {
                        try {
                            if (!current() || !source.current()) null
                            else previous?.takeIf { it.stillCurrent() } ?: source.open(locale)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                if (!visible() || !current() || !source.current()) break
                shown = proof
                if (tapped != null && tapped === proof) return@coroutineScope true
                show(proof?.let { displayed ->
                    {
                        if (visible() && current() && shown === displayed) {
                            requested = displayed
                            changed.trySend(Unit)
                        }
                        Unit
                    }
                })
                withTimeoutOrNull(settings.refreshMillis) { changed.receiveCatching() }
            }
            false
        } finally {
            shown = null
            watchActor.cancel()
        }
    }
}
