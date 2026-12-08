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

internal val BotSessionsStatus.canRetry: Boolean
    get() = this == BotSessionsStatus.Failed || this == BotSessionsStatus.Partial ||
        this == BotSessionsStatus.HistoryUnavailable

internal data class BotSessionsUi(
    val status: BotSessionsStatus,
    val query: TextFieldValue = TextFieldValue(),
    val rows: List<BotSessionMatch> = emptyList(),
    val selected: BotSessionsSelection? = null,
    val listVersion: Long = 0L,
) {
    val canSearch: Boolean get() =
        status !is BotSessionsStatus.Host && status != BotSessionsStatus.Searching && hasBotSessionsQuery(query.text)

    val canRetry: Boolean get() = status.canRetry

    override fun toString(): String = "BotSessionsUi"
}

internal class BotSessionsPresentation(
    val ui: BotSessionsUi,
    val inputIdentity: Any? = null,
    val onEdit: (TextFieldValue) -> Unit = {},
    val onSearch: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onBack: (() -> Boolean)? = null,
)

/** One resumed visit, independent of whether its owner has a readable scope. */
internal class BotSessionsVisit(val owner: BotSessionsOwner)

/** Inputs and delivery are serialized on main. The read worker borrows one captured authority. */
internal class BotSessionsScreenModel(
    private val host: () -> SidecarHostState,
    private val foregroundSidecar: () -> Any?,
    private val dispatch: (() -> Unit) -> Boolean,
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(BotSessionsUi(BotSessionsStatus.Host(SidecarHostState.Off)))
        private set

    private var visit: BotSessionsVisit? = null
    private var lease: Lease? = null
    private var closedIdentity: Any = Any()
    private var pending: Request? = null

    fun bind(source: BotSessionsOwner): BotSessionsVisit {
        val bound = BotSessionsVisit(source)
        visit = bound
        closedIdentity = Any()
        reset()
        synchronize()
        return bound
    }

    fun unbind(bound: BotSessionsVisit) {
        if (visit !== bound) return
        visit = null
        reset()
        synchronize()
    }

    fun synchronize() {
        val source = visit?.owner
        val current = source?.let { active -> active.state.value?.takeIf { isCurrent(active, it.scope) } }
        if (lease?.scope !== current?.scope) {
            reset()
            if (source != null && current != null) {
                lease = Lease(source, current.scope)
                // Reserve a distinct Back identity for this lease's eventual closed state.
                closedIdentity = Any()
            }
        }
        ui = when {
            current == null -> ui.copy(status = closedStatus())
            ui.status is BotSessionsStatus.Host -> ui.copy(status = BotSessionsStatus.Ready, selected = current.selected)
            else -> ui.copy(selected = current.selected)
        }
    }

    /** Mask a former owner's content even before the route effect or source observer runs. */
    fun presentation(
        owner: BotSessionsOwner,
        bound: BotSessionsVisit?,
        onBack: () -> Unit = {},
    ): BotSessionsPresentation {
        val closed = BotSessionsUi(closedStatus(), listVersion = ui.listVersion)
        if (bound == null || bound.owner !== owner || visit !== bound) return BotSessionsPresentation(closed)
        val snapshot = owner.state.value
        val rendered = lease?.takeIf {
            it.owner === owner && snapshot?.scope === it.scope && isCurrent(owner, it.scope)
        }
        val identity = rendered ?: closedIdentity
        val goBack = { close(bound, identity, onBack) }
        return if (rendered != null) {
            BotSessionsPresentation(
                ui = ui.copy(selected = snapshot?.selected),
                inputIdentity = rendered,
                onEdit = { edit(rendered, it) },
                onSearch = { submit(rendered) },
                onRetry = { retry(rendered) },
                onBack = goBack,
            )
        } else {
            BotSessionsPresentation(ui = closed, inputIdentity = identity, onBack = goBack)
        }
    }

    private fun close(bound: BotSessionsVisit, identity: Any, onBack: () -> Unit): Boolean {
        if (visit !== bound) return false
        synchronize()
        if ((lease ?: closedIdentity) !== identity) return false
        unbind(bound)
        onBack()
        return true
    }

    private fun edit(rendered: Lease, query: TextFieldValue) {
        synchronize()
        if (lease !== rendered || query == ui.query) return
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

    private fun submit(rendered: Lease) {
        synchronize()
        if (lease !== rendered || !ui.canSearch) return
        val query = ui.query.text
        val request = Request()
        pending = request
        ui = ui.copy(status = BotSessionsStatus.Searching, rows = emptyList())
        if (!dispatch { search(rendered.owner, rendered.scope, query, request) }) {
            deliver(request, BotSessionsResult.Failed)
        }
    }

    private fun retry(rendered: Lease) {
        synchronize()
        if (lease === rendered && ui.canRetry) submit(rendered)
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
        lease = null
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

    /** A route re-entry issues a fresh lease even if the Bot owner still holds the same scope. */
    private class Lease(val owner: BotSessionsOwner, val scope: BotSessionsScope)
}
