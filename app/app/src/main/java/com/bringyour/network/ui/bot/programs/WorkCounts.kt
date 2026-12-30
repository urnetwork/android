package com.bringyour.network.ui.bot.programs

/**
 * What a run did so far, in plain numbers its Harness counts ("What a run
 * did" in DESIGN-UI.md): shown where a run reports no plan. They are no
 * progress.
 */
internal data class WorkCounts(
    // false where nobody could count the run's files, which aren't zero then
    val hasFiles: Boolean = false,
    val filesRead: Long = 0,
    val filesWritten: Long = 0,
    val filesOpen: Long = 0,
    val toolCalls: Long = 0,
    val approvalsWaiting: Long = 0,
    val approvalsGiven: Long = 0,
    val approvalsRefused: Long = 0,
)

/** What a part of the line counts. [Written] and [Open] mean files too, after a part that says so. */
internal enum class WorkCounted {
    FilesRead,
    FilesWritten,
    Written,
    FilesOpen,
    Open,
    ToolCalls,
    ApprovalsWaiting,
    ApprovalsGiven,
    ApprovalsRefused,
}

/**
 * The parts of the line in their order, each with its count: "12 files read",
 * "3 written", "41 tool calls". A count of zero is left out, and the first
 * count of files says that it counts files. [page] is the run's own page,
 * which adds the approvals that were given and refused. [narrow] is the order
 * for a line that is cut from its end: what waits for the person, then what
 * was written.
 */
internal fun workCountParts(counts: WorkCounts?, page: Boolean = false, narrow: Boolean = false): List<Pair<WorkCounted, Long>> {
    if (counts == null) return emptyList()
    val waiting = WorkCounted.ApprovalsWaiting to counts.approvalsWaiting
    val calls = WorkCounted.ToolCalls to counts.toolCalls
    val written = WorkCounted.FilesWritten to counts.filesWritten
    val read = WorkCounted.FilesRead to counts.filesRead
    val open = WorkCounted.FilesOpen to counts.filesOpen
    val order = if (narrow) listOf(waiting, written, read, open, calls) else listOf(read, written, open, calls, waiting)
    val decided = if (!page) emptyList() else {
        listOf(WorkCounted.ApprovalsGiven to counts.approvalsGiven, WorkCounted.ApprovalsRefused to counts.approvalsRefused)
    }
    val shown = (order + decided).filter { (counted, count) -> 0 < count && (counts.hasFiles || counted !in FILES) }
    val first = shown.firstOrNull { it.first in FILES }
    return shown.map { part -> if (part == first) part else (FILES[part.first] ?: part.first) to part.second }
}

/** What counts files, and how a later one of them on the line says it. */
private val FILES = mapOf(
    WorkCounted.FilesRead to WorkCounted.FilesRead,
    WorkCounted.FilesWritten to WorkCounted.Written,
    WorkCounted.FilesOpen to WorkCounted.Open,
)
