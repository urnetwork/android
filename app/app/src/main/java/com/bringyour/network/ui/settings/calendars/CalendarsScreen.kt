package com.bringyour.network.ui.settings.calendars

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** Settings > Calendars: the calendars the person's agents may use, adding one, taking one away, and the events of the coming days. */
@Composable
internal fun CalendarsScreen(
    viewModel: CalendarsViewModel,
    openConnectedServices: () -> Unit,
    onBack: () -> Unit,
    // the calendar to set up again, "" for none
    setAgain: String = "",
) {
    val host by viewModel.host.collectAsState()
    val ui = viewModel.page.shown()
    // over a background there is no controller, and nothing would open
    SetCalendarAgain(setAgain, ui.takeIf { viewModel.page.controller != null }, viewModel)
    CalendarsFrame(ui, host, viewModel, openConnectedServices, onBack)
}

/** Opens that calendar's form once its row is there, and only once: closing it, or coming back, leaves the calendars. */
@Composable
internal fun SetCalendarAgain(key: String, ui: CalendarsUi?, actions: CalendarsActions) {
    var waits by rememberSaveable(key) { mutableStateOf(key.isNotEmpty()) }
    val opens = ui != null && ui.actId.isEmpty() && ui.calendars.any { it.key == key }
    LaunchedEffect(waits, opens) {
        if (!waits || !opens) return@LaunchedEffect
        waits = false
        actions.setAgain(key)
    }
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun CalendarsFrame(
    ui: CalendarsUi?,
    host: SidecarHostState,
    actions: CalendarsActions,
    openConnectedServices: () -> Unit,
    onBack: () -> Unit,
) {
    val add = ui?.add
    if (add != null) {
        val saving = ui.actId == Sdk.SidecarCalendarActSave
        // one that is being saved goes on, and the page says how that went
        val back = if (saving) actions::closeAdd else actions::back
        BackHandler(onBack = back)
        CalendarAddPage(add, saving, host, actions, openConnectedServices, back)
    } else {
        CalendarsList(ui, host, actions, openConnectedServices, onBack)
    }
}

@Composable
private fun CalendarsList(ui: CalendarsUi?, host: SidecarHostState, actions: CalendarsActions, openConnectedServices: () -> Unit, onBack: () -> Unit) {
    var removing by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf("") }
    val idle = ui != null && ui.actId.isEmpty()
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read, host,
        empty = stringResource(R.string.calendar_links_empty),
        failed = stringResource(R.string.calendar_links_failed),
        notAllowed = stringResource(R.string.calendar_links_refused),
    )
    val intro = stringResource(R.string.calendar_add_intro)
    val full = stringResource(R.string.calendar_add_full)
    val notice = ui?.let { calendarNotice(it) }
    val events = ui?.let { eventsWords(it, host) }
    KitScreen(
        title = stringResource(R.string.calendar_links_title),
        onBack = onBack,
        primary = if (ui?.canAdd == true) KitAction(stringResource(R.string.calendar_add), enabled = idle, onClick = actions::openAdd) else null,
    ) {
        KitColumn {
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                }
            }
            note(intro)
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                rows(ui.calendars, { "calendar:" + it.key }) { calendar ->
                    CalendarRow(calendar, busy = ui.actKey == calendar.key, idle, actions, openConnectedServices) { removing = calendar.key }
                }
                // there are as many as there can be
                if (!ui.canAdd) note(full)
            }
            if (ui != null && events != null && ui.calendars.isNotEmpty() && read.shown.body == KitBody.Content) {
                calendarEvents(ui, events, actions) { opened = it }
            }
        }
    }
    ui?.calendars?.firstOrNull { it.key == removing }?.let { calendar ->
        KitConfirm(
            title = stringResource(R.string.calendar_remove_title, pageName(calendar.label)),
            body = calendarRemoval(calendar),
            confirm = KitAction(stringResource(R.string.remove), danger = true, enabled = idle) {
                removing = ""
                actions.remove(calendar.key)
            },
            onDismiss = { removing = "" },
        )
    }
    ui?.events?.firstOrNull { it.key == opened }?.let { event ->
        KitSheet(
            title = calendarEventTitle(event),
            onDismiss = { opened = "" },
            foot = { KitButton(KitAction(stringResource(R.string.done)) { opened = "" }, KitWeight.Secondary, fill = true) },
        ) { CalendarEventContent(event) }
    }
}

@Composable
private fun CalendarRow(
    calendar: CalendarUi,
    busy: Boolean,
    idle: Boolean,
    actions: CalendarsActions,
    openConnectedServices: () -> Unit,
    onRemove: () -> Unit,
) {
    val menu = listOfNotNull(
        if (calendar.stateId == Sdk.SidecarCalendarNeedsConnection) {
            KitAction(stringResource(R.string.settings_connected_services), enabled = idle, onClick = openConnectedServices)
        } else null,
        if (calendar.canSetAgain) KitAction(stringResource(R.string.calendar_row_set_again), enabled = idle) { actions.setAgain(calendar.key) } else null,
        if (calendar.writable && !calendar.isDefault) {
            KitAction(stringResource(R.string.calendar_add_default), enabled = idle) { actions.setDefault(calendar.key) }
        } else null,
        KitAction(stringResource(R.string.remove), danger = true, enabled = idle, onClick = onRemove),
    )
    KitRow(
        title = calendar.label,
        supporting = calendarLine(calendar),
        end = if (busy) KitEnd.Busy(calendar.label) else KitEnd.Menu(menu, calendar.label),
    )
}

/** The words of the events, read where the page is composed. */
private class EventsWords(
    val title: String,
    val read: KitReadWords,
    val days: List<Pair<String, List<CalendarEventUi>>>,
    val truncated: String,
    val later: String,
    val change: String,
)

@Composable
private fun eventsWords(ui: CalendarsUi, host: SidecarHostState): EventsWords {
    val context = LocalContext.current
    return EventsWords(
        title = stringResource(R.string.calendar_events_title),
        read = pageWords(
            ui.eventsRead, host,
            empty = stringResource(R.string.calendar_events_empty, ui.dayCount),
            failed = stringResource(R.string.calendar_events_failed),
            unavailable = stringResource(R.string.calendar_events_unavailable),
        ),
        days = calendarDays(ui.events).map { (day, events) -> calendarDayWords(context, day) to events },
        truncated = stringResource(R.string.calendar_events_truncated),
        later = stringResource(R.string.calendar_events_later),
        change = stringResource(R.string.calendar_events_change_note),
    )
}

/** The events of the coming days, each day under its name. Here an event is only read. */
private fun KitColumnScope.calendarEvents(ui: CalendarsUi, words: EventsWords, actions: CalendarsActions, onOpen: (String) -> Unit) {
    title(words.title, key = "events-title")
    read(ui.eventsRead.shown, words.read, onRetry = actions::refresh, key = "events", inCard = true) {
        words.days.forEach { (day, events) ->
            title(day, key = "day:" + events.first().day)
            rows(events, { "event:" + it.key }) { event ->
                KitRow(
                    title = calendarEventTitle(event),
                    supporting = calendarEventLine(event, namesCalendar = 1 < ui.calendars.size),
                    end = KitEnd.Go(),
                    onClick = { onOpen(event.key) },
                )
            }
        }
        if (ui.truncated) note(words.truncated)
    }
    if (ui.canShowLater || ui.showingLater) {
        block("later") { KitButton(KitAction(words.later, onClick = actions::showLater), KitWeight.Secondary, fill = true, busy = ui.showingLater) }
    }
    note(words.change)
}

/** One event, as text alone: whoever sent the invitation wrote it. */
@Composable
internal fun CalendarEventContent(event: CalendarEventUi) {
    KitGroup {
        calendarEventFacts(event).forEach { (label, value) -> KitRow(title = label, end = KitEnd.Value(value)) }
    }
    if (event.notes.isNotEmpty()) {
        KitSectionTitle(stringResource(R.string.settings_calendar_description), Modifier.padding(top = KitSpace.l))
        KitCode(event.notes, words = true)
    }
}
