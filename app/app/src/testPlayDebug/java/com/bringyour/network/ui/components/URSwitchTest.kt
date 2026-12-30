package com.bringyour.network.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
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

    // the page whose snapshot still says the old value while the change is on its way
    private fun showSaving() = compose.setContent {
        URNetworkTheme {
            Column {
                URSwitch(checked = checked, busy = busy) {
                    presses += 1
                    busy = true
                }
                // another row's, off only for that save
                URSwitch(checked = true, busy = busy) { presses += 1 }
            }
        }
    }

    private fun switches() = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))

    private fun loading(state: Int) = SemanticsMatcher.expectValue(
        SemanticsProperties.StateDescription,
        application.getString(state) + ", " + application.getString(R.string.loading),
    )

    private val saysNoLoading = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)

    private fun later(millis: Long = 100) = compose.mainClock.advanceTimeBy(millis)

    @Test
    fun onlyThePressedSwitchShowsTheSpinnerAndNoneTakesASecondPress() {
        compose.mainClock.autoAdvance = false
        showSaving()
        switches()[0].performClick()
        later(PENDING_SPINNER_MILLIS + 200)
        switches()[0].assert(loading(R.string.on))
        switches()[1].assertIsOn().assertIsEnabled().assert(saysNoLoading)
        switches()[0].performClick()
        switches()[1].performClick()
        later()
        compose.runOnIdle { assertEquals(1, presses) }
    }

    @Test
    fun thePressedSwitchStandsWhereItWasPutUntilTheChangeEnds() {
        compose.mainClock.autoAdvance = false
        showSaving()
        switches()[0].performClick()
        later()
        // the snapshot still says off
        switches()[0].assertIsOn()
        later(PENDING_SPINNER_MILLIS + 200)
        switches()[0].assertIsOn().assert(loading(R.string.on))
        // refused: it is where the snapshot has it
        compose.runOnUiThread { busy = false }
        later()
        switches()[0].assertIsOff().assert(saysNoLoading)
    }

    @Test
    fun aPressThatStartsNothingIsForgottenBeforeALaterSave() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            URNetworkTheme {
                // a press that only asks, as before a confirmation
                URSwitch(checked = checked, busy = busy) { presses += 1 }
            }
        }
        switch().performClick()
        later(PENDING_SPINNER_MILLIS + 200)
        compose.runOnUiThread { busy = true }
        later(PENDING_SPINNER_MILLIS + 200)
        switch().assertIsOff().assert(saysNoLoading)
    }
}
