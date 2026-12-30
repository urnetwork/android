package com.bringyour.network.ui.bot.programs

import org.junit.Assert.assertEquals
import org.junit.Test

/** T1, T8, T13 and T14: which parts the line of a run without a plan has, and in which order. */
class WorkCountsTest {
    private val all = WorkCounts(
        hasFiles = true, filesRead = 12, filesWritten = 3, filesOpen = 1, toolCalls = 41, approvalsWaiting = 1, approvalsGiven = 2, approvalsRefused = 4,
    )

    private fun parts(counts: WorkCounts?, page: Boolean = false, narrow: Boolean = false) =
        workCountParts(counts, page, narrow).joinToString(" ") { (counted, count) -> "$counted=$count" }

    @Test
    fun `the first count of files says that it counts files`() {
        assertEquals("FilesRead=12 Written=3 Open=1 ToolCalls=41 ApprovalsWaiting=1", parts(all))
        assertEquals("FilesWritten=3 Open=1 ToolCalls=41 ApprovalsWaiting=1", parts(all.copy(filesRead = 0)))
        assertEquals("FilesOpen=2", parts(WorkCounts(hasFiles = true, filesOpen = 2)))
        // two counts of the same number are still two parts
        assertEquals("FilesRead=1 Written=1 Open=1", parts(WorkCounts(hasFiles = true, filesRead = 1, filesWritten = 1, filesOpen = 1)))
    }

    @Test
    fun `a zero is left out, and a run whose device says nothing has no part`() {
        assertEquals("", parts(null))
        assertEquals("", parts(WorkCounts()))
        assertEquals("", parts(WorkCounts(hasFiles = true)))
        assertEquals("ToolCalls=1", parts(WorkCounts(hasFiles = true, toolCalls = 1)))
    }

    @Test
    fun `files that nobody could count are left out`() {
        assertEquals("ToolCalls=41 ApprovalsWaiting=1", parts(all.copy(hasFiles = false)))
    }

    @Test
    fun `the run's own page adds the approvals given and refused`() {
        assertEquals("FilesRead=12 Written=3 Open=1 ToolCalls=41 ApprovalsWaiting=1 ApprovalsGiven=2 ApprovalsRefused=4", parts(all, page = true))
        assertEquals("ApprovalsRefused=1", parts(WorkCounts(approvalsRefused = 1), page = true))
        assertEquals("", parts(WorkCounts(approvalsRefused = 1)))
    }

    @Test
    fun `a narrow line begins with what waits and what was written`() {
        assertEquals("ApprovalsWaiting=1 FilesWritten=3 FilesRead=12 Open=1 ToolCalls=41", parts(all, narrow = true))
        assertEquals("FilesRead=12 ToolCalls=41", parts(all.copy(approvalsWaiting = 0, filesWritten = 0, filesOpen = 0), narrow = true))
    }
}
