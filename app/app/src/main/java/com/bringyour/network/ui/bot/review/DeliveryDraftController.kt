package com.bringyour.network.ui.bot.review

import com.bringyour.network.ui.bot.BotRead

/** T51 stages only a proposal. Replay the exact quote before handing it back to the template. */
internal class DeliveryDraftController(
    private val selected: DeliveryChoice?,
    private val quote: (String, (BotRead<DeliveryQuote>) -> Unit) -> Unit,
) : DeliveryController {
    override fun current(target: DeliveryReviewTarget, answer: (BotRead<DeliveryChoice?>) -> Unit) {
        answer(BotRead.Ok(selected))
    }

    override fun preview(target: DeliveryReviewTarget, model: String, answer: (BotRead<DeliveryQuote>) -> Unit) {
        quote(model) { result ->
            val shown = (result as? BotRead.Ok)?.value
            if (shown != null && shown.template && shown.choice.key == model) {
                answer(BotRead.Ok(shown))
            } else {
                answer(BotRead.Failed(""))
            }
        }
    }

    override fun save(target: DeliveryReviewTarget, review: DeliveryQuote, answer: (BotRead<Unit>) -> Unit) {
        preview(target, review.choice.key) { result ->
            if (result is BotRead.Ok && result.value == review) {
                answer(BotRead.Ok(Unit))
            } else {
                answer(BotRead.Failed(""))
            }
        }
    }
}
