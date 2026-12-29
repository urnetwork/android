package com.bringyour.network.ui.settings.calendars

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which connection reaches a calendar: the person chooses it where the sdk lets them, and is told how it was reached. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class CalendarOverTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val details = CalendarAddUi(Sdk.SidecarCalendarStepDetails, formId = Sdk.SidecarCalendarFormCaldav, accountsRead = content)
    private var add by mutableStateOf(details)
    private val chosen = mutableListOf<Boolean>()
    private val actions = object : CalendarsActions {
        override fun setOwnConnection(own: Boolean) {
            chosen += own
        }
    }

    private fun words(id: Int) = application.getString(id)

    private fun show() = compose.setContent {
        URNetworkTheme {
            CalendarsFrame(
                CalendarsUi(content, canAdd = true, add = add, eventsRead = content),
                SidecarHostState.Online, actions, openConnectedServices = {}, onBack = {},
            )
        }
    }

    @Test
    fun theChoiceIsDrawnOnlyWhereThereIsOne() {
        show()
        compose.onNodeWithText(words(R.string.calendar_add_over_title)).assertDoesNotExist()
        compose.runOnIdle { add = details.copy(canChooseConnection = true) }
        compose.onNodeWithText(words(R.string.calendar_add_over_title)).assertExists()
        compose.onNodeWithText(words(R.string.calendar_add_over_device)).performClick()
        compose.onNodeWithText(words(R.string.calendar_add_over_network)).performClick()
        compose.runOnIdle { assertEquals(listOf(true, false), chosen) }
    }

    @Test
    fun theLastStepSaysHowItWasReachedWhereThatSaysSomething() {
        fun over(overId: String, own: Boolean) = calendarOver(details.copy(overId = overId, ownConnection = own))
        assertEquals(R.string.calendar_add_over_is_device, over(Sdk.SidecarCalendarOverDevice, true))
        assertEquals(R.string.calendar_add_over_rule_device, over(Sdk.SidecarCalendarOverDevice, false))
        assertEquals(R.string.calendar_add_over_rule_network, over(Sdk.SidecarCalendarOverNetwork, true))
        assertEquals(R.string.calendar_add_over_private, over(Sdk.SidecarCalendarOverPrivate, true))
        assertNull(over(Sdk.SidecarCalendarOverNetwork, false))
        assertNull(over(Sdk.SidecarCalendarOverPrivate, false))
        assertNull(over(Sdk.SidecarCalendarOverNone, true))
    }
}
