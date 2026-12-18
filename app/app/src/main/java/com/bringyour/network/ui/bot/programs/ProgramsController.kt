package com.bringyour.network.ui.bot.programs

import com.bringyour.network.ui.bot.BotRead

/*
 * T13's seam (DESIGN-UI T13, "Program progress and activity"; DESIGN-COMPUTE
 * §29.6, §15.3): the sdk's Programs() in the app's own types, so the state
 * machine and its tests load nothing of the sdk. The adapter
 * (ProgramsViewModel) decodes the sdk's JSON text (ProgramsJson) on its
 * worker thread and hands over only these.
 */

/** T13's sections, in the order the page shows them: running and scheduled first, then favorites, then recent. */
internal enum class ProgramsSection { RUNNING, SCHEDULED, FAVORITES, RECENT, OTHER }

/** Where a program's agents run now (§29.6). */
internal enum class ProgramPlaceKind { THIS_DEVICE, DEVICE, ENCLAVE }

/** A place and how many of the program's agents run there now. */
internal data class ProgramPlace(
    val kind: ProgramPlaceKind,
    // the config's client name for the device, "" for this device and where the config names none
    val name: String,
    val running: Int,
)

/** One program as T13's row shows it. Every text is the program's own, never the app's. */
internal data class ProgramRow(
    val programId: String,
    val name: String,
    val favorite: Boolean,
    val agentsRunning: Int,
    val agentsTotal: Int,
    val places: List<ProgramPlace>,
    // null where the spend view could not be read
    val spendTodayNanoUsd: Long?,
    // its schedule's next run, null for none; a paused schedule waits on the person
    val nextRunMillis: Long?,
    val schedulePaused: Boolean,
    val problemCount: Int = 0,
    val kind: String? = null,
    val source: String? = null,
    val trusted: Boolean = false,
    val templateOrigin: String? = null,
) {
    // a program's name stays out of logs and crash reports
    override fun toString(): String = "ProgramRow"
}

/** List's answer: each program once, in the first section that holds it. */
internal data class ProgramsList(
    val sections: List<ProgramsListSection>,
    // a source the list reads failed (not one still unbuilt), so a part may lack a program
    val partial: Boolean,
    // each program's status where the list was read with it: a program the map lacks had no status read
    val statuses: Map<String, ProgramStatusRead>,
    val external: List<ExternalAgent> = emptyList(),
)

internal data class ExternalAgent(
    val name: String,
    val harness: String?,
    val model: String?,
    val running: Boolean,
    val place: ProgramPlace?,
) {
    override fun toString() = "ExternalAgent"
}

internal data class ProgramsListSection(val section: ProgramsSection, val rows: List<ProgramRow>)

/** A program's status object as one read gave it. */
internal sealed interface ProgramStatusRead {
    // the v1 object, checked field by field when it is drawn
    data class Known(val report: ProgramStatusReport) : ProgramStatusRead

    // the read answered without it: the agents' cards could not be read, or its version is not one this app reads
    data object Unavailable : ProgramStatusRead
}

/** The sdk's v1 status object (sidecar.ProgramStatus), each field null where the answer left it out. */
internal data class ProgramStatusReport(
    val programId: String,
    val version: Int?,
    // the run shown: the newest running, else the newest; null for a program with no run seen
    val run: String?,
    // the answer had the "run" field, so null above is a fact, not a field left out
    val runStated: Boolean,
    val runsRunning: Int?,
    // working, waiting, idle or offline, as the sdk wrote it
    val busy: String?,
    val lastActiveMillis: Long?,
    val needsYou: Int?,
    val progress: ProgramStatusProgressReport?,
) {
    override fun toString(): String = "ProgramStatusReport"
}

/** The status's progress: the bar's numbers and enums, the program's own goal. */
internal data class ProgramStatusProgressReport(
    // steps, count, open_ended or none
    val kind: String?,
    val goal: String?,
    val done: Long?,
    val failed: Long?,
    val skipped: Long?,
    val open: Long?,
    val total: Long?,
    val fraction: Double?,
    val unit: String?,
    val done24h: Long?,
    val timeLeftSeconds: Long?,
    // null while the run goes on, then done, stopped, failed or ended
    val ended: String?,
) {
    override fun toString(): String = "ProgramStatusProgressReport"
}

/** Told what changed, on any thread; the model posts each to the main thread. */
internal interface ProgramsListener {
    // AddListener's list, as it stands and at each change; its rows carry no status
    fun onList(list: ProgramsList)

    // Subscribe's status object of one program, as it stands and at each change
    fun onStatus(status: ProgramStatusReport)

    // the live updates could not be started: nothing is heard until listen(true) succeeds
    fun onLiveFailed()
}

/** Programs() as T13 reads it. Each call answers once, on a worker thread. */
internal interface ProgramsController {
    /** List with every part and each row's status. */
    fun list(answer: (BotRead<ProgramsList>) -> Unit)

    /** Hears the list's changes and every program's status while the page shows, or stops. */
    fun listen(on: Boolean)

    /** No answer comes after this, and the live updates end. */
    fun close()
}
