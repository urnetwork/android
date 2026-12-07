package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import java.util.concurrent.atomic.AtomicBoolean

internal sealed interface BotSessionsStatus {
    data class Host(val state: SidecarHostState) : BotSessionsStatus
    data object Ready : BotSessionsStatus
    data object Searching : BotSessionsStatus
    data object Matches : BotSessionsStatus
    data object NoMatches : BotSessionsStatus
    data object Partial : BotSessionsStatus
    data object HistoryUnavailable : BotSessionsStatus
    data object Refused : BotSessionsStatus
    data object Failed : BotSessionsStatus
}

internal data class BotSessionsUi(
    val status: BotSessionsStatus,
    val query: TextFieldValue = TextFieldValue(),
    val rows: List<BotSessionMatch> = emptyList(),
    val selected: BotSessionsSelection? = null,
    val listVersion: Long = 0L,
) {
    val canSearch: Boolean get() =
        status !is BotSessionsStatus.Host && status != BotSessionsStatus.Searching && hasBotSessionsQuery(query.text)

    val canRetry: Boolean get() = status == BotSessionsStatus.Failed || status == BotSessionsStatus.Partial ||
        status == BotSessionsStatus.HistoryUnavailable

    override fun toString(): String = "BotSessionsUi"
}

/** Inputs and delivery are serialized on main. The read worker borrows one captured authority. */
internal class BotSessionsScreenModel(
    private val host: () -> SidecarHostState,
    private val foregroundSidecar: () -> Any?,
    private val dispatch: (() -> Unit) -> Boolean,
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(BotSessionsUi(BotSessionsStatus.Host(SidecarHostState.Off)))
        private set

    private var owner: BotSessionsOwner? = null
    private var scope: BotSessionsScope? = null
    private var pending: Request? = null

    fun bind(source: BotSessionsOwner?) {
        if (owner !== source) {
            owner = source
            reset()
        }
        synchronize()
    }

    fun synchronize() {
        val current = owner?.let { source -> source.state.value?.takeIf { isCurrent(source, it.scope) } }
        if (scope !== current?.scope) {
            reset()
            scope = current?.scope
        }
        ui = when {
            current == null -> ui.copy(status = closedStatus())
            ui.status is BotSessionsStatus.Host -> ui.copy(status = BotSessionsStatus.Ready, selected = current.selected)
            else -> ui.copy(selected = current.selected)
        }
    }

    /** Mask a former owner's content even before the route effect or source observer runs. */
    fun presentation(source: BotSessionsOwner): BotSessionsUi {
        val bound = scope
        val snapshot = source.state.value
        return if (owner === source && bound != null && snapshot != null &&
            snapshot.scope === bound && isCurrent(source, bound)
        ) {
            ui.copy(selected = snapshot.selected)
        } else {
            BotSessionsUi(closedStatus(), listVersion = ui.listVersion)
        }
    }

    fun edit(query: TextFieldValue) {
        synchronize()
        if (scope == null || query == ui.query) return
        if (query.text == ui.query.text) {
            ui = ui.copy(query = query)
        } else {
            retireRead()
            ui = ui.copy(
                status = BotSessionsStatus.Ready,
                query = query,
                rows = emptyList(),
                listVersion = if (ui.status == BotSessionsStatus.Ready) ui.listVersion else ui.listVersion + 1,
            )
        }
    }

    fun submit() {
        synchronize()
        val source = owner ?: return
        val bound = scope ?: return
        if (!ui.canSearch) return
        val query = ui.query.text
        val request = Request()
        pending = request
        ui = ui.copy(status = BotSessionsStatus.Searching, rows = emptyList())
        if (!dispatch { search(source, bound, query, request) }) {
            deliver(request, BotSessionsResult.Failed)
        }
    }

    fun retry() {
        synchronize()
        if (ui.canRetry) submit()
    }

    private fun search(source: BotSessionsOwner, bound: BotSessionsScope, query: String, request: Request) {
        if (!request.active.get()) return
        val queryJson = encodeBotSessionsQuery(query) ?: return
        if (!isCurrent(source, bound)) {
            discard(request)
            return
        }
        if (!request.active.get()) return
        val result = try {
            val reply = source.searchVerified(bound, queryJson)
            if (!request.active.get()) return
            if (!isCurrent(source, bound)) {
                discard(request)
                return
            }
            decodeBotSessions(reply)
        } catch (_: Exception) {
            BotSessionsResult.Failed
        }
        if (!request.active.get()) return
        if (isCurrent(source, bound)) post { deliver(request, result) }
        else discard(request)
    }

    private fun discard(request: Request) {
        post {
            if (pending !== request) return@post
            reset()
            synchronize()
        }
    }

    private fun deliver(request: Request, result: BotSessionsResult) {
        synchronize()
        if (pending !== request) return
        retireRead()
        ui = when (result) {
            BotSessionsResult.Refused -> ui.copy(status = BotSessionsStatus.Refused)
            BotSessionsResult.Failed -> ui.copy(status = BotSessionsStatus.Failed)
            is BotSessionsResult.Matches -> ui.copy(
                status = when (result.coverage) {
                    BotSessionsCoverage.Unavailable -> BotSessionsStatus.HistoryUnavailable
                    BotSessionsCoverage.Partial -> BotSessionsStatus.Partial
                    BotSessionsCoverage.Complete ->
                        if (result.rows.isEmpty()) BotSessionsStatus.NoMatches else BotSessionsStatus.Matches
                },
                rows = result.rows,
            )
        }
    }

    private fun isCurrent(source: BotSessionsOwner, bound: BotSessionsScope): Boolean =
        sidecarSurfaceRuns(host()) && foregroundSidecar() === bound.foregroundSidecar &&
            source.state.value?.scope === bound && source.isCurrent(bound)

    private fun closedStatus(): BotSessionsStatus.Host {
        val state = host()
        return BotSessionsStatus.Host(
            if (sidecarSurfaceRuns(state)) SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE)
            else state,
        )
    }

    private fun reset() {
        scope = null
        retireRead()
        ui = BotSessionsUi(closedStatus(), listVersion = ui.listVersion + 1)
    }

    private fun retireRead() {
        pending?.active?.set(false)
        pending = null
    }

    private class Request {
        val active = AtomicBoolean(true)
    }
}
