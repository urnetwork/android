package com.bringyour.network

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bringyour.sdk.LocalNotification
import com.bringyour.sdk.LocalNotificationPlan
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.StringList
import java.util.concurrent.TimeUnit

/*
 * The sdk's local notifications, kept pending with WorkManager. The sdk plans
 * each family of notifications as a whole (LocalNotificationPlan: every key of
 * the family, and the notifications to keep pending under some of them); a
 * family is one feature's notifications under its own keys, so this one
 * scheduler serves every family. A key is the platform identifier: one
 * OneTimeWorkRequest per key, the key its unique work name, so scheduling a key
 * again replaces what is pending under it, and cancelling the key withdraws it.
 *
 * Nothing is posted at schedule time. When a notification is due its work
 * hands it to its family's code by kind (LocalNotificationWorker), which asks
 * the sdk again, since the sdk re-checks its rules then (a connection since,
 * a switch turned off).
 *
 * WorkManager's jobs do not run while the app is force-stopped, and run late
 * in Doze; the next plan the app applies schedules them again.
 */

/** Keeps each key's notification pending, or withdraws it, for every family. */
internal object LocalNotificationScheduler {
    // the work's input data: the notification as the sdk planned it
    const val DATA_KEY = "local_notification_key"
    const val DATA_KIND = "local_notification_kind"
    const val DATA_DAY = "local_notification_day"
    const val DATA_HIGHLIGHT = "local_notification_highlight"

    // on the work of every local notification, whatever its family
    const val WORK_TAG = "local_notification"

    /**
     * Applies a family's plan: every key of the family not planned is
     * withdrawn, and each planned notification is scheduled under its key,
     * replacing what was pending there (ExistingWorkPolicy.REPLACE cancels it
     * first), so the result is the plan's cancel-then-schedule. Any thread.
     */
    fun apply(context: Context, plan: LocalNotificationPlan) {
        val workManager = WorkManager.getInstance(context)
        val planned = mutableListOf<LocalNotification>()
        plan.notifications?.let { notifications ->
            for (i in 0 until notifications.len()) {
                notifications.get(i)?.takeIf { !it.key.isNullOrEmpty() }?.let { planned.add(it) }
            }
        }
        val plannedKeys = planned.map { it.key }.toSet()
        plan.keys?.let { keys ->
            for (i in 0 until keys.len()) {
                val key = keys.get(i)
                if (!key.isNullOrEmpty() && key !in plannedKeys) {
                    workManager.cancelUniqueWork(key)
                }
            }
        }
        val nowMillis = System.currentTimeMillis()
        for (notification in planned) {
            val request = OneTimeWorkRequestBuilder<LocalNotificationWorker>()
                .setInitialDelay((notification.fireAtUnixMillis - nowMillis).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .setInputData(
                    workDataOf(
                        DATA_KEY to notification.key,
                        DATA_KIND to notification.kind,
                        DATA_DAY to notification.day,
                        DATA_HIGHLIGHT to notification.highlight,
                    )
                )
                .addTag(WORK_TAG)
                .build()
            workManager.enqueueUniqueWork(notification.key, ExistingWorkPolicy.REPLACE, request)
        }
    }

    /** Withdraws what is pending under each key, for a family cancelled without a plan. Any thread. */
    fun cancel(context: Context, keys: StringList?) {
        keys ?: return
        val workManager = WorkManager.getInstance(context)
        for (i in 0 until keys.len()) {
            val key = keys.get(i)
            if (!key.isNullOrEmpty()) {
                workManager.cancelUniqueWork(key)
            }
        }
    }
}

/**
 * A local notification's work, run when it is due: it hands the notification
 * to its family's code by kind, which asks the sdk whether to post it now. A
 * kind this build has no code for posts nothing; a new family adds its kind
 * here.
 */
class LocalNotificationWorker(
    context: Context,
    workerParams: WorkerParameters,
) : Worker(context, workerParams) {

    override fun doWork(): Result {
        val kind = inputData.getString(LocalNotificationScheduler.DATA_KIND) ?: return Result.success()
        try {
            when (kind) {
                Sdk.LocalNotificationKindReengageReminder -> ReengageReminderNotification.deliver(
                    applicationContext,
                    day = inputData.getLong(LocalNotificationScheduler.DATA_DAY, 0L),
                )
            }
        } catch (e: Exception) {
            // a notification that cannot be posted is not retried: the next
            // plan the app applies schedules the family again
            Log.w(TAG, "[local-notification]$kind not delivered: ${e.message}", e)
        }
        return Result.success()
    }
}
