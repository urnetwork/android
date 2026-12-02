package com.bringyour.network

/**
 * Which JobScheduler jobs WorkManager left behind, kept pure so it is unit
 * testable without an Android runtime (WorkJobOrphansTest). WorkJobReconcile
 * reads the jobs and WorkManager's work, and cancels what this picks.
 *
 * WorkManager stamps each job it schedules with its work spec id. Its own
 * startup reconcile cancels only the jobs that carry none, so a job whose
 * work spec is gone, or finished, keeps a JobScheduler slot until it runs,
 * and a job with a long initial delay can keep it for days. Play Android
 * vitals, 28 days to 12-01: "JobScheduler 150 job limit exceeded" with 151
 * jobs in WorkManager's namespace and 20 tracked by its database.
 */

/**
 * A pending job as the reconcile reads it: its id, and the work spec id
 * WorkManager stamped on it, or null on a job WorkManager did not schedule.
 */
internal data class ScheduledWorkJob(
    val jobId: Int,
    val workSpecId: String?,
)

/**
 * The ids of WorkManager's jobs whose work it no longer tracks:
 * [workTracked] answers false for a work spec WorkManager has no record of,
 * or one that has finished. A job without a work spec id is not
 * WorkManager's, and is never picked.
 */
internal fun orphanedWorkJobIds(
    jobs: List<ScheduledWorkJob>,
    workTracked: (workSpecId: String) -> Boolean,
): List<Int> = jobs.mapNotNull { job ->
    val workSpecId = job.workSpecId ?: return@mapNotNull null
    if (workTracked(workSpecId)) null else job.jobId
}
