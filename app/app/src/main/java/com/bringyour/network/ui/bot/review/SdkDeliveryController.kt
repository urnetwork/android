package com.bringyour.network.ui.bot.review

import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.sdk.SidecarHarness
import java.util.concurrent.ExecutorService

/** Share T1's verified Harness. Opening the settings sheet never opens a second foreground Harness. */
internal class SdkDeliveryController(
    private val worker: ExecutorService,
    private val currentHarness: () -> SidecarHarness?,
) : DeliveryController {
    override fun current(target: DeliveryReviewTarget, answer: (BotRead<DeliveryChoice?>) -> Unit) =
        read(answer) { harness -> DeliveryJson.choice(harness.reviewers().orEmpty(), target) }

    override fun preview(target: DeliveryReviewTarget, model: String, answer: (BotRead<DeliveryQuote>) -> Unit) =
        read(answer) { harness -> quote(harness, target, model) }

    override fun save(target: DeliveryReviewTarget, review: DeliveryQuote, answer: (BotRead<Unit>) -> Unit) =
        read(answer) { harness ->
            val key = review.choice.key
            require(quote(harness, target, key) == review)
            require(currentHarness() === harness)
            harness.setReviewer(target.agent, target.program, key, review.quote, true)
        }

    private fun quote(harness: SidecarHarness, target: DeliveryReviewTarget, key: String): DeliveryQuote =
        DeliveryJson.preview(harness.reviewerPreview(target.agent, target.program, key).orEmpty(), key)

    private fun <T> read(answer: (BotRead<T>) -> Unit, operation: (SidecarHarness) -> T) {
        worker.executeOrDrop {
            val value = runCatching {
                val harness = requireNotNull(currentHarness())
                val result = operation(harness)
                require(currentHarness() === harness)
                BotRead.Ok(result)
            }.getOrElse { BotRead.Failed("") }
            answer(value)
        }
    }
}
