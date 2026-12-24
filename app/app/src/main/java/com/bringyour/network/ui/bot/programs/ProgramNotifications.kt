package com.bringyour.network.ui.bot.programs

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.sidecar.MemberFollow
import com.bringyour.network.sidecar.NoticeOwner
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarProgramNotice
import com.bringyour.sdk.SidecarProgramNoticesViewController
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope

/**
 * The system's notification of each program that finished, for a member who
 * asked to be told (T14's "Tell me when it finishes"), and of a schedule that
 * failed or paused on this device, for each member. The sdk's controller
 * gives each finish until it was told. A locked screen shows no name.
 */
internal class ProgramNotifications(
    private val context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    worker: ExecutorService,
) {
    private val manager by lazy { NotificationManagerCompat.from(context) }

    // on the worker. They name the member's programs.
    private val owner = NoticeOwner { keep ->
        runCatching {
            manager.activeNotifications
                .filter { it.id == ID && !keep(it.notification.extras.getString(OWNER).orEmpty()) }
                .forEach { manager.cancel(it.tag, ID) }
        }
    }

    private val follow: MemberFollow<SidecarProgramNoticesViewController> = MemberFollow(
        host,
        access,
        worker,
        open = { sidecar, api -> sidecar.openProgramNoticesViewController(api) },
        listen = { controller, changed -> controller.addListener { changed() } },
        changed = ::tell,
        owner = owner,
    )

    fun start(scope: CoroutineScope) = follow.start(scope)

    private fun tell(controller: SidecarProgramNoticesViewController) {
        val notices = runCatching { controller.snapshot.notices }.getOrNull() ?: return
        for (i in 0 until notices.len()) {
            if (!follow.isCurrent(controller)) return
            val notice = notices.get(i)
            // with notifications off for the app there is nothing to wait for
            if (!manager.areNotificationsEnabled() || show(notice)) controller.told(notice.key)
        }
    }

    @SuppressLint("MissingPermission")
    private fun show(notice: SidecarProgramNotice): Boolean = runCatching {
        val programs = context.getString(R.string.bot_programs_title)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName(programs).build(),
        )
        val target = PendingIntent.getActivity(
            context,
            0,
            Intent(context, QuickConnectActivity::class.java)
                .setAction(QuickConnectActivity.ACTION_OPEN)
                // one intent for each notice
                .addCategory(notice.key)
                .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_PROGRAM + notice.programId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val word = context.getString(programNoticeWord(notice.reason))
        fun of(title: String) = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(title)
            .setContentText(word)
            .setContentIntent(target)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        manager.notify(
            notice.key,
            ID,
            of(untrusted(notice.name).ifEmpty { programs })
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(of(programs).build())
                .addExtras(Bundle().apply { putString(OWNER, owner.id) })
                .build(),
        )
    }.isSuccess

    private companion object {
        const val CHANNEL = "program_finishes"
        const val ID = 7_503
        const val OWNER = "com.bringyour.network.notice_owner"
    }
}

/** What came of a run, as its status says it, or of a schedule. */
internal fun programNoticeWord(reasonId: String): Int = when (reasonId) {
    Sdk.SidecarProgramNoticeDone -> R.string.program_status_completed
    Sdk.SidecarProgramNoticeStopped -> R.string.program_status_stopped
    Sdk.SidecarProgramNoticeScheduleFailed -> R.string.programs_schedule_notice_failed
    Sdk.SidecarProgramNoticeSchedulePaused -> R.string.programs_schedule_notice_paused
    else -> R.string.program_status_failed
}
