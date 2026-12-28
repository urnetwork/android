package com.bringyour.network.ui.support

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.sdk.Sdk
import java.time.LocalDate
import java.time.ZoneId

/** An item's number as support writes it. */
internal fun supportNumber(entry: String): String = "#$entry"

/** An item's status, null for one this build has no words for. */
@Composable
internal fun supportStatus(statusId: String, fixedVersion: String = ""): String? = when (statusId) {
    Sdk.SidecarSupportStatusReceived -> stringResource(R.string.support_status_received)
    Sdk.SidecarSupportStatusInProgress -> stringResource(R.string.support_status_in_progress)
    Sdk.SidecarSupportStatusFixed -> stringResource(R.string.support_status_fixed)
    Sdk.SidecarSupportStatusFixedIn -> stringResource(R.string.support_status_fixed_in, fixedVersion)
    Sdk.SidecarSupportStatusFixedNext -> stringResource(R.string.support_status_fixed_next)
    Sdk.SidecarSupportStatusNotPlanned -> stringResource(R.string.support_status_not_planned)
    Sdk.SidecarSupportStatusClosed -> stringResource(R.string.support_status_closed)
    else -> null
}

internal fun supportStatusTone(statusId: String): KitTone = when (statusId) {
    Sdk.SidecarSupportStatusFixed, Sdk.SidecarSupportStatusFixedIn, Sdk.SidecarSupportStatusFixedNext -> KitTone.Good
    Sdk.SidecarSupportStatusReceived, Sdk.SidecarSupportStatusInProgress -> KitTone.Info
    else -> KitTone.Neutral
}

/** How a message that isn't the person's own came, null for theirs. */
@StringRes
internal fun supportSender(senderId: String): Int? = when (senderId) {
    Sdk.SidecarSupportSenderSupport -> R.string.support_urnetwork
    Sdk.SidecarSupportSenderAgent -> R.string.support_sent_by_agent
    Sdk.SidecarSupportSenderAgentApproved -> R.string.support_sent_by_agent_approved
    Sdk.SidecarSupportSenderAutomatic -> R.string.support_sent_automatically
    else -> null
}

/** Why support takes no messages, null where nobody closed it: it is not open yet. */
@StringRes
internal fun supportClosed(reasonId: String): Int? = when (reasonId) {
    Sdk.SidecarSupportClosedByNetwork -> R.string.support_refused_off
    Sdk.SidecarSupportClosedPaused -> R.string.support_refused_paused
    else -> null
}

/** Why the message wasn't sent. The core's own line stands under the one for a refusal this build doesn't know. */
@StringRes
internal fun supportRefusal(refusalId: String): Int? = when (refusalId) {
    Sdk.SidecarSupportRefusedNone -> null
    Sdk.SidecarSupportRefusedOff -> R.string.support_refused_off
    Sdk.SidecarSupportRefusedPaused -> R.string.support_refused_paused
    Sdk.SidecarSupportRefusedRate -> R.string.support_refused_rate
    Sdk.SidecarSupportRefusedQueueFull -> R.string.support_refused_queue
    Sdk.SidecarSupportRefusedTooLong -> R.string.support_refused_long
    Sdk.SidecarSupportRefusedHiddenText -> R.string.support_refused_hidden
    Sdk.SidecarSupportRefusedFile -> R.string.support_image_refused
    Sdk.SidecarSupportRefusedNotFound -> R.string.support_refused_not_found
    Sdk.SidecarSupportRefusedNoHost, Sdk.SidecarSupportRefusedRelease -> R.string.support_not_open
    // it may have gone, so the person looks before sending again
    Sdk.SidecarSupportRefusedUnknown -> R.string.support_unreadable
    else -> R.string.support_refused
}

/** The platform's own words for a day: Today and Yesterday, else the date, with its year when it is not this one. */
internal fun supportDayText(context: Context, epochDay: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = LocalDate.ofEpochDay(epochDay)
    val noonMillis = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    val today = LocalDate.now(zone)
    if (day != today && day != today.minusDays(1)) {
        return DateUtils.formatDateTime(context, noonMillis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
    val todayMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    return DateUtils.getRelativeTimeSpanString(noonMillis, todayMillis, DateUtils.DAY_IN_MILLIS).toString()
}
