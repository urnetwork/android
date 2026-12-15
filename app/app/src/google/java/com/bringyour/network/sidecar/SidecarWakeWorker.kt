package com.bringyour.network.sidecar

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bringyour.network.MainApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

/**
 * A vendor wake's window on the play flavor (ANDROID-UI.md L26): one-time
 * work that hands the message's data fields to SidecarPushHost.onVendorWake
 * and holds the window until the wake ends, however it ends. On Android 12
 * and later it is expedited work, run at once while the app's quota lasts and
 * as ordinary work after; before 12 WorkManager would run expedited work as a
 * foreground service, which needs a notification this window does not show,
 * so there it is ordinary work, run when the OS allows. The OS stopping the
 * work stops the wake (SidecarWakeEnd.STOPPED).
 *
 * The work can be what started the process: the push host starts with the
 * application's state, which is not there before the user unlocks, and a wake
 * before then ends without running.
 */
class SidecarWakeWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? MainApplication ?: return Result.success()
        val data = sidecarWakeDataOf(inputData.keyValueMap)
        if (classifyWake(data) == null) {
            return Result.success()
        }
        if (!withContext(Dispatchers.IO) { application.awaitApplicationStateReady() }) {
            return Result.success()
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val end = runSidecarWake(Dispatchers.Main, { block -> mainHandler.post(block) }) { done ->
            application.sidecarPushHost.onVendorWake(data, done)
        }
        Log.i(TAG, "[push]wake work ended: $end")
        // whatever became of it, the next wake is the vendor's next message
        return Result.success()
    }

    companion object {
        private const val TAG = "SidecarWakeWorker"

        /** Asks for a wake's work for a message's data fields; whether WorkManager took it. */
        internal fun enqueue(context: Context, data: Map<String, String>): Boolean = runCatching {
            val request = OneTimeWorkRequestBuilder<SidecarWakeWorker>()
                .setInputData(Data.Builder().putAll(data).build())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            WorkManager.getInstance(context).enqueue(request.build())
            true
        }.getOrElse {
            Log.w(TAG, "[push]could not ask for a wake's work: ${it.message}")
            false
        }
    }
}

/** A wake's data fields back from its work's input: its string values alone. */
internal fun sidecarWakeDataOf(input: Map<String, Any?>): Map<String, String> =
    input.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

/**
 * Runs one wake through [start] on [main], the thread SidecarWakes is confined
 * to, and answers how it ended. Cancelled, as when the OS stops the work, it
 * stops the wake through the returned timer, on [post]'s thread.
 */
internal suspend fun runSidecarWake(
    main: CoroutineContext,
    post: (() -> Unit) -> Unit,
    start: (done: (SidecarWakeEnd) -> Unit) -> SidecarTimer,
): SidecarWakeEnd = withContext(main) {
    suspendCancellableCoroutine { continuation ->
        val timer = start { end ->
            if (continuation.isActive) {
                continuation.resume(end)
            }
        }
        continuation.invokeOnCancellation { post { timer.cancel() } }
    }
}
