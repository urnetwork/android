package com.bringyour.network.ui.bot

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.R

// its own, so that a delivery's notice doesn't replace it
private const val ID = 7_504

/** A notification contains only words from this device's catalog. Opening
 * the app carries no run identifier, private text, or action to approve. */
@SuppressLint("MissingPermission")
internal fun showBotFirstPass(context: Context) {
    runCatching {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val channel = "bot_first_pass"
        val label = context.getString(R.string.bot_deadline_ready)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(channel, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(label)
                .build(),
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(label)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            builder.setContentIntent(
                PendingIntent.getActivity(
                    context, ID, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        manager.notify(ID, builder.build())
    }
}
