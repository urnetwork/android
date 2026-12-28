package com.bringyour.network.ui.burner.indexer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageShortName
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailIndexerNotice

/** What every member is told of the cloud computer that receives the network's mail (sdk, sidecar_mail_indexer_notice.go). */
@Immutable
internal data class IndexerNotice(
    // names this notice, for Got it
    val key: String,
    // an Sdk.SidecarMailReaders*: who beside the network can read the mail there, "" for nobody that is known of
    val readers: String = "",
    val setUpByMe: Boolean = false,
    // a member's name, "" where it isn't known
    val setUpBy: String = "",
    val setUpAtMillis: Long = 0,
    val receivesFromMillis: Long = 0,
    val receiving: Boolean = false,
    // for an Owner or Admin alone: it runs on a new computer, which this device started
    val restarted: Boolean = false,
    val startedByDevice: String = "",
    // when it last answered this device, 0 for never
    val answeredAtMillis: Long = 0,
)

internal fun indexerNotice(notice: SidecarMailIndexerNotice) = IndexerNotice(
    key = notice.key,
    readers = notice.readers,
    setUpByMe = notice.setUpByMe,
    setUpBy = notice.setUpBy,
    setUpAtMillis = notice.setUpAtMillis,
    receivesFromMillis = notice.receivesFromMillis,
    receiving = notice.receiving,
    restarted = notice.restarted,
    startedByDevice = notice.startedByDevice,
    answeredAtMillis = notice.answeredAtMillis,
)

/**
 * A cloud computer receives the network's mail: who can read it there, who set
 * it up, and from when. On Burner's home it stays until Got it ([onGotIt]) and
 * leads to the indexer ([onOpen]); on the indexer's own page it always stands
 * ([standing]), and says when that computer last answered too. No word and no
 * icon calls it checked or safe: nobody proves that to this phone.
 */
@Composable
internal fun IndexerNoticeCard(
    notice: IndexerNotice,
    // the person's own saved mail is shared with it, so nothing says that it isn't
    shared: Boolean = false,
    standing: Boolean = false,
    onOpen: (() -> Unit)? = null,
    onGotIt: (() -> Unit)? = null,
) {
    val lines = noticeLines(notice, shared, standing)
    KitAttention(
        title = stringResource(R.string.burner_indexer_notice),
        actions = listOfNotNull(onGotIt?.let { KitAction(stringResource(R.string.got_it), onClick = it) }),
        modifier = if (onOpen == null) Modifier else Modifier.clip(KitShape.group).clickable(onClick = onOpen),
        details = {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                MailReadersWarning(notice.readers)
                lines.forEach { KitText(it, KitType.detail, TextPrimary) }
                if (standing) KitText(answeredWords(notice.answeredAtMillis), KitType.detail, TextMuted)
            }
        },
        request = notice.key,
    )
}

@Composable
private fun noticeLines(notice: IndexerNotice, shared: Boolean, standing: Boolean): List<String> {
    val date = pageDate(notice.setUpAtMillis)
    return listOfNotNull(
        when {
            notice.setUpAtMillis <= 0 -> null
            notice.setUpByMe -> stringResource(R.string.burner_indexer_set_up_by_me, date)
            notice.setUpBy.isNotEmpty() -> stringResource(R.string.burner_indexer_set_up_by, pageShortName(notice.setUpBy), date)
            else -> stringResource(R.string.burner_indexer_set_up_on, date)
        },
        when (noticeReceives(notice, System.currentTimeMillis())) {
            NoticeReceives.Now -> stringResource(R.string.burner_indexer_receives_now)
            NoticeReceives.Later -> stringResource(R.string.burner_indexer_receives_from, pageDate(notice.receivesFromMillis, time = true))
            NoticeReceives.Unsaid -> null
        },
        if (shared) null else stringResource(R.string.burner_indexer_saved_mail),
        when {
            !notice.restarted -> null
            notice.startedByDevice.isEmpty() -> stringResource(R.string.burner_indexer_restarted_unnamed)
            else -> stringResource(R.string.burner_indexer_restarted, pageShortName(notice.startedByDevice))
        },
        if (notice.restarted) stringResource(R.string.burner_indexer_restarted_unknown) else null,
    )
}

/** What is said of when it receives the network's new mail. */
internal enum class NoticeReceives { Now, Later, Unsaid }

/** A time that went by without its receiving anything is not said to be one from which it does. */
internal fun noticeReceives(notice: IndexerNotice, nowMillis: Long): NoticeReceives = when {
    notice.receiving -> NoticeReceives.Now
    nowMillis < notice.receivesFromMillis -> NoticeReceives.Later
    else -> NoticeReceives.Unsaid
}

@Composable
private fun answeredWords(atMillis: Long): String =
    if (atMillis <= 0) stringResource(R.string.burner_indexer_not_answered) else stringResource(R.string.burner_indexer_answered, pageTime(atMillis))

/** The words for who beside the network can read the mail on such a computer, 0 for nobody that is known of. */
internal fun mailReadersWords(readers: String): Int =
    if (readers == Sdk.SidecarMailReadersCathedral) R.string.burner_indexer_readers_cathedral else 0

/** Those words as a warning, as large as the text around it and never folded away. */
@Composable
internal fun MailReadersWarning(readers: String) {
    val words = mailReadersWords(readers)
    if (words == 0) return
    Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitRowIcon(Icons.Outlined.WarningAmber, KitTone.Caution.text)
        KitText(stringResource(words), KitType.body, KitTone.Caution.text, Modifier.weight(1f))
    }
}
