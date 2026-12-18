package com.bringyour.network.ui.upgrade

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.Data
import androidx.work.workDataOf
import com.bringyour.network.LocalNotificationScheduler
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.TAG
import com.bringyour.network.privateOnLockScreen
import com.bringyour.sdk.Sdk
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/*
 * The trial reminder on Android (owner 2026-11-30: "Emails + in-app status +
 * reminder"): one local notification 2 days before a free trial ends, while
 * the Settings switch is on (on by default), on a channel of its own ("Trial
 * reminders"). The sdk plans it (SubscriptionStateTracker.TrialReminderPlan),
 * and the balance view model hands the plan here: at the app's launch, when
 * the state changes, when the switch changes, and when the app comes back to
 * the front. Until the trial is known (SubscriptionState.TrialKnown) the plan
 * leaves the reminder as it is. Never a push.
 *
 * - A scheduled reminder is one family of the app's local notifications
 *   (LocalNotificationScheduler, which also keeps the re-engagement
 *   reminders): kind trial.reminder under its one key, so a newer plan
 *   replaces it and a cancel withdraws it, and the shared worker hands it
 *   back here when it is due (TrialReminderNotice.deliver). Inexact, so Doze
 *   may hold it a little, and no exact alarm permission. It posts only while
 *   its reminder is still the one scheduled last, so a sign-out, the switch
 *   or a newer plan withdraws it.
 * - The app never asks for the notification permission here. Without it
 *   nothing is scheduled, quietly, and the plan asks again the next time it
 *   is applied, so a permission given later still gets the reminder.
 * - Nothing asks the server when the job runs: the app plans again whenever
 *   it runs, so a trial cancelled in a store while the app stays closed keeps
 *   its reminder until the app next reads the trial.
 * - Tapping it opens Settings, where the plan row shows the trial, through
 *   the app's "open on a screen" entry (QuickConnectActivity).
 */

// the switch and the reminder scheduled last, in credential storage
private const val TRIAL_REMINDER_PREFERENCES = "trial_reminder"
private const val TRIAL_REMINDER_ENABLED_KEY = "enabled"
private const val TRIAL_REMINDER_SCHEDULED_ID_KEY = "scheduled_reminder_id"

// the switch until the user turns it off (owner 2026-11-30: on by default)
private const val TRIAL_REMINDER_ENABLED_DEFAULT = true

private fun trialReminderPreferences(context: Context): SharedPreferences =
    context.getSharedPreferences(TRIAL_REMINDER_PREFERENCES, Context.MODE_PRIVATE)

// the id of the reminder scheduled last, "" for none
private fun SharedPreferences.scheduledReminderId(): String =
    getString(TRIAL_REMINDER_SCHEDULED_ID_KEY, null) ?: ""

/**
 * The Settings switch and the reminder the app scheduled last, kept with the
 * app, and the plan applied to the notification. Main thread.
 */
@Singleton
class TrialReminders @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    // lazy: the application is injected before credential storage unlocks
    // (Direct Boot), and these preferences live in credential storage
    private val preferences by lazy { trialReminderPreferences(context) }

    private val notice by lazy { TrialReminderNotice(context) }

    private val _enabled by lazy {
        MutableStateFlow(preferences.getBoolean(TRIAL_REMINDER_ENABLED_KEY, TRIAL_REMINDER_ENABLED_DEFAULT))
    }

    /** The Settings switch "Trial reminder". */
    val enabled: StateFlow<Boolean> by lazy { _enabled.asStateFlow() }

    /** The id of the reminder scheduled last, "" for none: the plan's scheduledReminderId. */
    val scheduledReminderId: String
        get() = preferences.scheduledReminderId()

    /** Stores the switch. The caller applies the plan for it. */
    fun setEnabled(enabled: Boolean) {
        if (_enabled.value == enabled) {
            return
        }
        preferences.edit { putBoolean(TRIAL_REMINDER_ENABLED_KEY, enabled) }
        _enabled.value = enabled
    }

    /** Does the sdk's plan, and keeps the id of the reminder it leaves scheduled. */
    fun apply(plan: TrialReminderPlanSnapshot) {
        val scheduledId = TrialReminderPlanning.apply(plan, notice) ?: return
        if (scheduledId != scheduledReminderId) {
            preferences.edit { putString(TRIAL_REMINDER_SCHEDULED_ID_KEY, scheduledId) }
        }
    }

    /**
     * A sign-out: the network's reminder is withdrawn, and the switch is back
     * to on, so the next network starts fresh (owner decision 2026-10-05).
     */
    fun signedOut() {
        runCatching {
            notice.withdraw(scheduledReminderId)
            preferences.edit { clear() }
            _enabled.value = TRIAL_REMINDER_ENABLED_DEFAULT
        }.onFailure {
            Log.i(TAG, "[trial reminder]sign out: ${it.message}")
        }
    }
}

/**
 * The reminder's notification: its place among the app's local notifications
 * (LocalNotificationScheduler, kind trial.reminder under its one key), and the
 * notification itself, tagged with the reminder's id.
 */
internal class TrialReminderNotice(context: Context) : TrialReminderScheduling {

    private val context = context.applicationContext

    override fun cancel(id: String) {
        withdraw(id)
    }

    override fun schedule(reminder: TrialReminderSnapshot): Boolean {
        if (!allowed(context)) {
            return false
        }
        LocalNotificationScheduler.schedule(
            context,
            Sdk.TrialReminderNotificationKey,
            Sdk.LocalNotificationKindTrialReminder,
            reminder.fireTimeMillis,
            dataOf(reminder),
        )
        return true
    }

    /**
     * Withdraws the pending reminder (the family's one key: the one pending is
     * the reminder kept last), and the notification [id] if it showed. ""
     * withdraws the pending one alone.
     */
    fun withdraw(id: String) {
        LocalNotificationScheduler.cancel(context, Sdk.trialReminderKeys())
        if (id.isNotEmpty()) {
            NotificationManagerCompat.from(context).cancel(id, NOTIFICATION_ID)
        }
    }

    companion object {
        const val CHANNEL_ID = "trial_reminders"
        // the re-engagement reminder posts 7401 (ReengageReminderNotification)
        const val NOTIFICATION_ID = 7_402
        private const val CONTENT_REQUEST_CODE = 7_402

        private const val ID = "trial_reminder_id"
        private const val FIRE_TIME_MILLIS = "trial_reminder_fire_time_millis"
        private const val END_TIME_MILLIS = "trial_reminder_end_time_millis"
        private const val HAS_PRICE = "trial_reminder_has_price"
        private const val PRICE_AMOUNT_MICROS = "trial_reminder_price_amount_micros"
        private const val PRICE_CURRENCY = "trial_reminder_price_currency"
        private const val MESSAGE_KEY = "trial_reminder_message_key"
        private const val TITLE_KEY = "trial_reminder_title_key"
        private const val BODY_KEY = "trial_reminder_body_key"

        /** Notifications are allowed, for the app and for this channel once it exists. */
        fun allowed(context: Context): Boolean {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) {
                return false
            }
            val channel = manager.getNotificationChannelCompat(CHANNEL_ID)
            return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
        }

        /** The reminder as its local notification's data, worded when it posts, in the language of that time. */
        fun dataOf(reminder: TrialReminderSnapshot): Data = workDataOf(
            ID to reminder.id,
            FIRE_TIME_MILLIS to reminder.fireTimeMillis,
            END_TIME_MILLIS to reminder.trial.endTimeMillis,
            HAS_PRICE to reminder.trial.hasPrice,
            PRICE_AMOUNT_MICROS to reminder.trial.priceAmountMicros,
            PRICE_CURRENCY to reminder.trial.priceCurrency,
            MESSAGE_KEY to reminder.trial.messageKey,
            TITLE_KEY to reminder.titleKey,
            BODY_KEY to reminder.bodyKey,
        )

        internal fun reminderOf(data: Data): TrialReminderSnapshot? {
            val id = data.getString(ID)?.takeIf { it.isNotEmpty() } ?: return null
            return TrialReminderSnapshot(
                id = id,
                fireTimeMillis = data.getLong(FIRE_TIME_MILLIS, 0L),
                trial = TrialStatusSnapshot(
                    endTimeMillis = data.getLong(END_TIME_MILLIS, 0L),
                    hasPrice = data.getBoolean(HAS_PRICE, false),
                    priceAmountMicros = data.getLong(PRICE_AMOUNT_MICROS, 0L),
                    priceCurrency = data.getString(PRICE_CURRENCY) ?: "",
                    messageKey = data.getString(MESSAGE_KEY) ?: "",
                ),
                titleKey = data.getString(TITLE_KEY) ?: "",
                bodyKey = data.getString(BODY_KEY) ?: "",
            )
        }

        /**
         * The reminder's local notification, due (LocalNotificationWorker): it
         * posts only while its reminder is still the one scheduled last, since
         * a sign-out, the switch or a newer plan withdrew or replaced it.
         */
        fun deliver(context: Context, data: Data) {
            val reminder = reminderOf(data) ?: return
            if (trialReminderPreferences(context.applicationContext).scheduledReminderId() == reminder.id) {
                post(context, reminder)
            }
        }

        /** Posts [reminder] now, in the app's language; nothing when notifications are not allowed. */
        @SuppressLint("MissingPermission")
        fun post(context: Context, reminder: TrialReminderSnapshot) {
            val appContext = context.applicationContext
            if (!allowed(appContext)) {
                return
            }
            val locale = appContext.resources.configuration.locales[0]
            val title = SubscriptionStateText.reminderTitle(reminder, locale, TimeZone.getDefault()) ?: return
            val body = SubscriptionStateText.reminderBody(reminder, locale) ?: return
            val manager = NotificationManagerCompat.from(appContext)
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(appContext.getString(R.string.notification_channel_trial_reminders))
                    .build()
            )
            val open = PendingIntent.getActivity(
                appContext,
                CONTENT_REQUEST_CODE,
                Intent(appContext, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_SUBSCRIPTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val bodyWords = body.resolve(appContext)
            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(title.resolve(appContext))
                .setContentText(bodyWords)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyWords))
                .setContentIntent(open)
                .setAutoCancel(true)
                // the lock screen shows "URnetwork" alone where the user hides sensitive content
                .privateOnLockScreen(appContext, CHANNEL_ID)
                .build()
            runCatching {
                manager.notify(reminder.id, NOTIFICATION_ID, notification)
            }.onFailure {
                Log.i(TAG, "[trial reminder]post: ${it.message}")
            }
        }
    }
}

/** The words of [this] in [context]'s strings. */
internal fun ResourceText.resolve(context: Context): String =
    if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args.toTypedArray())
