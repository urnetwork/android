package com.bringyour.network.ui.account.plans

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class GooglePlansFixtureTest {
    @get:Rule val compose = createComposeRule()

    private val id = "00000000-0000-4000-8000-000000000001"
    private val other = "00000000-0000-4000-8000-000000000002"
    private val desk = GoogleMachine(id, "Desk", "1.5.4", false, null, GooglePresence.SIGNED_OUT, true, null, null)
    private val offer = GoogleOffer(
        "Account", "Google AI Ultra", listOf("Alpha"),
        listOf(GoogleLimit("Flash", "day", 0.25, Instant.parse("2026-12-10T14:00:00Z"))),
        true, true, 123L,
    )
    private val connected = desk.copy(status = GooglePresence.CONNECTED, offer = offer)
    private val terms = PlanDisclosure("plan:google", 1, 2, "en", "Terms", listOf("Work"), listOf("Login"))
    private val address = "https://accounts.google.com/synthetic"
    private val actions = mutableListOf<String>()
    private var data = GoogleMachines("owner", terms, false, listOf(desk))
    private val flow = GoogleMachineFlow { work, reply -> reply(work()) }
    private val controller = object : GooglePlanSource {
        override fun read() = data
        override fun acknowledge(shown: PlanDisclosure) {
            check(terms == shown)
            data = data.copy(accepted = true)
            actions.add("ack")
        }
        override fun start(shown: GoogleMachines, machine: GoogleMachine): GoogleChallenge {
            actions.add("begin")
            return checkNotNull(GoogleChallenge.receive(shown, machine, id, true, address, ""))
        }
        override fun code(machineId: String, value: String) {
            check(machineId == id && value == "synthetic")
            actions.add("send")
            data = data.copy(machines = listOf(connected))
        }
        override fun setup(shown: GoogleMachines, machine: GoogleMachine): GoogleChallenge? {
            actions.add("set up")
            return null
        }
        override fun disconnect(machineId: String) {
            actions.add("disconnect")
            data = data.copy(machines = listOf(desk))
        }
        override fun sandbox(machineId: String, enabled: Boolean) { actions.add("sandbox") }
    }
    private val presenter = object : MachinePresentation {
        override fun copyAddress(challenge: GoogleChallenge) { actions.add("copy") }
        override fun openAddress(challenge: GoogleChallenge) { actions.add("open") }
        override fun copyCommand(machine: GoogleMachine) { actions.add("copy command") }
        override fun installationPage() { actions.add("instructions") }
    }

    private fun show() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        flow.bind(controller)
        compose.setContent { URNetworkTheme { GooglePlansScreen(flow, presenter) {} } }
    }

    @Test
    fun relayOpensOnlyAfterCompleteTermsAndErasesTheCodeOnSend() {
        show()
        compose.onNodeWithText("Terms").assertExists()
        compose.onNodeWithText("Work").assertExists()
        compose.onNodeWithText("Login").assertExists()
        compose.onNodeWithText("Desk").assertDoesNotExist()
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithText("Sign in").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("ack"), actions) }
        compose.onNode(hasText("Sign in") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText(address).assertExists()
        compose.onNodeWithText("Copy").performClick()
        compose.onNodeWithText("Open").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("invalid value")
        compose.onNodeWithText("Done").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("synthetic")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText(address).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Google AI Ultra").assertExists()
        compose.onNodeWithText("Alpha").assertExists()
        compose.onNodeWithText("AI credits on").assertExists()
        compose.runOnIdle { assertEquals(listOf("ack", "begin", "copy", "open", "send"), actions) }
    }

    @Test
    fun oldDesktopAndRestartedEnclaveNeverSetUpOnTheirOwn() {
        val old = desk.copy(status = GooglePresence.OUTDATED)
        val restart = desk.copy(
            id = other, name = "Enclave", status = GooglePresence.RESTARTED,
            enclave = true, incarnation = "00000000-0000-4000-8000-000000000003",
        )
        data = data.copy(accepted = true, machines = listOf(old, restart))
        show()
        compose.onNodeWithText("Update Antigravity").assertExists()
        compose.onNodeWithText("Sign in again because your enclave restarted.").assertExists()
        compose.onNodeWithText("Copy").assertDoesNotExist()
        compose.onNodeWithText("Set up").assertDoesNotExist()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
    }

    @Test
    fun setupUsesASeparateExplicitConfirmationAndNoExecutableText() {
        val machine = desk.copy(
            name = "Enclave", status = GooglePresence.MISSING, enclave = true,
            incarnation = other, canSetup = true, version = "",
        )
        data = data.copy(accepted = true, machines = listOf(machine))
        show()
        compose.onNodeWithText("Set up").performScrollTo().performClick()
        compose.onNodeWithText("Runs Google’s install command in your enclave.").assertExists()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        compose.onNode(hasText("Set up") and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle { assertEquals(listOf("set up"), actions) }
    }

    @Test
    fun aMissingPhoneHostDisablesBothLoginPathsAndKeepsDisconnectSeparate() {
        val login = Plan(
            PlanProvider.CHATGPT, PlanStatus.Active, "Existing account", emptyList(),
            terms.copy(id = "plan:chatgpt"), signInAvailable = false,
        )
        val grok = Plan(
            PlanProvider.GROK, PlanStatus.NotConnected, "", emptyList(),
            terms.copy(id = "plan:grok"), grokNotice = "Notice", signInAvailable = false,
        )
        compose.setContent {
            URNetworkTheme {
                PlansContent(
                    PlansUi(PlansPart.Ready(listOf(login, grok))),
                    hostShows = true,
                    hostLine = R.string.sidecar_state_unavailable,
                    actions = PlansActions(
                        connect = { actions += "connect" },
                        replace = { actions += "replace" },
                        disconnect = { actions += "review" },
                    ),
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Existing account").assertExists()
        compose.onNodeWithText("Connect").assertIsNotEnabled()
        compose.onNodeWithText("Replace").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        compose.onNodeWithText("Disconnect").performClick()
        compose.runOnIdle { assertEquals(listOf("review"), actions) }
    }

    @Test
    fun currentMachineOnlyAndNoGateway() {
        data = data.copy(accepted = true, machines = listOf(connected))
        show()
        compose.onNodeWithText("Harnesses that may use it").assertDoesNotExist()
        compose.onNodeWithText("Disconnect").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        compose.onNode(hasText("Disconnect") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Google AI Ultra").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("disconnect"), actions) }
    }
}
