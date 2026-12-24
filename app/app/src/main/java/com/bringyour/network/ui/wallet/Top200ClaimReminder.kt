package com.bringyour.network.ui.wallet

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.work.Data
import androidx.work.workDataOf
import com.bringyour.network.LocalNotificationScheduler
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.TAG
import com.bringyour.network.privateOnLockScreen
import com.bringyour.network.utils.isTv
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The Top 200 claim's one notification (apple/BTEASY.md, the notification
 * table): a claim that waits for a later moment, the registration window or
 * the devices' check in, says when it can go on. The sdk decides the moment
 * with every snapshot; the app keeps one notification for it.
 *
 * It is one family of the app's local notifications (LocalNotificationScheduler),
 * under one key: a later moment replaces an earlier one, and it survives a
 * restart of the device and the app being closed. It is scheduled whether or
 * not notifications are allowed, so a permission given before the moment still
 * gets it, and the app asks for the permission once, when the sdk first has a
 * moment. Tapping it opens the Top 200 screen.
 */

/** Where the one notification is scheduled, or a fake in tests. */
internal interface Top200ReminderPlatform {
    /** The moment scheduled last, posted or not; 0 for none. Kept with the app. */
    var scheduledAtMillis: Long

    /** Schedules the notification for [atMillis], in place of any earlier one. */
    fun schedule(atMillis: Long)

    /** Withdraws the notification, pending or shown. */
    fun cancel()
}

/** Does what the sdk says about the notification. Calls must not overlap. */
internal class Top200Reminder(private val platform: Top200ReminderPlatform) {

    /** [known] false leaves what is scheduled or shown alone; [atMillis] 0 takes it back. */
    fun apply(known: Boolean, atMillis: Long) {
        if (!known || atMillis == platform.scheduledAtMillis) {
            // the same moment again is not a second notification
            return
        }
        // an earlier moment's may still show
        platform.cancel()
        if (0 < atMillis) {
            platform.schedule(atMillis)
        }
        platform.scheduledAtMillis = atMillis
    }

    /** Takes the notification back. */
    fun withdraw() = apply(known = true, atMillis = 0)

    /** Whether the notification due for [atMillis] is still the one to post. */
    fun isScheduled(atMillis: Long): Boolean = 0 < atMillis && platform.scheduledAtMillis == atMillis
}

/** The notification through WorkManager. Any thread. */
internal class Top200ReminderNotice(context: Context) : Top200ReminderPlatform {

    private val context = context.applicationContext

    override var scheduledAtMillis: Long
        get() = preferences(context).getLong(SCHEDULED_AT_KEY, 0)
        set(value) = preferences(context).edit { putLong(SCHEDULED_AT_KEY, value) }

    override fun schedule(atMillis: Long) {
        LocalNotificationScheduler.schedule(context, WORK_KEY, KIND, atMillis, workDataOf(AT_MILLIS to atMillis))
    }

    override fun cancel() {
        LocalNotificationScheduler.cancelKey(context, WORK_KEY)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    companion object {
        /** The work's key and its kind (LocalNotificationWorker). */
        const val WORK_KEY = "network.ur.top200-claim"
        const val KIND = "network.ur.top200-claim"

        private const val CHANNEL_ID = "top200_claim"
        // 7301 is the payout key's reminder, 7401 to 7405 the others'
        private const val NOTIFICATION_ID = 7_302
        private const val AT_MILLIS = "top200_claim_at_millis"

        private const val PREFERENCES = "top200_claim"
        private const val SCHEDULED_AT_KEY = "reminder_at_millis"
        private const val PERMISSION_ASKED_KEY = "notification_permission_asked"

        // orders a change of the moment and the post of one that is due
        private val lock = Any()

        private fun preferences(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        /** Runs [change] on the app's one reminder, one caller at a time. */
        fun update(context: Context, change: (Top200Reminder) -> Unit) {
            synchronized(lock) {
                change(Top200Reminder(Top200ReminderNotice(context)))
            }
        }

        /**
         * The notification, due (LocalNotificationWorker): posted only while
         * its moment is still the one scheduled last.
         */
        fun deliver(context: Context, data: Data) = update(context) { reminder ->
            if (reminder.isScheduled(data.getLong(AT_MILLIS, 0))) {
                post(context.applicationContext)
            }
        }

        /** Whether the app has yet to ask for the notification permission here; true once. */
        fun takePermissionAsk(context: Context): Boolean {
            synchronized(lock) {
                val preferences = preferences(context)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED ||
                    preferences.getBoolean(PERMISSION_ASKED_KEY, false)
                ) {
                    return false
                }
                preferences.edit { putBoolean(PERMISSION_ASKED_KEY, true) }
                return true
            }
        }

        @SuppressLint("MissingPermission")
        private fun post(context: Context) {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) {
                return
            }
            val title = words(context, Sdk.SnFleetClaimReminderTitleId) ?: return
            val body = words(context, Sdk.SnFleetClaimReminderBodyId) ?: return
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.top200))
                    .build()
            )
            val open = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_TOP200_CLAIM),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .privateOnLockScreen(context, CHANNEL_ID)
                .build()
            runCatching {
                manager.notify(NOTIFICATION_ID, notification)
            }.onFailure {
                Log.i(TAG, "[top200 claim]reminder: ${walletLogText(it.message)}")
            }
        }

        // the notification's words, in the app's language when it posts
        private fun words(context: Context, id: String): String? = when (id) {
            "top200_claim_reminder_title" -> context.getString(R.string.top200_claim_reminder_title)
            "top200_claim_reminder_body" -> context.getString(R.string.top200_claim_reminder_body)
            else -> null
        }
    }
}

/**
 * Asks for the notification permission once, when the claim first has a moment
 * to say. A television shows no notifications, so it is not asked there.
 */
@Composable
internal fun Top200ReminderPermissionEffect(claimViewModel: Top200ClaimViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val television = isTv()
    val claim by claimViewModel.claim.collectAsState()
    // either answer is kept by the system, and read when the notification is due
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val hasMoment = claim.remindKnown && 0 < claim.remindAtMillis
    LaunchedEffect(hasMoment) {
        if (hasMoment && !television && withContext(Dispatchers.IO) { Top200ReminderNotice.takePermissionAsk(context) }) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
