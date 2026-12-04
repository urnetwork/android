package com.bringyour.network.sidecar

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bringyour.network.MainApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Search's background window on Android (§18.7's Search windows row: WorkManager
 * periodic work with setRequiresCharging(true) and NetworkType.UNMETERED).
 * Each run opens a small Sidecar in the background, if this sign-in's sidecar
 * is enrolled, and calls RunBackgroundSync with the settings' budget
 * (SidecarSearchHost.runWindow). The OS stops it when the phone is unplugged
 * or leaves the unmetered network, which ends the window; the core also
 * checks the conditions itself before each read, and resumes next time.
 *
 * The work is asked for only while the sidecar gate is open. A run that finds
 * the gate closed, as in a build where it never opens, cancels it. Whatever
 * becomes of a run, it reports success, so the OS never retries one sooner
 * than the next period.
 */
class SidecarSearchWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? MainApplication ?: return Result.success()
        // the work can be what started the process: the host starts with the
        // application's state, which is not there before the user unlocks
        if (!withContext(Dispatchers.IO) { application.awaitApplicationStateReady() }) {
            return Result.success()
        }
        withContext(Dispatchers.Main) { application.sidecarSearchHost.runWindow() }
        return Result.success()
    }

    companion object {
        private const val TAG = "SidecarSearchWorker"

        // the one periodic work of search's windows
        internal const val UNIQUE_WORK_NAME = "sidecar_search_window"

        /**
         * Asks for the periodic work, keeping one already asked for and its
         * next run (UPDATE takes new settings). Whether WorkManager took it.
         */
        internal fun schedule(context: Context, settings: SidecarSearchHostSettings): Boolean = runCatching {
            val request = PeriodicWorkRequestBuilder<SidecarSearchWorker>(
                settings.windowIntervalMillis,
                TimeUnit.MILLISECONDS,
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresCharging(true)
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
            true
        }.getOrElse {
            Log.w(TAG, "[search]could not ask for background windows: ${it.message}")
            false
        }

        /** No more windows: the gate closed. */
        internal fun cancel(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME) }
                .onFailure { Log.w(TAG, "[search]could not cancel background windows: ${it.message}") }
        }
    }
}
