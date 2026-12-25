package com.bringyour.network.ui.shell

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What a person reads above every tab while their device's clock is wrong, and where its button leads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w412dp-h800dp")
class DeviceClockSlotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(notice: DeviceClockNotice?) = compose.setContent { URNetworkTheme { DeviceClockSlot(notice) } }

    @Test
    fun aClockThatIsAheadIsNamedAndOpensTheSystemsDatePage() {
        show(DeviceClockNotice(ahead = true, hours = 8, minutes = 0))
        compose.onNodeWithText(
            "This device's clock is 8 hours ahead. Turn on setting the date and time automatically, then connect again.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Date and time").performClick()
        compose.runOnIdle {
            val opened = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
            assertEquals(Settings.ACTION_DATE_SETTINGS, opened?.action)
        }
    }

    @Test
    fun aClockThatIsBehindSaysHowFarToTheMinute() {
        show(DeviceClockNotice(ahead = false, hours = 1, minutes = 12))
        compose.onNodeWithText("This device's clock is 1 hour, 12 minutes behind.", substring = true).assertIsDisplayed()
    }

    @Test
    fun aRightClockTakesNoRoom() {
        show(null)
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }
}
