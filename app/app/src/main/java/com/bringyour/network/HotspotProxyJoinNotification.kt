package com.bringyour.network

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.ui.settings.HotspotProxyNotificationSettingsScreen
import com.bringyour.network.ui.settings.HotspotProxyNotificationsBlock
import com.bringyour.network.ui.settings.HotspotProxyPresentation
import com.bringyour.network.ui.settings.appDetailsSettingsIntent

/**
 * The hotspot proxy's join notification as Android shows it (sdk
 * PROXY-DEVICES.md): "Device joined your proxy", naming the device. On a
 * channel of its own, named Hotspot proxy, so the user can mute it alone, and
 * tagged with the event's notification tag, one per device, so a device that
 * leaves and joins again replaces its notification rather than stacking a
 * second one. Posted only while notifications are allowed for the app and the
 * channel: the screen's switch asks for the permission as it is turned on, and
 * the screen reports [permitted] to its controller, which warns while they are
 * not, with a way to the system's settings ([block], [openSettings]). A tap
 * views the event's link, the devices screen on the device, through
 * QuickConnectActivity. Any thread, but [block] and [post] ask the system, so
 * not the main thread.
 */
internal object HotspotProxyJoinNotification {
    const val CHANNEL_ID = "hotspot_proxy_devices"
    // the re-engagement reminder posts 7401, the trial reminder 7402; the tag
    // tells the devices apart
    const val NOTIFICATION_ID = 7_403
    private const val CONTENT_REQUEST_CODE = 7_403

    /** What keeps the notification from showing (HotspotProxyPresentation.notificationsBlock). */
    fun block(context: Context): HotspotProxyNotificationsBlock {
        val manager = NotificationManagerCompat.from(context)
        // no channel before the first post: nothing turned it off
        val channel = manager.getNotificationChannelCompat(CHANNEL_ID)
        return HotspotProxyPresentation.notificationsBlock(
            appNotificationsEnabled = manager.areNotificationsEnabled(),
            channelBlocked = channel != null && channel.importance == NotificationManagerCompat.IMPORTANCE_NONE,
        )
    }

    /** Notifications are allowed, for the app and for this channel once it exists. */
    fun permitted(context: Context): Boolean = block(context) == HotspotProxyNotificationsBlock.None

    /**
     * The system screen where the user lets the notification show again: the
     * channel's own when only it is blocked, else the app's.
     */
    fun settingsIntent(context: Context, block: HotspotProxyNotificationsBlock): Intent =
        when (HotspotProxyPresentation.notificationSettingsScreen(block)) {
            HotspotProxyNotificationSettingsScreen.Channel ->
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
            HotspotProxyNotificationSettingsScreen.App ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }

    /** Opens [settingsIntent], or the app's App info where a device has no such screen. */
    fun openSettings(context: Context, block: HotspotProxyNotificationsBlock) {
        for (intent in listOf(settingsIntent(context, block), appDetailsSettingsIntent(context))) {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return
            } catch (e: ActivityNotFoundException) {
                Log.i(TAG, "[hotspot proxy]no settings screen for ${intent.action}")
            } catch (e: SecurityException) {
                Log.i(TAG, "[hotspot proxy]settings screen refused: ${intent.action}")
            }
        }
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
        // a device's link differs from another's, so each notification keeps its own
        val open = PendingIntent.getActivity(
            appContext,
            CONTENT_REQUEST_CODE,
            Intent(Intent.ACTION_VIEW, Uri.parse(notice.link), appContext, QuickConnectActivity::class.java),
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
            manager.notify(notice.tag, NOTIFICATION_ID, notification)
        }.onFailure {
            Log.i(TAG, "[hotspot proxy]join notification not posted: ${it.message}")
        }
    }
}
