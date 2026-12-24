package com.bringyour.network.ui.bot.review

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.sidecar.MemberFollow
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.SidecarDeliveriesViewController
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope

/**
 * The system's notification of deliveries that wait for the member (T71). The
 * sdk's controller says when one is due; it is private, and says nothing of
 * the delivery. A tap opens Needs you, where the deliveries are read anew.
 *
 * Only the app's own open Sidecar is followed: none is opened for this.
 */
internal class DeliveryNotifications(
    private val context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    // the sdk is read here, and [post] draws on the main thread
    worker: ExecutorService,
    private val post: (() -> Unit) -> Unit,
) {
    private val follow: MemberFollow<SidecarDeliveriesViewController> = MemberFollow(
        host,
        access,
        worker,
        open = { sidecar, api -> sidecar.openDeliveriesViewController(api) },
        listen = { controller, changed -> controller.addListener { changed() } },
        changed = ::tell,
        ended = { post(::clear) },
    )

    fun start(scope: CoroutineScope) {
        clear()
        follow.start(scope)
    }

    private fun tell(controller: SidecarDeliveriesViewController) {
        val snapshot = runCatching { controller.snapshot }.getOrNull() ?: return
        val timeoutMillis = if (snapshot.hasNotice) snapshot.noticeUntilMillis - System.currentTimeMillis() else 0
        post {
            // one of an enrollment that ended is not shown, though its controller is still open
            if (0 < timeoutMillis && follow.isCurrent(controller)) show(timeoutMillis) else clear()
        }
    }

    private fun clear() {
        runCatching { NotificationManagerCompat.from(context).cancel(ID) }
    }

    @SuppressLint("MissingPermission")
    private fun show(timeoutMillis: Long) {
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.delivery_review_title))
                    .build(),
            )
            val target = PendingIntent.getActivity(
                context,
                ID,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_NEEDS_YOU),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                ID,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_status)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.delivery_review_failed))
                    .setContentIntent(target)
                    .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setTimeoutAfter(timeoutMillis)
                    .build(),
            )
        }
    }

    private companion object {
        const val CHANNEL = "private_delivery_review"
        const val ID = 7_502
    }
}
