package com.bringyour.network.ui.bot.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.sdk.SidecarHarness
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.launch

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

/** The enclosing preview replaces draftKey on any change to the member, template or definition. */
@Composable
internal fun DeliveryReviewDraftRow(
    draftKey: String,
    current: DeliveryChoice?,
    available: List<String>,
    worker: ExecutorService,
    currentHarness: () -> SidecarHarness?,
    onConfirmed: (DeliveryQuote) -> Unit,
) {
    val harness = currentHarness()
    val scope = rememberCoroutineScope()
    val read = rememberUpdatedState(currentHarness)
    val publish = rememberUpdatedState(onConfirmed)
    val model = remember(draftKey, current, worker, harness, available.toList()) {
        DeliveryReviewModel(
            target = DeliveryReviewTarget(),
            onConfirmed = { reply ->
                if (harness != null && harness === read.value()) publish.value(reply)
            },
        ) { block -> scope.launch { block() } }
    }
    LifecycleResumeEffect(model) {
        if (harness != null && draftKey.isNotBlank()) {
            model.bind(
                DeliveryDraftController(current) { key, answer ->
                    worker.executeOrDrop {
                        val result = runCatching {
                            require(harness === read.value())
                            val raw = harness.reviewerTemplatePreview(key).orEmpty()
                            val view = DeliveryJson.preview(raw, key, template = true)
                            require(harness === read.value())
                            BotRead.Ok(view)
                        }.getOrElse { BotRead.Failed("") }
                        answer(result)
                    }
                },
            )
        }
        model.visible(true)
        onPauseOrDispose {
            model.visible(false)
            model.bind(null)
        }
    }
    DeliveryReviewRow(model, available)
}
