package com.bringyour.network.ui.bot.providers

import android.content.Context
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.sdk.Sdk
import java.util.Locale

/** The words for a provider's state. */
internal fun providerStateWords(state: String): Int = when (state) {
    Sdk.SidecarModelProviderPaused -> R.string.overrun_paused
    Sdk.SidecarModelProviderKept -> R.string.overrun_kept
    Sdk.SidecarModelProviderStopped -> R.string.bot_run_stopped
    else -> R.string.overrun_active
}

internal fun providerAnswerWords(answer: String): Int = when (answer) {
    Sdk.SidecarModelProviderStop -> R.string.overrun_stop
    Sdk.SidecarModelProviderResume -> R.string.overrun_resume
    else -> R.string.overrun_keep
}

/** The question before a stop or a resume. Keep using has none. */
internal fun providerAskWords(answer: String): Int =
    if (answer == Sdk.SidecarModelProviderStop) R.string.overrun_stop_ask else R.string.overrun_resume_ask

/** Why an answer wasn't taken. */
internal fun providerErrorWords(errorId: String): Int = when (errorId) {
    Sdk.SidecarModelProviderErrorAnswered -> R.string.overrun_answered
    Sdk.SidecarComputeErrorOffline -> R.string.compute_pay_offline
    else -> R.string.overrun_changed
}

/** What a budget is of and for how long: "Agent" and "Daily budget", or the amount set aside for one call. */
internal fun overrunBudgetWords(budget: String): Pair<Int, Int?> {
    if (budget.isEmpty()) return R.string.overrun_reservation to null
    val period = if (budget.endsWith("_day")) R.string.overrun_daily else R.string.overrun_monthly
    return when (budget.substringBefore('_')) {
        "agent" -> R.string.overrun_agent
        "device" -> R.string.device
        "tagged" -> R.string.overrun_tagged
        "ceiling" -> R.string.overrun_ceiling
        else -> R.string.overrun_policy
    } to period
}

/** The agent whose own budget it was, null for any other budget. */
internal fun overrunBudgetName(call: OverrunUi): String? =
    call.agentName.takeIf { it.isNotEmpty() && call.budget.startsWith("agent") }

internal fun providerNoticeTitle(notice: ProviderNoticeUi): Int = when {
    notice.again -> R.string.overrun_again
    notice.paused -> R.string.overrun_pause_title
    notice.canAnswer -> R.string.overrun_title_admin
    else -> R.string.overrun_title_member
}

/** The call's price and what its budget had left, then what is asked of the person or of the admins. */
internal fun providerNoticeBody(notice: ProviderNoticeUi, context: Context, locale: Locale): String {
    val call = notice.overrun
    val detail = context.getString(
        R.string.overrun_notice,
        kitMoney(call.nanoUsd, KitMoney.Exact, locale),
        overrunBudgetName(call) ?: context.getString(overrunBudgetWords(call.budget).first),
        kitMoney(call.leftNanoUsd, KitMoney.Exact, locale),
    )
    val ask = when {
        !notice.canAnswer -> context.getString(R.string.overrun_asked, notice.name)
        notice.canStop -> context.getString(R.string.overrun_stop_ask, notice.name)
        // it was answered already, and there is nothing to stop from here
        notice.again -> return detail
        else -> context.getString(R.string.overrun_question, notice.name)
    }
    return "$detail $ask"
}
