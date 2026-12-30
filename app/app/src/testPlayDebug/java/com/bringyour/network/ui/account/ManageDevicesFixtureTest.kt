package com.bringyour.network.ui.account

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.connect.NetworkPeersStatusLine
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Manage devices of a network of any size: the rows are a window that the sdk moves, and the page asks it for more. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h891dp")
class ManageDevicesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var ui by mutableStateOf(ManageDevicesUi())

    private val actions = object : ManageDevicesActions {
        override fun refresh() {
            asked += "refresh"
        }

        override fun search(text: String) {
            asked += "search $text"
        }

        override fun filter(filterId: String) {
            asked += "filter $filterId"
        }

        override fun loadMore() {
            asked += "more"
        }

        override fun loadBefore() {
            asked += "before"
        }

        override fun requestRemove(device: ManagedDeviceUi) {
            asked += "remove ${device.clientId}"
        }
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun counted(id: Int, count: Int) = application.resources.getQuantityString(id, count, count)

    private fun devices(range: IntRange) = range.map {
        ManagedDeviceUi("c$it", proxy = false, name = "Device $it", spec = "", thisDevice = it == 0, connected = it % 2 == 0, lastSeenMillis = 0)
    }

    private fun show(first: ManageDevicesUi) {
        ui = first
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.fillMaxSize()) { ManageDevicesList(ui, actions, message = null, onUpgrade = null, modifier = Modifier.weight(1f)) }
            }
        }
        compose.waitForIdle()
    }

    private val few = ManageDevicesUi(devices(0..2), loaded = true, totalCount = 3, connectedCount = 2)
    private val many = ManageDevicesUi(
        devices(0..99), loaded = true, hasMore = true, showsSearch = true, totalCount = 20_000, connectedCount = 312, countsMore = true,
    )

    private fun list() = compose.onNode(hasScrollToIndexAction())

    @Test
    fun aShortListHasNoSearchAndAsksForNothing() {
        show(few)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Device 2").assertExists()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aLongListIsSearchedAndFilteredByTheSdk() {
        show(many)
        compose.onNodeWithText(words(R.string.manage_devices_filter_all_more, 20_000)).assertIsSelected()
        compose.onNodeWithText(words(R.string.manage_devices_filter_connected_more, 312)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("build")
        compose.runOnIdle { assertEquals(listOf("filter connected", "search build"), asked) }
        compose.runOnIdle { ui = many.copy(devices = devices(7..8), hasMore = false, search = "build", matchCount = 2, countsMore = false) }
        compose.onNodeWithText(counted(R.plurals.manage_devices_match_count, 2)).assertExists()
        // a row of the search is removed like any other
        compose.onNodeWithText("Device 7").assertExists()
        compose.onAllNodes(hasTestTag("acceptance.manage_devices_remove"))[0].performClick()
        compose.runOnIdle { assertEquals("remove c7", asked.last()) }
    }

    @Test
    fun whyThereIsNoRowIsSaid() {
        show(many.copy(devices = emptyList(), hasMore = false, search = "zebra", emptyId = Sdk.ManageDevicesEmptyNoMatch))
        compose.onNodeWithText(words(R.string.manage_devices_no_match, "zebra")).assertExists()
        compose.runOnIdle { ui = ui.copy(search = "", filterId = Sdk.ManageDevicesFilterConnected, emptyId = Sdk.ManageDevicesEmptyNoneConnected) }
        compose.onNodeWithText(words(R.string.manage_devices_none_connected)).assertExists()
        compose.runOnIdle { ui = ui.copy(emptyId = Sdk.ManageDevicesEmptyNoDevices) }
        compose.onNodeWithText(words(R.string.manage_devices_none)).assertExists()
    }

    /** Another person's device stays listed where this one couldn't sign its removal: before, nothing was said. */
    @Test
    fun aRemovalThatIsNotSignedIsSaid() {
        show(few.copy(errorId = Sdk.ManageDevicesErrorRemoveUnsigned))
        compose.onNodeWithText(words(R.string.manage_devices_remove_unsigned)).assertExists()
        compose.onNodeWithText(words(R.string.manage_devices_remove_failed)).assertDoesNotExist()
        compose.runOnIdle { ui = few.copy(errorId = Sdk.ManageDevicesErrorRemoveFailed) }
        compose.onNodeWithText(words(R.string.manage_devices_remove_failed)).assertExists()
        compose.onNodeWithText(words(R.string.manage_devices_remove_unsigned)).assertDoesNotExist()
    }

    @Test
    fun theEndOfTheRowsAsksForMoreOnce() {
        show(many)
        assertEquals(emptyList<String>(), asked)
        list().performScrollToKey("c99")
        compose.runOnIdle { assertEquals(listOf("more"), asked) }
        compose.runOnIdle { ui = many.copy(loadingMore = true) }
        compose.waitForIdle()
        // the next rows, and the first ones let go: what is in sight stays, and the window's new start isn't in sight
        compose.runOnIdle { ui = many.copy(devices = devices(50..149), hasBefore = true) }
        compose.waitForIdle()
        compose.onNodeWithText("Device 99").assertExists()
        compose.runOnIdle { assertEquals(listOf("more"), asked) }
        list().performScrollToKey("c50")
        compose.runOnIdle { assertEquals(listOf("more", "before"), asked) }
    }

    @Test
    fun moreThatFailedWaitsForThePerson() {
        show(many)
        list().performScrollToKey("c99")
        compose.runOnIdle { ui = many.copy(errorId = Sdk.ManageDevicesErrorLoadMoreFailed) }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf("more"), asked) }
        list().performScrollToKey("load-more-failed")
        compose.onNodeWithText(words(R.string.manage_devices_load_more_failed)).assertExists()
        compose.onNodeWithText(words(R.string.try_again)).performClick()
        compose.runOnIdle { assertEquals(listOf("more", "more"), asked) }
    }

    @Test
    fun connectNeverSaysNoneWhereTheListIsOff() {
        var off by mutableStateOf(true)
        compose.setContent {
            URNetworkTheme {
                NetworkPeersStatusLine(peerCount = 0, onClick = { asked += "choose" }, listOff = off, onManageDevices = { asked += "devices" })
            }
        }
        val none = counted(R.plurals.network_peer_count, 0)
        compose.onNodeWithText(words(R.string.network_peers_list_off)).assertExists()
        compose.onNodeWithText(none).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.manage_devices)).performClick()
        compose.runOnIdle { off = false }
        compose.onNodeWithText(none).performClick()
        compose.runOnIdle { assertEquals(listOf("devices", "choose"), asked) }
    }
}
