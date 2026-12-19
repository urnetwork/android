package com.bringyour.network.ui.account.plans

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.bot.limit.planLimitResetWords
import com.bringyour.network.ui.bot.models.modelsPlanName
import java.time.ZoneId
import java.util.Locale

/*
 * A6's words and offers (DESIGN-UI A6, DESIGN-COMPUTE §30.5, §30.6,
 * §30.10), as pure functions.
 */

/** The plan as A6 names it: ChatGPT or Grok, product names in every language. */
internal fun planName(provider: PlanProvider): String = modelsPlanName(provider.id)

/** The company whose page signs the person in and whose terms apply: OpenAI or xAI. */
internal fun planCompany(provider: PlanProvider): String = when (provider) {
    PlanProvider.CHATGPT -> "OpenAI"
    PlanProvider.GROK -> "xAI"
}

/**
 * What the person may do to plan, in the order its card shows them:
 * Connect with no login here (Sign in here while another device holds it);
 * Replace and Disconnect with one; only Disconnect, for a login the policy
 * turned off; nothing else.
 */
internal fun planActs(plan: Plan): List<PlanAct> = planButtons(plan).filter {
    plan.signInAvailable || it == PlanAct.DISCONNECT
}

internal fun planButtons(plan: Plan): List<PlanAct> = when (plan.status) {
    PlanStatus.NotConnected,
    PlanStatus.WaitingForCopy -> listOf(PlanAct.CONNECT)
    PlanStatus.Active,
    is PlanStatus.Limited,
    PlanStatus.Rejected -> listOf(PlanAct.REPLACE, PlanAct.DISCONNECT)
    PlanStatus.Off -> if (plan.account.isNotEmpty()) listOf(PlanAct.DISCONNECT) else listOf()
}

/** An act's button label. */
@StringRes
internal fun planActLabel(plan: Plan, act: PlanAct): Int = when (act) {
    PlanAct.CONNECT -> if (plan.status == PlanStatus.WaitingForCopy) R.string.plans_sign_in_here else R.string.plans_connect
    PlanAct.REPLACE -> R.string.plans_replace
    PlanAct.DISCONNECT -> R.string.plans_disconnect
}

/** A line of words with its arguments, for the screen to resolve. */
internal data class PlanWords(
    @StringRes val id: Int,
    val args: List<String> = listOf(),
)

/**
 * The line under a plan's name for its state: the limit and when it resets,
 * a login that stopped working, a plan the policy turned off, or a device
 * still waiting for its copy; none for a plan with no login or one in use.
 */
internal fun planStatusWords(plan: Plan, nowMillis: Long, zone: ZoneId, locale: Locale): PlanWords? =
    when (val status = plan.status) {
        PlanStatus.NotConnected,
        PlanStatus.Active -> null
        is PlanStatus.Limited -> planLimitResetWords(status.resetAtMillis, nowMillis, zone, locale)
            ?.let { PlanWords(R.string.plans_limit_resets, listOf(it)) }
            ?: PlanWords(R.string.plans_limit_reached)
        PlanStatus.Rejected -> PlanWords(R.string.plans_rejected)
        PlanStatus.Off -> PlanWords(R.string.plans_off)
        PlanStatus.WaitingForCopy -> PlanWords(R.string.plans_waiting_for_copy)
    }

/**
 * Whether the card shows the switches for other harnesses (§30.10): only for
 * a login this device holds, which a harness could use.
 */
internal fun planShowsGateway(plan: Plan): Boolean = when (plan.status) {
    PlanStatus.Active,
    is PlanStatus.Limited -> true
    else -> false
}

/** Whether the gateway's warning shows: a computer reported a harness turned on for the plan. */
internal fun planGatewayWarns(plan: Plan): Boolean = planShowsGateway(plan) && plan.gateway.any { it.on }

/** The confirmation's title and body for an act that asks first, with the names they hold. */
internal fun planConfirmWords(provider: PlanProvider, act: PlanAct): Pair<PlanWords, PlanWords>? = when (act) {
    PlanAct.REPLACE -> PlanWords(R.string.plans_replace_title, listOf(planName(provider))) to
        PlanWords(R.string.plans_replace_body, listOf(planCompany(provider)))
    PlanAct.DISCONNECT -> PlanWords(R.string.plans_disconnect_title, listOf(planName(provider))) to
        PlanWords(R.string.plans_disconnect_body, listOf(planCompany(provider)))
    PlanAct.CONNECT -> null
}
