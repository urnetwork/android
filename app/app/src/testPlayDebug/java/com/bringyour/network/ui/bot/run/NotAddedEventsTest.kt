package com.bringyour.network.ui.bot.run

import android.app.Application
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A call to add events that no linked calendar took: its row in the thread says so, by the events' names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS")
class NotAddedEventsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var opened = 0

    private fun words(id: Int) = application.getString(id)
    private fun more(count: Int) = compose.onNodeWithText(application.resources.getQuantityString(R.plurals.bridge_holds_more, count, count))

    private fun show(events: BotThreadNotAdded?, toCalendars: Boolean = true) = compose.setContent {
        val tool = BotThreadTool("calendar_add", state = Sdk.SidecarThreadToolDone, notAdded = events)
        val links = object : BotThreadLinks {
            override val calendars: (() -> Unit)? = if (toCalendars) ({ opened += 1 }) else null
        }
        URNetworkTheme { BotThreadRowContent(BotThreadRow("c", 1, Sdk.SidecarThreadTool, part = tool), "", links) { null } }
    }

    @Test
    fun theFirstThreeAreNamedAndTheRestCounted() {
        show(BotThreadNotAdded(5, listOf("Dentist", "Rent is due", "Call https://shop.example", "Flight home")))
        compose.onNodeWithText(words(R.string.calendar_not_added)).assertExists()
        compose.onNodeWithText(words(R.string.calendar_not_added_proposed)).assertExists()
        // the agent's words are text, whatever they look like
        for (title in listOf("Dentist", "Rent is due", "Call https://shop.example")) compose.onNodeWithText(title).assertExists().assertHasNoClickAction()
        compose.onNodeWithText("Flight home").assertDoesNotExist()
        more(2).assertExists()
        compose.onNodeWithText(words(R.string.calendar_links_title)).performClick()
        assertEquals(1, opened)
    }

    @Test
    fun eventsWithoutANameAreStillSaid() {
        show(BotThreadNotAdded(2), toCalendars = false)
        compose.onNodeWithText(words(R.string.calendar_not_added)).assertExists()
        compose.onNodeWithText(words(R.string.calendar_not_added_proposed)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.calendar_links_title)).assertDoesNotExist()
    }

    @Test
    fun everyOtherCallIsAsBefore() {
        show(null)
        compose.onNodeWithText(words(R.string.calendar_not_added)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.calendar_links_title)).assertDoesNotExist()
    }
}
