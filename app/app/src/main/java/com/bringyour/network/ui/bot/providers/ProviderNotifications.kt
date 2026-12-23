package com.bringyour.network.ui.bot.providers

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import java.util.Locale

/** One notification for each of the controller's notices, gone with it. The sign-in and the app's gate still run on a tap, and even Stop only opens the question. */
internal class ProviderNotifications(private val context: Context) {
    private val manager by lazy { NotificationManagerCompat.from(context) }
    private val posted = mutableSetOf<String>()

    /** Posts what is new in [notices] and withdraws what is no longer in it. */
    fun show(notices: List<ProviderNoticeUi>) {
        val keys = notices.map { it.key }.toSet()
        (posted - keys).forEach(::withdraw)
        notices.filter { posted.add(it.key) }.forEach(::post)
    }

    /** Withdraws every one, those of an earlier process too. */
    fun clear() {
        posted.clear()
        runCatching {
            manager.activeNotifications.mapNotNull { it.tag }.filter { it.startsWith(CHANNEL) }.forEach { manager.cancel(it, 0) }
        }
    }

    private fun withdraw(key: String) {
        posted.remove(key)
        runCatching { manager.cancel(CHANNEL + key, 0) }
    }

    @SuppressLint("MissingPermission")
    private fun post(notice: ProviderNoticeUi) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.overrun_title)).build(),
            )
            val body = providerNoticeBody(notice, context, context.resources.configuration.locales.get(0) ?: Locale.getDefault())
            val built = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(context.getString(providerNoticeTitle(notice), notice.name))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open(ProviderRoute(notice.key, stop = false)))
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setAutoCancel(true)
            if (notice.canStop) {
                built.addAction(0, context.getString(R.string.overrun_stop), open(ProviderRoute(notice.key, stop = true)))
            }
            manager.notify(CHANNEL + notice.key, 0, built.build())
        }
    }

    private fun open(route: ProviderRoute): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, QuickConnectActivity::class.java)
            .setAction(QuickConnectActivity.ACTION_OPEN)
            // its own, or two notifications would share one intent
            .addCategory(route.toString())
            .putExtra(QuickConnectActivity.EXTRA_ROUTE, route.toString()),
        PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val CHANNEL = "compute_overrun"
    }
}
