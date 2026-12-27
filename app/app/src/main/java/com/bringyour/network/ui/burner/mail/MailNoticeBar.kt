package com.bringyour.network.ui.burner.mail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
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

/** What became of the person's last change to a message, with its undo. */
@Composable
internal fun MailNoticeBar(notice: MailNotice, onUndo: (Long) -> Unit, onDismiss: (Long) -> Unit, onReport: (Long, Boolean) -> Unit = { _, _ -> }) {
    val words = noticeWords(notice)
    val accessibility = LocalAccessibilityManager.current
    // it stands with its undo while the question is open. Closed without an answer, the next such message asks
    var closed by remember(notice.number) { mutableStateOf(false) }
    val asks = notice.asksReport && !closed
    if (asks) SpamReportSheet(onAnswer = { onReport(notice.number, it) }, onDismiss = { closed = true })
    LaunchedEffect(notice.number, words == null, asks) {
        if (asks) return@LaunchedEffect
        if (words != null) {
            delay(
                accessibility?.calculateRecommendedTimeoutMillis(
                    originalTimeoutMillis = NOTICE_MILLIS,
                    containsText = true,
                    containsControls = notice.canUndo,
                ) ?: NOTICE_MILLIS,
            )
        }
        // one that says nothing is done with at once
        onDismiss(notice.number)
    }
    if (words == null) return
    Snackbar(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        shape = KitShape.group,
        containerColor = MainTintedBackgroundBase,
        contentColor = TextPrimary,
        action = if (!notice.canUndo) {
            null
        } else {
            { KitButton(KitAction(stringResource(R.string.burner_undo)) { onUndo(notice.number) }, KitWeight.Text) }
        },
    ) {
        Column {
            Text(stringResource(words), style = KitType.body)
            if (notice.notLearned) Text(stringResource(R.string.burner_not_learned), style = KitType.detail, color = TextMuted)
        }
    }
}

/** Whether URnetwork may be told of spam that it carried, with all that a report sends. */
@Composable
internal fun SpamReportSheet(onAnswer: (Boolean) -> Unit, onDismiss: () -> Unit) = KitSheet(
    title = stringResource(R.string.burner_spam_report_ask),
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

/** What it says, null for a change that shows on the message itself. */
@StringRes
internal fun noticeWords(notice: MailNotice): Int? = when (notice.state) {
    Sdk.SidecarMailNoticeFailed -> if (notice.undoes) R.string.burner_undo_failed else R.string.burner_change_failed
    Sdk.SidecarMailNoticeWaiting -> R.string.burner_waiting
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
