package com.bringyour.network.ui.bot.run

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.provider.CalendarContract
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.settings.calendars.CalendarEventUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The events that an agent proposed (DESIGN-COMPUTE.md 23.11): each has Add
 * and No, Add hands it to the person's calendar app, and nobody is invited.
 * What an answer means and when it may be given is the sdk's, and its tests'.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS")
class CalendarOfferTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val actions = object : CalendarOfferActions {
        override fun add(id: String) { asked += "add $id" }
        override fun decline(id: String) { asked += "decline $id" }
        override fun undo(id: String) { asked += "undo $id" }
        override fun opened(id: String) { asked += "opened $id" }
        override fun notOpened(id: String) { asked += "not opened $id" }
    }

    private val dentist = CalendarOfferEventUi(
        event = CalendarEventUi(
            key = "e1", calendarLabel = "", title = "Dentist, see https://clinic.example", day = "2031-01-06", lastDay = "2031-01-06", allDay = false,
            startMillis = START, endMillis = START + 1_800_000, repeats = false, place = "3 Mill Lane", notes = "Bring the letter.",
        ),
        zone = "Europe/Paris", fitsSheet = true, canAdd = true, canDecline = true,
    )
    private val file = CalendarOfferFile(1, "e1", "event.ics", "BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n")

    private var ui by mutableStateOf(CalendarOfferUi(listOf(dentist)))

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)
    private fun text(@StringRes id: Int, vararg values: Any) = compose.onNodeWithText(words(id, *values))
    private fun show() = compose.setContent { URNetworkTheme { CalendarOfferCards(ui, actions) } }
    private fun change(offered: CalendarOfferEventUi) = compose.runOnIdle { ui = CalendarOfferUi(listOf(offered)) }
    private fun started(): Intent? = shadowOf(application).nextStartedActivity

    /** A page to open from, and the file provider started with the app, as on a phone: it would keep the folders of the test before. */
    private fun page(): Activity {
        // the manifest's entry: it grants the uri permissions that FileProvider insists on
        val provider = application.packageManager.resolveContentProvider(application.packageName + ".fileprovider", 0)
        Robolectric.buildContentProvider(FileProvider::class.java).create(provider)
        return Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    @Test
    fun anEventIsShownWholeWithAddAndNo() {
        ui = CalendarOfferUi(listOf(dentist.copy(people = listOf("Sam", "dana@example.org"))))
        show()
        // the agent's words are text, whatever they look like
        for (said in listOf(dentist.event.title, dentist.event.place, dentist.event.notes)) compose.onNodeWithText(said).assertExists().assertHasNoClickAction()
        text(R.string.calendar_offer_people, "Sam and dana@example.org").assertExists()
        text(R.string.no).performClick()
        text(R.string.add).performClick()
        compose.runOnIdle { assertEquals(listOf("decline e1", "add e1"), asked) }
        assertNull("nothing opens before the sdk gives the event", started())
    }

    @Test
    fun whatWasAnsweredIsSaidInPlaceOfTheButtons() {
        show()
        change(dentist.copy(stateId = Sdk.SidecarCalendarOfferOpened))
        text(R.string.calendar_offer_opened).assertExists()
        text(R.string.calendar_offer_open_again).performClick()
        change(dentist.copy(stateId = Sdk.SidecarCalendarOfferAdded, canAdd = false, canDecline = false))
        text(R.string.calendar_offer_added).assertExists()
        for (button in listOf(R.string.add, R.string.no, R.string.calendar_offer_undo)) text(button).assertDoesNotExist()
        change(dentist.copy(stateId = Sdk.SidecarCalendarOfferDeclined, canAdd = false, canDecline = false, canUndo = true))
        text(R.string.calendar_offer_declined).assertExists()
        text(R.string.calendar_offer_undo).performClick()
        compose.runOnIdle { assertEquals(listOf("add e1", "undo e1"), asked) }
    }

    @Test
    fun whyAnAnswerDidNotHoldIsSaidUnderTheEvent() {
        show()
        val sentences = listOf(
            Sdk.SidecarCalendarOfferErrorNotOpened to R.string.calendar_offer_not_opened,
            Sdk.SidecarStaleOffline to R.string.connected_apps_unconfirmed,
            "a newer reason" to R.string.calendar_offer_failed,
        )
        for ((id, sentence) in sentences) {
            change(dentist.copy(errorId = id))
            text(sentence).assertExists()
            // it can be tried again
            text(R.string.add).assertExists()
        }
    }

    @Test
    fun eachAddOpensOnceAndSaysThatItDid() {
        ui = CalendarOfferUi(listOf(dentist), file)
        show()
        compose.waitForIdle()
        assertEquals(Intent.ACTION_INSERT, started()?.action)
        // another state while the sdk hasn't heard of it is of the same Add
        compose.runOnIdle { ui = CalendarOfferUi(listOf(dentist.copy(errorId = Sdk.SidecarStaleOffline)), file) }
        compose.waitForIdle()
        assertNull(started())
        assertEquals(listOf("opened e1"), asked)
        // another Add of the same event is another number
        compose.runOnIdle { ui = CalendarOfferUi(listOf(dentist), file.copy(number = 2)) }
        compose.waitForIdle()
        assertEquals(Intent.ACTION_INSERT, started()?.action)
        assertEquals(listOf("opened e1", "opened e1"), asked)
    }

    @Test
    fun theSheetHasTheEventAndNobodyToInvite() {
        val sheet = checkNotNull(calendarSheet(dentist.copy(people = listOf("dana@example.org"), repeatRule = "FREQ=WEEKLY;COUNT=4")))
        assertEquals(CalendarContract.Events.CONTENT_URI, sheet.data)
        assertEquals(dentist.event.title, sheet.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals(START, sheet.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertEquals(START + 1_800_000, sheet.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
        assertEquals("Europe/Paris", sheet.getStringExtra(CalendarContract.Events.EVENT_TIMEZONE))
        assertEquals("FREQ=WEEKLY;COUNT=4", sheet.getStringExtra(CalendarContract.Events.RRULE))
        // a calendar app sends an invitation to everybody that this names
        assertFalse(sheet.hasExtra(Intent.EXTRA_EMAIL))
        assertFalse(sheet.extras.toString().contains("dana@example.org"))
    }

    @Test
    fun wholeDaysAreTheSameDaysInEveryZone() {
        val days = dentist.copy(event = dentist.event.copy(allDay = true, day = "2031-01-06", lastDay = "2031-01-07", startMillis = 0, endMillis = 0))
        val sheet = checkNotNull(calendarSheet(days))
        assertTrue(sheet.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false))
        assertEquals("UTC", sheet.getStringExtra(CalendarContract.Events.EVENT_TIMEZONE))
        // Jan 6 at 00:00 UTC, to the day after the last
        assertEquals(1_925_424_000_000L, sheet.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertEquals(1_925_424_000_000L + 2 * 86_400_000L, sheet.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
    }

    @Test
    fun whatTheSheetWouldLoseGoesAsAFile() {
        assertNull(calendarSheet(dentist.copy(fitsSheet = false)))
        assertNull("a sheet has no place for a reminder", calendarSheet(dentist.copy(reminds = true)))
        val page = page()
        assertTrue(runBlocking { openCalendarEvent(page, dentist.copy(reminds = true), file) })
        val opened = checkNotNull(started())
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals("text/calendar", opened.type)
        assertEquals("content", opened.data?.scheme)
        assertTrue(opened.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(file.content, checkNotNull(application.contentResolver.openInputStream(checkNotNull(opened.data))).use { it.readBytes().decodeToString() })
    }

    @Test
    fun aPhoneWithNoCalendarAppSaysSo() {
        val page = page()
        shadowOf(application).checkActivities(true)
        assertFalse(runBlocking { openCalendarEvent(page, dentist, file) })
        ui = CalendarOfferUi(listOf(dentist), file)
        show()
        compose.waitUntil { asked.isNotEmpty() }
        assertEquals(listOf("not opened e1"), asked)
    }

    private companion object {
        // Mon, Jan 6, 2031, 09:00 UTC
        const val START = 1_925_456_400_000L
    }
}
