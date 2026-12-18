package com.bringyour.network

import android.content.Context
import androidx.core.app.NotificationCompat

/**
 * The lock screen of the reminders and the alerts (the connection reminder,
 * the data and plan alerts, the trial reminder): private, with a neutral
 * public version that says only "URnetwork". Where the user hides sensitive
 * content on a secure lock screen, Android shows the public version, so the
 * lock screen shows the app's name and none of the words; where the user
 * shows all content, Android shows the notification as it is. Android's
 * default is private too, but with no public version of the app's own; this
 * names both, so the choice is written down.
 */
internal fun NotificationCompat.Builder.privateOnLockScreen(
    context: Context,
    channelId: String,
): NotificationCompat.Builder = setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    .setPublicVersion(
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(context.getString(R.string.app_name))
            .build()
    )
