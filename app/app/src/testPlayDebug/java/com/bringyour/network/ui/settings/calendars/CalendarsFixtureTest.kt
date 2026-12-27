package com.bringyour.network.ui.settings.calendars

import android.app.Application
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The calendars' page over what it asked its controller for. What is checked and written is the controller's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class CalendarsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val zoneBefore = TimeZone.getDefault()
    private val content = PageRead(KitShown(KitBody.Content))
    private val work = CalendarUi("w", "work", "Work", "caldav.example.com", writable = true, isDefault = true)
    private val home = CalendarUi("h", "home", host = "caldav.icloud.com", writable = true)
    private val holidays = CalendarUi("f", "holidays", host = "ics.example.com", formId = Sdk.SidecarCalendarFormIcs)
    private val google = CalendarUi("g", "sam", formId = Sdk.SidecarCalendarFormGoogle, writable = true, stateId = Sdk.SidecarCalendarNeedsConnection)
    private var ui by mutableStateOf<CalendarsUi?>(CalendarsUi(content, listOf(work, home, holidays, google), canAdd = true, eventsRead = content))
    private val asked = mutableListOf<String>()
    private lateinit var view: View
    private val secrets = mutableListOf<ByteArray?>()

    private val actions = object : CalendarsActions {
        override fun setDefault(key: String) = say("default $key")
        override fun remove(key: String) = say("remove $key")
        override fun openAdd() = say("add")
        override fun setAgain(key: String) = say("again $key")
        override fun back() = say("back")
        override fun closeAdd() = say("close")
        override fun check(address: String, username: String, secret: ByteArray?) {
            secrets += secret?.copyOf()
            say("check $address $username")
        }
        override fun confirmKey(keyHex: String) = say("key $keyHex")
        override fun setName(name: String) = say("name $name")
        override fun save() = say("save")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @After
    fun zone() = TimeZone.setDefault(zoneBefore)

    private fun open() = compose.setContent {
        view = LocalView.current
        URNetworkTheme { CalendarsFrame(ui, SidecarHostState.Online, actions, openConnectedServices = { say("services") }, onBack = { say("leave") }) }
    }

    private fun show(next: CalendarsUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun adding(add: CalendarAddUi) = ui!!.copy(add = add)

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    // the password's field is Android's own
    private fun View.field(): EditText? = when (this) {
        is EditText -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).field() }
        else -> null
    }

    private fun password(): EditText = checkNotNull(view.rootView.field()) { "no field" }

    private fun assertPassword(expected: String) = compose.runOnIdle { assertEquals(expected, password().text.toString()) }

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    private val details = CalendarAddUi(Sdk.SidecarCalendarStepDetails, formId = Sdk.SidecarCalendarFormCaldav, accountsRead = content)

    private val review = details.copy(
        stepId = Sdk.SidecarCalendarStepReview, hasSecret = true, host = "caldav.icloud.com", hosts = listOf("caldav.icloud.com", "p42-caldav.icloud.com"),
        found = listOf(CalendarFoundUi("1", "Home", writable = true), CalendarFoundUi("2", "Family", writable = true, shared = true)), foundKey = "1",
        reachId = Sdk.SidecarCalendarReachIcloud, label = "home", canBeDefault = true, canSave = true,
    )

    @Test
    fun aCalendarOffersWhatItsKindHas() {
        open()
        // the default one takes new events already, and its password can be typed again
        compose.onNodeWithContentDescription("work").performClick()
        compose.onNodeWithText("Use for new events").assertDoesNotExist()
        button("Set up again").performClick()
        // an address that is only read takes none
        compose.onNodeWithContentDescription("holidays").performClick()
        compose.onNodeWithText("Use for new events").assertDoesNotExist()
        button("Set up again").performClick()
        // a connection is repaired where it was made
        compose.onNodeWithContentDescription("sam").performClick()
        compose.onNodeWithText("Set up again").assertDoesNotExist()
        button("Connected services").performClick()
        compose.onNodeWithContentDescription("home").performClick()
        button("Use for new events").performClick()
        assertAsked("again w", "again f", "services", "default h")
    }

    @Test
    fun oneIsRemovedOnlyAfterTheQuestion() {
        open()
        compose.onNodeWithContentDescription("home").performClick()
        button("Remove").performClick()
        compose.onNodeWithText("Remove home?").assertIsDisplayed()
        // its password outlives it
        compose.onNodeWithText("Its app password still works until you end it at", substring = true).assertIsDisplayed()
        button("Cancel").performClick()
        assertAsked()
        compose.onNodeWithContentDescription("home").performClick()
        button("Remove").performClick()
        button("Remove").performClick()
        assertAsked("remove h")
    }

    @Test
    fun whileOneIsChangedNothingElseIs() {
        open()
        show(ui!!.copy(actId = Sdk.SidecarCalendarActRemove, actKey = "h"))
        button("Add calendar").assertIsNotEnabled()
        compose.onNodeWithContentDescription("work").performClick()
        button("Remove").assertIsNotEnabled()
    }

    @Test
    fun aPasswordGoesInAsBytesAndLeavesTheFieldWhenTheSdkLetsGoOfIt() {
        open()
        show(adding(details))
        button("Continue").assertIsNotEnabled()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("caldav.icloud.com")
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("sam@example.com")
        button("Continue").assertIsNotEnabled()
        compose.runOnIdle { password().setText("abcd-efgh") }
        button("Continue").assertIsEnabled().performClick()
        assertAsked("check caldav.icloud.com sam@example.com")
        assertEquals("abcd-efgh", secrets.single()?.decodeToString())
        // a step on and back again it is still there
        show(adding(review))
        show(adding(details.copy(hasSecret = true)))
        assertPassword("abcd-efgh")
        // the page was hidden meanwhile
        show(adding(details))
        assertPassword("")
        button("Continue").assertIsNotEnabled()
    }

    @Test
    fun aRefusedPasswordSaysSoAndAnAddressIsNoPassword() {
        open()
        show(adding(details.copy(hasSecret = true, errorId = Sdk.SidecarCalendarErrorRejected)))
        compose.onNodeWithText("The server didn\u2019t accept the username or the password.").assertIsDisplayed()
        // a calendar at home: where it does work is said, not that it failed
        assertEquals(R.string.calendar_add_error_private_name, calendarError(Sdk.SidecarCalendarErrorPrivateName, Sdk.SidecarCalendarFormCaldav))
        show(adding(details.copy(formId = Sdk.SidecarCalendarFormIcs, hasSecret = true, errorId = Sdk.SidecarCalendarErrorRejected)))
        compose.onNodeWithText("The server didn\u2019t accept this address.").assertIsDisplayed()
        // a secret address needs neither a server nor a name
        compose.onNodeWithText("Server").assertDoesNotExist()
        button("Continue").assertIsEnabled()
    }

    @Test
    fun aServersOwnKeyIsConfirmedAsItWasShown() {
        open()
        show(adding(details.copy(stepId = Sdk.SidecarCalendarStepKey, host = "cloud.example.com", keyHex = "a1b2c3d4e5f6")))
        compose.onNodeWithText("a1b2 c3d4 e5f6").assertIsDisplayed()
        button("They are the same").performClick()
        assertAsked("key a1b2c3d4e5f6")
    }

    @Test
    fun theLastStepSaysWhatThePasswordOpensAndWhatTheNameBecomes() {
        open()
        show(adding(review))
        compose.onNodeWithText("This app password also opens your iCloud Mail and Contacts.", substring = true).assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("Our Family")
        show(adding(review.copy(label = "our-family")))
        compose.onNodeWithText("It will be called our-family.").assertExists()
        show(adding(review.copy(label = "", labelErrorId = Sdk.SidecarCalendarLabelInvalid, canSave = false)))
        compose.onNodeWithText("Use only the letters a to z, digits and dashes.").assertExists()
        button("Add").assertIsNotEnabled()
        show(adding(review))
        button("Add").performClick()
        assertAsked("name Our Family", "save")
    }

    @Test
    fun oneThatIsSavedCanBeLeftAndNotTakenBack() {
        open()
        show(adding(review).copy(actId = Sdk.SidecarCalendarActSave))
        compose.onNodeWithContentDescription("Back").performClick()
        assertAsked("close")
        show(adding(review))
        compose.onNodeWithContentDescription("Back").performClick()
        assertAsked("close", "back")
    }

    private val planning = CalendarEventUi(
        "e", "work", "Planning", "2025-03-03", "2025-03-03", startMillis = 1_740_996_000_000, endMillis = 1_740_999_600_000,
        place = "Room 2", organizer = "Mara", peopleCount = 4, notes = "See https://example.com",
    )

    @Test
    fun theDaysEventsAreListedAndHowOneIsChanged() {
        open()
        show(ui!!.copy(events = listOf(planning, planning.copy(key = "f", title = "")), dayCount = 30, canShowLater = true))
        compose.onNodeWithText("Planning").assertExists()
        // the time is the person's
        compose.onAllNodes(hasText("11:00", substring = true))[0].assertExists()
        compose.onNodeWithText("No title").assertExists()
        button("Show more days").assertIsEnabled()
        compose.onNodeWithText("To add, change or delete an event, ask an agent or use your calendar app.").assertExists()
        show(ui!!.copy(events = emptyList(), eventsRead = PageRead(KitShown(KitBody.Empty))))
        compose.onNodeWithText("No events in the next 30 days").assertExists()
    }

    @Test
    fun whatOthersWroteInAnEventLeadsNowhere() {
        compose.setContent { URNetworkTheme { Column { CalendarEventContent(planning) } } }
        for (words in listOf("Room 2", "Mara", "4", "See https://example.com")) compose.onNodeWithText(words, substring = true).assertExists()
        compose.onNode(hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun aDayIsNamedAsThePersonsClockHasIt() {
        val zone = ZoneId.of("Europe/Berlin")
        val today = LocalDate.of(2026, 3, 28)
        fun day(day: String) = calendarDayWords(application, day, zone, today)
        assertEquals("Today", day("2026-03-28"))
        // the night in which the clocks change is no day less
        assertEquals("Tomorrow", day("2026-03-29"))
        assertTrue(day("2026-03-30").startsWith("Monday, March 30"))
        assertEquals("someday", day("someday"))
        val whole = CalendarEventUi("1", "work", "Trip", "2025-03-03", "2025-03-05", allDay = true)
        assertTrue(calendarTimeWords(application, whole, zone).contains("5"))
        assertEquals("All day", calendarTimeWords(application, whole.copy(lastDay = "2025-03-03"), zone))
    }

    @Test
    fun everyReasonHasItsOwnWords() {
        val reasons = listOf("rejected", "address", "unanswered", "too_large", "max_count", "not_allowed", "connection", "gone", "failed")
        assertEquals(reasons.size, reasons.map { calendarError(it, Sdk.SidecarCalendarFormCaldav) }.distinct().size)
        assertEquals(R.string.calendar_add_error_failed, calendarError("made_up", ""))
    }

    @Test
    fun whatIsPrivateStandsInNoLog() {
        assertFalse(CalendarEventUi("e", "work", "Clinic", "2025-03-03", "2025-03-03").toString().contains("Clinic"))
        assertFalse(details.copy(address = "caldav.example.com", username = "sam").toString().contains("sam"))
        assertFalse(CalendarSecret().apply { type("abcd") }.toString().contains("abcd"))
    }

    @Test
    fun aCalendarOfARemovedDeviceIsOpenedToSetUpAgainOnce() {
        val shown = ui
        ui = null
        compose.setContent { URNetworkTheme { SetCalendarAgain("h", ui, actions) } }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), asked)
        compose.runOnIdle { ui = shown }
        compose.waitForIdle()
        assertEquals(listOf("again h"), asked)
        // the person closed its form, and a fresh answer came
        compose.runOnIdle { ui = null }
        compose.waitForIdle()
        compose.runOnIdle { ui = shown }
        compose.waitForIdle()
        assertEquals(listOf("again h"), asked)
    }
}
