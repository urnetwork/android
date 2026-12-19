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
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarApprovalListener
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Only the live app enrollment can read the personal approval list.
 * Never start a session or reuse a search, fill or cold wake window.
 * The tap returns to the authenticated list for a fresh read. */
internal class DeliveryNotifications(
    private val context: Context,
    private val host: SdkSidecarHost,
    private val worker: ExecutorService,
    private val post: (() -> Unit) -> Unit,
) {
    private val alerts = DeliveryAlerts(::show, ::clear)
    private var unsubscribe: (() -> Unit)? = null

    @Volatile
    private var session: Any? = null

    fun start(scope: CoroutineScope) {
        clear()
        scope.launch {
            combine(host.state, host.sidecar, host.memberEnrollmentChanges) { state, sidecar, _ ->
                sidecar?.takeIf { sidecarSurfaceRuns(state) }
            }.collect(::bind)
        }
    }

    private fun bind(sidecar: Sidecar?) {
        val token = if (sidecar != null) Any() else null
        session = token
        alerts.bind(token)
        worker.executeOrDrop {
            runCatching { unsubscribe?.invoke() }
            unsubscribe = null
            if (token == null || sidecar == null || session !== token) return@executeOrDrop
            runCatching { listen(sidecar, token) }
        }
    }

    private fun listen(sidecar: Sidecar, token: Any) {
        val enrollment = host.memberEnrollment(sidecar) ?: return
        fun current() = session === token && host.sidecar.value === sidecar &&
            sidecarSurfaceRuns(host.state.value) && enrollment.observationCurrent
        fun verified() = current() && enrollment.verifiedForRead() && current()
        if (!verified()) return
        val approvals = sidecar.approvals
        val subscription = approvals.addPendingListener(
            SidecarApprovalListener { items ->
                worker.executeOrDrop {
                    val rows = runCatching {
                        require(verified() && items != null)
                        val notices = (0L until items.len()).mapNotNull { index ->
                            val item = items.get(index) ?: return@mapNotNull null
                            if (item.action != DELIVERY_REVIEW) return@mapNotNull null
                            DeliveryRequest.read(item, approvals, worker, ::verified) ?: return@mapNotNull null
                            val choices = item.decisions ?: return@mapNotNull null
                            if (!choices.contains("approve") && !choices.contains("deny")) return@mapNotNull null
                            val id = item.approvalId?.idStr ?: return@mapNotNull null
                            DeliveryNotice(id, item.raisedMillis)
                        }
                        require(verified())
                        notices
                    }.getOrNull()
                    post {
                        val valid = rows != null && runCatching { current() }.getOrDefault(false)
                        alerts.update(token, valid, rows.orEmpty(), System.currentTimeMillis())
                    }
                }
            },
        )
        unsubscribe = { subscription.close() }
        if (!verified()) {
            unsubscribe = null
            subscription.close()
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
