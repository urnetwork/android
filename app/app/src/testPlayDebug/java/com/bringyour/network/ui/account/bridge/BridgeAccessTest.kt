package com.bringyour.network.ui.account.bridge

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Request access on a blocked endpoint: who decides stands before the button, and each state has its words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h2400dp")
class BridgeAccessTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private var access by mutableStateOf(
        BridgeAccessUi(content, stateId = Sdk.SidecarBridgeAccessNone, deciders = listOf(BridgeDeciderUi("m1", "sam@example.test", forId = Sdk.SidecarBridgeAccessForOwner)), deciderCount = 1, count = 1, hourChoices = listOf(1, 24), hours = 1, canAsk = true),
    )
    private val asked = mutableListOf<String>()
    private val chosen = mutableListOf<Long>()
    private var cancelled = 0

    private val actions = object : BridgeActions {
        override fun askAccess(reason: String) { asked += reason }
        override fun accessHours(hours: Long) { chosen += hours }
        override fun cancelAccess() { cancelled += 1 }
    }

    private fun words(id: Int) = application.getString(id)

    private fun has(id: Int, count: Int = 1) = compose.onAllNodesWithText(words(id), substring = true).assertCountEquals(count)

    private fun asks() = compose.onNode(hasText(words(R.string.bridge_access_ask)) and hasClickAction())

    private fun show() = compose.setContent {
        URNetworkTheme {
            val entry = BridgeEntryUi(
                key = "e", version = 1, group = "", deviceId = "build", deviceName = "build", kindId = "port", protoId = "tcp",
                port = 22, address = "100.64.0.2:22", privateName = "", name = "", description = "", destination = "", untilMillis = 0,
                audienceId = "", addressUncertain = false, badgeId = "blocked", rule = "", canAskAccess = true, canCopy = false,
                canOpen = false, canSignIn = false,
            )
            BridgeEntryFrame(
                BridgeUi(
                    read = content, networkName = "", block = "", ownListsOnly = false, subnetsIncomplete = false,
                    live = BridgeLiveUi(Sdk.SidecarBridgeLiveOn, null, canAcknowledge = false, working = false, failed = false),
                    endpointCount = 1, showDeviceSearch = false, showEndpointSearch = false, devicesQuery = "", query = "",
                    devices = KitWindow(emptyList(), KitNewest.First), filterId = "", filters = emptyList(), endpointsEmpty = false,
                    endpoints = KitWindow(emptyList(), KitNewest.First), device = null, local = null, entry = entry, rule = null,
                    use = null, change = null, access = access,
                ),
                SidecarHostState.Online, actions, onBack = {},
            )
        }
    }

    @Test
    fun theOwnerIsNamedAndThePressAsks() {
        show()
        has(R.string.bridge_access_owner)
        compose.onNodeWithText("sam@example.test", substring = true).assertExists()
        asks().performClick()
        assertEquals(listOf(""), asked)
    }

    @Test
    fun aRequestThatWaitsCanBeTakenBackAndHasNoSecondAsk() {
        access = access.copy(stateId = Sdk.SidecarBridgeAccessWaiting, askedMillis = 1_798_000_000_000, canAsk = false, canCancel = true)
        show()
        // the part's title stays, with the same words as the button that is gone
        asks().assertDoesNotExist()
        compose.onNode(hasText(words(R.string.bridge_access_title)) and isHeading()).assertExists()
        has(R.string.bridge_access_ask, 1)
        compose.onNodeWithText(words(R.string.bridge_access_cancel)).performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun whatCameOfItIsSaid() {
        show()
        for ((state, line) in listOf(
            Sdk.SidecarBridgeAccessApproved to R.string.bridge_access_approved,
            Sdk.SidecarBridgeAccessNoRule to R.string.bridge_access_no_rule,
            Sdk.SidecarBridgeAccessRefused to R.string.bridge_access_refused_plain,
        )) {
            compose.runOnIdle { access = access.copy(stateId = state, canAsk = false) }
            compose.waitForIdle()
            has(line)
        }
        compose.runOnIdle { access = access.copy(stateId = Sdk.SidecarBridgeAccessNone, stepId = Sdk.SidecarBridgeAccessTooMany) }
        compose.waitForIdle()
        has(R.string.bridge_access_too_many)
    }
}
