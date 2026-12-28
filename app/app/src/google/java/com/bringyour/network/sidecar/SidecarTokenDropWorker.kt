package com.bringyour.network.sidecar

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bringyour.network.MainApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Has the vendor delete the token of a person who signed out without a
 * network, once there is one ([SidecarPushTokenDrop]). It tries until the
 * vendor has done it, and does nothing where a sign-in since had it done.
 */
class SidecarTokenDropWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? MainApplication ?: return Result.success()
        // what is on file can be read after the first unlock
        if (!withContext(Dispatchers.IO) { application.awaitApplicationStateReady() }) {
            return Result.retry()
        }
        val project = sidecarFirebaseProject() ?: return Result.success()
        val done = suspendCancellableCoroutine { continuation ->
            sidecarPushTokenDrop(applicationContext, project).settle { done ->
                if (continuation.isActive) continuation.resume(done)
            }
        }
        return if (done) Result.success() else Result.retry()
    }

    companion object {
        private const val TAG = "SidecarTokenDropWorker"

        internal fun enqueue(context: Context) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    "sidecar_push_token_drop",
                    // one that waits already does it
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<SidecarTokenDropWorker>()
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build(),
                )
            }.onFailure { Log.w(TAG, "[push]could not ask for the token's deletion: ${it.message}") }
        }
    }
}
