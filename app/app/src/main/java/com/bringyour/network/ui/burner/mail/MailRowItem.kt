package com.bringyour.network.ui.burner.mail

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.bringyour.network.R
import com.bringyour.network.ui.burner.rules.mailRuleName
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.BurnerSenderFills
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId

/**
 * A message in a list: who it says it is from, what it is about, how it starts,
 * and one line of what the receiver knows of it. A code in it copies on a tap.
 */
@Composable
internal fun MailRowItem(row: MailRow, selected: Boolean, onOpen: () -> Unit, onNotSpam: (() -> Unit)? = null) {
    val unread = stringResource(R.string.burner_unread_mark)
    val weight = if (row.unread) FontWeight.Bold else FontWeight.Normal
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Pink.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics {
                if (selected) this.selected = true
                if (row.unread) stateDescription = unread
            }
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.m),
    ) {
        SenderCircle(row.senderInitial, row.senderColor)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(KitSpace.hairline)) {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                // its box takes the room, so a name stands at the row's start whichever way it is read
                Box(Modifier.weight(1f)) {
                    OneLine(
                        row.senderName.ifEmpty { row.senderAddress }.ifEmpty { stringResource(R.string.burner_no_sender) },
                        KitType.body.copy(fontWeight = weight),
                    )
                }
                if (row.flagged) {
                    Icon(Icons.Filled.Flag, stringResource(R.string.burner_flagged), Modifier.size(KitSpace.l), tint = Amber)
                }
                if (row.unsubscribedRuleId.isEmpty()) {
                    Text(mailTimeText(LocalContext.current, row.timeMillis, row.group), style = KitType.caption, color = TextMuted, maxLines = 1)
                } else {
                    // a rule left this list with it: that is what there is to know of it now
                    KitChip(stringResource(R.string.burner_cleanup_unsubscribed), KitTone.Good)
                }
                if (row.unread) Box(Modifier.size(KitSpace.dot).background(Pink, KitShape.full))
            }
            OneLine(row.subject.ifEmpty { stringResource(R.string.burner_no_subject) }, KitType.detail.copy(fontWeight = weight))
            if (row.snippet.isNotEmpty()) OneLine(row.snippet, KitType.detail.copy(color = TextMuted))
            MailFacts(row)
            mailRuleName(row.unsubscribedRuleId)?.let {
                Text(stringResource(R.string.burner_rule_by, stringResource(it)), style = KitType.caption, color = TextMuted)
            }
            if (row.code.isNotEmpty() || onNotSpam != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                    if (row.code.isNotEmpty()) CopyCode(row.code, row.codeText)
                    if (onNotSpam != null) KitButton(KitAction(stringResource(R.string.burner_not_spam), onClick = onNotSpam), KitWeight.Text)
                }
            }
        }
    }
}

/**
 * A message that has arrived and that the mailbox can't take in yet: who sent it, its subject and its time. The core has no
 * such message, so the row is text alone, a little quieter than the list's, with no way to open or change it.
 */
@Composable
internal fun MailWaitingRow(row: MailRow) {
    val quiet = KitType.detail.copy(color = TextMuted)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.m),
    ) {
        SenderCircle(row.senderInitial, row.senderColor)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(KitSpace.hairline)) {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    OneLine(
                        row.senderName.ifEmpty { row.senderAddress }.ifEmpty { stringResource(R.string.burner_no_sender) },
                        KitType.body.copy(color = TextMuted),
                    )
                }
                Text(mailTimeText(LocalContext.current, row.timeMillis), style = KitType.caption, color = TextMuted, maxLines = 1)
            }
            OneLine(row.subject.ifEmpty { stringResource(R.string.burner_no_subject) }, quiet)
            // the place and the files alone: nothing has checked it yet
            MailFacts(row.copy(label = "", spamReason = ""))
        }
    }
}

@Composable
private fun OneLine(text: String, style: TextStyle) {
    Text(
        text,
        style = style.merge(writtenText),
        color = if (style.color == Color.Unspecified) TextPrimary else style.color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Why it is in Spam, the inbox it is in, what the receiver checked, and its files. */
@Composable
private fun MailFacts(row: MailRow) {
    val label = mailLabel(row.label)
    val facts = kitFacts(
        spamWords(row.spamReason, row.spamPercent, row.spamModelName),
        if (row.spamReported) stringResource(R.string.burner_spam_reported) else null,
        row.inboxName.ifEmpty { null }?.let { pageAddress(it) },
        label?.first,
        if (row.attachmentCount == 0) {
            null
        } else {
            pluralStringResource(R.plurals.burner_attachments, row.attachmentCount, row.attachmentCount)
        },
    ) ?: return
    val tone = when {
        row.spamReason.isNotEmpty() -> KitTone.Danger
        else -> label?.second ?: KitTone.Neutral
    }
    Text(facts, style = KitType.caption, color = tone.text)
}

/** The receiver's label in a word, with how much it says, null where it gave none that this app knows. */
@Composable
internal fun mailLabel(label: String): Pair<String, KitTone>? = when (label) {
    Sdk.SidecarMailLabelValidated -> stringResource(R.string.burner_label_validated) to KitTone.Neutral
    Sdk.SidecarMailLabelMember -> stringResource(R.string.burner_label_member) to KitTone.Neutral
    Sdk.SidecarMailLabelOpportunistic -> stringResource(R.string.burner_label_opportunistic) to KitTone.Caution
    else -> null
}

/** Why a message is in Spam, null for one that is not. */
@Composable
internal fun spamWords(reason: String, percent: Int, modelName: String = ""): String? = when (reason) {
    "" -> null
    Sdk.SidecarMailSpamVerdict -> stringResource(R.string.burner_spam_you)
    Sdk.SidecarMailSpamSenderCheck -> stringResource(R.string.burner_spam_sender)
    Sdk.SidecarMailSpamFilter -> if (percent < 0) {
        stringResource(R.string.burner_spam_filter_plain)
    } else {
        stringResource(R.string.burner_spam_filter, NumberFormat.getPercentInstance().format(percent / 100.0))
    }
    // it says yes or no, and not how sure it is
    Sdk.SidecarMailSpamModel -> if (modelName.isEmpty()) stringResource(R.string.burner_spam_by_model_plain) else stringResource(R.string.burner_spam_by_model, pageName(modelName))
    else -> stringResource(R.string.burner_folder_spam)
}

/** A sender's initial, or a plain figure for one with no letter. The name beside it says it. */
@Composable
internal fun SenderCircle(initial: String, color: Int) {
    Box(
        modifier = Modifier
            .size(KitSpace.avatar)
            .background(BurnerSenderFills[color.mod(BurnerSenderFills.size)], KitShape.full)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (initial.isEmpty()) {
            Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = InkOnBright)
        } else {
            Text(initial, style = KitType.body, color = InkOnBright, maxLines = 1)
        }
    }
}

/** A sign-in code: [text] as a person reads it, and a tap copies [code], marked as a secret. */
@Composable
internal fun CopyCode(code: String, text: String) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.burner_code)
    Box(
        modifier = Modifier
            .clip(KitShape.small)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.burner_copy_code)) { copy(label, code, true) }
            .heightIn(min = KitSpace.target)
            .padding(vertical = KitSpace.s),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            style = KitType.detail.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            color = TextPrimary,
            maxLines = 1,
            modifier = Modifier
                .background(BlueMedium.copy(alpha = 0.16f), KitShape.small)
                .padding(horizontal = KitSpace.s, vertical = KitSpace.xs),
        )
    }
}

/** How a list says when a message came. */
internal enum class MailTime { Time, Weekday, Date }

/**
 * The one rule of every list of mail, in every app (its vectors are in the
 * inventory, M0.5). [heading] is the day that the message stands under, an
 * Sdk.SidecarDay* or a month, "" in a list without days, as search, a category
 * and a group are. There, the time is of today alone; under Yesterday the
 * heading says the day. A week is the headings' own: today and the six days before.
 */
internal fun mailTimeOf(timeMillis: Long, heading: String, nowMillis: Long, zone: ZoneId): MailTime = when (heading) {
    "" -> {
        val day = Instant.ofEpochMilli(timeMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        when {
            // a sender's clock ahead of this one is today too
            !day.isBefore(today) -> MailTime.Time
            !day.isBefore(today.minusDays(6)) -> MailTime.Weekday
            else -> MailTime.Date
        }
    }
    Sdk.SidecarDayToday, Sdk.SidecarDayYesterday -> MailTime.Time
    Sdk.SidecarDayWeek -> MailTime.Weekday
    else -> MailTime.Date
}

/** When a message came, in the person's own form of it. A date names its year where that is not this one. */
internal fun mailTimeText(context: Context, timeMillis: Long, heading: String = ""): String = DateUtils.formatDateTime(
    context,
    timeMillis,
    when (mailTimeOf(timeMillis, heading, System.currentTimeMillis(), ZoneId.systemDefault())) {
        MailTime.Time -> DateUtils.FORMAT_SHOW_TIME
        MailTime.Weekday -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
        MailTime.Date -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    },
)
