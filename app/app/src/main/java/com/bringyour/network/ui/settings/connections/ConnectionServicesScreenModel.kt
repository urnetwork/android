package com.bringyour.network.ui.settings.connections

import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * One source per local Sidecar, app sign-in and enrolled-member lifetime. The current check
 * observes that lifetime without blocking. The adapter checks the SDK on the worker and may
 * synchronously fence publication using the SDK's in-memory account sign-in notice.
 */
internal class ConnectionServicesSource(
    val isCurrent: () -> Boolean,
    val canPublish: () -> Boolean = { true },
    val read: suspend () -> ConnectionServicesRead,
)

/** The route calls show on resume and hide on pause or disposal. The model's scope runs on Main. */
@MainThread
internal class ConnectionServicesScreenModel(private val scope: CoroutineScope) {
    var state by mutableStateOf<ConnectionServicesState>(ConnectionServicesState.Hidden)
        private set

    private var host: SidecarHostState = SidecarHostState.Off
    private var source: ConnectionServicesSource? = null
    private var visible = false
    private var pending: Job? = null

    fun setSource(host: SidecarHostState, source: ConnectionServicesSource?) {
        val admitted = source?.takeIf { sidecarSurfaceRuns(host) && it.isCurrent() }
        if (this.host == host && this.source === admitted) return
        this.host = host
        this.source = admitted
        cancelRead()
        readCurrent()
    }

    fun show() {
        if (visible) return
        visible = true
        readCurrent()
    }

    fun hide() {
        visible = false
        cancelRead()
        state = ConnectionServicesState.Hidden
    }

    fun retry() {
        if (state is ConnectionServicesState.Unavailable) readCurrent()
    }

    private fun cancelRead() {
        val retired = pending
        pending = null
        retired?.cancel()
    }

    private fun readCurrent() {
        val currentSource = source
        if (!visible || currentSource == null || !currentSource.isCurrent()) {
            state = idleState()
            return
        }

        state = ConnectionServicesState.Loading
        val read = scope.launch(start = CoroutineStart.LAZY) {
            val request = coroutineContext.job
            if (pending !== request) return@launch
            val result = if (currentSource.isCurrent()) {
                try {
                    val reply = currentSource.read()
                    if (pending !== request) return@launch
                    decodeConnectionServices(reply)
                } catch (cancelled: CancellationException) {
                    if (pending === request) {
                        pending = null
                        state = idleState()
                    }
                    throw cancelled
                } catch (_: Exception) {
                    ConnectionServicesState.Unavailable.Refused
                }
            } else {
                idleState()
            }
            if (pending !== request) return@launch
            val canPublish = isActive && currentSource.isCurrent() && currentSource.canPublish()
            if (pending !== request) return@launch
            pending = null
            state = if (canPublish && isActive && currentSource.isCurrent()) result else idleState()
        }
        pending = read
        if (!read.start()) {
            pending = null
            state = idleState()
        }
    }

    private fun idleState(): ConnectionServicesState = when {
        !visible -> ConnectionServicesState.Hidden
        sidecarSurfaceRuns(host) -> ConnectionServicesState.Host(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
        )
        else -> ConnectionServicesState.Host(host)
    }
}
