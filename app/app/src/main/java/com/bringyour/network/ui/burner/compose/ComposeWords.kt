package com.bringyour.network.ui.burner.compose

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.text.NumberFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.limits.limitText
import com.bringyour.sdk.Sdk
import java.math.BigDecimal

/** What sending a message would meet at a domain, in the person's language (DESIGN.md §18.5). */
@Composable
internal fun sendLine(line: ComposeLine): Pair<String, KitTone> {
    val domain = pageAddress(line.domain)
    return when (line.kind) {
        Sdk.SidecarMailSendLineTooLarge ->
            stringResource(R.string.burner_check_too_large, domain, sizeText(line.cap), sizeText(line.size)) to KitTone.Danger
        Sdk.SidecarMailSendLineMaybeLarge ->
            stringResource(R.string.burner_check_maybe_large, domain, sizeText(line.cap), sizeText(line.size)) to KitTone.Caution
        Sdk.SidecarMailSendLineUpload ->
            stringResource(R.string.burner_check_upload, domain, sizeText(line.size)) to KitTone.Neutral
        else ->
            stringResource(R.string.burner_check_slow, domain, delayText(line.delayHourCount, line.delayMinuteCount)) to KitTone.Neutral
    }
}

/** What became of a message at a domain. */
@Composable
internal fun outcomeLine(row: SentDomain): Pair<String, KitTone> {
    val domain = pageAddress(row.domain)
    // a limit of the person's own network, and not an answer of the domain's server
    if (row.limit != null) return limitText(row.limit) to if (row.outcome == Sdk.SidecarMailOutcomeDeferred) KitTone.Caution else KitTone.Danger
    return when (row.outcome) {
        Sdk.SidecarMailOutcomeSent -> stringResource(R.string.burner_state_sent) to KitTone.Good
        Sdk.SidecarMailOutcomeQueuedHere -> if (row.size == null) {
            stringResource(R.string.burner_outcome_queued_here) to KitTone.Caution
        } else {
            stringResource(R.string.burner_outcome_queued_here_size, sizeText(row.size)) to KitTone.Caution
        }
        Sdk.SidecarMailOutcomeQueued -> stringResource(R.string.burner_outcome_queued) to KitTone.Caution
        Sdk.SidecarMailOutcomeQueuedNeedsComputer -> stringResource(R.string.burner_outcome_queued_needs_computer) to KitTone.Caution
        Sdk.SidecarMailOutcomeQueuedUnknown -> stringResource(R.string.burner_outcome_queued_unknown) to KitTone.Caution
        // it may have arrived: never said to have failed
        Sdk.SidecarMailOutcomeUnconfirmed -> stringResource(R.string.burner_outcome_unconfirmed, domain) to KitTone.Caution
        Sdk.SidecarMailOutcomeCancelled -> stringResource(R.string.burner_outcome_cancelled) to KitTone.Neutral
        Sdk.SidecarMailOutcomeDeferred -> if (row.retryAtMillis == 0L) {
            stringResource(R.string.burner_state_on_way) to KitTone.Caution
        } else {
            stringResource(R.string.burner_outcome_deferred, retryText(LocalContext.current, row.retryAtMillis)) to KitTone.Caution
        }
        Sdk.SidecarMailOutcomeTooLarge -> if (row.size == null || row.cap == null) {
            stringResource(R.string.burner_outcome_too_large, domain) to KitTone.Danger
        } else {
            stringResource(R.string.burner_check_too_large, domain, sizeText(row.cap), sizeText(row.size)) to KitTone.Danger
        }
        Sdk.SidecarMailOutcomeRefused -> if (0 < row.replyCode) {
            stringResource(R.string.burner_outcome_refused, domain, kitCount(row.replyCode)) to KitTone.Danger
        } else {
            stringResource(R.string.burner_outcome_refused_plain, domain) to KitTone.Danger
        }
        Sdk.SidecarMailOutcomeTlsRefused -> stringResource(R.string.burner_outcome_tls, domain) to KitTone.Danger
        Sdk.SidecarMailOutcomeFailed -> stringResource(R.string.burner_outcome_failed, domain) to KitTone.Danger
        else -> stringResource(R.string.burner_outcome_unknown) to KitTone.Neutral
    }
}

/** A size in the platform's own words, such as 1.0 MB. */
@Composable
internal fun sizeText(size: MailSize?): String {
    if (size == null) return ""
    val locale = LocalConfiguration.current.locales[0]
    val number = NumberFormat.getInstance(locale).apply {
        minimumFractionDigits = size.fractionDigitCount
        maximumFractionDigits = size.fractionDigitCount
    }
    val unit = when (size.unit) {
        Sdk.SidecarMailSizeByte -> MeasureUnit.BYTE
        Sdk.SidecarMailSizeKilobyte -> MeasureUnit.KILOBYTE
        Sdk.SidecarMailSizeMegabyte -> MeasureUnit.MEGABYTE
        else -> MeasureUnit.GIGABYTE
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT, number)
        .format(Measure(BigDecimal.valueOf(size.tenths, 1), unit))
}

/** A time in the platform's own words, such as 1 hour, 20 minutes. */
@Composable
private fun delayText(hourCount: Long, minuteCount: Long): String {
    val parts = listOfNotNull(
        Measure(hourCount, MeasureUnit.HOUR).takeIf { 0 < hourCount },
        Measure(minuteCount, MeasureUnit.MINUTE).takeIf { 0 < minuteCount },
    )
    return MeasureFormat.getInstance(LocalConfiguration.current.locales[0], MeasureFormat.FormatWidth.WIDE)
        .formatMeasures(*parts.toTypedArray())
}

/** When a message is tried again, on this device's clock: the time today, else with its date. */
private fun retryText(context: Context, retryAtMillis: Long): String = DateUtils.formatDateTime(
    context,
    retryAtMillis,
    if (DateUtils.isToday(retryAtMillis)) {
        DateUtils.FORMAT_SHOW_TIME
    } else {
        DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    },
)
