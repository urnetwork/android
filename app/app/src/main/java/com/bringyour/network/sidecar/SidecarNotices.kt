package com.bringyour.network.sidecar

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/** What the person lets the app notify of. */
internal data class SidecarNoticesAllowed(val approvals: Boolean, val mail: Boolean)

/**
 * One thing that waits for the person, as the sdk's wake answers it
 * (SidecarWakeNotice). Nothing in it is for them to read: [key] names the
 * notice to the phone, and [targetId] is what a tap opens.
 */
internal data class SidecarNotice(val key: String, val kindId: String, val targetId: String)

/** The system's notices of what waits, which the JVM tests stand in for. One thread, never the main one. */
internal interface SidecarNoticeShade {
    /** What it may show now. */
    fun allowed(): SidecarNoticesAllowed

    /** Shows [notice] as [ownerId]'s, and says whether it stands. */
    fun show(notice: SidecarNotice, ownerId: String): Boolean

    fun takeAway(keys: List<String>)

    /** Takes all of them away but those of the owners to [keep]. */
    fun withdraw(keep: (ownerId: String) -> Boolean)
}

/**
 * What waits for the person while the app is closed, in two channels, so that
 * the system lets them turn off approvals and mail one by one. What they
 * turned off doesn't wake the phone either ([SdkSidecarHost] tells the sdk).
 *
 * A notice reads the same on a locked phone and an open one, since it says
 * only that something waits: no name, sender, subject or address. A tap opens
 * the app at the approval or the mail, and decides nothing.
 */
internal class SidecarNotices(private val context: Context) : SidecarNoticeShade {
    private val manager = NotificationManagerCompat.from(context)

    private class Kind(val channelId: String, @StringRes val channelName: Int, @StringRes val text: Int, val route: String, val category: String)

    private val approval = Kind(
        "sidecar_approvals", R.string.settings_group_approvals, R.string.sidecar_notice_approval,
        QuickConnectActivity.ROUTE_APPROVAL, NotificationCompat.CATEGORY_REMINDER,
    )
    // asked and answered as approvals are, so it goes by their channel
    private val answer = Kind(
        approval.channelId, approval.channelName, R.string.sidecar_notice_answer,
        QuickConnectActivity.ROUTE_ANSWER, NotificationCompat.CATEGORY_STATUS,
    )
    private val mail = Kind(
        "sidecar_mail", R.string.sidecar_notice_mail_channel, R.string.sidecar_notice_mail,
        QuickConnectActivity.ROUTE_MAIL, NotificationCompat.CATEGORY_EMAIL,
    )

    /** Makes both channels, so that each can be turned off before its first notice, or names them again in the app's language. */
    fun createChannels() {
        runCatching {
            manager.createNotificationChannelsCompat(
                listOf(approval, mail).map { kind ->
                    NotificationChannelCompat.Builder(kind.channelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                        .setName(context.getString(kind.channelName))
                        .build()
                },
            )
        }
    }

    override fun allowed() = SidecarNoticesAllowed(approvals = allowed(approval), mail = allowed(mail))

    private fun allowed(kind: Kind): Boolean {
        // no channel yet: nothing turned it off
        val importance = manager.getNotificationChannelCompat(kind.channelId)?.importance
        return manager.areNotificationsEnabled() && importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    override fun show(notice: SidecarNotice, ownerId: String): Boolean {
        val kind = when (notice.kindId) {
            Sdk.SidecarWakeNoticeApproval -> approval
            Sdk.SidecarWakeNoticeAnswer -> answer
            Sdk.SidecarWakeNoticeMail -> mail
            else -> return false
        }
        createChannels()
        if (!allowed(kind)) return false
        return runCatching {
            val target = PendingIntent.getActivity(
                context,
                0,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    // one intent for each notice
                    .addCategory(notice.key)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, kind.route + notice.targetId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                notice.key,
                ID,
                NotificationCompat.Builder(context, kind.channelId)
                    .setSmallIcon(R.drawable.ic_status)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(kind.text))
                    .setCategory(kind.category)
                    .setContentIntent(target)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .addExtras(Bundle().apply { putString(OWNER, ownerId) })
                    .build(),
            )
        }.isSuccess
    }

    override fun takeAway(keys: List<String>) {
        runCatching { keys.forEach { manager.cancel(it, ID) } }
    }

    override fun withdraw(keep: (ownerId: String) -> Boolean) {
        runCatching {
            manager.activeNotifications
                .filter { it.id == ID && !keep(it.notification.extras.getString(OWNER).orEmpty()) }
                .forEach { manager.cancel(it.tag, ID) }
        }
    }

    private companion object {
        const val ID = 7_505
        const val OWNER = "com.bringyour.network.notice_owner"
    }
}
