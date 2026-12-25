package com.bringyour.network.sidecar

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import com.bringyour.network.MainApplication

/**
 * The time that a mail to an address outside URnetwork goes on in after its
 * sender left the app (owner decision 1345): this phone proves and sends it
 * itself, and the person has sent it already. Everything else in the app
 * pauses as they leave (1097). It ends once nothing is being sent, when the
 * OS ends its job, or when the app is in front again. What is cut starts over
 * the next time the app is open, and nothing goes out twice. Main thread.
 */
internal class SidecarSendWindow(
    // asks the OS to keep the process running, and lets go of that
    private val askTime: () -> Unit,
    private val dropTime: () -> Unit,
    // the sdk's window, for so many milliseconds; 0 ends it
    private val setWindow: (Long) -> Unit,
) {
    private var open = false
    private var finishJob: (() -> Unit)? = null

    /** The person left the app, with a mail being sent or none. */
    fun left(sending: Boolean) {
        if (!sending || open) {
            return
        }
        open = true
        askTime()
        setWindow(SIDECAR_SEND_BUDGET_MILLIS)
    }

    /** The OS's job runs, until [finish]; false where there is nothing for it to wait for. */
    fun jobStarted(finish: () -> Unit): Boolean {
        if (!open) {
            return false
        }
        finishJob = finish
        return true
    }

    /** Whether a mail is being sent, each time the sdk's state changed. */
    fun follow(sending: Boolean) {
        if (!sending) {
            end()
        }
    }

    fun end() {
        if (!open) {
            return
        }
        open = false
        val finish = finishJob
        finishJob = null
        setWindow(0)
        if (finish == null) dropTime() else finish()
    }
}

/** The longest a mail goes on after its sender left the app. */
internal const val SIDECAR_SEND_BUDGET_MILLIS = 170_000L

/**
 * The job that keeps the process running for [SidecarSendWindow]. On Android
 * 12 and later it is expedited, which starts at once and shows no
 * notification; before 12 it is an ordinary one. A process that the OS
 * started for it alone has nothing to send, and ends it.
 */
class SidecarSendJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean =
        sendWindow()?.jobStarted { jobFinished(params, false) } == true

    override fun onStopJob(params: JobParameters): Boolean {
        sendWindow()?.end()
        // what was cut starts over in the app, not in another job
        return false
    }

    private fun sendWindow(): SidecarSendWindow? = (application as? MainApplication)?.sidecarHost?.sendWindow

    companion object {
        private const val TAG = "SidecarSendJobService"

        // far above the numbers WorkManager gives its jobs, which start at 0
        private const val JOB_ID = 1_345_000_001

        internal fun ask(context: Context) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, SidecarSendJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                job.setExpedited(true)
            }
            // without it the mail goes on for as long as the OS leaves the process alone
            runCatching { context.getSystemService(JobScheduler::class.java)?.schedule(job.build()) }
                .onFailure { Log.w(TAG, "[mail]no time to finish a mail: ${it.message}") }
        }

        internal fun drop(context: Context) {
            runCatching { context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID) }
        }
    }
}
