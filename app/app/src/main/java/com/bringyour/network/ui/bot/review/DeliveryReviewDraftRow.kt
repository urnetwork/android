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
