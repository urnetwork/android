package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.BotRead

/** T13's list as the page shows it. */
internal sealed interface ProgramsPart {
    data object Loading : ProgramsPart

    data object Failed : ProgramsPart

    data class Ready(
        val sections: List<ProgramsUiSection>,
        // a source of the list failed: a program may be missing from a part
        val partial: Boolean,
        val external: List<ExternalAgent> = emptyList(),
    ) : ProgramsPart
}

internal data class ProgramsUiSection(val section: ProgramsSection, val rows: List<ProgramsUiRow>)

/** One row: the program, and its status as the passive row draws it. */
internal data class ProgramsUiRow(
    val row: ProgramRow,
    val status: ProgramRowStatusInput,
    val needsRun: String? = null,
    val runId: String? = null,
) {
    override fun toString(): String = "ProgramsUiRow"
}

internal data class ProgramsUi(
    // the sidecar doesn't run: the host's words in place of everything, null while it runs
    val host: SidecarHostState? = null,
    val list: ProgramsPart = ProgramsPart.Loading,
    val selection: ProgramSelection? = null,
) {
    override fun toString(): String = "ProgramsUi"
}

/**
 * T13 (DESIGN-UI T13, "Program progress and activity"): main-thread
 * confined, over [ProgramsController]s that ProgramsViewModel opens per
 * Sidecar and sign-in. The list is read with each row's status when the page
 * shows and when the person asks again; while it shows, the list's changes
 * and every program's status object are heard live (AddListener and
 * Subscribe, which the sdk spaces to at most twice a second). A row's status
 * is what the newest read of it said: loading until one comes, unavailable
 * where one came without it or the live updates could not start, so nothing
 * is guessed. An answer to a binding that has gone is dropped, and a new
 * binding forgets every program and status the last one showed at once.
 */
internal class ProgramsScreenModel(
    // runs a block on the main thread
    private val post: (() -> Unit) -> Unit,
    // the time the rows' "active … ago" counts to
    private val clock: () -> Long,
) {
    var ui by mutableStateOf(ProgramsUi())
        private set

    val templates = TemplatePageModel(post)
    val skills = SkillPageModel(post)
    val programs = ProgramActions(post, changed = ::render, reload = ::readList, clock = clock,
        receive = { skills.open(archive = it) })

    private var key: Any? = null
    private var controller: ProgramsController? = null
    private var host: SidecarHostState = SidecarHostState.Off
    private var running = false
    private var showing = false
    // a read asked before the screen last forgot what it showed is dropped, and so is anything an old binding hears
    private var generation = 0L
    private var binding = 0L

    private var list: ProgramsList? = null
    private var listFailed = false
    private var reading = false
    private var readAgain = false
    private val statuses = mutableMapOf<String, ProgramStatusRead>()
    private var liveFailed = false

    // each status heard live, counted, and the count when each program's was last heard: a list read's status
    // replaces only one heard before the read was asked
    private var heard = 0L
    private val heardAt = mutableMapOf<String, Long>()

    /**
     * The host's state and the binding it reads under: [next] identifies a
     * Sidecar under one sign-in, null where none is open or signed in, and
     * [open] opens its controller with the listener it tells.
     */
    fun setTarget(host: SidecarHostState, next: Any?, open: ((ProgramsListener) -> ProgramsController)?) {
        this.host = host
        if (next != key) {
            controller?.close()
            key = next
            running = false
            binding += 1
            forget()
            controller = if (next != null && open != null) open(listenerFor(binding)) else null
        }
        val was = running
        running = sidecarSurfaceRuns(host) && controller != null
        if (!running && (sidecarSurfaceForgets(host) || !sidecarSurfaceShows(host))) {
            // what the screen holds shows over a background, under the host's words; otherwise it goes
            forget()
        }
        programs.bind(controller as? ProgramCommands, running && showing)
        templates.bind(if (running && showing) controller as? TemplateController else null)
        skills.bind(if (running && showing) controller as? SkillController else null)
        if (running && !was && showing) {
            readList()
        }
        listen()
        render()
    }

    /** The page shows: the list is read, and its changes and statuses heard. */
    fun show() {
        if (showing) return
        showing = true
        programs.bind(controller as? ProgramCommands, running)
        templates.bind(if (running) controller as? TemplateController else null)
        skills.bind(if (running) controller as? SkillController else null)
        readList()
        listen()
        render()
    }

    /** The page went away: the live updates stop. */
    fun hide() {
        if (!showing) return
        showing = false
        programs.bind(controller as? ProgramCommands, false)
        templates.bind(null)
        skills.bind(null)
        listen()
    }

    fun retry() {
        if (listFailed) listFailed = false
        if (liveFailed) {
            liveFailed = false
            controller?.listen(false)
        }
        readList()
        listen()
        render()
    }

    fun close() {
        templates.bind(null)
        skills.bind(null)
        controller?.close()
        controller = null
        key = null
        running = false
        forget()
    }

    private fun readList() {
        val controller = controller ?: return
        if (!running || !showing) return
        if (reading) {
            readAgain = true
            return
        }
        reading = true
        skills.refreshImports()
        val askedAt = heard
        val at = generation
        controller.list { answer ->
            post {
                if (at != generation) return@post
                reading = false
                when (answer) {
                    is BotRead.Ok -> {
                        list = answer.value
                        listFailed = false
                        answer.value.statuses.forEach { (programId, read) ->
                            if ((heardAt[programId] ?: 0L) <= askedAt) statuses[programId] = read
                        }
                    }
                    // a list already shown stays, its statuses heard live
                    is BotRead.Failed -> if (list == null) listFailed = true
                }
                if (readAgain) {
                    readAgain = false
                    readList()
                }
                render()
            }
        }
    }

    private fun listen() {
        controller?.listen(running && showing && !liveFailed)
    }

    private fun listenerFor(at: Long): ProgramsListener = object : ProgramsListener {
        override fun onList(list: ProgramsList) = post {
            if (at != binding || !running) return@post
            // the listener's rows carry no status: each keeps what was last read of it
            this@ProgramsScreenModel.list = list.copy(statuses = mapOf())
            programs.live()
            listFailed = false
            render()
        }

        override fun onStatus(status: ProgramStatusReport) = post {
            if (at != binding || !running) return@post
            heard += 1
            heardAt[status.programId] = heard
            statuses[status.programId] = ProgramStatusRead.Known(status)
            programs.live(status.programId)
            render()
        }

        override fun onLiveFailed() = post {
            if (at != binding) return@post
            liveFailed = true
            listen()
            render()
        }
    }

    private fun forget() {
        generation += 1
        programs.bind(null, false)
        list = null
        listFailed = false
        reading = false
        readAgain = false
        statuses.clear()
        heardAt.clear()
        liveFailed = false
        ui = ProgramsUi(host = ui.host)
    }

    private fun render() {
        val now = clock()
        val shown = list
        val part = when {
            shown != null -> ProgramsPart.Ready(
                sections = shown.sections.map { section ->
                    ProgramsUiSection(section.section, section.rows.map { row ->
                        // where the live statuses could not start, what was read stops being current
                        val read = if (liveFailed) ProgramStatusRead.Unavailable else statuses[row.programId]
                        val status = programRowStatusInput(read, now)
                        val runId = (read as? ProgramStatusRead.Known)?.report?.takeIf {
                            it.version == PROGRAM_STATUS_VERSION && it.runStated
                        }?.run
                        val needsRun = if (status is ProgramRowStatusInput.Active && (status.needsYou ?: 0) > 0) {
                            runId
                        } else {
                            null
                        }
                        ProgramsUiRow(row, status, needsRun, runId)
                    })
                },
                partial = shown.partial,
                external = shown.external,
            )
            listFailed -> ProgramsPart.Failed
            else -> ProgramsPart.Loading
        }
        ui = ProgramsUi(host = if (sidecarSurfaceRuns(host)) null else host, list = part, selection = programs.selection)
    }
}
