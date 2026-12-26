package com.bringyour.network.ui.bot

import android.content.Context
import android.os.Bundle
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bringyour.network.R
import com.bringyour.network.sidecar.NoticeOwner

/** The channel of what the person asked the Bot to tell them: a program that finished, and the week's open work. */
internal const val BOT_NOTICE_CHANNEL = "program_finishes"

// whose a notice of the system is (NoticeOwner)
private const val OWNER = "com.bringyour.network.notice_owner"

internal fun createBotNoticeChannel(context: Context) = NotificationManagerCompat.from(context).createNotificationChannel(
    NotificationChannelCompat.Builder(BOT_NOTICE_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
        .setName(context.getString(R.string.bot_programs_title))
        .build(),
)

/** Whose the system's notices of number [id] are. */
internal fun systemNoticeOwner(context: Context, id: Int) = NoticeOwner { keep ->
    runCatching {
        val manager = NotificationManagerCompat.from(context)
        manager.activeNotifications
            .filter { it.id == id && !keep(it.notification.extras.getString(OWNER).orEmpty()) }
            .forEach { manager.cancel(it.tag, id) }
    }
}

internal fun NotificationCompat.Builder.ofOwner(ownerId: String) = addExtras(Bundle().apply { putString(OWNER, ownerId) })
