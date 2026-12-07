package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The jobs WorkManager left behind (Play Android vitals, 28 days to 12-01:
 * "JobScheduler 150 job limit exceeded", 151 jobs in WorkManager's namespace
 * and 20 tracked by its database).
 */
class WorkJobOrphansTest {

    @Test
    fun aJobWhoseWorkIsGoneOrFinishedIsPicked() {
        val tracked = setOf("enqueued", "running")
        val jobs = listOf(
            ScheduledWorkJob(jobId = 1, workSpecId = "enqueued"),
            ScheduledWorkJob(jobId = 2, workSpecId = "gone"),
            ScheduledWorkJob(jobId = 3, workSpecId = "running"),
            ScheduledWorkJob(jobId = 4, workSpecId = "finished"),
        )
        assertEquals(listOf(2, 4), orphanedWorkJobIds(jobs) { it in tracked })
    }

    @Test
    fun aJobWithoutAWorkSpecIsNotWorkManagersAndIsKept() {
        // another library's job in the default namespace, e.g. a transport scheduler
        val jobs = listOf(ScheduledWorkJob(jobId = 7, workSpecId = null))
        assertEquals(emptyList<Int>(), orphanedWorkJobIds(jobs) { false })
    }

    @Test
    fun everyTrackedJobIsKept() {
        val jobs = (1..20).map { ScheduledWorkJob(jobId = it, workSpecId = "work-$it") }
        assertEquals(emptyList<Int>(), orphanedWorkJobIds(jobs) { true })
    }
}
