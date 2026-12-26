package com.bringyour.network

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * The notification while the user's VPN waits for them to open the app
 * (VpnStartWaitNotice): silent, on the VPN's own channel. A tap opens the app
 * on Connect, where the start goes on by itself. Without the notification permission
 * Android shows none, and the app never asks for it for this one. Any thread.
 */
internal object VpnStartWaitNotification {
    // distinct from the app's other notification ids
    const val NOTIFICATION_ID = 7_406
    private const val CONTENT_REQUEST_CODE = 7_406

    @SuppressLint("MissingPermission")
    fun show(context: Context) {
        runCatching {
            // same channel as the service notification; creating it again is a no-op
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    MainService.NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.app_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                }
            )
            val open = PendingIntent.getActivity(
                context,
                CONTENT_REQUEST_CODE,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_CONNECT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val body = context.getString(R.string.vpn_start_waits_for_app)
            val notification = NotificationCompat.Builder(context, MainService.NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(context.getString(R.string.vpn_start_waits_for_app_title))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                // even if the user raised the channel's importance
                .setSilent(true)
                // the lock screen shows "URnetwork" alone where the user hides sensitive content
                .privateOnLockScreen(context, MainService.NOTIFICATION_CHANNEL_ID)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }.onFailure {
            Log.i(TAG, "VPN start wait notice not shown: ${it.message}")
        }
    }

    fun withdraw(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }
}
