package com.bringyour.network.ui.burner.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import java.util.concurrent.atomic.AtomicBoolean

internal sealed interface CalendarLinksRead {
    data class Loaded(val rows: List<CalendarLinkRow>) : CalendarLinksRead
    data object Refused : CalendarLinksRead
    data object Failed : CalendarLinksRead
}

/** One controller belongs to one open Sidecar and authenticated sign-in. */
internal interface CalendarLinksController {
    val current: Boolean
    val runnable: Boolean

    fun read(request: CalendarLinksRequest, answer: (CalendarLinksRead) -> Unit)
}

/** Retiring a request stops a queued native read and drops a reply already in flight. */
internal class CalendarLinksRequest {
    private val running = AtomicBoolean(true)

    val active: Boolean get() = running.get()

    fun cancel() {
        running.set(false)
    }
}

internal sealed interface CalendarLinksStatus {
    data class Host(val state: SidecarHostState) : CalendarLinksStatus
    data object Loading : CalendarLinksStatus
    data object Loaded : CalendarLinksStatus
    data object Refused : CalendarLinksStatus
    data object Failed : CalendarLinksStatus
}

internal data class CalendarLinksUi(
    val status: CalendarLinksStatus = CalendarLinksStatus.Host(SidecarHostState.Off),
    val rows: List<CalendarLinkRow> = emptyList(),
    val scrollVersion: Long = 0L,
)

/** Holds only the verified list of the current member. All state updates run on the main thread. */
internal class CalendarLinksScreenModel(private val post: (() -> Unit) -> Unit) {
    var ui by mutableStateOf(CalendarLinksUi())
        private set

    private var host: SidecarHostState = SidecarHostState.Off
    private var controller: CalendarLinksController? = null
    private var visible = false
    private var pending: CalendarLinksRequest? = null
    private var rows: List<CalendarLinkRow> = emptyList()
    private var lastRead: CalendarLinksStatus = CalendarLinksStatus.Host(SidecarHostState.Starting)
    private var scrollVersion = 0L

    fun setSource(host: SidecarHostState, source: CalendarLinksController?) {
        val current = source?.takeIf { it.current && sidecarSurfaceShows(host) }
        val changed = controller !== current || this.host != host
        this.host = host
        if (controller !== current) {
            controller = current
            cancelRead()
            rows = emptyList()
            lastRead = CalendarLinksStatus.Host(SidecarHostState.Starting)
            scrollVersion += 1
        }
        if (!sidecarSurfaceRuns(host)) cancelRead()
        if (changed) read()
        else render()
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

    fun retry() = read()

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
        val request = CalendarLinksRequest()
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
                    is CalendarLinksRead.Loaded -> {
                        rows = answer.rows
                        lastRead = CalendarLinksStatus.Loaded
                    }
                    CalendarLinksRead.Refused -> {
                        if (rows.isNotEmpty()) scrollVersion += 1
                        rows = emptyList()
                        lastRead = CalendarLinksStatus.Refused
                    }
                    CalendarLinksRead.Failed -> lastRead = CalendarLinksStatus.Failed
                }
                render()
            }
        }
    }

    private fun render() {
        val active = visible && sidecarSurfaceRuns(host) && controller?.runnable == true
        val status = when {
            !visible || !sidecarSurfaceRuns(host) -> CalendarLinksStatus.Host(host)
            !active -> CalendarLinksStatus.Host(SidecarHostState.NotSignedIn)
            pending != null -> CalendarLinksStatus.Loading
            else -> lastRead
        }
        ui = CalendarLinksUi(status, rows.takeIf { active }.orEmpty(), scrollVersion)
    }
}
