package com.bringyour.network.ui.settings.calendars

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId

/*
 * What the calendars' page says of a calendar, of adding one and of an event.
 */

/** Under a calendar's name: what it is, what an agent may do in it, and what is wrong with it. */
@Composable
internal fun calendarLine(calendar: CalendarUi): String? = kitFacts(
    calendar.calendar.takeIf { it.isNotEmpty() && it != calendar.label }?.let(::pageName),
    calendar.host.ifEmpty { null }?.let(::pageAddress),
    calendarAccess(calendar.writable),
    if (calendar.isDefault) stringResource(R.string.calendar_links_default) else null,
    if (calendar.ownConnection) stringResource(R.string.calendar_row_own_connection) else null,
    when (calendar.stateId) {
        Sdk.SidecarCalendarReached -> null
        Sdk.SidecarCalendarRejected -> stringResource(R.string.calendar_row_rejected)
        Sdk.SidecarCalendarNeedsConnection -> stringResource(R.string.calendar_row_connection)
        else -> stringResource(R.string.calendar_row_unreached)
    },
)

/**
 * How the server was reached, where that says something: the network's rules come
 * before the person's choice, so it can be the other one.
 */
internal fun calendarOver(add: CalendarAddUi): Int? = when (add.overId) {
    Sdk.SidecarCalendarOverDevice -> if (add.ownConnection) R.string.calendar_add_over_is_device else R.string.calendar_add_over_rule_device
    Sdk.SidecarCalendarOverNetwork -> if (add.ownConnection) R.string.calendar_add_over_rule_network else null
    Sdk.SidecarCalendarOverPrivate -> if (add.ownConnection) R.string.calendar_add_over_private else null
    else -> null
}

@Composable
internal fun calendarAccess(writable: Boolean): String =
    stringResource(if (writable) R.string.calendar_links_writable else R.string.calendar_links_read_only)

/** It has a password or an address of its own, which can be typed again. */
internal val CalendarUi.canSetAgain: Boolean get() = formId == Sdk.SidecarCalendarFormCaldav || formId == Sdk.SidecarCalendarFormIcs

/** What becomes of it: an app password works on until the person ends it where they made it. */
@Composable
internal fun calendarRemoval(calendar: CalendarUi): String {
    val note = stringResource(R.string.calendar_remove_note)
    if (calendar.formId != Sdk.SidecarCalendarFormCaldav || calendar.host.isEmpty()) return note
    return note + "\n\n" + stringResource(R.string.calendar_remove_note_password, pageAddress(calendar.host))
}

/** How the last act went, null for nothing to say. */
@Composable
internal fun calendarNotice(ui: CalendarsUi): String? = when (ui.noticeId) {
    Sdk.SidecarCalendarNoticeNone -> null
    Sdk.SidecarCalendarNoticeSaved -> stringResource(R.string.calendar_notice_saved, pageName(ui.noticeName))
    Sdk.SidecarCalendarNoticeRemoved -> stringResource(R.string.calendar_notice_removed, pageName(ui.noticeName))
    Sdk.SidecarCalendarNoticeCheck -> stringResource(R.string.calendar_notice_check, pageName(ui.noticeName))
    else -> stringResource(calendarError(ui.noticeErrorId, formId = ""))
}

internal fun calendarForm(formId: String): Int = when (formId) {
    Sdk.SidecarCalendarFormGoogle -> R.string.calendar_add_form_google
    Sdk.SidecarCalendarFormMicrosoft -> R.string.calendar_add_form_microsoft
    Sdk.SidecarCalendarFormIcs -> R.string.calendar_add_form_ics
    else -> R.string.calendar_add_form_caldav
}

/** Under a kind of calendar, null for nothing to say. */
internal fun calendarFormNote(formId: String): Int? = when (formId) {
    Sdk.SidecarCalendarFormCaldav -> R.string.calendar_add_form_caldav_note
    Sdk.SidecarCalendarFormIcs -> R.string.calendar_links_read_only
    else -> null
}

/** Why something was refused: its own sentence for each reason, and the general one for a reason this app doesn't know. */
internal fun calendarError(errorId: String, formId: String): Int = when (errorId) {
    Sdk.SidecarCalendarErrorRejected ->
        if (formId == Sdk.SidecarCalendarFormIcs) R.string.calendar_add_error_rejected_address else R.string.calendar_add_error_rejected
    Sdk.SidecarCalendarErrorAddress -> R.string.calendar_add_error_address
    Sdk.SidecarCalendarErrorUnanswered -> R.string.calendar_add_error_unanswered
    Sdk.SidecarCalendarErrorTooLarge -> R.string.calendar_add_error_too_large
    Sdk.SidecarCalendarErrorMaxCount -> R.string.calendar_add_full
    Sdk.SidecarCalendarErrorNotAllowed -> R.string.calendar_add_error_not_allowed
    Sdk.SidecarCalendarErrorConnection -> R.string.calendar_add_error_connection
    Sdk.SidecarCalendarErrorGone -> R.string.calendar_add_error_gone
    else -> R.string.calendar_add_error_failed
}

/** Under the field for the name: what is wrong with it, what becomes of it, or what it is for. */
@Composable
internal fun calendarNameNote(add: CalendarAddUi, typed: String): String = when {
    add.labelErrorId == Sdk.SidecarCalendarLabelTaken -> stringResource(R.string.calendar_add_name_taken)
    add.labelErrorId != Sdk.SidecarCalendarLabelFine -> stringResource(R.string.calendar_add_name_invalid)
    typed.isNotBlank() && add.label.isNotEmpty() && typed.trim() != add.label -> stringResource(R.string.calendar_add_name_becomes, pageName(add.label))
    else -> stringResource(R.string.calendar_add_name_note)
}

/** What else the app password opens, and where the person ends it; null for nothing to say. */
internal fun calendarReach(reachId: String): Int? = when (reachId) {
    Sdk.SidecarCalendarReachNone -> null
    Sdk.SidecarCalendarReachIcloud -> R.string.calendar_add_reach_icloud
    Sdk.SidecarCalendarReachFastmail -> R.string.calendar_add_reach_fastmail
    Sdk.SidecarCalendarReachNextcloud -> R.string.calendar_add_reach_nextcloud
    else -> R.string.calendar_add_reach_other
}

/** A server's key in fours, so that a person can compare it. */
internal fun calendarKey(keyHex: String): String = keyHex.chunked(4).joinToString(" ")

/** The events of each day, in the order they come in. */
internal fun calendarDays(events: List<CalendarEventUi>): List<Pair<String, List<CalendarEventUi>>> = events.groupBy { it.day }.toList()

private fun dayOf(day: String): LocalDate? = try {
    LocalDate.parse(day)
} catch (_: DateTimeException) {
    null
}

// the noon of a day, so that no change of the clocks moves it
private fun LocalDate.noon(zone: ZoneId): Long = atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

/** "Today", "Tomorrow", then "Monday, December 28", in the platform's own words. */
internal fun calendarDayWords(context: Context, day: String, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): String {
    val date = dayOf(day) ?: return day
    if (date == today || date == today.plusDays(1)) {
        return DateUtils.getRelativeTimeSpanString(date.noon(zone), today.noon(zone), DateUtils.DAY_IN_MILLIS).toString()
    }
    return DateUtils.formatDateTime(context, date.noon(zone), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
}

/** An event's time on its day, or its days where it goes on for more. */
internal fun calendarTimeWords(context: Context, event: CalendarEventUi, zone: ZoneId = ZoneId.systemDefault()): String {
    if (!event.allDay) {
        // it names the days itself where they are two
        return DateUtils.formatDateRange(context, event.startMillis, event.endMillis, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
    }
    val first = dayOf(event.day)
    val last = dayOf(event.lastDay)
    if (first == null || last == null || !first.isBefore(last)) return context.getString(R.string.settings_calendar_all_day)
    return DateUtils.formatDateRange(context, first.noon(zone), last.noon(zone), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
}

@Composable
internal fun calendarEventTitle(event: CalendarEventUi): String = event.title.ifEmpty { stringResource(R.string.calendar_events_untitled) }

/** Under an event's title. The calendar is named where there is more than one. */
@Composable
internal fun calendarEventLine(event: CalendarEventUi, namesCalendar: Boolean): String? = kitFacts(
    calendarTimeWords(LocalContext.current, event),
    if (event.declined) stringResource(R.string.calendar_events_declined) else null,
    event.place.ifEmpty { null }?.let(::pageName),
    if (namesCalendar) pageName(event.calendarLabel) else null,
)

/** The event's facts, each under its name. Other people wrote them. */
@Composable
internal fun calendarEventFacts(event: CalendarEventUi): List<Pair<String, String>> {
    val context = LocalContext.current
    val whenWords = kitFacts(
        // its time names the days where they are more than one
        if (event.day == event.lastDay) calendarDayWords(context, event.day) else null,
        calendarTimeWords(context, event),
        if (event.repeats) stringResource(R.string.calendar_events_repeats) else null,
        if (event.declined) stringResource(R.string.calendar_events_declined) else null,
    ).orEmpty()
    return listOf(
        stringResource(R.string.calendar_events_when) to whenWords,
        stringResource(R.string.settings_calendar_location) to pageName(event.place),
        stringResource(R.string.calendar_events_calendar) to pageName(event.calendarLabel),
        stringResource(R.string.calendar_events_organizer) to pageName(event.organizer),
        stringResource(R.string.settings_calendar_attendees) to if (event.peopleCount == 0L) "" else kitCount(event.peopleCount),
    ).filter { it.second.isNotEmpty() }
}
