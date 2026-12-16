package com.bringyour.network.ui.bot.limit

import com.bringyour.network.ui.bot.BotRead

/*
 * T23's seam (DESIGN-UI T23, DESIGN-COMPUTE §30.9, CO-54): the limits of the
 * person's ChatGPT or Grok plan that stopped a run and wait for their choice,
 * in the app's own types, so the state machine and its tests load nothing of
 * the sdk. The sdk answers none yet (AN-133): Plans() and its limit event are
 * PLAN-M12-16's.
 */

/** A paid model the person may carry on with, at its price per million tokens in nano-USD. */
internal data class PlanLimitPaid(
    val model: String,
    val inputNanoUsdPerMillion: Long,
    val outputNanoUsdPerMillion: Long,
)

/** A plan's limit that stopped a run (§30.9), waiting for the person's choice. */
internal data class PlanLimit(
    // the limit's id, which a choice answers
    val id: String,
    // chatgpt or grok
    val provider: String,
    // when the company said the limit resets, in Unix milliseconds; 0 where it gave no time
    val resetAtMillis: Long,
    // a local model this device can carry on with, "" for none
    val localModel: String,
    // a paid model the run can carry on with, null for none; never offered without its price
    val paid: PlanLimitPaid?,
)

/** The person's choice for one limit: the run's alone (§30.9). */
internal sealed interface PlanLimitChoice {
    data object Wait : PlanLimitChoice

    data class Local(val model: String) : PlanLimitChoice

    data class Paid(val model: String) : PlanLimitChoice
}

/** The limits waiting, or none yet. */
internal sealed interface PlanLimitsList {
    // the sdk reports no plan's limit on this app yet (AN-133)
    data object Coming : PlanLimitsList

    // those waiting, those that arrived while the app was away included, and whether wait is the standing answer
    data class Ready(val limits: List<PlanLimit>, val alwaysWait: Boolean) : PlanLimitsList
}

/** Told when a limit arrives, is answered elsewhere, or the standing answer changes. */
internal interface PlanLimitsListener {
    fun onPlanLimitsChanged()
}

/** Plans()' limits for T23. Each call answers once, on a worker thread. */
internal interface PlanLimitController {
    fun limits(answer: (BotRead<PlanLimitsList>) -> Unit)

    /** The person's own choice for the limit's run. */
    fun choose(id: String, choice: PlanLimitChoice, answer: (BotRead<Unit>) -> Unit)

    /** Keeps wait as the person's standing answer, or drops it; a paid model is never one (§30.9). */
    fun setAlwaysWait(on: Boolean, answer: (BotRead<Unit>) -> Unit)

    fun close()
}

/**
 * T23 while the sdk reports no plan's limit (AN-133): the list is Coming, so
 * the run draws no card, and every act is refused here without reaching the
 * sdk.
 */
internal class ComingPlanLimitController : PlanLimitController {
    override fun limits(answer: (BotRead<PlanLimitsList>) -> Unit) = answer(BotRead.Ok(PlanLimitsList.Coming))

    override fun choose(id: String, choice: PlanLimitChoice, answer: (BotRead<Unit>) -> Unit) = answer(BotRead.Failed(""))

    override fun setAlwaysWait(on: Boolean, answer: (BotRead<Unit>) -> Unit) = answer(BotRead.Failed(""))

    override fun close() = Unit
}
