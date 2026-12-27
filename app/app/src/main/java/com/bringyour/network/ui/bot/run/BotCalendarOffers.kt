package com.bringyour.network.ui.bot.run

import android.content.Context
import android.content.Intent
import android.icu.text.ListFormatter
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import com.bringyour.network.ActivityStart
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.files.BotFileShareCache
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitDecision
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.settings.calendars.CalendarEventUi
import com.bringyour.network.ui.settings.calendars.calendarDayWords
import com.bringyour.network.ui.settings.calendars.calendarEventTitle
import com.bringyour.network.ui.settings.calendars.calendarTimeWords
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarCalendarOfferEvent
import com.bringyour.sdk.SidecarCalendarOfferSnapshot
import com.bringyour.sdk.SidecarCalendarOfferViewController
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The events that an agent proposed and no linked calendar took (sdk, sidecar_calendar_offer_view_controller.go). */
@Immutable
internal data class CalendarOfferUi(val events: List<CalendarOfferEventUi>, val file: CalendarOfferFile? = null)

/** One of them. What [event] says is the agent's, and so are the [people]: plain text. */
@Immutable
internal data class CalendarOfferEventUi(
    val event: CalendarEventUi,
    // an Sdk.SidecarCalendarOffer* state
    val stateId: String = Sdk.SidecarCalendarOfferOpen,
    val people: List<String> = emptyList(),
    // for the calendar app's own sheet: the zone, the whole rule of one that repeats, and whether the sheet takes all of the event
    val zone: String = "",
    val repeatRule: String = "",
    val fitsSheet: Boolean = false,
    val reminds: Boolean = false,
    val canAdd: Boolean = false,
    val canDecline: Boolean = false,
    val canUndo: Boolean = false,
    // an Sdk.SidecarCalendarOfferError* value or Sdk.SidecarStaleOffline
    val errorId: String = "",
) {
    val id: String get() = event.key

    override fun toString(): String = "CalendarOfferEventUi($stateId)"
}

/** The event that is opened now, as a file. Another [number] is another Add. */
@Immutable
internal data class CalendarOfferFile(val number: Long, val eventId: String, val name: String, val content: String) {
    override fun toString(): String = "CalendarOfferFile($number)"
}

internal interface CalendarOfferActions {
    fun add(id: String) = Unit
    fun decline(id: String) = Unit
    fun undo(id: String) = Unit

    // whether a calendar app took the file that Add gave
    fun opened(id: String) = Unit
    fun notOpened(id: String) = Unit
}

/** Opens the controller of a row's events, by its offer. Whoever opens the page closes it. */
internal fun interface BotCalendarOffers {
    fun open(offer: String): SidecarPage<*, SidecarCalendarOfferViewController, CalendarOfferUi>
}

internal fun botCalendarOffers(scope: CoroutineScope, host: SidecarHost, access: SidecarSdkAccess) = BotCalendarOffers { offer ->
    sidecarPage(scope, host, access, { sidecar, api -> sidecar.openCalendarOfferViewController(api, offer) }, ::calendarOfferController)
}

internal fun calendarOfferController(controller: SidecarCalendarOfferViewController) = object : KitController<SidecarCalendarOfferSnapshot, CalendarOfferUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarCalendarOfferSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarCalendarOfferSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarCalendarOfferSnapshot, previous: CalendarOfferUi?) = CalendarOfferUi(
        events = sdkValues(snapshot.events.len(), snapshot.events::get) { it.toUi() },
        file = snapshot.file?.let { CalendarOfferFile(it.number, it.eventId, it.name, it.content) },
    )
}

private fun SidecarCalendarOfferEvent.toUi() = CalendarOfferEventUi(
    event = CalendarEventUi(
        key = id,
        calendarLabel = "",
        title = title,
        day = if (allDay) day else dayHere(startMillis),
        // the end is the first moment after it
        lastDay = if (allDay) lastDay else dayHere(maxOf(startMillis, endMillis - 1)),
        allDay = allDay,
        startMillis = startMillis,
        endMillis = endMillis,
        repeats = repeats,
        place = place,
        notes = notes,
    ),
    stateId = stateId,
    people = sdkValues(people.len(), people::get) { it },
    zone = zone,
    repeatRule = repeatRule,
    fitsSheet = fitsSheet,
    reminds = remindMinutes.len() != 0L,
    canAdd = canAdd,
    canDecline = canDecline,
    canUndo = canUndo,
    errorId = errorId,
)

// a moment's day is this phone's. Whole days are days anywhere, and stay as they are
private fun dayHere(atMillis: Long): String = Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

/** The cards of one row, over a controller that lasts as long as the row is on the screen. [instead] stands there until it has read. */
@Composable
internal fun CalendarOffer(offers: BotCalendarOffers, offer: String, instead: @Composable () -> Unit) {
    val page = remember(offers, offer) { offers.open(offer) }
    DisposableEffect(page) { onDispose(page::close) }
    val ui = page.shown()
    val actions = remember(page) {
        object : CalendarOfferActions {
            override fun add(id: String) { page.controller?.add(id) }
            override fun decline(id: String) { page.controller?.decline(id) }
            override fun undo(id: String) { page.controller?.undo(id) }
            override fun opened(id: String) { page.controller?.fileOpened(id) }
            override fun notOpened(id: String) { page.controller?.fileNotOpened(id) }
        }
    }
    if (ui == null) instead() else CalendarOfferCards(ui, actions)
}

@Composable
internal fun CalendarOfferCards(ui: CalendarOfferUi, actions: CalendarOfferActions) {
    val context = LocalContext.current
    ui.file?.let { file ->
        // each Add opens once
        LaunchedEffect(file.number) {
            val event = ui.events.firstOrNull { it.id == file.eventId } ?: return@LaunchedEffect
            if (openCalendarEvent(context, event, file)) actions.opened(event.id) else actions.notOpened(event.id)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        ui.events.forEach { CalendarOfferCard(it, actions) }
    }
}

/** One event with Add and No. ur puts it into no calendar: the person saves it in their calendar app, or not. */
@Composable
private fun CalendarOfferCard(offered: CalendarOfferEventUi, actions: CalendarOfferActions) {
    val context = LocalContext.current
    val event = offered.event
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        Text(calendarEventTitle(event), style = KitType.body.merge(writtenText), color = TextPrimary)
        val time = kitFacts(
            // its time names the days where they are more than one
            if (event.day == event.lastDay) calendarDayWords(context, event.day) else null,
            calendarTimeWords(context, event),
            if (event.repeats) stringResource(R.string.calendar_events_repeats) else null,
        )
        Text(time.orEmpty(), style = KitType.detail, color = TextMuted)
        if (event.place.isNotEmpty()) Text(event.place, style = KitType.detail.merge(writtenText), color = TextMuted)
        if (event.notes.isNotEmpty()) OfferNotes(offered.id, event.notes)
        if (offered.people.isNotEmpty()) {
            val people = ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(offered.people.map(::pageName))
            KitNote(stringResource(R.string.calendar_offer_people, people))
        }
        OfferAnswer(offered, actions)
    }
}

/** The first lines of what the agent wrote about it, and the rest with a tap. */
@Composable
private fun OfferNotes(id: String, notes: String) {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var cut by remember(notes) { mutableStateOf(false) }
    Text(
        notes.trimEnd(),
        Modifier.fillMaxWidth().expands(cut || open, open) { open = !open },
        style = KitType.detail.merge(writtenText),
        color = TextPrimary,
        maxLines = if (open) Int.MAX_VALUE else NOTES_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!open) cut = it.hasVisualOverflow },
    )
}

@Composable
private fun OfferAnswer(offered: CalendarOfferEventUi, actions: CalendarOfferActions) {
    val said = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (offered.stateId) {
        Sdk.SidecarCalendarOfferAdded -> KitNote(stringResource(R.string.calendar_offer_added), said)
        Sdk.SidecarCalendarOfferOpened -> KitNote(stringResource(R.string.calendar_offer_opened), said)
        Sdk.SidecarCalendarOfferDeclined -> KitNote(stringResource(R.string.calendar_offer_declined), said)
    }
    when (offered.errorId) {
        "" -> {}
        Sdk.SidecarCalendarOfferErrorNotOpened -> KitNote(stringResource(R.string.calendar_offer_not_opened), said, KitTone.Danger)
        Sdk.SidecarStaleOffline -> KitNote(stringResource(R.string.connected_apps_unconfirmed), said, KitTone.Danger)
        else -> KitNote(stringResource(R.string.calendar_offer_failed), said, KitTone.Danger)
    }
    val add = if (!offered.canAdd) null else {
        KitAction(stringResource(if (offered.stateId == Sdk.SidecarCalendarOfferOpened) R.string.calendar_offer_open_again else R.string.add)) { actions.add(offered.id) }
    }
    val answers = Modifier.padding(top = KitSpace.xs)
    when {
        offered.canUndo -> KitButton(KitAction(stringResource(R.string.calendar_offer_undo)) { actions.undo(offered.id) }, KitWeight.Secondary, answers)
        add != null && offered.canDecline -> KitDecision(refuse = KitAction(stringResource(R.string.no)) { actions.decline(offered.id) }, accept = add, answers)
        add != null -> KitButton(add, KitWeight.Secondary, answers)
    }
}

/**
 * Hands the event to the person's calendar app, whose own sheet the person
 * saves or closes. Where that sheet would lose a part of it, or no app has
 * one, the whole event goes as a file. False where nothing on this phone takes it.
 */
internal suspend fun openCalendarEvent(context: Context, offered: CalendarOfferEventUi, file: CalendarOfferFile): Boolean {
    calendarSheet(offered)?.let { if (starts(context, it)) return true }
    val uri = try {
        withContext(Dispatchers.IO) {
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", BotFileShareCache.stage(context, file.name, file.content.toByteArray()))
        }
    } catch (_: IOException) {
        return false
    } catch (_: IllegalStateException) {
        return false
    }
    return starts(context, Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/calendar").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

/**
 * The calendar app's sheet, filled from the event; null for one that it can't
 * take whole, as it has no place for a reminder. Whom the agent named stays
 * out: a sheet that has them invites them.
 */
internal fun calendarSheet(offered: CalendarOfferEventUi): Intent? {
    val event = offered.event
    if (!offered.fitsSheet || offered.reminds) return null
    val begin = if (event.allDay) startOfDay(event.day, plusDays = 0) else event.startMillis
    // the sheet wants the day after the last one
    val end = if (event.allDay) startOfDay(event.lastDay, plusDays = 1) else event.endMillis
    return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, event.title)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, event.place)
        .putExtra(CalendarContract.Events.DESCRIPTION, event.notes)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, event.allDay)
        .apply {
            // whole days are the calendar's UTC days, wherever the phone is
            val zone = if (event.allDay) "UTC" else offered.zone
            if (zone.isNotEmpty()) putExtra(CalendarContract.Events.EVENT_TIMEZONE, zone)
            if (offered.repeatRule.isNotEmpty()) putExtra(CalendarContract.Events.RRULE, offered.repeatRule)
        }
}

private fun startOfDay(day: String, plusDays: Long): Long =
    LocalDate.parse(day).plusDays(plusDays).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun starts(context: Context, intent: Intent): Boolean = ActivityStart.start(context, intent, ActivityStart.logRefusal("a proposed event"))

private const val NOTES_LINES = 3
