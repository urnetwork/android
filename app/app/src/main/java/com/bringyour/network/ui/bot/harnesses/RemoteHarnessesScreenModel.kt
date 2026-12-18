package com.bringyour.network.ui.bot.harnesses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import java.util.concurrent.atomic.AtomicBoolean

internal sealed interface RemoteHarnessesRead {
    // [enclavesListed]: the sdk lists enclaves among [rows]; while it doesn't, T2 keeps their row coming
    data class Loaded(val rows: List<RemoteHarnessRow>, val enclavesListed: Boolean) : RemoteHarnessesRead

    data object Refused : RemoteHarnessesRead

    data object Failed : RemoteHarnessesRead
}

/** The sdk seam: one controller belongs to one open Sidecar and one verified member enrollment. */
internal interface RemoteHarnessesController {
    val current: Boolean
    val runnable: Boolean

    fun read(request: RemoteHarnessesRequest, answer: (RemoteHarnessesRead) -> Unit)
}

/** Retiring a request stops a queued native read and drops a reply already in flight. */
internal class RemoteHarnessesRequest {
    private val running = AtomicBoolean(true)

    val active: Boolean get() = running.get()

    fun cancel() {
        running.set(false)
    }
}

internal sealed interface RemoteHarnessesStatus {
    // the sidecar doesn't run, or no member is signed in: the host's words
    data class Host(val state: SidecarHostState) : RemoteHarnessesStatus
    data object Loading : RemoteHarnessesStatus
    data object Loaded : RemoteHarnessesStatus
    data object Refused : RemoteHarnessesStatus
    data object Failed : RemoteHarnessesStatus
}

internal data class RemoteHarnessesUi(
    val status: RemoteHarnessesStatus = RemoteHarnessesStatus.Host(SidecarHostState.Off),
    val rows: List<RemoteHarnessRow> = emptyList(),
    val enclavesListed: Boolean = false,
)

/** What T2's remote section asks of its model. */
internal fun interface RemoteHarnessesActions {
    fun retry()
}

/**
 * T2's list of the member's remote harnesses (DESIGN-UI T2; the sdk's
 * RemoteHarnesses().ListForMember): main-thread confined, over a
 * [RemoteHarnessesController] that RemoteHarnessesViewModel opens per Sidecar
 * and verified member. The list is read when T2 shows and when the person asks
 * again, or on a member-bound roster notification. It holds only the
 * current member's verified list: a new controller forgets the rows the last
 * one read, a refusal clears them, and an answer to a retired read is dropped.
 */
internal class RemoteHarnessesScreenModel(private val post: (() -> Unit) -> Unit) : RemoteHarnessesActions {
    var ui by mutableStateOf(RemoteHarnessesUi())
        private set

    private var host: SidecarHostState = SidecarHostState.Off
    private var controller: RemoteHarnessesController? = null
    private var visible = false
    private var pending: RemoteHarnessesRequest? = null
    private var rows: List<RemoteHarnessRow> = emptyList()
    private var enclavesListed = false
    private var lastRead: RemoteHarnessesStatus = RemoteHarnessesStatus.Host(SidecarHostState.Starting)

    fun setSource(host: SidecarHostState, source: RemoteHarnessesController?) {
        val current = source?.takeIf { it.current && sidecarSurfaceShows(host) }
        val changed = controller !== current || this.host != host
        this.host = host
        if (controller !== current) {
            controller = current
            cancelRead()
            rows = emptyList()
            enclavesListed = false
            lastRead = RemoteHarnessesStatus.Host(SidecarHostState.Starting)
        }
        if (!sidecarSurfaceRuns(host)) cancelRead()
        if (changed) read() else render()
    }

    fun show() {
        if (visible) return
        visible = true
        read()
    }

    fun hide() {
        visible = false
        cancelRead()
        render()
    }

    override fun retry() = read()

    /** The roster changed during an older read. Discard that answer and any stale agent cards. */
    fun changed(source: RemoteHarnessesController) {
        if (controller !== source || !visible) return
        cancelRead()
        rows = emptyList()
        enclavesListed = false
        if (source.current) read() else setSource(host, null)
    }

    private fun cancelRead() {
        pending?.cancel()
        pending = null
    }

    private fun read() {
        val source = controller
        if (!visible || !sidecarSurfaceRuns(host) || source?.runnable != true || pending != null) {
            render()
            return
        }
        val request = RemoteHarnessesRequest()
        pending = request
        render()
        source.read(request) { answer ->
            post {
                if (pending !== request) return@post
                cancelRead()
                if (!source.current) {
                    setSource(host, null)
                    return@post
                }
                if (!source.runnable) {
                    render()
                    return@post
                }
                when (answer) {
                    is RemoteHarnessesRead.Loaded -> {
                        rows = answer.rows
                        enclavesListed = answer.enclavesListed
                        lastRead = RemoteHarnessesStatus.Loaded
                    }
                    RemoteHarnessesRead.Refused -> {
                        rows = emptyList()
                        enclavesListed = false
                        lastRead = RemoteHarnessesStatus.Refused
                    }
                    // the rows last read stay, under the failure's words
                    RemoteHarnessesRead.Failed -> lastRead = RemoteHarnessesStatus.Failed
                }
                render()
            }
        }
    }

    private fun render() {
        val active = visible && sidecarSurfaceRuns(host) && controller?.runnable == true
        val status = when {
            !visible || !sidecarSurfaceRuns(host) -> RemoteHarnessesStatus.Host(host)
            !active -> RemoteHarnessesStatus.Host(SidecarHostState.NotSignedIn)
            pending != null -> RemoteHarnessesStatus.Loading
            else -> lastRead
        }
        ui = RemoteHarnessesUi(status, rows.takeIf { active }.orEmpty(), enclavesListed && active)
    }
}
