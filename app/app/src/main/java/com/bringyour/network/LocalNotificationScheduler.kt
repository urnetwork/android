package com.bringyour.network

import android.content.Context
import android.util.Log
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bringyour.network.ui.upgrade.TrialReminderNotice
import com.bringyour.network.ui.wallet.Top200ReminderNotice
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
 * Four families use it: the re-engagement reminders (ReengageInAppOwner, kind
 * reengage.reminder), the trial reminder (TrialReminders, kind
 * trial.reminder, under its one key), the Pro-ending alert (DataPlanAlerts,
 * kind data_plan_alerts.pro_ending, under its one key) and the Top 200 claim's
 * (Top200ReminderNotice, kind and key network.ur.top200-claim), each under
 * keys the others never name.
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
        for (notification in planned) {
            enqueue(
                workManager,
                notification.key,
                notification.kind,
                notification.fireAtUnixMillis,
                workDataOf(
                    DATA_DAY to notification.day,
                    DATA_HIGHLIGHT to notification.highlight,
                ),
            )
        }
    }

    /**
     * Schedules one notification of a family the app plans in Kotlin (the
     * trial reminder: TrialReminderPlanning applies the sdk's plan), under
     * [key] as [apply] does, replacing what was pending there. [data] is the
     * family's own fields; its code reads them back when the work runs. Any
     * thread.
     */
    fun schedule(context: Context, key: String, kind: String, fireAtUnixMillis: Long, data: Data) {
        enqueue(WorkManager.getInstance(context), key, kind, fireAtUnixMillis, data)
    }

    private fun enqueue(workManager: WorkManager, key: String, kind: String, fireAtUnixMillis: Long, data: Data) {
        val request = OneTimeWorkRequestBuilder<LocalNotificationWorker>()
            .setInitialDelay((fireAtUnixMillis - System.currentTimeMillis()).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setInputData(
                Data.Builder()
                    .putAll(data)
                    .putString(DATA_KEY, key)
                    .putString(DATA_KIND, kind)
                    .build()
            )
            .addTag(WORK_TAG)
            .build()
        workManager.enqueueUniqueWork(key, ExistingWorkPolicy.REPLACE, request)
    }

    /** Withdraws what is pending under [key], for a family the app plans in Kotlin. Any thread. */
    fun cancelKey(context: Context, key: String) {
        WorkManager.getInstance(context).cancelUniqueWork(key)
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
                Sdk.LocalNotificationKindTrialReminder -> TrialReminderNotice.deliver(applicationContext, inputData)
                DataPlanAlerts.PRO_ENDING_KIND -> DataPlanAlerts.deliverProEnding(applicationContext, inputData)
                Top200ReminderNotice.KIND -> Top200ReminderNotice.deliver(applicationContext, inputData)
            }
        } catch (e: Exception) {
            // a notification that cannot be posted is not retried: the next
            // plan the app applies schedules the family again
            Log.w(TAG, "[local-notification]$kind not delivered: ${e.message}", e)
        }
        return Result.success()
    }
}
