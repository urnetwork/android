package com.bringyour.network.ui.kit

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

/** A page with no controller offers Retry exactly where the host can try again. */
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
}
