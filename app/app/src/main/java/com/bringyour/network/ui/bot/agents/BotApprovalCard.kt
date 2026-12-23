package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.kitFacts

/**
 * What an agent asks the person to approve, with the decisions this device
 * may make: beside a run (T1) and at the head of the agents' feed (T5). The
 * action is shown whole, as the decision signs it, and never cut, with where
 * its content came from beside the decision.
 */
@Composable
internal fun BotApprovalCard(
    approval: BotApproval,
    onDecide: (approve: Boolean) -> Unit,
    // a result that did not pass its review is read in its run
    onOpenRun: ((runId: String) -> Unit)? = null,
) {
    val isReview = approval.reviewRunId.isNotEmpty()
    val enabled = !approval.deciding
    val actions = buildList {
        if (approval.canApprove) {
            val label = if (isReview) R.string.delivery_review_send_anyway else R.string.bot_run_approve
            add(KitAction(stringResource(label), enabled = enabled) { onDecide(true) })
        }
        if (approval.canDeny) {
            val label = if (isReview) R.string.delivery_review_dont_send else R.string.bot_run_deny
            add(KitAction(stringResource(label), enabled = enabled) { onDecide(false) })
        }
        if (isReview && onOpenRun != null) {
            add(KitAction(stringResource(R.string.delivery_review_open)) { onOpenRun(approval.reviewRunId) })
        }
    }
    val outside = stringResource(R.string.private_outside).takeIf { approval.tainted }
    Column {
        KitAttention(
            title = stringResource(if (isReview) R.string.delivery_review_failed else R.string.bot_agents_needs_approval),
            actions = actions,
            // a result is prose, and what an agent does is a command
            body = if (isReview) listOfNotNull(outside, approval.text).joinToString("\n\n") else outside,
            command = approval.text.takeUnless { isReview },
        )
        approvalLine(approval)?.let { KitNote(it) }
    }
}

/** What stands under the request: who may decide it where this device may not, or what came of the last decision. */
@Composable
private fun approvalLine(approval: BotApproval): String? = when (approval.outcome) {
    "" -> if (approval.canApprove || approval.canDeny) null else stringResource(R.string.bot_run_approval_elsewhere)
    "changed", "unknown" -> stringResource(R.string.settings_approvals_changed)
    "presence" -> stringResource(R.string.settings_approvals_presence)
    "not_here" -> stringResource(R.string.bot_run_approval_elsewhere)
    "refused" -> kitFacts(approval.outcomeText) ?: stringResource(R.string.something_went_wrong)
    else -> stringResource(R.string.settings_approvals_recorded)
}
