package com.bringyour.network.ui.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

/** The one switch: a switch to a screen reader in every state, and one press while its change is on its way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class URSwitchTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var checked by mutableStateOf(false)
    private var enabled by mutableStateOf(true)
    private var busy by mutableStateOf(false)
    private var presses = 0

    private fun switch() = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))

    private fun show() = compose.setContent {
        URNetworkTheme {
            URSwitch(checked = checked, enabled = enabled, busy = busy) {
                presses += 1
                checked = !checked
            }
        }
    }

    @Test
    fun itTurnsAndSaysWhetherItIsOn() {
        show()
        switch().assertIsOff()
        switch().performClick()
        switch().assertIsOn()
        compose.runOnIdle { enabled = false }
        switch().assertIsOn().assertIsNotEnabled()
        switch().performClick()
        compose.runOnIdle { assertEquals(1, presses) }
    }

    @Test
    fun aChangeOnItsWayTakesNoSecondPressAndAfterASecondShowsTheSpinner() {
        compose.mainClock.autoAdvance = false
        checked = true
        busy = true
        show()
        switch().assertIsOn()
        switch().performClick()
        assertEquals(0, presses)
        compose.mainClock.advanceTimeBy(PENDING_SPINNER_MILLIS + 100)
        // the same switch, still on, and it says that it is loading
        val words = application.getString(R.string.on) + ", " + application.getString(R.string.loading)
        switch().assertIsOn().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words))
        switch().performClick()
        assertEquals(0, presses)
    }
}
