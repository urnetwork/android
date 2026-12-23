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
) {
    val enabled = !approval.deciding
    val actions = buildList {
        if (approval.canApprove) {
            add(KitAction(stringResource(R.string.bot_run_approve), enabled = enabled) { onDecide(true) })
        }
        if (approval.canDeny) {
            add(KitAction(stringResource(R.string.bot_run_deny), enabled = enabled) { onDecide(false) })
        }
    }
    val outside = stringResource(R.string.private_outside).takeIf { approval.tainted }
    Column {
        KitAttention(
            title = stringResource(R.string.bot_agents_needs_approval),
            actions = actions,
            body = outside,
            command = approval.text,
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
