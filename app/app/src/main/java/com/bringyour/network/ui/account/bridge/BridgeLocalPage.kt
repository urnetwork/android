package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal interface BridgeLocalSource : BridgeScope {
    fun localDevice(id: String): BridgeLocalDevice?
    fun change(action: BridgeLocalAction, currentPage: () -> Boolean)
}

internal class BridgeLocalPage(
    val id: String,
    private val source: BridgeLocalSource,
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher = Dispatchers.IO,
    private val changed: () -> Unit,
) {
    @Volatile private var closed = false
    private var job: Job? = null
    var device by mutableStateOf<BridgeLocalDevice?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    fun reload() = read(null)

    fun apply(action: BridgeLocalAction) {
        if (device?.permits(action) == true) read(action)
    }

    private fun current() = !closed && source.current()

    private fun read(action: BridgeLocalAction?) {
        if (busy || !current()) return
        failed = false
        busy = true
        job = scope.launch {
            try {
                if (action != null) {
                    withContext(worker) {
                        check(current())
                        source.change(action, ::current)
                    }
                    if (current()) changed()
                }
                val result = withContext(worker) { if (current()) source.localDevice(id) else null }
                if (current()) {
                    device = result
                    failed = result == null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) {
                    device = null
                    failed = true
                }
            } finally {
                if (!closed) busy = false
            }
        }
    }

    fun close() {
        closed = true
        job?.cancel()
        device = null
    }
}
