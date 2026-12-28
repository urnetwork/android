package com.bringyour.network.ui.support

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.TAG
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile

/**
 * "URnetwork support replied on #100171" as Android shows it: the app's own
 * words over the item's number, with no reply's text (DESIGN-COMPUTE §28.9).
 * One notification an item, on a channel of its own, so the user can mute
 * support's alone. A tap opens the app on the Support tab through its "open
 * on a screen" entry (QuickConnectActivity).
 *
 * Like the app's other reminders it never asks for the notification
 * permission: without it nothing shows, and the tab's badge counts the reply.
 *
 * Android keeps a notification when it ends the app, so whose each one is
 * stands beside its item's number in the app's private storage, and never in
 * the notification. [person] is who is signed in; for nobody known none shows.
 */
internal class SupportReplyNotification(
    private val context: Context,
    private val person: () -> String?,
) : SupportNotifier {
    companion object {
        private const val OWNERS_PREFERENCES = "support_notice_owners"

        const val CHANNEL_ID = "support_replies"

        // distinct from the app's other notification ids; each item's
        // notification is this id under the item's number as its tag
        const val NOTIFICATION_ID = 7_501
        private const val CONTENT_REQUEST_CODE = 7_501
    }

    private val owners by lazy { context.getSharedPreferences(OWNERS_PREFERENCES, Context.MODE_PRIVATE) }

    @SuppressLint("MissingPermission")
    override fun show(notification: SupportNotification) {
        val owner = person() ?: return
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            // made, or named again in the current language
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.support_notify_channel))
                    .build()
            )
            if (!manager.areNotificationsEnabled()) {
                return
            }
            val open = PendingIntent.getActivity(
                context,
                CONTENT_REQUEST_CODE,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_SUPPORT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val text = context.getString(
                if (notification.reply) R.string.support_notify_reply else R.string.support_notify_update,
                notification.entry,
            )
            owners.edit().putString(notification.entry, owner).apply()
            manager.notify(
                notification.entry,
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_status)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(text)
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }.onFailure {
            Log.i(TAG, "[support]notification not posted: ${it.message}")
        }
    }

    override fun withdrawAll() = withdrawOthers(null)

    /** Takes away each one that isn't [person]'s, and with nobody signed in every one. One of no known owner goes too. */
    fun withdrawOthers(person: String?) {
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            val (kept, others) = manager.activeNotifications
                .filter { it.id == NOTIFICATION_ID }
                .partition { person != null && owners.getString(it.tag, null) == person }
            others.forEach { manager.cancel(it.tag, it.id) }
            val keptEntries = kept.map { it.tag }
            owners.edit().apply { owners.all.keys.filter { it !in keptEntries }.forEach(::remove) }.apply()
        }
    }

    /**
     * Follows who is signed in, null for nobody. Before the stored sign-in is
     * read nobody is known, so the first null takes nothing away.
     */
    suspend fun follow(persons: Flow<String?>) {
        persons.dropWhile { it == null }.distinctUntilChanged().collect(::withdrawOthers)
    }
}
