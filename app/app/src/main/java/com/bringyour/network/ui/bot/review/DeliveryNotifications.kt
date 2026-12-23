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
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarDeliveriesViewController
import com.bringyour.sdk.Sub
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The system's notification of deliveries that wait for the member (T71). The
 * sdk's controller says when one is due; it is private, and says nothing of
 * the delivery. A tap opens Needs you, where the deliveries are read anew.
 *
 * Only the app's own open Sidecar is followed: none is opened for this.
 */
internal class DeliveryNotifications(
    private val context: Context,
    private val host: SdkSidecarHost,
    // the sdk is read here, and [post] draws on the main thread
    private val worker: ExecutorService,
    private val post: (() -> Unit) -> Unit,
) {
    /** The controller of one enrollment on one Sidecar. */
    private class Followed(
        val sidecar: Sidecar,
        val enrollment: SidecarMemberEnrollment,
        val controller: SidecarDeliveriesViewController,
    ) {
        var sub: Sub? = null

        fun isOf(sidecar: Sidecar, enrollment: SidecarMemberEnrollment) = this.sidecar === sidecar && this.enrollment.observationCurrent &&
            this.enrollment.generation == enrollment.generation && this.enrollment.expectedMemberId == enrollment.expectedMemberId

        fun close() {
            runCatching { sub?.close() }
            runCatching { controller.close() }
        }
    }

    // set on the worker
    @Volatile
    private var followed: Followed? = null

    fun start(scope: CoroutineScope) {
        clear()
        scope.launch {
            combine(host.state, host.sidecar, host.memberEnrollmentChanges, host.teamSignInChanges) { state, sidecar, _, _ ->
                sidecar?.takeIf { sidecarSurfaceRuns(state) }
            }.collect { sidecar -> worker.executeOrDrop { follow(sidecar) } }
        }
    }

    private fun follow(sidecar: Sidecar?) {
        val enrollment = sidecar?.let { runCatching { host.memberEnrollment(it) }.getOrNull() }
        val api = sidecar?.let(host::teamSignIn)?.api()
        val held = followed
        if (sidecar != null && enrollment != null && api != null && held?.isOf(sidecar, enrollment) == true) return
        followed = null
        if (held != null) {
            held.close()
            post(::clear)
        }
        if (sidecar == null || enrollment == null || api == null) return
        runCatching {
            val next = Followed(sidecar, enrollment, sidecar.openDeliveriesViewController(api))
            followed = next
            next.sub = next.controller.addListener { worker.executeOrDrop { tell(next) } }
            next.controller.start()
        }.onFailure {
            followed?.close()
            followed = null
        }
    }

    private fun tell(of: Followed) {
        if (followed !== of) return
        val snapshot = runCatching { of.controller.snapshot }.getOrNull() ?: return
        val timeoutMillis = if (snapshot.hasNotice) snapshot.noticeUntilMillis - System.currentTimeMillis() else 0
        post {
            // one of an enrollment that ended is not shown, though its controller is still open
            if (followed === of) if (0 < timeoutMillis && of.enrollment.observationCurrent) show(timeoutMillis) else clear()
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
