package com.bringyour.network.ui.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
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
        compose.setContent {
            URNetworkTheme {
                val read = pageReadOf(host)
                val words = pageWords(read, host, empty = "Nothing yet.", failed = "It couldn’t be read.")
                KitColumn { read(read.shown, words, onRetry = { error("the page has no controller to read with") }) {} }
            }
        }
        for (none in listOf(host, SidecarHostState.Revoked, SidecarHostState.Locked, SidecarHostState.Off)) {
            compose.runOnIdle { host = none }
            compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        }
        compose.runOnIdle { host = SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_ENROLL_REFUSED, retry = { tried += 1 }) }
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(1, tried) }
    }
}
