package com.bringyour.network.sidecar

import android.content.Context
import androidx.core.app.NotificationManagerCompat

/**
 * What waits for the person while the app is closed, shown by two channels, so
 * that the system lets them turn off approvals and mail one by one. What they
 * turned off doesn't wake the phone either ([SdkSidecarHost] tells the sdk).
 */
internal object SidecarNotices {
    const val APPROVALS_CHANNEL_ID = "sidecar_approvals"
    const val MAIL_CHANNEL_ID = "sidecar_mail"

    /** Whether the app and the channel may notify. Asks the system, so not on the main thread. */
    fun allowed(context: Context, channelId: String): Boolean {
        val manager = NotificationManagerCompat.from(context)
        // no channel yet: nothing turned it off
        val importance = manager.getNotificationChannelCompat(channelId)?.importance
        return manager.areNotificationsEnabled() && importance != NotificationManagerCompat.IMPORTANCE_NONE
    }
}
