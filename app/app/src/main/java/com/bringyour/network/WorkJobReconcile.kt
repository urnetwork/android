package com.bringyour.network

import android.app.job.JobScheduler
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.WorkManager
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.concurrent.thread

/**
 * Removes the WorkManager work and JobScheduler jobs older builds left behind,
 * once per install (Play Android vitals, 28 days to 12-01: "JobScheduler 150
 * job limit exceeded", ~1,970 reports from ~90 users, on every version code:
 * 151 jobs in WorkManager's namespace and 20 tracked by its database).
 *
 * The builds from 2025-12-10 to 2026-05-26 enqueued a new 15-minute periodic
 * BackgroundUpdateWorker at every launch with WorkManager.enqueue, with no
 * unique name. That work never finishes, and the later builds cancel only the
 * unique name "background_update", so an install kept one periodic work per
 * launch of those builds: each woke the app every 15 minutes, and WorkManager,
 * which keeps at most 20 of them scheduled at once, rotated through them and
 * left JobScheduler jobs behind until the system refused a new one. Every
 * work request carries its worker's class name as a tag, so cancelling by
 * that tag reaches all of them.
 *
 * Then the jobs whose work WorkManager no longer tracks are cancelled
 * (orphanedWorkJobIds): WorkManager's own startup reconcile keeps them.
 */
internal object WorkJobReconcile {
    // the extra WorkManager stamps on each job it schedules
    // (androidx.work.impl.background.systemjob.SystemJobInfoConverter)
    private const val EXTRA_WORK_SPEC_ID = "EXTRA_WORK_SPEC_ID"

    // WorkManager's JobScheduler namespace from API 34 (JobSchedulerExt.kt)
    private const val WORK_MANAGER_JOB_NAMESPACE = "androidx.work.systemjobscheduler"

    private const val PREFERENCES_NAME = "work_job_reconcile"
    private const val PREFERENCE_DONE_VERSION = "done_version"

    // the reconcile this build runs; a later one that must run again raises it
    private const val RECONCILE_VERSION = 1

    /**
     * Cancels the leftover work at once, and once WorkManager has done that,
     * the leftover jobs on a thread of their own, unless this install already
     * reconciled. Never throws. Any thread: the startup's, never the main
     * thread (MainApplication.startWorkManager).
     */
    fun start(context: Context, workManager: WorkManager) {
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (RECONCILE_VERSION <= preferences.getInt(PREFERENCE_DONE_VERSION, 0)) {
            return
        }
        val cancel = runCatching {
            workManager.cancelAllWorkByTag(BackgroundUpdateWorker::class.java.name)
        }.getOrElse {
            Log.w(TAG, "[work]could not cancel the leftover background update work: ${it.message}")
            return
        }
        cancel.result.addListener(
            {
                thread(name = "work-job-reconcile", isDaemon = true) {
                    val complete = runCatching {
                        // the cancel's outcome: a failed one is tried again at the next launch
                        cancel.result.get()
                        reconcile(appContext, workManager)
                    }
                        .onFailure { Log.w(TAG, "[work]job reconcile failed: ${it.message}") }
                        .getOrDefault(false)
                    if (complete) {
                        preferences.edit().putInt(PREFERENCE_DONE_VERSION, RECONCILE_VERSION).apply()
                    }
                }
            },
            Executor { it.run() },
        )
    }

    /**
     * Cancels WorkManager's jobs whose work it no longer tracks, in the
     * default namespace and, from API 34, in WorkManager's own. Returns
     * whether every namespace could be read; a job is kept when its work
     * cannot be read.
     */
    private fun reconcile(context: Context, workManager: WorkManager): Boolean {
        val jobScheduler = context.getSystemService(JobScheduler::class.java) ?: return false
        val jobSchedulers = mutableListOf(jobScheduler)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            jobSchedulers.add(jobScheduler.forNamespace(WORK_MANAGER_JOB_NAMESPACE))
        }
        var complete = true
        var cancelCount = 0
        for (namespaceJobScheduler in jobSchedulers) {
            val jobs = runCatching { namespaceJobScheduler.allPendingJobs }.getOrNull()
            if (jobs == null) {
                complete = false
                continue
            }
            val orphanedJobIds = orphanedWorkJobIds(
                jobs.map { ScheduledWorkJob(jobId = it.id, workSpecId = it.extras.getString(EXTRA_WORK_SPEC_ID)) },
                workTracked = { workSpecId -> workTracked(workManager, workSpecId) },
            )
            for (jobId in orphanedJobIds) {
                if (runCatching { namespaceJobScheduler.cancel(jobId) }.isSuccess) {
                    cancelCount += 1
                }
            }
        }
        Log.i(TAG, "[work]job reconcile cancelled $cancelCount jobs")
        return complete
    }

    // whether WorkManager tracks the work: it has a record that is not
    // finished. A record that cannot be read counts as tracked
    private fun workTracked(workManager: WorkManager, workSpecId: String): Boolean {
        val id = runCatching { UUID.fromString(workSpecId) }.getOrNull() ?: return false
        val workInfo = runCatching { workManager.getWorkInfoById(id).get() }.getOrElse { return true }
        return workInfo != null && !workInfo.state.isFinished
    }
}
