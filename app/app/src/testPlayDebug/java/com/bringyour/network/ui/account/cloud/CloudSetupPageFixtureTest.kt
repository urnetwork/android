package com.bringyour.network.ui.account.cloud

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CL1 drawn in the Android theme from the sdk's own Clouds golden
 * (testdata/app/cloud/clouds.json), decoded as on the phone
 * (cloudChoices), through the page's frame: a card per cloud with what it
 * makes for B10's indexer setup, AWS's enclave regions, and the billing and
 * sign-in lines; the cards are read only, with the coming line under them.
 * Then the empty and unreadable states, and B10's entry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class CloudSetupPageFixtureTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun useReducedMotion() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun golden(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/cloud/$name.json")) { name }
            .bufferedReader().use { it.readText() }

    @Test
    fun theSdksOffersDrawACardPerCloudForTheIndexerSetup() {
        val ui = cloudChoices(CloudEntry.INDEXER, golden("clouds"))
        compose.setContent {
            URNetworkTheme { CloudSetupFrame(ui = ui, host = SidecarHostState.Online, onRetry = {}, onBack = {}) }
        }
        compose.onNodeWithText("Choose a cloud").assertIsDisplayed()
        compose.onAllNodesWithTag(CLOUD_ROW_TAG).assertCountEquals(2)
        compose.onNodeWithText("Google Cloud").assertIsDisplayed()
        compose.onNodeWithText("AWS").assertIsDisplayed()
        compose.onAllNodesWithText("An indexer").assertCountEquals(2)
        compose.onAllNodesWithText("The network's indexer enclave").assertCountEquals(2)
        compose.onAllNodesWithText("An agents' enclave for you").assertCountEquals(0)
        compose.onNodeWithText("Its enclaves run in US East (Ohio) and Europe (Ireland) only.").assertIsDisplayed()
        compose.onNodeWithText("Google Cloud bills you directly, at its own prices. Nothing goes through URnetwork.").assertIsDisplayed()
        compose.onNodeWithText("Your Google sign-in stays on this device. URnetwork never sees it.").assertIsDisplayed()
        compose.onNodeWithText("AWS bills you directly, at its own prices. Nothing goes through URnetwork.").assertIsDisplayed()
        compose.onNodeWithText("You sign in to AWS in its own console, never in this app.").assertIsDisplayed()
        compose.onNodeWithText("Signing in and making the machine from this app are coming soon.").assertIsDisplayed()
        // read only until CL2 and CL4 are built
        compose.onAllNodes(hasTestTag(CLOUD_ROW_TAG) and hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun theAgentsEnclaveEntryShowsOnlyThatKind() {
        val ui = cloudChoices(CloudEntry.AGENTS, golden("clouds"))
        compose.setContent {
            URNetworkTheme { CloudSetupFrame(ui = ui, host = SidecarHostState.Online, onRetry = {}, onBack = {}) }
        }
        compose.onAllNodesWithText("An agents' enclave for you").assertCountEquals(2)
        compose.onAllNodesWithText("An indexer").assertCountEquals(0)
    }

    @Test
    fun noAdapterAnUnreadableListingAndAStoppedHostSaySo() {
        var retried = 0
        var ui: CloudSetupUi = cloudChoices(CloudEntry.INDEXER, golden("clouds-none"))
        var host: SidecarHostState = SidecarHostState.Online
        val shown = androidx.compose.runtime.mutableStateOf(0)
        compose.setContent {
            shown.value
            URNetworkTheme { CloudSetupFrame(ui = ui, host = host, onRetry = { retried += 1 }, onBack = {}) }
        }
        compose.onNodeWithText("No cloud can be set up from this device yet.").assertIsDisplayed()
        compose.onAllNodes(hasText("Try again")).assertCountEquals(0)

        ui = cloudChoices(CloudEntry.INDEXER, "{}")
        shown.value += 1
        compose.onNodeWithText("The clouds couldn't be read.").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)

        // no visit while the host runs: this member cannot read here now
        ui = CloudSetupUi.Coming
        shown.value += 1
        compose.onNodeWithText("Setting up your own cloud isn't available on this device right now.").assertIsDisplayed()
        // and while it does not run, the host's own words, with no Try again
        host = SidecarHostState.Locked
        shown.value += 1
        compose.onAllNodes(hasText("Try again")).assertCountEquals(0)
        compose.onAllNodesWithText("Setting up your own cloud isn't available on this device right now.").assertCountEquals(0)
    }

    @Test
    fun theIndexerSetupsEntryOpensTheWizard() {
        var opened = 0
        compose.setContent { URNetworkTheme { CloudSetupEntry(onOpen = { opened += 1 }) } }
        compose.onNodeWithText("An indexer or an enclave in your Google Cloud or AWS account, billed there.").assertIsDisplayed()
        compose.onNodeWithText("In your own cloud").performClick()
        assertEquals(1, opened)
    }
}
