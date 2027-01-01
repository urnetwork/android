package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.review.ApprovalFilesRows
import com.bringyour.network.ui.bot.run.answerElsewhereWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.network.ui.settings.approvals.ApprovalPageParts
import com.bringyour.sdk.Sdk

/**
 * What an agent asks the person to approve, with the decisions this device
 * may make: beside a run (T1) and at the head of the agents' feed (T5). The
 * action is shown whole, as the decision signs it, and never cut, with where
 * its content came from beside the decision. A message to support is approved
 * only once each of its files was seen whole.
 */
@Composable
internal fun BotApprovalCard(
    approval: BotApproval,
    onDecide: (decision: String) -> Unit,
) {
    val enabled = !approval.deciding
    val offerSession = approval.mailSession && approval.offersApprove
    val approve = if (approval.offersApprove) {
        KitAction(stringResource(if (offerSession) R.string.burner_send else R.string.bot_run_approve), enabled = enabled && approval.canApprove) {
            onDecide(if (offerSession) Sdk.SidecarDecisionMailSession else Sdk.SidecarDecisionApprove)
        }
    } else null
    val once = if (offerSession) {
        KitAction(stringResource(R.string.approval_mail_send_one), enabled = enabled && approval.canApprove) {
            onDecide(Sdk.SidecarDecisionApprove)
        }
    } else null
    val deny = if (approval.canDeny) KitAction(stringResource(R.string.bot_run_deny), enabled = enabled) { onDecide(Sdk.SidecarDecisionDeny) } else null
    // said once, also where the request says it itself
    val outside = stringResource(R.string.private_outside).takeIf { approval.tainted && !approval.page.saysOutside }
    Column {
        KitAttention(
            title = stringResource(R.string.bot_agents_needs_approval),
            actions = listOfNotNull(approve ?: deny),
            body = outside,
            // in the approval page's order, so that a habit from there is right here
            refuse = deny.takeIf { approve != null },
            once = once,
            asks = approve != null,
            details = {
                ApprovalPageParts(approval.page, approval.text)
                approval.files?.let { ApprovalFilesRows(approval.approvalId, it) }
                // no part of the request, which stays the one that was read
                if (approval.retired) KitNote(stringResource(R.string.approval_retired), tone = KitTone.Caution)
            },
            request = approval.mailSession.toString() + "\n" + approval.text + "\n" + approval.page,
        )
        approvalLine(approval)?.let { KitNote(it) }
    }
}

/** What stands under the request: who may decide it where this device may not, or what came of the last decision. */
@Composable
private fun approvalLine(approval: BotApproval): String? = when (approval.outcome) {
    "" -> if (approval.offersApprove || approval.canDeny) null else answerElsewhereWords(approval.devices, approval.moreDevices)
    "changed", "unknown" -> stringResource(R.string.settings_approvals_changed)
    "presence" -> stringResource(R.string.settings_approvals_presence)
    "not_here" -> answerElsewhereWords(approval.devices, approval.moreDevices)
    Sdk.SidecarApprovalsOutcomeEnded -> stringResource(R.string.approval_outcome_ended)
    // answered here, and the answer waits to go out
    Sdk.SidecarApprovalsOutcomeUnsent -> stringResource(R.string.bot_run_approval_unsent)
    // nothing was signed: not every file of the message was seen whole yet
    Sdk.SidecarApprovalsOutcomeFiles -> stringResource(R.string.approval_files_first)
    "done", "cosign" -> stringResource(R.string.settings_approvals_recorded)
    // one that this build doesn't know is never told as a decision that counts
    else -> storageWords(approval.outcomeReasonId) ?: stringResource(R.string.something_went_wrong)
}
