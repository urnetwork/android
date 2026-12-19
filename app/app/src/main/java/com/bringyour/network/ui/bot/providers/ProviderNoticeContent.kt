package com.bringyour.network.ui.bot.providers

import android.content.Context
import com.bringyour.network.R
import java.util.Locale

internal data class ProviderNoticeContent(val title: String, val body: String)

/** Render only on the receiving device, from its current revision and role-filtered charge. */
internal fun ProviderNotice.words(context: Context): ProviderNoticeContent {
    val locale = context.resources.configuration.locales.get(0) ?: Locale.getDefault()
    val member = access == ProviderAccess.MEMBER
    val title = when {
        again -> R.string.overrun_again
        row.state == ProviderState.PAUSED -> R.string.overrun_pause_title
        member -> R.string.overrun_title_member
        else -> R.string.overrun_title_admin
    }
    val target = if (access == ProviderAccess.PERSONAL) context.getString(R.string.overrun_yours)
        else charge.agent ?: context.getString(R.string.overrun_reservation)
    val detail = context.getString(
        R.string.overrun_notice,
        providerMoney(charge.chargedNanoUsd, locale),
        target,
        providerMoney(charge.reservedNanoUsd, locale),
    )
    val choice = when {
        again && ProviderChoice.STOP in row.choices(access) -> context.getString(R.string.overrun_stop)
        again -> context.getString(R.string.overrun_title)
        member -> context.getString(R.string.overrun_asked, row.name)
        else -> context.getString(R.string.overrun_question, row.name)
    }
    return ProviderNoticeContent(context.getString(title, row.name), "$detail $choice")
}
