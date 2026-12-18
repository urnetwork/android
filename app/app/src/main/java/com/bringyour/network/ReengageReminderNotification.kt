package com.bringyour.network

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.sdk.Sdk

/**
 * The connection reminder as Android shows it. The sdk (ReengageInApp)
 * decides when one is due and which change it names; this is the
 * notification: on a channel of its own at low importance, so the user can
 * mute reminders alone, and with one id, so a later reminder replaces one
 * still shown. The app never asks for the notification permission for it:
 * without the permission, or with the channel blocked, the sdk plans and
 * hands out none ([permitted]). A tap opens the app on Connect through its
 * "open on a screen" entry (QuickConnectActivity), which works whether the
 * app runs or not and tells the sdk the reminder was opened ([opened]).
 */
internal object ReengageReminderNotification {
    const val CHANNEL_ID = "reengage_reminders"
    // distinct from the app's other notification ids
    const val NOTIFICATION_ID = 7_401
    private const val CONTENT_REQUEST_CODE = 7_401

    // the tap's extras: the quiet days the reminder marked and the change it named
    const val EXTRA_DAY = "reengage_reminder_day"
    const val EXTRA_HIGHLIGHT = "reengage_reminder_highlight"

    // the platform the connection fixes reached, named in their line; a name, never translated
    private const val PLATFORM_NAME = "Android"

    /** The reminder a tap opened the app from. */
    data class Opened(val day: Long, val highlight: String)

    /**
     * Notifications are allowed, for the app and for this channel once it
     * exists: the sdk's notificationsPermitted. Any thread.
     */
    fun permitted(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            return false
        }
        val channel = manager.getNotificationChannelCompat(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    /**
     * Makes the channel, or names it again in the current language, so it is
     * in the system settings before the first reminder comes. Any thread.
     */
    fun createChannel(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.reengage_reminders_channel_name))
                    .build()
            )
        }.onFailure {
            Log.i(TAG, "[reengage]reminder channel not made: ${it.message}")
        }
    }

    /**
     * The reminder for `day` came due (LocalNotificationWorker): posts the one
     * the sdk hands out now, if any. The sdk re-checks every rule at this
     * moment (a connection since, the switch, the test's arm, the permission)
     * and names the change it knows by now. Nothing is posted while the app's
     * process has no space's state open. The worker's thread.
     */
    fun deliver(context: Context, day: Long) {
        val appContext = context.applicationContext
        val app = appContext as? MainApplication ?: return
        // a process started for this job restores the spaces after its start
        // (MainApplication's applicationStartup): wait for it on this worker
        // thread, and post nothing when it is not ready in time
        if (!app.awaitApplicationStateReady()) return
        val reminder = app.reengage.takeDueReminder(day, permitted(appContext)) ?: return
        Log.i(TAG, "[reengage]reminder after ${reminder.day} days")
        post(appContext, reminder.day, reminder.highlight ?: "")
    }

    /**
     * The line for the change a reminder names (Sdk.ReengageHighlight*): the
     * neutral line for none, and for one this build has no words for.
     */
    fun message(context: Context, highlight: String): String = when (highlight) {
        Sdk.ReengageHighlightConnectionFixes ->
            context.getString(R.string.reengage_reminder_connection_fixes, PLATFORM_NAME)
        Sdk.ReengageHighlightConnectionRegion -> context.getString(R.string.reengage_reminder_connection_region)
        Sdk.ReengageHighlightPostQuantum -> context.getString(R.string.reengage_reminder_post_quantum)
        else -> context.getString(R.string.reengage_reminder_neutral)
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, day: Long, highlight: String) {
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            CONTENT_REQUEST_CODE,
            Intent(context, QuickConnectActivity::class.java)
                .setAction(QuickConnectActivity.ACTION_OPEN)
                .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_CONNECT)
                .putExtra(EXTRA_DAY, day)
                .putExtra(EXTRA_HIGHLIGHT, highlight),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val body = message(context, highlight)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            // the lock screen shows "URnetwork" alone where the user hides sensitive content
            .privateOnLockScreen(context, CHANNEL_ID)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }.onFailure {
            Log.i(TAG, "[reengage]reminder not posted: ${it.message}")
        }
    }

    /**
     * Withdraws a reminder still shown: a connection ended the quiet stretch it
     * was about, or the sign-in it was for ended. Any thread.
     */
    fun cancelShown(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /** The reminder `intent` was opened from, null for any other open. */
    fun opened(intent: Intent?): Opened? {
        if (intent == null || !intent.hasExtra(EXTRA_DAY)) {
            return null
        }
        return Opened(
            day = intent.getLongExtra(EXTRA_DAY, 0L),
            highlight = intent.getStringExtra(EXTRA_HIGHLIGHT) ?: "",
        )
    }
}
