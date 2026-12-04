package com.bringyour.network.ui.burner

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.Blue300
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Green200
import com.bringyour.network.ui.theme.OffWhite
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Pink200
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.Red200
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.Yellow300
import com.bringyour.network.ui.theme.Yellow400

/** One message in a list. */
@Composable
internal fun BurnerMailRowItem(
    row: BurnerMailRow,
    settings: BurnerMailSettings,
    // it is open beside the list, in a wide window
    selected: Boolean,
    onClick: () -> Unit,
    // null outside Spam
    onNotSpam: (() -> Unit)?,
) {
    val unreadState = stringResource(id = R.string.burner_unread_mark)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // a row that is not selected says nothing of it
            .then(if (selected) Modifier.background(Pink.copy(alpha = 0.12f)).semantics { this.selected = true } else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                if (row.unread) {
                    stateDescription = unreadState
                }
            }
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = if (onNotSpam == null) 12.dp else 0.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BurnerSenderCircle(sender = row.sender)
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // its box takes the room, so a name stands at the row's
                    // start whichever way its letters run
                    Box(modifier = Modifier.weight(1f)) {
                        Text(
                            row.sender.shown.ifEmpty { stringResource(id = R.string.burner_no_sender) },
                            style = MaterialTheme.typography.bodyLarge.merge(contentDirection),
                            fontWeight = if (row.unread) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (row.flagged) {
                        Icon(
                            Icons.Filled.Flag,
                            contentDescription = stringResource(id = R.string.burner_flagged),
                            tint = Amber,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        burnerTimeText(LocalContext.current, row.timeMillis, row.day),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                    )
                    if (row.unread) {
                        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(Pink))
                    }
                }
                Text(
                    row.subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
                    style = MaterialTheme.typography.bodyMedium.merge(contentDirection),
                    color = OffWhite,
                    fontWeight = if (row.unread) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.snippet.isNotEmpty()) {
                    Text(
                        row.snippet,
                        style = MaterialTheme.typography.bodySmall.merge(contentDirection),
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BurnerMailTags(row = row, settings = settings)
            }
        }
        if (onNotSpam != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onNotSpam) {
                    Text(stringResource(id = R.string.burner_not_spam))
                }
            }
        }
    }
}

// a sender's own text runs the way its letters do, whatever the app's language
internal val contentDirection = TextStyle(textDirection = TextDirection.Content)

/** What a message's row says beneath its text; no room for one with nothing to say. */
@Composable
private fun BurnerMailTags(row: BurnerMailRow, settings: BurnerMailSettings) {
    if (row.tag.isEmpty() && burnerLabelWord(row.label) == null && row.code.isEmpty() &&
        row.attachmentCount == 0 && row.spam == null
    ) {
        return
    }
    FlowRow(
        modifier = Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        row.spam?.let { BurnerTag(text = burnerSpamText(it), color = Red) }
        if (row.tag.isNotEmpty()) {
            BurnerTag(text = leftToRight(row.tag))
        }
        burnerLabelWord(row.label)?.let { word ->
            BurnerTag(text = stringResource(id = word), color = burnerLabelColor(row.label), icon = burnerLabelIcon(row.label))
        }
        if (0 < row.attachmentCount) {
            BurnerTag(
                text = pluralStringResource(id = R.plurals.burner_attachments, count = row.attachmentCount, row.attachmentCount),
                icon = Icons.Outlined.AttachFile,
            )
        }
        if (row.code.isNotEmpty()) {
            BurnerCopyChip(
                text = burnerCodeText(row.code),
                code = row.code,
                shownMillis = settings.home.copiedShownMillis,
            )
        }
    }
}

/** A short fact about a message. */
@Composable
internal fun BurnerTag(text: String, color: Color = OffWhite, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(13.dp)) }
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The receiver's label in a word, null where it gave none the app knows. */
@StringRes
internal fun burnerLabelWord(label: BurnerLabel): Int? = when (label) {
    BurnerLabel.VALIDATED -> R.string.burner_label_validated
    BurnerLabel.OPPORTUNISTIC -> R.string.burner_label_opportunistic
    BurnerLabel.MEMBER -> R.string.burner_label_member
    BurnerLabel.NONE, BurnerLabel.UNKNOWN -> null
}

internal fun burnerLabelColor(label: BurnerLabel): Color = when (label) {
    BurnerLabel.VALIDATED, BurnerLabel.MEMBER -> Green
    BurnerLabel.OPPORTUNISTIC -> Amber
    BurnerLabel.NONE, BurnerLabel.UNKNOWN -> TextMuted
}

internal fun burnerLabelIcon(label: BurnerLabel): ImageVector = when (label) {
    BurnerLabel.VALIDATED, BurnerLabel.MEMBER -> Icons.Outlined.Shield
    BurnerLabel.OPPORTUNISTIC, BurnerLabel.NONE, BurnerLabel.UNKNOWN -> Icons.Outlined.Info
}

/** Why a message is in Spam. */
@Composable
internal fun burnerSpamText(spam: BurnerSpamLine): String = when (spam.reason) {
    BurnerSpamReason.VERDICT -> stringResource(id = R.string.burner_spam_you)
    BurnerSpamReason.SENDER_CHECK -> stringResource(id = R.string.burner_spam_sender)
    BurnerSpamReason.FILTER -> if (spam.sure == null) {
        stringResource(id = R.string.burner_spam_filter_plain)
    } else {
        stringResource(
            id = R.string.burner_spam_filter,
            burnerSureText(spam.sure, LocalConfiguration.current.locales[0]),
        )
    }
    BurnerSpamReason.UNKNOWN -> stringResource(id = R.string.burner_folder_spam)
}

/** A sender's initial, or a plain figure for one with no letter. */
@Composable
internal fun BurnerSenderCircle(sender: BurnerSender) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(50))
            .background(senderColors[sender.color % senderColors.size])
            // the name beside it says it
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (sender.initial.isEmpty()) {
            Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = Black, modifier = Modifier.size(20.dp))
        } else {
            Text(sender.initial, style = MaterialTheme.typography.bodyLarge, color = Black, maxLines = 1)
        }
    }
}

// as many as BurnerMailSettings.senderColorCount, each light enough for black
private val senderColors = listOf(Green, Pink200, Yellow300, Red200, Blue300, Green200, Pink, Yellow400)

/** When a message came: the time today, the weekday this week, else the date. */
internal fun burnerTimeText(context: Context, timeMillis: Long, day: BurnerDay): String = DateUtils.formatDateTime(
    context,
    timeMillis,
    when (day) {
        BurnerDay.Today -> DateUtils.FORMAT_SHOW_TIME
        BurnerDay.Yesterday, BurnerDay.Week -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
        is BurnerDay.Month -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    },
)

/** A day's heading over its mail. */
@Composable
internal fun burnerDayText(section: BurnerMailSection): String = when (section.day) {
    BurnerDay.Today -> stringResource(id = R.string.burner_today)
    BurnerDay.Yesterday -> stringResource(id = R.string.burner_yesterday)
    BurnerDay.Week -> stringResource(id = R.string.burner_this_week)
    // the platform's own form of a month and its year
    is BurnerDay.Month -> DateUtils.formatDateTime(
        LocalContext.current,
        section.rows.first().timeMillis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NO_MONTH_DAY,
    )
}
