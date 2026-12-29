package com.bringyour.network.ui.settings.calendars

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarCalendarAdd
import com.bringyour.sdk.SidecarCalendarEvent
import com.bringyour.sdk.SidecarCalendarsSnapshot
import com.bringyour.sdk.SidecarCalendarsViewController
import com.bringyour.sdk.SidecarCalendarsViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import java.util.TimeZone

/** Settings > Calendars (sdk, sidecar_calendars_view_controller.go). */
@Immutable
internal data class CalendarsUi(
    val read: PageRead,
    val calendars: List<CalendarUi> = emptyList(),
    val canAdd: Boolean = false,
    // null while none is being added
    val add: CalendarAddUi? = null,
    val eventsRead: PageRead,
    val events: List<CalendarEventUi> = emptyList(),
    // so many days from today on are shown
    val dayCount: Long = 0,
    val canShowLater: Boolean = false,
    val showingLater: Boolean = false,
    val truncated: Boolean = false,
    // an Sdk.SidecarCalendarAct*, and the calendar it is of
    val actId: String = "",
    val actKey: String = "",
    // an Sdk.SidecarCalendarNotice*, with the calendar's name
    val noticeId: String = "",
    val noticeName: String = "",
    val noticeErrorId: String = "",
)

/** A calendar that agents may use. [label] is the person's name for it, which agents use too. */
@Immutable
internal data class CalendarUi(
    val key: String,
    val label: String,
    // its own name and its server, "" where the label says it
    val calendar: String = "",
    val host: String = "",
    // an Sdk.SidecarCalendarForm*
    val formId: String = Sdk.SidecarCalendarFormCaldav,
    val writable: Boolean = false,
    val isDefault: Boolean = false,
    // an Sdk.SidecarCalendar* state, "" while it is reached
    val stateId: String = "",
    // each device reaches it over its own connection, not through the network
    val ownConnection: Boolean = false,
)

/** An event. Its words are other people's: plain text, whatever is in it. The days are as "2026-12-26". */
@Immutable
internal data class CalendarEventUi(
    val key: String,
    val calendarLabel: String,
    val title: String,
    val day: String,
    val lastDay: String,
    val allDay: Boolean = false,
    // 0 for whole days
    val startMillis: Long = 0,
    val endMillis: Long = 0,
    val repeats: Boolean = false,
    val place: String = "",
    val organizer: String = "",
    val peopleCount: Long = 0,
    val notes: String = "",
    val declined: Boolean = false,
) {
    // it is somebody's day, and belongs in no log
    override fun toString(): String = "CalendarEventUi"
}

@Immutable
internal data class CalendarAccountUi(val key: String, val label: String, val accountName: String)

/** A calendar that the server has. */
@Immutable
internal data class CalendarFoundUi(val key: String, val name: String, val writable: Boolean = false, val shared: Boolean = false)

/** The calendar that is being added. It says that a password is held, and never the password. */
@Immutable
internal data class CalendarAddUi(
    // an Sdk.SidecarCalendarStep*
    val stepId: String,
    val formIds: List<String> = emptyList(),
    val formId: String = "",
    val setAgain: Boolean = false,
    val address: String = "",
    val username: String = "",
    val hasSecret: Boolean = false,
    val accountsRead: PageRead,
    val accounts: List<CalendarAccountUi> = emptyList(),
    val accountKey: String = "",
    val canCheck: Boolean = false,
    val checking: Boolean = false,
    // an Sdk.SidecarCalendarError*
    val errorId: String = "",
    val host: String = "",
    val hosts: List<String> = emptyList(),
    val keyHex: String = "",
    val found: List<CalendarFoundUi> = emptyList(),
    val foundKey: String = "",
    // an Sdk.SidecarCalendarReach*
    val reachId: String = "",
    val label: String = "",
    // an Sdk.SidecarCalendarLabel*
    val labelErrorId: String = "",
    val canBeDefault: Boolean = false,
    val isDefault: Boolean = false,
    val canSave: Boolean = false,
    // the network or the device's own connection is the person's to choose
    val canChooseConnection: Boolean = false,
    val ownConnection: Boolean = false,
    // an Sdk.SidecarCalendarOver*, how the check reached the server
    val overId: String = "",
) {
    val isAccount: Boolean get() = formId == Sdk.SidecarCalendarFormGoogle || formId == Sdk.SidecarCalendarFormMicrosoft

    override fun toString(): String = "CalendarAddUi($stepId)"
}

internal class CalendarsController(private val controller: SidecarCalendarsViewController) : KitController<SidecarCalendarsSnapshot, CalendarsUi> {
    init {
        // a day begins where the person is. A change of the zone comes over a background, which opens another controller
        val zone = TimeZone.getDefault()
        controller.setTimeZone(zone.id, zone.getOffset(System.currentTimeMillis()) / 1000L)
    }

    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarCalendarsViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarCalendarsSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarCalendarsSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarCalendarsSnapshot, previous: CalendarsUi?): CalendarsUi = calendarsUi(snapshot)
    override fun close() = controller.close()
}

private fun calendarsUi(snapshot: SidecarCalendarsSnapshot) = CalendarsUi(
    read = snapshot.read.toPage(),
    calendars = snapshot.calendars.let { rows ->
        sdkValues(rows.len(), rows::get) { CalendarUi(it.key, it.label, it.calendar, it.host, it.formId, it.writable, it.isDefault, it.stateId, it.ownConnection) }
    },
    canAdd = snapshot.canAdd,
    add = snapshot.add?.let(::calendarAddUi),
    eventsRead = snapshot.eventsRead.toPage(),
    events = snapshot.events.let { rows -> sdkValues(rows.len(), rows::get, ::calendarEventUi) },
    dayCount = snapshot.dayCount,
    canShowLater = snapshot.canShowLater,
    showingLater = snapshot.showingLater,
    truncated = snapshot.truncated,
    actId = snapshot.actId,
    actKey = snapshot.actKey,
    noticeId = snapshot.noticeId,
    noticeName = snapshot.noticeName,
    noticeErrorId = snapshot.noticeErrorId,
)

private fun calendarEventUi(event: SidecarCalendarEvent) = CalendarEventUi(
    key = event.key,
    calendarLabel = event.calendarLabel,
    title = event.title,
    day = event.day,
    lastDay = event.lastDay,
    allDay = event.allDay,
    startMillis = event.startMillis,
    endMillis = event.endMillis,
    repeats = event.repeats,
    place = event.place,
    organizer = event.organizer,
    peopleCount = event.peopleCount,
    notes = event.notes,
    declined = event.declined,
)

private fun calendarAddUi(add: SidecarCalendarAdd) = CalendarAddUi(
    stepId = add.stepId,
    formIds = add.formIds.let { ids -> sdkValues(ids.len(), ids::get) { it } },
    formId = add.formId,
    setAgain = add.isSetAgain,
    address = add.address,
    username = add.username,
    hasSecret = add.hasSecret,
    accountsRead = add.accountsRead.toPage(),
    accounts = add.accounts.let { rows -> sdkValues(rows.len(), rows::get) { CalendarAccountUi(it.key, it.label, it.accountName) } },
    accountKey = add.accountKey,
    canCheck = add.canCheck,
    checking = add.checking,
    errorId = add.errorId,
    host = add.host,
    hosts = add.hosts.let { hosts -> sdkValues(hosts.len(), hosts::get) { it } },
    keyHex = add.keyHex,
    found = add.found.let { rows -> sdkValues(rows.len(), rows::get) { CalendarFoundUi(it.key, it.name, it.writable, it.isShared) } },
    foundKey = add.foundKey,
    reachId = add.reachId,
    label = add.label,
    labelErrorId = add.labelErrorId,
    canBeDefault = add.canBeDefault,
    isDefault = add.isDefault,
    canSave = add.canSave,
    canChooseConnection = add.canChooseConnection,
    ownConnection = add.ownConnection,
    overId = add.overId,
)
