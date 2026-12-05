package com.bringyour.network

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * The hotspot proxy's join notification as Android shows it (sdk
 * PROXY-DEVICES.md): "Device joined your proxy", naming the device. On a
 * channel of its own, named Hotspot proxy, so the user can mute it alone, and
 * tagged with the device's id, so a device that leaves and joins again
 * replaces its notification rather than stacking a second one. Posted only
 * while notifications are allowed for the app and the channel: the screen's
 * switch asks for the permission as it is turned on. A tap opens the app on
 * the Hotspot proxy screen. Any thread.
 */
internal object HotspotProxyJoinNotification {
    const val CHANNEL_ID = "hotspot_proxy_devices"
    // the re-engagement reminder posts 7401, the trial reminder 7402; the tag
    // tells the devices apart
    const val NOTIFICATION_ID = 7_403
    private const val CONTENT_REQUEST_CODE = 7_403

    /** Notifications are allowed, for the app and for this channel once it exists. */
    fun permitted(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            return false
        }
        val channel = manager.getNotificationChannelCompat(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    fun post(context: Context, notice: HotspotProxyJoinNotice) {
        val appContext = context.applicationContext
        if (!permitted(appContext)) {
            Log.i(TAG, "[hotspot proxy]join notification not allowed")
            return
        }
        val manager = NotificationManagerCompat.from(appContext)
        runCatching {
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(appContext.getString(R.string.hotspot_proxy))
                    .build()
            )
        }
        val open = PendingIntent.getActivity(
            appContext,
            CONTENT_REQUEST_CODE,
            Intent(appContext, QuickConnectActivity::class.java)
                .setAction(QuickConnectActivity.ACTION_OPEN)
                .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_HOTSPOT_PROXY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val body = appContext.getString(R.string.hotspot_proxy_device_joined_body, notice.name)
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(appContext.getString(R.string.hotspot_proxy_device_joined_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching {
            manager.notify(notice.deviceId, NOTIFICATION_ID, notification)
        }.onFailure {
            Log.i(TAG, "[hotspot proxy]join notification not posted: ${it.message}")
        }
    }
}
