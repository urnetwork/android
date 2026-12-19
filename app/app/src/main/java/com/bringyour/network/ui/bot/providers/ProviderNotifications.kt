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

/** The existing sign-in and app gate still run on every tap. Even Stop only opens a fresh preview. */
internal class ProviderNotifications(private val context: Context) {
    private val manager by lazy { NotificationManagerCompat.from(context) }
    private val routes = ProviderRoutes()
    private val posted = mutableSetOf<String>()

    private fun open(id: String): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, QuickConnectActivity::class.java)
            .setAction(QuickConnectActivity.ACTION_OPEN)
            .addCategory(id)
            .putExtra(QuickConnectActivity.EXTRA_ROUTE, id),
        PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun post(alert: ProviderAlert) {
        val provider = alert.notice.row.id
        withdraw(provider)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.overrun_title)).build(),
            )
            val message = alert.notice.words(context)
            val targets = routes.keep(alert)
            val notice = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(message.title)
                .setContentText(message.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setContentIntent(open(targets.first()))
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setAutoCancel(true)
            if (alert.offerStop) {
                notice.addAction(0, context.getString(R.string.overrun_stop), open(targets.last()))
            }
            manager.notify(CHANNEL + provider, 0, notice.build())
            posted += provider
        }.onFailure { withdraw(provider) }
    }

    fun take(id: String): ProviderRoutes.Target? = routes.take(id)?.also { withdraw(it.alert.notice.row.id) }

    fun withdraw(provider: String) {
        routes.forget(provider)
        if (posted.remove(provider)) runCatching { manager.cancel(CHANNEL + provider, 0) }
    }

    fun clear() {
        // An old process may have exited without withdrawing its alerts.
        posted.addAll(directProviderIds())
        posted.toList().forEach(::withdraw)
        routes.clear()
    }

    private companion object {
        const val CHANNEL = "compute_overrun"
    }
}
