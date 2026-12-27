package com.bringyour.network.sidecar

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/** What the phone lets the app notify of. */
internal data class SidecarNoticesAllowed(val approvals: Boolean, val mail: Boolean, val finishes: Boolean, val security: Boolean) {
    val any: Boolean get() = approvals || mail || finishes || security
}

/**
 * What waits for the person, as the sdk's wake answers it
 * (SidecarWakeNotice). Nothing in it is for them to read: [key] names the
 * notice to the phone, and [link] is where a tap leads, in the sdk's own
 * words (SidecarShellViewController.Land). A [count] above 1 is one notice
 * for many.
 */
internal data class SidecarNotice(
    val key: String,
    val kindId: String,
    val link: String,
    val count: Int = 1,
    // shown without a sound, and without lighting the screen
    val quiet: Boolean = false,
    // how what has finished ended, an Sdk.SidecarWakeReason*
    val reasonId: String = "",
)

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
 * What waits for the person while the app is closed, in four channels, so
 * that the system lets them turn each off by itself. What they turned off
 * doesn't wake the phone either ([SdkSidecarHost] tells the sdk).
 *
 * A notice reads the same on a locked phone and an open one, since it says
 * only that something waits: no name, sender, subject or address. A tap opens
 * the app at what it is about, or at the list of many, and decides nothing.
 */
internal class SidecarNotices(private val context: Context) : SidecarNoticeShade {
    private val manager = NotificationManagerCompat.from(context)

    private class Channel(val id: String, @StringRes val name: Int, val importance: Int = NotificationManagerCompat.IMPORTANCE_DEFAULT)

    private val approvals = Channel("sidecar_approvals", R.string.settings_group_approvals)
    private val mail = Channel("sidecar_mail", R.string.sidecar_notice_mail_channel)
    private val finishes = Channel("sidecar_finishes", R.string.sidecar_notice_finish_channel)
    private val security = Channel("sidecar_security", R.string.sidecar_notice_security_channel, NotificationManagerCompat.IMPORTANCE_HIGH)

    /** The words of one notice and of one for many, by what it is about. */
    private class Kind(
        val channel: Channel,
        // null for an end that this build has no words for
        @StringRes val text: Int?,
        // null for one that never stands for many
        @PluralsRes val manyText: Int?,
        val category: String = NotificationCompat.CATEGORY_STATUS,
    )

    /** What [notice] says, null for a kind that this build has no words for. */
    private fun kindOf(notice: SidecarNotice): Kind? = when (notice.kindId) {
        Sdk.SidecarWakeNoticeApproval ->
            Kind(approvals, R.string.sidecar_notice_approval, R.plurals.sidecar_notice_approval_many, NotificationCompat.CATEGORY_REMINDER)
        // it waits among the approvals
        Sdk.SidecarWakeNoticeHeld ->
            Kind(approvals, R.string.sidecar_notice_held, R.plurals.sidecar_notice_held_many, NotificationCompat.CATEGORY_REMINDER)
        // asked and answered as approvals are, so it goes by their channel
        Sdk.SidecarWakeNoticeAnswer -> Kind(approvals, R.string.sidecar_notice_answer, R.plurals.sidecar_notice_approval_many)
        Sdk.SidecarWakeNoticeSecurity -> Kind(security, R.string.sidecar_notice_security, R.plurals.sidecar_notice_security_many)
        // it opens the page Name, which says what the news is
        Sdk.SidecarWakeNoticeNetworkName -> Kind(security, R.string.name_notify, manyText = null)
        Sdk.SidecarWakeNoticeFinish -> Kind(finishes, finishText(notice.reasonId), R.plurals.sidecar_notice_finish_many)
        Sdk.SidecarWakeNoticeMail -> Kind(mail, R.string.sidecar_notice_mail, R.plurals.sidecar_notice_mail_many, NotificationCompat.CATEGORY_EMAIL)
        else -> null
    }

    @StringRes
    private fun finishText(reasonId: String): Int? = when (reasonId) {
        Sdk.SidecarWakeReasonGoalDone -> R.string.sidecar_notice_finish_done
        Sdk.SidecarWakeReasonStopped -> R.string.sidecar_notice_finish_stopped
        Sdk.SidecarWakeReasonFailed -> R.string.sidecar_notice_finish_failed
        Sdk.SidecarWakeReasonScheduleFailed -> R.string.programs_schedule_notice_failed
        Sdk.SidecarWakeReasonSchedulePaused -> R.string.programs_schedule_notice_paused
        Sdk.SidecarWakeReasonAnswered -> R.string.sidecar_notice_finish_answered
        else -> null
    }

    /** Makes the channels, so that each can be turned off before its first notice, or names them again in the app's language. */
    fun createChannels() {
        runCatching {
            manager.createNotificationChannelsCompat(
                listOf(approvals, security, finishes, mail).map { channel ->
                    NotificationChannelCompat.Builder(channel.id, channel.importance)
                        .setName(context.getString(channel.name))
                        .build()
                },
            )
        }
    }

    override fun allowed() = SidecarNoticesAllowed(
        approvals = allowed(approvals), mail = allowed(mail), finishes = allowed(finishes), security = allowed(security),
    )

    private fun allowed(channel: Channel): Boolean {
        // no channel yet: nothing turned it off
        val importance = manager.getNotificationChannelCompat(channel.id)?.importance
        return manager.areNotificationsEnabled() && importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    override fun show(notice: SidecarNotice, ownerId: String): Boolean {
        val kind = kindOf(notice) ?: return false
        val words = when {
            1 < notice.count && kind.manyText != null -> context.resources.getQuantityString(kind.manyText, notice.count, notice.count)
            else -> context.getString(kind.text ?: return false)
        }
        createChannels()
        if (!allowed(kind.channel)) return false
        return runCatching {
            val target = PendingIntent.getActivity(
                context,
                0,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    // one intent for each notice
                    .addCategory(notice.key)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, notice.link),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                notice.key,
                ID,
                NotificationCompat.Builder(context, kind.channel.id)
                    .setSmallIcon(R.drawable.ic_status)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(words)
                    .setCategory(kind.category)
                    .setContentIntent(target)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setSilent(notice.quiet)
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
