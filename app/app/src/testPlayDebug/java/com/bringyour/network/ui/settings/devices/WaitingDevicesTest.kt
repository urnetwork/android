package com.bringyour.network.ui.settings.devices

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** The group "Waiting for approval" of Other devices. Which devices it has, and why one can't be opened, its sdk controller's test covers. */
@Config(qualifiers = WindowSizes.COMPACT)
class WaitingDevicesTest : ScreenshotTest() {

    private val opened = mutableListOf<String>()
    private var waiting by mutableStateOf(WaitingDevicesUi())
    private val devices = OtherDevicesUi(
        read = PageRead(KitShown(KitBody.Content), 1),
        rows = KitWindow(listOf(OtherDevice("1", "Studio desktop", Sdk.SidecarDeviceLive, 0, canRevoke = true)), KitNewest.First),
    )
    private val actions = object : OtherDevicesActions {
        override fun openWaiting(device: WaitingDevice) {
            opened += device.key
        }
    }

    private fun show() = compose.setContent {
        URNetworkTheme { OtherDevicesFrame(devices, SidecarHostState.Online, actions, onBack = {}, waiting = waiting) }
    }

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test
    fun theGroupIsThereOnlyWhileADeviceWaits() {
        show()
        assertEquals(0, count("Waiting for approval"))
        assertEquals(1, count("Other devices"))
        compose.runOnIdle { waiting = WaitingDevicesUi(listOf(PIXEL, LAPTOP)) }
        assertEquals(1, count("Waiting for approval"))
        // the page's title, and the name of the group below
        assertEquals(2, count("Other devices"))
        assertEquals(1, count("Studio desktop"))
    }

    @Test
    fun aBrowserIsCalledOne() {
        waiting = WaitingDevicesUi(listOf(PIXEL, LAPTOP.copy(browser = true)))
        show()
        assertEquals(1, count("Browser"))
    }

    // one at a time: the next press counts once the first has its answer
    @Test
    fun aPressOpensOneRequest() {
        waiting = WaitingDevicesUi(listOf(PIXEL, LAPTOP))
        show()
        compose.onNodeWithText("Pixel 8").performClick()
        compose.runOnIdle { waiting = waiting.copy(openingKey = "a") }
        compose.onNodeWithText("Mara’s laptop").performClick()
        compose.runOnIdle { assertEquals(listOf("a"), opened) }
    }

    @Test
    fun aPressThatLedNowhereSaysWhyAndOfWhichDevice() {
        show()
        for ((id, line) in listOf(
            Sdk.SidecarWaitingDeviceApproved to "Pixel 8: This device is already approved.",
            Sdk.SidecarWaitingDeviceGone to "Pixel 8: This device is no longer waiting.",
            Sdk.SidecarWaitingDeviceOther to "Pixel 8: An Owner, Admin or IT admin has to approve this device.",
            Sdk.SidecarWaitingDeviceUnproven to "Pixel 8: This device can’t be approved.",
            Sdk.SidecarWaitingDeviceOffline to "Pixel 8: Couldn't load.",
            Sdk.SidecarWaitingDeviceFailed to "Pixel 8: Something went wrong.",
        )) {
            compose.runOnIdle { waiting = WaitingDevicesUi(errorId = id, errorName = "Pixel 8") }
            assertEquals(line, 1, count(line))
        }
    }

    private companion object {
        val PIXEL = WaitingDevice("a", "Pixel 8", 0)
        val LAPTOP = WaitingDevice("b", "Mara’s laptop", 0)
    }
}
