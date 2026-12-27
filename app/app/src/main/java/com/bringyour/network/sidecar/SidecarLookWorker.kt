package com.bringyour.network.sidecar

import android.content.Context
import android.os.Handler
import android.os.Looper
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
 * The look the app takes by itself while it is closed (§18.7's Wake pushes):
 * it reads what waits for the person as a wake does (SidecarPushHost.look),
 * and holds what wakes this phone for longer, so that a phone nobody opens for
 * weeks still hears of an approval. Once a day where a push wakes the phone,
 * and once an hour where none can, as in a build without Google's services.
 *
 * It is asked for as the sidecar runs, and ends with the sign-out. When it
 * runs is the system's to say, which can hold it back on a phone at rest.
 */
class SidecarLookWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? MainApplication ?: return Result.success()
        // the work can be what started the process, and before the first unlock there is nothing to read
        if (!withContext(Dispatchers.IO) { application.awaitApplicationStateReady() }) {
            return Result.success()
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val end = runSidecarWake(Dispatchers.Main, { block -> mainHandler.post(block) }, application.sidecarPushHost::look)
        Log.i(TAG, "[push]look ended: $end")
        return Result.success()
    }

    companion object {
        private const val TAG = "SidecarLookWorker"

        internal const val UNIQUE_WORK_NAME = "sidecar_look"

        internal const val PUSHED_HOURS = 24L
        internal const val UNPUSHED_HOURS = 1L

        /** Asks for the periodic look, keeping the next run of one already asked for (UPDATE takes another period). */
        internal fun schedule(context: Context, hours: Long) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    PeriodicWorkRequestBuilder<SidecarLookWorker>(hours, TimeUnit.HOURS)
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build(),
                )
            }.onFailure { Log.w(TAG, "[push]could not ask for the look: ${it.message}") }
        }

        internal fun cancel(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME) }
                .onFailure { Log.w(TAG, "[push]could not cancel the look: ${it.message}") }
        }
    }
}

/**
 * How often the app looks by itself: seldom where a push can wake it, and
 * where nothing may be shown.
 */
internal fun sidecarLookHours(push: SidecarPushStatus, allowed: SidecarNoticesAllowed): Long =
    if (push is SidecarPushStatus.ForegroundOnly && (allowed.approvals || allowed.mail)) {
        SidecarLookWorker.UNPUSHED_HOURS
    } else {
        SidecarLookWorker.PUSHED_HOURS
    }
