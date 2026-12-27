package com.bringyour.network.ui.support

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The switch for automatic failure reports, over made-up state: what a report holds is said while it is off, and on it names its end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1200dp")
class SupportAutomaticFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<Boolean>()
    private var automatic by mutableStateOf(SupportAutomatic(days = 30, canSet = true))

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun text(words: String) = compose.onNodeWithText(words, substring = true)
    private fun row() = text(words(R.string.support_automatic))
    private fun show(next: SupportAutomatic) {
        compose.runOnIdle { automatic = next }
        compose.waitForIdle()
    }

    @Test
    fun itSaysWhatGoesBeforeItIsOnAndWhenItEnds() {
        compose.setContent { URNetworkTheme { Column { SupportAutomaticContent(automatic) { asked += it } } } }
        text(words(R.string.support_automatic_detail, 30)).assertExists()
        row().assertIsOff().assertIsEnabled().performClick()
        assertEquals(listOf(true), asked)
        show(automatic.copy(on = true, untilMillis = 1_800_000_000_000))
        row().assertIsOn().performClick()
        assertEquals(listOf(true, false), asked)
        text(words(R.string.support_automatic_until, "\u0000").substringBefore("\u0000")).assertExists()
        // the network's policy keeps it off, and says so
        show(SupportAutomatic(days = 30, networkOff = true))
        text(words(R.string.support_agents_policy)).assertExists()
        row().assertIsNotEnabled()
    }
}
