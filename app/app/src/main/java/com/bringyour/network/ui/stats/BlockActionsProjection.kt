package com.bringyour.network.ui.stats

import java.util.concurrent.atomic.AtomicBoolean

/**
 * The block action rows as the local traffic list shows them, read off the
 * main thread one reading at a time (BlockActionsReader). Exit changes do not
 * invalidate the action snapshot or its hostname display values. The memo only
 * retains currently displayed rows.
 */
internal class BlockActionsProjection(
    private val readRows: () -> List<BlockActionUi>,
    private val readExits: () -> Map<String, Set<String>>,
    private val collapseHosts: (List<String>) -> List<String>,
) {
    private var rows: List<BlockActionUi> = emptyList()

    fun clear() {
        rows = emptyList()
    }

    fun refreshRows(): List<BlockActionUi> {
        val previous = rows.associateBy { it.id }
        rows = readRows().map { row ->
            val old = previous[row.id]
            val names = if (old != null && old.hosts == row.hosts) {
                old.hostBaseNames
            } else {
                collapseHosts(row.hosts)
            }
            row.copy(hostBaseNames = names)
        }
        return refreshExits()
    }

    fun refreshExits(): List<BlockActionUi> {
        if (rows.isEmpty()) return rows
        val exitsByIp = readExits()
        var updated: MutableList<BlockActionUi>? = null
        rows.forEachIndexed { index, row ->
            val ids = mutableSetOf<String>()
            row.matchedIps.forEach { exitsByIp[it]?.let(ids::addAll) }
            row.ips.forEach { exitsByIp[it]?.let(ids::addAll) }
            val exits = ids.sorted()
            if (row.exitShortIds != exits) {
                val changed = updated ?: rows.toMutableList().also { updated = it }
                changed[index] = row.copy(exitShortIds = exits)
            }
        }
        if (updated != null) rows = updated
        return rows
    }
}

/**
 * One block action controller's readings (BlockActionsViewModel's
 * openLiveUpdates), each made off the main thread, one at a time
 * (ConflatedSnapshot): the rows when they were asked for since the last
 * reading ([askRows], a burst of routing decisions), else their exits when
 * those were ([askExits], the slow tick), else the rows as last read (a
 * report of the counts alone), so neither the tick nor the counts read every
 * row through the sdk and collapse its hosts again. The first reading reads
 * the rows. [askRows] and [askExits] from any thread.
 */
internal class BlockActionsReader(private val projection: BlockActionsProjection) {
    private val rowsAsked = AtomicBoolean(true)
    private val exitsAsked = AtomicBoolean(false)

    // the rows of the last reading. Read thread only
    private var rows = emptyList<BlockActionUi>()

    /** The next reading reads the rows, and their exits. */
    fun askRows() {
        rowsAsked.set(true)
    }

    /** The next reading reads the rows' exits. */
    fun askExits() {
        exitsAsked.set(true)
    }

    /** The rows newest first, with their exits. */
    fun read(): List<BlockActionUi> {
        rows = when {
            rowsAsked.getAndSet(false) -> {
                // the rows' reading reads their exits too
                exitsAsked.set(false)
                projection.refreshRows()
            }
            exitsAsked.getAndSet(false) -> projection.refreshExits()
            else -> rows
        }
        return rows
    }
}
