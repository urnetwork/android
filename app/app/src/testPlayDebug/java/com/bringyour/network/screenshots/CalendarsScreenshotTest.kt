package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.calendars.CalendarAccountUi
import com.bringyour.network.ui.settings.calendars.CalendarAddUi
import com.bringyour.network.ui.settings.calendars.CalendarEventContent
import com.bringyour.network.ui.settings.calendars.CalendarEventUi
import com.bringyour.network.ui.settings.calendars.CalendarFoundUi
import com.bringyour.network.ui.settings.calendars.CalendarUi
import com.bringyour.network.ui.settings.calendars.CalendarsActions
import com.bringyour.network.ui.settings.calendars.CalendarsFrame
import com.bringyour.network.ui.settings.calendars.CalendarsUi
import com.bringyour.network.ui.settings.calendars.calendarEventTitle
import com.bringyour.network.ui.settings.calendars.calendarRemoval
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Calendars, drawn from invented calendars: the list with its events, one event, adding one, and taking one away. */
class CalendarsScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))

    // in an earlier year, so that a day is drawn with its whole date
    private val events = listOf(
        CalendarEventUi("1", "work", "Planning", "2025-03-03", "2025-03-03", startMillis = 1_740_996_000_000, endMillis = 1_740_999_600_000, repeats = true,
            place = "Room 2", organizer = "Mara", peopleCount = 4, notes = "What we do in March.\nBring the numbers of last month."),
        CalendarEventUi("2", "family", "Dinner with Alex", "2025-03-03", "2025-03-03", startMillis = 1_741_021_200_000, endMillis = 1_741_028_400_000, declined = true),
        CalendarEventUi("3", "work", "Trip to the coast", "2025-03-04", "2025-03-06", allDay = true),
    )

    private val calendars = CalendarsUi(
        content,
        listOf(
            CalendarUi("w", "work", "Work", "caldav.example.com", writable = true, isDefault = true),
            CalendarUi("f", "family", "Family", "caldav.icloud.com", writable = true, stateId = Sdk.SidecarCalendarRejected),
            CalendarUi("h", "holidays", host = "ics.example.com", formId = Sdk.SidecarCalendarFormIcs),
        ),
        canAdd = true, eventsRead = content, events = events, dayCount = 30, canShowLater = true,
    )

    private val details = CalendarAddUi(Sdk.SidecarCalendarStepDetails, formId = Sdk.SidecarCalendarFormCaldav, accountsRead = content)

    private val review = details.copy(
        stepId = Sdk.SidecarCalendarStepReview, hasSecret = true, host = "caldav.icloud.com", hosts = listOf("caldav.icloud.com", "p42-caldav.icloud.com"),
        found = listOf(CalendarFoundUi("1", "Home", writable = true), CalendarFoundUi("2", "Family", writable = true, shared = true), CalendarFoundUi("3", "Holidays")),
        foundKey = "1", reachId = Sdk.SidecarCalendarReachIcloud, label = "home", canBeDefault = true, canSave = true,
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun calendars() = page("calendars-compact", calendars)

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun calendarsLight() = page("calendars-light-compact", calendars, light = true)

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun calendarsExpanded() = page("calendars-expanded", calendars.copy(noticeId = Sdk.SidecarCalendarNoticeSaved, noticeName = "family"))

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun calendarsRightToLeft() = page("calendars-rtl", calendars)

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun noCalendar() = page("calendars-none-compact", CalendarsUi(PageRead(KitShown(KitBody.Empty)), canAdd = true, eventsRead = PageRead(KitShown(KitBody.Empty))))

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun kinds() = page(
        "calendar-add-kinds-compact",
        adding(
            CalendarAddUi(
                Sdk.SidecarCalendarStepForm, accountsRead = content,
                formIds = listOf(Sdk.SidecarCalendarFormGoogle, Sdk.SidecarCalendarFormMicrosoft, Sdk.SidecarCalendarFormCaldav, Sdk.SidecarCalendarFormIcs),
            ),
        ),
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun server() = page("calendar-add-server-compact", adding(details))

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun serverRefusedLight() = page(
        "calendar-add-server-refused-light-expanded",
        adding(details.copy(address = "caldav.icloud.com", username = "sam@example.com", hasSecret = true, errorId = Sdk.SidecarCalendarErrorRejected)),
        light = true,
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun account() = page(
        "calendar-add-account-compact",
        adding(
            details.copy(
                formId = Sdk.SidecarCalendarFormGoogle, canCheck = true, accountKey = "a",
                accounts = listOf(CalendarAccountUi("a", "google", "sam@example.com"), CalendarAccountUi("b", "google-2", "team@example.com")),
            ),
        ),
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun key() = page(
        "calendar-add-key-compact",
        adding(details.copy(stepId = Sdk.SidecarCalendarStepKey, host = "cloud.example.com", keyHex = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90")),
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun review() = page("calendar-add-review-compact", adding(review))

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun reviewLight() = page("calendar-add-review-light-expanded", adding(review), light = true)

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun reviewLargeFont() = page("calendar-add-review-large-font-compact", adding(review))

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun event() = draw("calendar-event-compact") {
        SheetOver(page = { Page(calendars) }) {
            KitSheetContent(
                calendarEventTitle(events[0]), foot = { KitButton(KitAction(stringResource(R.string.done)) {}, KitWeight.Secondary, fill = true) },
            ) { CalendarEventContent(events[0]) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun removing() = draw("calendar-remove-compact") {
        DialogOver(page = { Page(calendars) }) {
            KitConfirmContent(
                title = stringResource(R.string.calendar_remove_title, "family"),
                body = calendarRemoval(calendars.calendars[1]),
                confirm = KitAction(stringResource(R.string.remove), danger = true) {},
                onDismiss = {},
            )
        }
    }

    private fun adding(add: CalendarAddUi) = calendars.copy(add = add)

    private fun page(name: String, ui: CalendarsUi, light: Boolean = false) = draw(name, light) { Page(ui) }

    @Composable
    private fun Page(ui: CalendarsUi) = CalendarsFrame(ui, SidecarHostState.Online, object : CalendarsActions {}, openConnectedServices = {}, onBack = {})

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
