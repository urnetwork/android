package com.bringyour.network.ui.burner.mail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay

// how long it shows, and longer where the person's accessibility settings ask for it
private const val NOTICE_MILLIS = 6_000L

/**
 * What became of the person's last change to a message, with its undo, and the
 * report of a message in Spam: nothing is reported without a tap. [onApproval]
 * opens the approval that a report waits for.
 */
@Composable
internal fun MailNoticeBar(
    notice: MailNotice,
    onUndo: (Long) -> Unit,
    onDismiss: (Long) -> Unit,
    onReport: (Long, Boolean) -> Unit = { _, _ -> },
    onApproval: ((approvalId: String) -> Unit)? = null,
) {
    val lines = listOfNotNull(noticeWords(notice), reportWords(notice.reportState))
    val accessibility = LocalAccessibilityManager.current
    // it stands with its undo while the question is open. Closed without an answer, the next such message asks
    var closed by remember(notice.number) { mutableStateOf(false) }
    val asks = notice.asksReport && !notice.reportNoticeSeen && !closed
    val offers = notice.asksReport && notice.reportNoticeSeen
    if (asks) SpamReportSheet(notice.reportTo, onAnswer = { onReport(notice.number, it) }, onDismiss = { closed = true })
    // a report goes out, or who it would tell is looked up: what comes of it is said here
    val waits = notice.reportState == Sdk.SidecarMailReportSending ||
        notice.change == Sdk.SidecarMailActReport && notice.reportState.isEmpty() && !notice.asksReport
    val opens = onApproval != null && notice.reportState == Sdk.SidecarMailReportWaiting && notice.reportApprovalId.isNotEmpty()
    val controls = notice.canUndo || offers || opens
    LaunchedEffect(notice.number, lines.isEmpty(), asks, waits, notice.reportState) {
        if (asks || waits) return@LaunchedEffect
        if (lines.isNotEmpty() || offers) {
            delay(
                accessibility?.calculateRecommendedTimeoutMillis(
                    originalTimeoutMillis = NOTICE_MILLIS,
                    containsText = true,
                    containsControls = controls,
                ) ?: NOTICE_MILLIS,
            )
        }
        // one that says nothing is done with at once
        onDismiss(notice.number)
    }
    if (lines.isEmpty() && !offers) return
    Snackbar(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        shape = KitShape.group,
        containerColor = MainTintedBackgroundBase,
        contentColor = TextPrimary,
        // two of them don't fit beside the words
        actionOnNewLine = offers && notice.canUndo || opens,
        action = if (!controls) {
            null
        } else {
            {
                Row {
                    if (offers) KitButton(KitAction(stringResource(R.string.burner_spam_report_yes)) { onReport(notice.number, true) }, KitWeight.Text)
                    if (opens) KitButton(KitAction(stringResource(R.string.bot_thr_review)) { onApproval?.invoke(notice.reportApprovalId) }, KitWeight.Text)
                    if (notice.canUndo) KitButton(KitAction(stringResource(R.string.burner_undo)) { onUndo(notice.number) }, KitWeight.Text)
                }
            }
        },
    ) {
        Column {
            for (line in lines) Text(stringResource(line), style = KitType.body)
            if (notice.notLearned) Text(stringResource(R.string.burner_not_learned), style = KitType.detail, color = TextMuted)
        }
    }
}

/** Whether URnetwork, or the sender's provider, may be told of this spam, with all that a report sends. */
@Composable
internal fun SpamReportSheet(reportTo: String, onAnswer: (Boolean) -> Unit, onDismiss: () -> Unit) = KitSheet(
    title = stringResource(if (reportTo == Sdk.SidecarMailReportToProvider) R.string.burner_spam_report_ask_provider else R.string.burner_spam_report_ask),
    onDismiss = onDismiss,
    foot = {
        KitButtonPair(
            secondary = { KitButton(KitAction(stringResource(R.string.burner_spam_report_no)) { onAnswer(false) }, KitWeight.Secondary, fill = true) },
            primary = { KitButton(KitAction(stringResource(R.string.burner_spam_report_yes)) { onAnswer(true) }, KitWeight.Primary, fill = true) },
        )
    },
) {
    KitText(stringResource(R.string.burner_spam_report_notice), KitType.body, TextPrimary)
}

/** What became of a report, null while there is none. */
@StringRes
internal fun reportWords(stateId: String): Int? = when (stateId) {
    Sdk.SidecarMailReportSending -> R.string.burner_spam_report_sending
    Sdk.SidecarMailReportSent -> R.string.burner_spam_reported
    Sdk.SidecarMailReportWaiting -> R.string.burner_spam_report_waiting
    Sdk.SidecarMailReportFailed -> R.string.burner_spam_report_failed
    Sdk.SidecarMailReportRefused -> R.string.burner_spam_report_refused
    Sdk.SidecarMailReportNobody -> R.string.burner_spam_report_nobody
    else -> null
}

/** What it says, null for a change that shows on the message itself. */
@StringRes
internal fun noticeWords(notice: MailNotice): Int? = when (notice.state) {
    Sdk.SidecarMailNoticeFailed -> if (notice.undoes) R.string.burner_undo_failed else R.string.burner_change_failed
    Sdk.SidecarMailNoticeWaiting -> R.string.waiting_for_approval
    else -> when (notice.change) {
        Sdk.SidecarMailChangeArchive -> R.string.burner_done_archived
        Sdk.SidecarMailChangeToInbox -> R.string.burner_done_inbox
        Sdk.SidecarMailChangeTrash -> R.string.burner_done_trash
        Sdk.SidecarMailChangePutBack -> R.string.burner_done_put_back
        Sdk.SidecarMailChangeSpam -> R.string.burner_done_spam
        Sdk.SidecarMailChangeNotSpam -> R.string.burner_done_not_spam
        else -> null
    }
}
