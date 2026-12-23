package com.bringyour.network.ui.burner.compose

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.text.NumberFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.burner.contentDirection
import com.bringyour.network.ui.burner.leftToRight
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import java.util.Locale

private val addressDirection = TextStyle(textDirection = TextDirection.Ltr)

/**
 * What became of a message that went out: the message itself in a few lines,
 * then each domain's outcome. One held back for its mail server has no way to
 * be let through: the sdk has no call for that (AN-80).
 */
@Composable
internal fun BurnerSentLines(view: BurnerSentView, retry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    view.subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
                    style = MaterialTheme.typography.titleLarge.merge(contentDirection),
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(id = R.string.burner_sent_from, leftToRight(view.from)),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
        when (val outcomes = view.outcomes) {
            BurnerSentOutcomes.Loading -> SkeletonGroup {
                SkeletonLine(height = 72.dp, cornerRadius = 16.dp)
            }
            is BurnerSentOutcomes.Failed -> Column {
                BurnerComposeLine(stringResource(id = R.string.burner_outcomes_failed), Amber, outcomes.message)
                TextButton(onClick = retry) {
                    Text(stringResource(id = R.string.try_again))
                }
            }
            is BurnerSentOutcomes.Rows -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase)
                    // read out as they change
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                outcomes.domains.forEachIndexed { index, row ->
                    if (0 < index) {
                        HorizontalDivider()
                    }
                    BurnerOutcomeItem(row = row)
                }
                outcomes.inside?.let { inside ->
                    if (outcomes.domains.isNotEmpty()) {
                        HorizontalDivider()
                    }
                    BurnerInsideItem(row = inside)
                }
            }
        }
    }
}

/** One domain outside the network. */
@Composable
private fun BurnerOutcomeItem(row: BurnerOutcomeRow) {
    BurnerOutcomeRowItem(
        icon = burnerOutcomeIcon(row.line),
        color = burnerOutcomeColor(row.line),
        recipients = row.recipients.ifEmpty { listOf(row.domain) },
        line = burnerOutcomeText(row.line),
        // I-11's label stays with the message
        note = if (row.readable) stringResource(id = R.string.burner_outcome_readable) else "",
    )
}

/** The people of the network. */
@Composable
private fun BurnerInsideItem(row: BurnerInsideRow) {
    BurnerOutcomeRowItem(
        icon = if (row.delivered) Icons.Filled.Check else Icons.Outlined.Schedule,
        color = if (row.delivered) Green else TextMuted,
        recipients = row.recipients,
        lead = stringResource(id = R.string.burner_inside),
        line = stringResource(id = if (row.delivered) R.string.burner_inside_delivered else R.string.burner_inside_unsure),
    )
}

@Composable
private fun BurnerOutcomeRowItem(
    icon: ImageVector,
    color: Color,
    recipients: List<String>,
    line: String,
    // what stands before the line and after it, "" for nothing
    lead: String = "",
    note: String = "",
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (address in recipients) {
                Text(address, style = MaterialTheme.typography.bodyLarge.merge(addressDirection), color = TextOnBackground)
            }
            if (lead.isNotEmpty()) {
                Text(lead, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Text(line, style = MaterialTheme.typography.bodyMedium, color = color)
            if (note.isNotEmpty()) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = Amber)
            }
        }
    }
}

private fun burnerOutcomeIcon(line: BurnerOutcomeLine): ImageVector = when (line) {
    BurnerOutcomeLine.Sent -> Icons.Filled.Check
    BurnerOutcomeLine.Queued, is BurnerOutcomeLine.Deferred, BurnerOutcomeLine.Unknown -> Icons.Outlined.Schedule
    is BurnerOutcomeLine.TooLarge,
    is BurnerOutcomeLine.TooLargePlain,
    is BurnerOutcomeLine.Refused,
    is BurnerOutcomeLine.TlsRefused,
    is BurnerOutcomeLine.Failed -> Icons.Outlined.ErrorOutline
}

private fun burnerOutcomeColor(line: BurnerOutcomeLine): Color = when (line) {
    BurnerOutcomeLine.Sent -> Green
    BurnerOutcomeLine.Queued, is BurnerOutcomeLine.Deferred -> Amber
    BurnerOutcomeLine.Unknown -> TextMuted
    is BurnerOutcomeLine.TooLarge,
    is BurnerOutcomeLine.TooLargePlain,
    is BurnerOutcomeLine.Refused,
    is BurnerOutcomeLine.TlsRefused,
    is BurnerOutcomeLine.Failed -> Red
}

/** §18.5's line for an outcome, in the person's language. */
@Composable
internal fun burnerOutcomeText(line: BurnerOutcomeLine): String = when (line) {
    BurnerOutcomeLine.Sent -> stringResource(id = R.string.burner_state_sent)
    BurnerOutcomeLine.Queued -> stringResource(id = R.string.burner_outcome_queued)
    is BurnerOutcomeLine.Deferred -> {
        val again = stringResource(id = R.string.burner_outcome_deferred, burnerRetryText(LocalContext.current, line.retryAtMillis))
        if (line.limit == null) again else burnerSendLimitText(line.limit) + " " + again
    }
    is BurnerOutcomeLine.TooLarge -> burnerTooLargeText(line.domain, line.size, line.cap)
    is BurnerOutcomeLine.TooLargePlain ->
        stringResource(id = R.string.burner_outcome_too_large, leftToRight(line.domain))
    is BurnerOutcomeLine.Refused -> if (0 < line.code) {
        stringResource(id = R.string.burner_outcome_refused, leftToRight(line.domain), line.code.toString())
    } else {
        stringResource(id = R.string.burner_outcome_refused_plain, leftToRight(line.domain))
    }
    is BurnerOutcomeLine.TlsRefused -> stringResource(id = R.string.burner_outcome_tls, leftToRight(line.domain))
    is BurnerOutcomeLine.Failed -> stringResource(id = R.string.burner_outcome_failed, leftToRight(line.domain))
    BurnerOutcomeLine.Unknown -> stringResource(id = R.string.burner_outcome_unknown)
}

/** The limit the network has reached (DESIGN.md §20.7's sentences), in the person's language. */
@Composable
private fun burnerSendLimitText(limit: BurnerSendLimit): String = when (limit.kind) {
    BurnerSendLimitKind.SENDS -> stringResource(id = R.string.burner_limit_sends, burnerCountText(limit.count))
    BurnerSendLimitKind.RECIPIENTS -> stringResource(id = R.string.burner_limit_recipients, burnerCountText(limit.count))
    BurnerSendLimitKind.BYTES -> stringResource(id = R.string.burner_limit_bytes, burnerSizeText(burnerSize(limit.count, roundUp = false)))
}

@Composable
private fun burnerCountText(count: Long): String =
    NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(count)

/** §18.5's line while the person writes, in the person's language. */
@Composable
internal fun burnerCheckText(line: BurnerCheckLine): String = when (line) {
    is BurnerCheckLine.TooLarge -> burnerTooLargeText(line.domain, line.size, line.cap)
    is BurnerCheckLine.MaybeTooLarge -> stringResource(
        id = R.string.burner_check_maybe_large,
        leftToRight(line.domain),
        burnerSizeText(line.cap),
        burnerSizeText(line.size),
    )
    is BurnerCheckLine.Slow ->
        stringResource(id = R.string.burner_check_slow, leftToRight(line.domain), burnerDelayText(line.delay))
}

internal fun burnerCheckColor(line: BurnerCheckLine): Color = when (line) {
    is BurnerCheckLine.TooLarge -> Red
    is BurnerCheckLine.MaybeTooLarge -> Amber
    is BurnerCheckLine.Slow -> TextMuted
}

@Composable
private fun burnerTooLargeText(domain: String, size: BurnerSize, cap: BurnerSize): String = stringResource(
    id = R.string.burner_check_too_large,
    leftToRight(domain),
    burnerSizeText(cap),
    burnerSizeText(size),
)

/** A size in the platform's own words, such as 1.0 MB. */
@Composable
internal fun burnerSizeText(size: BurnerSize): String {
    val locale: Locale = LocalConfiguration.current.locales[0]
    val number = NumberFormat.getInstance(locale).apply {
        minimumFractionDigits = size.number.scale()
        maximumFractionDigits = size.number.scale()
    }
    val unit = when (size.unit) {
        BurnerSizeUnit.BYTE -> MeasureUnit.BYTE
        BurnerSizeUnit.KILOBYTE -> MeasureUnit.KILOBYTE
        BurnerSizeUnit.MEGABYTE -> MeasureUnit.MEGABYTE
        BurnerSizeUnit.GIGABYTE -> MeasureUnit.GIGABYTE
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT, number).format(Measure(size.number, unit))
}

/** A time in the platform's own words, such as 1 hour, 20 minutes. */
@Composable
internal fun burnerDelayText(delay: BurnerDelay): String {
    val parts = listOfNotNull(
        Measure(delay.hours, MeasureUnit.HOUR).takeIf { 0 < delay.hours },
        Measure(delay.minutes, MeasureUnit.MINUTE).takeIf { 0 < delay.minutes },
    )
    return MeasureFormat.getInstance(LocalConfiguration.current.locales[0], MeasureFormat.FormatWidth.WIDE)
        .formatMeasures(*parts.toTypedArray())
}

/** When a message is tried again, on this device's clock: the time today, else with its date. */
internal fun burnerRetryText(context: Context, retryAtMillis: Long): String = DateUtils.formatDateTime(
    context,
    retryAtMillis,
    if (DateUtils.isToday(retryAtMillis)) {
        DateUtils.FORMAT_SHOW_TIME
    } else {
        DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    },
)

// synthetic, as the sdk's own tests have it
internal fun previewSentView(
    outcomes: BurnerSentOutcomes = BurnerSentOutcomes.Rows(
        domains = listOf(
            BurnerOutcomeRow("chunking.example", listOf("someone@chunking.example"), BurnerOutcomeLine.Sent, readable = false),
            BurnerOutcomeRow("plain.example", listOf("someone@plain.example"), BurnerOutcomeLine.Queued, readable = false),
            BurnerOutcomeRow(
                "refuse.example", listOf("someone@refuse.example"), BurnerOutcomeLine.Refused("refuse.example", 550), readable = false,
            ),
            BurnerOutcomeRow("tl4.example", listOf("someone@tl4.example"), BurnerOutcomeLine.TlsRefused("tl4.example"), readable = false),
        ),
        inside = BurnerInsideRow(listOf("dana@net.example"), delivered = false),
    ),
    state: BurnerOutboxState = BurnerOutboxState.PROBLEM,
) = BurnerSentView(
    state = state,
    from = "sam@net.example",
    recipients = listOf(),
    subject = "Saturday plans",
    outcomes = outcomes,
)

@Composable
private fun BurnerSentPreviewOf(view: BurnerSentView) {
    URNetworkTheme {
        BurnerComposeContent(
            ui = BurnerComposeUi(body = BurnerComposeBody.Sent(view)),
            actions = PreviewBurnerComposeActions,
            onBack = {},
        )
    }
}

@Preview
@Composable
private fun BurnerSentPreview() {
    BurnerSentPreviewOf(previewSentView())
}

@Preview
@Composable
private fun BurnerSentFailedPreview() {
    BurnerSentPreviewOf(
        previewSentView(
            outcomes = BurnerSentOutcomes.Failed("mail is unavailable: the sidecar closed or the call was cancelled"),
            state = BurnerOutboxState.ON_WAY,
        ),
    )
}

@Preview
@Composable
private fun BurnerSentLoadingPreview() {
    BurnerSentPreviewOf(previewSentView(outcomes = BurnerSentOutcomes.Loading, state = BurnerOutboxState.ON_WAY))
}
