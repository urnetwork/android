package com.bringyour.network.ui.bot.leftopen

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.sidecar.MemberFollow
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.BOT_NOTICE_CHANNEL
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.createBotNoticeChannel
import com.bringyour.network.ui.bot.ofOwner
import com.bringyour.network.ui.bot.systemNoticeOwner
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.SidecarLeftOpenNoticeSnapshot
import com.bringyour.sdk.SidecarLeftOpenNoticeViewController
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope

private const val NOTIFICATION_ID = 7_505

/**
 * The week's notice of what is left open (T72), for a member who turned it on.
 * It is two counts and no title, for it can be read on a locked screen.
 */
@Immutable
internal data class LeftOpenNotice(val key: String, val newCount: Int, val waitingCount: Int)

@Immutable
internal data class LeftOpenNoticeUi(val notice: LeftOpenNotice? = null)

internal fun leftOpenNoticeOf(snapshot: SidecarLeftOpenNoticeSnapshot): LeftOpenNotice? =
    snapshot.notice?.let { LeftOpenNotice(it.key, it.newCount.toInt(), it.waitingCount.toInt()) }

internal fun leftOpenNoticeController(controller: SidecarLeftOpenNoticeViewController) =
    object : KitController<SidecarLeftOpenNoticeSnapshot, LeftOpenNoticeUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarLeftOpenNoticeSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarLeftOpenNoticeSnapshot) = snapshot.version
        override fun close() = controller.close()
        override fun read(snapshot: SidecarLeftOpenNoticeSnapshot, previous: LeftOpenNoticeUi?) = LeftOpenNoticeUi(leftOpenNoticeOf(snapshot))
    }

/** What is new since the last one, and what began to wait on the person for more than a week. */
internal fun leftOpenNoticeWords(resources: Resources, notice: LeftOpenNotice): String? {
    fun counted(id: Int, count: Int) = if (count == 0) null else resources.getQuantityString(id, count, count)
    return kitFacts(counted(R.plurals.bot_thr_weekly_new, notice.newCount), counted(R.plurals.bot_thr_weekly_waiting, notice.waitingCount))
}

/** Whether the system shows the notice on this device. Where it doesn't, the Bot has it as a row. */
internal fun showsLeftOpenNotice(context: Context): Boolean {
    val manager = NotificationManagerCompat.from(context)
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannelCompat(BOT_NOTICE_CHANNEL)?.importance != NotificationManagerCompat.IMPORTANCE_NONE
}

/** Gives [notice] to the system, in the place of the week before's; false where it isn't shown. A tap opens the list. */
@SuppressLint("MissingPermission")
internal fun postLeftOpenNotice(context: Context, notice: LeftOpenNotice, ownerId: String): Boolean = showsLeftOpenNotice(context) && runCatching {
    createBotNoticeChannel(context)
    val target = PendingIntent.getActivity(
        context,
        NOTIFICATION_ID,
        Intent(context, QuickConnectActivity::class.java)
            .setAction(QuickConnectActivity.ACTION_OPEN)
            .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_LEFT_OPEN),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    NotificationManagerCompat.from(context).notify(
        NOTIFICATION_ID,
        NotificationCompat.Builder(context, BOT_NOTICE_CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(context.getString(R.string.agent_prefs_digest))
            .setContentText(leftOpenNoticeWords(context.resources, notice))
            .setContentIntent(target)
            .setAutoCancel(true)
            .ofOwner(ownerId)
            .build(),
    )
}.isSuccess

/** The system's notification of it. The sdk gives the same notice until it was told. */
internal class LeftOpenNotifications(
    private val context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    worker: ExecutorService,
) {
    // on the worker
    private val owner = systemNoticeOwner(context, NOTIFICATION_ID)

    private val follow: MemberFollow<SidecarLeftOpenNoticeViewController> = MemberFollow(
        host,
        access,
        worker,
        open = { sidecar, api -> sidecar.openLeftOpenNoticeViewController(api) },
        listen = { controller, changed -> controller.addListener { changed() } },
        changed = ::tell,
        owner = owner,
    )

    fun start(scope: CoroutineScope) = follow.start(scope)

    private fun tell(controller: SidecarLeftOpenNoticeViewController) {
        val notice = runCatching { controller.snapshot?.let(::leftOpenNoticeOf) }.getOrNull() ?: return
        if (follow.isCurrent(controller) && postLeftOpenNotice(context, notice, owner.id)) controller.told(notice.key)
    }
}

/** The notice as the Bot's own row, null for none and where the system shows it. */
@Composable
internal fun leftOpenNoticeRow(onOpen: () -> Unit, pages: BotPageViewModel = botPageViewModel()): (@Composable () -> Unit)? {
    val context = LocalContext.current
    var bySystem by remember { mutableStateOf(true) }
    // read again on the way back from the system's settings
    LifecycleResumeEffect(context) {
        bySystem = showsLeftOpenNotice(context)
        onPauseOrDispose {}
    }
    if (bySystem) return null
    val page = pages.controller("left_open_notice", { sidecar, api -> sidecar.openLeftOpenNoticeViewController(api) }, ::leftOpenNoticeController)
    val notice = page.shown()?.notice ?: return null
    val told = { page.controller?.told(notice.key) ?: Unit }
    return {
        LeftOpenNoticeRow(
            notice,
            onOpen = {
                told()
                onOpen()
            },
            onGotIt = told,
        )
    }
}

@Composable
internal fun LeftOpenNoticeRow(notice: LeftOpenNotice, onOpen: () -> Unit, onGotIt: () -> Unit) {
    KitGroup {
        KitRow(
            stringResource(R.string.agent_prefs_digest),
            supporting = leftOpenNoticeWords(LocalResources.current, notice),
            end = KitEnd.Act(KitAction(stringResource(R.string.got_it), onClick = onGotIt)),
            onClick = onOpen,
        )
    }
}
