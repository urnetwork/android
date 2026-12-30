package com.bringyour.network.ui.components

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R

/**
 * The pressed [switch] while its save is on its way (mmm/DESIGNSTYLE.md "Controls"): it stands at [on], where the
 * person put it, takes no second press, and after a second says that it is loading. The save began within a second of
 * the press. That nothing was asked a second time is the caller's to assert.
 */
internal fun ComposeContentTestRule.assertSwitchOnItsWay(switch: SemanticsMatcher, on: Boolean) {
    val application = ApplicationProvider.getApplicationContext<Application>()
    fun stands() = onNode(switch).apply { if (on) assertIsOn() else assertIsOff() }
    stands().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)).performClick()
    mainClock.advanceTimeBy(PENDING_SPINNER_MILLIS + 200)
    val words = application.getString(if (on) R.string.on else R.string.off) + ", " + application.getString(R.string.loading)
    stands().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words))
}
