package com.bringyour.network.sidecar

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/**
 * The notice that stands while sessions go on with the screen off, and the
 * one of how that ended. A locked phone shows them too, so neither says which
 * session it is.
 */
internal class SidecarWorkNotices(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun running(count: Int): Notification {
        val sessions = count.coerceAtLeast(1)
        return builder(channel(RUNNING_CHANNEL, R.string.work_notice_channel, NotificationManagerCompat.IMPORTANCE_LOW))
            .setContentText(context.resources.getQuantityString(R.plurals.work_notice_running, sessions, sessions))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, context.getString(R.string.work_notice_stop), SidecarWorkService.pause(context))
            .build()
    }

    @SuppressLint("MissingPermission")
    fun showRunning(work: SidecarWork) {
        runCatching { manager.notify(RUNNING_ID, running(work.count)) }
    }

    @SuppressLint("MissingPermission")
    fun showEnd(work: SidecarWork) {
        val text = context.getString(sidecarWorkEndText(work) ?: return)
        // the channel of what has finished, which the person can turn off by itself
        val channelId = channel(FINISHES_CHANNEL, R.string.sidecar_notice_finish_channel, NotificationManagerCompat.IMPORTANCE_DEFAULT)
        runCatching {
            manager.notify(
                END_ID,
                builder(channelId)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setSilent(work.quiet)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .build(),
            )
        }
    }

    fun takeEndAway() {
        runCatching { manager.cancel(END_ID) }
    }

    private fun builder(channelId: String) = NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_status)
        .setContentTitle(context.getString(R.string.app_name))
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .addCategory("sidecar_work")
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, OPEN_BOT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    private fun channel(id: String, @StringRes name: Int, importance: Int): String {
        runCatching {
            manager.createNotificationChannelsCompat(
                listOf(NotificationChannelCompat.Builder(id, importance).setName(context.getString(name)).build()),
            )
        }
        return id
    }

    companion object {
        const val RUNNING_ID = 7_506
        private const val END_ID = 7_507
        private const val RUNNING_CHANNEL = "sidecar_work"

        // SidecarNotices has it too
        private const val FINISHES_CHANNEL = "sidecar_finishes"

        // the sdk's link to the Bot tab (sidecar_shell_rules.go)
        private const val OPEN_BOT = "open_bot"
    }
}

/** What the notice of an end says, null for a state that is no end. */
@StringRes
internal fun sidecarWorkEndText(work: SidecarWork): Int? = when (work.stateId) {
    Sdk.SidecarAppWorkDone -> R.string.work_notice_done
    Sdk.SidecarAppWorkPaused -> when (work.reasonId) {
        Sdk.SidecarAppWorkBattery -> R.string.work_notice_paused_battery
        Sdk.SidecarAppWorkPowerSave -> R.string.work_notice_paused_power_save
        Sdk.SidecarAppWorkHot -> R.string.work_notice_paused_hot
        Sdk.SidecarAppWorkTime -> R.string.work_notice_paused_time
        Sdk.SidecarAppWorkModel -> R.string.work_notice_paused_model
        else -> R.string.work_notice_paused_os
    }
    else -> null
}
