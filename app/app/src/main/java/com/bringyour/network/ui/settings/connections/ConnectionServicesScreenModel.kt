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
    val read: suspend () -> ConnectionServicesState,
)

/** The route calls show on resume and hide on pause or disposal. The model's scope runs on Main. */
@MainThread
internal class ConnectionServicesScreenModel(private val scope: CoroutineScope) {
    private var publishedState by mutableStateOf<ConnectionServicesState>(ConnectionServicesState.Hidden)
    private var disclosureSelection by mutableStateOf<DisclosureSelection?>(null)

    val state: ConnectionServicesState
        get() {
            val published = publishedState
            return if (source?.isCurrent() == false) idleState() else published
        }

    val preview: ConnectionServiceRow?
        get() = (disclosureSelection as? DisclosureSelection.Preview)?.row?.takeIf {
            source?.isCurrent() == true
        }

    private var host: SidecarHostState = SidecarHostState.Off
    private var source: ConnectionServicesSource? = null
    private var visible = false
    private var pending: Job? = null

    fun setSource(host: SidecarHostState, source: ConnectionServicesSource?) {
        val admitted = source?.takeIf { sidecarSurfaceRuns(host) && it.isCurrent() }
        if (this.host == host && this.source === admitted) return
        this.host = host
        this.source = admitted
        retireRead()
        readCurrent()
    }

    fun show() {
        if (visible) return
        visible = true
        readCurrent()
    }

    fun hide() {
        visible = false
        retireRead()
        publishedState = ConnectionServicesState.Hidden
    }

    fun retry() {
        if (state is ConnectionServicesState.Unavailable) readCurrent()
    }

    fun openDisclosure(row: ConnectionServiceRow) {
        val catalogue = state as? ConnectionServicesState.Loaded ?: return
        if (disclosureSelection != null || row !in catalogue.rows) return
        readCurrent(DisclosureSelection.Revalidating(row, catalogue))
    }

    /** Dismisses a preview or its in-flight selection and returns the row to focus. */
    fun dismissDisclosure(): String? {
        val selection = disclosureSelection ?: return null
        val currentSource = source
        retireRead()
        if (selection is DisclosureSelection.Revalidating) {
            publishedState =
                if (currentSource != null && currentSource.isCurrent() &&
                    currentSource.canPublish() && currentSource.isCurrent()
                ) {
                    selection.catalogue
                } else {
                    idleState()
                }
        }
        return selection.row.id
    }

    private fun retireRead() {
        val retired = pending
        pending = null
        disclosureSelection = null
        retired?.cancel()
    }

    private fun readCurrent(selection: DisclosureSelection.Revalidating? = null) {
        val currentSource = source
        if (!visible || currentSource == null || !currentSource.isCurrent()) {
            publishedState = idleState()
            return
        }

        disclosureSelection = selection
        publishedState = ConnectionServicesState.Loading
        val read = scope.launch(start = CoroutineStart.LAZY) {
            val request = coroutineContext.job
            if (pending !== request) return@launch
            val result = if (currentSource.isCurrent()) {
                try {
                    currentSource.read()
                } catch (cancelled: CancellationException) {
                    if (pending === request) {
                        clearResult()
                    }
                    throw cancelled
                } catch (_: Exception) {
                    ConnectionServicesState.Unavailable.Refused
                }
            } else {
                idleState()
            }
            val freshRow = if (selection != null && result is ConnectionServicesState.Loaded) {
                result.rows.firstOrNull { it == selection.row }
            } else {
                null
            }
            if (pending !== request) return@launch
            val canPublish = isActive && currentSource.isCurrent() && currentSource.canPublish()
            if (pending !== request) return@launch
            if (!canPublish || !isActive || !currentSource.isCurrent()) {
                clearResult()
                return@launch
            }
            pending = null
            disclosureSelection = freshRow?.let { DisclosureSelection.Preview(it) }
            publishedState = result
        }
        pending = read
        if (!read.start()) {
            clearResult()
        }
    }

    private fun clearResult() {
        pending = null
        disclosureSelection = null
        publishedState = idleState()
    }

    private fun idleState(): ConnectionServicesState = when {
        !visible -> ConnectionServicesState.Hidden
        sidecarSurfaceRuns(host) -> ConnectionServicesState.Host(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
        )
        else -> ConnectionServicesState.Host(host)
    }

    private sealed interface DisclosureSelection {
        val row: ConnectionServiceRow

        data class Revalidating(
            override val row: ConnectionServiceRow,
            val catalogue: ConnectionServicesState.Loaded,
        ) : DisclosureSelection

        data class Preview(override val row: ConnectionServiceRow) : DisclosureSelection
    }
}
