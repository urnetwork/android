package com.bringyour.network.ui.burner.mail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitShape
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
internal fun MailNoticeBar(notice: MailNotice, onUndo: (Long) -> Unit, onDismiss: (Long) -> Unit) {
    val words = noticeWords(notice)
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(notice.number, words == null) {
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
