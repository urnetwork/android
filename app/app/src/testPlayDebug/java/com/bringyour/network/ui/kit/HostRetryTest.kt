package com.bringyour.network.ui.kit

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.onTouchDown
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** A page with no controller offers Retry, or the way on, exactly where the host can try again. */
@Config(qualifiers = WindowSizes.COMPACT)
class HostRetryTest : ScreenshotTest() {

    @Test
    fun onlyARefusedHostOffersRetry() {
        var tried = 0
        var host: SidecarHostState by mutableStateOf(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_NOT_PREVIEW))
        var touches = 0
        val touched = { touches += 1 }
        compose.setContent {
            URNetworkTheme {
                val read = pageReadOf(host)
                val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                KitColumn(Modifier.onTouchDown(touched)) { read(read.shown, words, onRetry = { error("the page has no controller to read with") }) {} }
            }
        }
        for (none in listOf(host, SidecarHostState.Revoked, SidecarHostState.Locked(), SidecarHostState.Off)) {
            compose.runOnIdle { host = none }
            compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        }
        val retry = { tried += 1 }
        for ((times, refused) in listOf(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED, retry = retry),
            // "Unlock this device to use this" is never a dead end
            SidecarHostState.Locked(retry),
        ).withIndex()) {
            compose.runOnIdle { host = refused }
            compose.onNodeWithText("Retry").performClick()
            // the main screen sees the touch, and the button has it all the same
            compose.runOnIdle { assertEquals(times + 1 to times + 1, tried to touches) }
        }
    }

    /** Whoever may buy the Team's plan is led to it, and anybody else tries again. */
    @Test
    fun anUnpaidTeamLeadsWhoeverMayBuyToItsPlan() {
        var opened = 0
        var tried = 0
        var way: (() -> Unit)? by mutableStateOf(null)
        val host = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_TEAM_UNPAID, retry = { tried += 1 })
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalTeamPlan provides { way }) {
                    val read = pageReadOf(host)
                    val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                    KitColumn { read(read.shown, words, onRetry = {}) {} }
                }
            }
        }
        compose.onNodeWithText("This team isn’t paid for yet. Once it has a Team plan, you can set up this device.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(1 to 0, tried to opened) }
        compose.runOnIdle { way = { opened += 1 } }
        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
        compose.onNodeWithText("Buy the Team plan").performClick()
        compose.runOnIdle { assertEquals(1 to 1, tried to opened) }
    }

    /** A device that lost its keys leads to the ways back, where the main screen has that page. */
    @Test
    fun lostKeysLeadToTheirPage() {
        var opened = 0
        var way: (() -> Unit)? by mutableStateOf(null)
        val host = SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_KEYSTORE_LOST)
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalLostKeys provides way) {
                    val read = pageReadOf(host)
                    val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                    KitColumn { read(read.shown, words, onRetry = {}) {} }
                }
            }
        }
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        compose.runOnIdle { way = { opened += 1 } }
        compose.onNodeWithText("Continue").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }
}
