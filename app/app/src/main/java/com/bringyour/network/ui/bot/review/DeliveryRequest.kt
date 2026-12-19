package com.bringyour.network.ui.bot.review

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.sdk.SidecarApprovalItem
import com.bringyour.sdk.SidecarApprovals
import java.util.concurrent.ExecutorService

/** Only this original native object carries the comparison with the signed request. */
internal class DeliveryRequest private constructor(
    val run: String,
    private val worker: ExecutorService,
    private val approvals: SidecarApprovals,
    private val item: SidecarApprovalItem,
    private val verified: () -> Boolean,
) {
    fun decide(decision: String, answer: (SidecarAnswer) -> Unit) {
        worker.executeOrDrop {
            val refused = SidecarAnswer.Refused("", "")
            runCatching {
                require(verified())
                approvals.decideDelivery(item, decision) { result, error ->
                    runCatching { answer(if (verified()) sidecarAnswerOf(result, error) else refused) }
                }
            }.onFailure { answer(refused) }
        }
    }

    companion object {
        fun read(
            item: SidecarApprovalItem,
            approvals: SidecarApprovals,
            worker: ExecutorService,
            verified: () -> Boolean,
        ): DeliveryRequest? {
            val run = deliveryTarget(
                kind = item.kind.orEmpty(),
                action = item.action.orEmpty(),
                run = item.reviewRunId?.idStr.orEmpty(),
                id = item.approvalId?.idStr.orEmpty(),
                requester = item.sidecarId?.idStr.orEmpty(),
                template = item.template,
                uses = item.uses,
                channel = item.channel.orEmpty(),
                refused = item.refused.orEmpty(),
                text = item.text.orEmpty(),
            ) ?: return null
            return if (verified()) DeliveryRequest(run, worker, approvals, item, verified) else null
        }
    }
}
