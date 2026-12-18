package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueDark
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.delay

/**
 * What became of the person's last change, with its undo. It goes by itself
 * after a while, longer where the person's accessibility settings ask for it.
 */
@Composable
internal fun BurnerNoticeBar(
    notice: BurnerNotice?,
    settings: BurnerMailSettings,
    undo: () -> Unit,
    dismiss: (BurnerNotice) -> Unit,
) {
    val shown = notice ?: return
    // a change that moves nothing has nothing to say
    if (shown is BurnerNotice.Done && burnerDoneWord(shown.kind) == null) {
        return
    }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(shown.number) {
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = settings.noticeMillis,
                containsIcons = false,
                containsText = true,
                containsControls = shown is BurnerNotice.Done,
            ) ?: settings.noticeMillis,
        )
        dismiss(shown)
    }
    Snackbar(
        modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        containerColor = BlueDark,
        contentColor = TextOnBackground,
        action = if (shown is BurnerNotice.Done) {
            {
                TextButton(onClick = undo) {
                    Text(stringResource(id = R.string.burner_undo), color = Pink)
                }
            }
        } else {
            null
        },
    ) {
        Column {
            Text(burnerNoticeText(shown), style = MaterialTheme.typography.bodyMedium)
            val more = when (shown) {
                is BurnerNotice.Done -> if (shown.notLearned) stringResource(id = R.string.burner_not_learned) else ""
                // the sdk's own message, as it wrote it
                is BurnerNotice.Failed -> shown.message
                is BurnerNotice.Waiting -> ""
            }
            if (more.isNotEmpty()) {
                Text(
                    more,
                    style = MaterialTheme.typography.bodySmall.merge(contentDirection),
                    color = TextOnBackground.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun burnerNoticeText(notice: BurnerNotice): String {
    val line = when (notice) {
        is BurnerNotice.Done -> burnerDoneWord(notice.kind)
        is BurnerNotice.Failed ->
            if (notice.undoes) R.string.burner_undo_failed else R.string.burner_change_failed
        is BurnerNotice.Waiting -> R.string.burner_waiting
    }
    return line?.let { stringResource(id = it) }.orEmpty()
}

/** What a change that moved a message came to, null for one that moves none. */
@StringRes
internal fun burnerDoneWord(kind: BurnerChangeKind): Int? = when (kind) {
    BurnerChangeKind.ARCHIVE -> R.string.burner_done_archived
    BurnerChangeKind.TO_INBOX -> R.string.burner_done_inbox
    BurnerChangeKind.TRASH -> R.string.burner_done_trash
    BurnerChangeKind.PUT_BACK -> R.string.burner_done_put_back
    BurnerChangeKind.SPAM -> R.string.burner_done_spam
    BurnerChangeKind.NOT_SPAM -> R.string.burner_done_not_spam
    BurnerChangeKind.SEEN, BurnerChangeKind.UNSEEN, BurnerChangeKind.FLAG, BurnerChangeKind.UNFLAG -> null
}

@Preview
@Composable
private fun BurnerNoticePreview() {
    URNetworkTheme {
        BurnerNoticeBar(
            notice = BurnerNotice.Done(1, "1", BurnerChangeKind.ARCHIVE, BurnerFlags(archive = false), notLearned = false),
            settings = BurnerMailSettings.default(),
            undo = {},
            dismiss = {},
        )
    }
}

@Preview
@Composable
private fun BurnerNoticeFailedPreview() {
    URNetworkTheme {
        BurnerNoticeBar(
            notice = BurnerNotice.Failed(1, undoes = false, message = "mail view: no such entry"),
            settings = BurnerMailSettings.default(),
            undo = {},
            dismiss = {},
        )
    }
}
