package com.bringyour.network.ui.account.beta

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarGateStore
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Account › Beta and the Burner and Bot explainers drawn in the app's theme
 * for each state of the Play testing build (the mockup's out, requested,
 * paused, admitted and guest), with the strings from localizations' beta keys
 * (spec §5 English; a draft until G13 but the owner-set lines). Then the
 * whole chain over a fake sdk: a member's leave turns Burner and Bot off and
 * calls nothing else; and a build without the switch draws no beta string.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class BetaScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val application: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun useReducedMotion() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private class Calls {
        var request = 0
        var askLeave = 0
        var cancelLeave = 0
        var leave = 0
        val links = mutableListOf<BetaLink>()
        var support = 0
        var createAccount = 0
        var back = 0
    }

    private fun frame(card: BetaCardUi, action: BetaAction = BetaAction.IDLE, calls: Calls = Calls()): Calls {
        compose.setContent {
            URNetworkTheme {
                BetaFrame(
                    card = card,
                    action = action,
                    networkName = "Harbor",
                    onRequest = { calls.request += 1 },
                    onAskLeave = { calls.askLeave += 1 },
                    onCancelLeave = { calls.cancelLeave += 1 },
                    onLeave = { calls.leave += 1 },
                    onOpenLink = { calls.links += it },
                    onOpenSupport = { calls.support += 1 },
                    onCreateAccount = { calls.createAccount += 1 },
                    onBack = { calls.back += 1 },
                )
            }
        }
        return calls
    }

    private fun shows(text: String) {
        compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    private fun absent(text: String, substring: Boolean = false) {
        compose.onAllNodesWithText(text, substring = substring).assertCountEquals(0)
    }

    private val honesty = "Burner and Bot are new and haven't been audited yet."

    @Test
    fun anAccountNotInGetsTheRequestCard() {
        val calls = frame(BetaCardUi.Request(null))
        shows("Join the beta")
        shows("Burner and Bot are in testing. Join the beta to turn them on in the apps and in ur.io/app.")
        shows("Burner")
        shows("Bot")
        shows("Beta builds come through TestFlight on iPhone, iPad and Mac, and Google Play testing on Android, and the web.")
        compose.onNodeWithText(honesty, substring = true).performScrollTo().assertIsDisplayed()
        // Older answers with no count show no admission rule.
        absent("How people get in")
        absent("Leave the beta")
        absent("Leave the waitlist")

        compose.onNodeWithTag(BETA_REQUEST_TAG).performScrollTo().performClick()
        assertEquals(1, calls.request)
    }

    @Test
    fun theRequestCardShowsTheCurrentDailyAdmissionCount() {
        frame(BetaCardUi.Request(37))
        shows("How people get in")
        compose.onNodeWithText("37 a day", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theDailyAdmissionCountCanBeZero() {
        frame(BetaCardUi.Request(0))
        shows("Request beta")
        absent("How people get in")
        absent("a day", substring = true)
    }

    @Test
    fun aZeroDayStillShowsPlaceAndAllowsLeave() {
        val calls = frame(BetaCardUi.Waiting(BetaPlace(4L, 9L), 0L, null, dailySelections = false))
        shows("4")
        shows("9")
        shows("Front of the line")
        shows("Newest request")
        absent("We add people every day", substring = true)
        absent("picked at random", substring = true)
        compose.onNodeWithTag(BETA_LEAVE_TAG).performScrollTo().performClick()
        assertEquals(1, calls.askLeave)
    }

    @Test
    fun anUnrecognizedPauseDoesNotPromiseDailyAdmissions() {
        frame(BetaCardUi.Waiting(place = null, requestTimeMillis = 0L, paused = null, addingPaused = true))
        shows("You're on the waitlist")
        absent("We add people every day", substring = true)
        shows("Leave the waitlist")
    }

    @Test
    fun aRequestedAccountGetsItsPlaceTheCountWaitingTheBarAndTheNote() {
        val card = BetaCardUi.Waiting(place = BetaPlace(412L, 2_318L), requestTimeMillis = 1_765_000_000_000L, paused = null)
        val calls = frame(card)
        shows("You're on the waitlist")
        shows("We add people every day. When you're in, this card shows your beta links, and the apps and ur.io/app turn on Burner and Bot.")
        shows("Account Harbor")
        compose.onNodeWithText("Asked on ", substring = true).performScrollTo().assertIsDisplayed()
        // the server's two counts, as they come, grouped for the language
        shows("412")
        shows("2,318")
        shows("Your place in line")
        shows("On the waitlist")
        shows("Front of the line")
        shows("Newest request")
        shows("Your place moves up as people ahead of you get in. Each day a few people are picked at random, so you could get in sooner.")
        absent("We've paused adding people", substring = true)
        absent("Request beta")

        compose.onNodeWithTag(BETA_LEAVE_TAG).performScrollTo().performClick()
        assertEquals(1, calls.askLeave)
    }

    @Test
    fun aPlaceThatDoesNotFitShowsNoFigures() {
        frame(BetaCardUi.Waiting(place = null, requestTimeMillis = 0L, paused = null))
        shows("You're on the waitlist")
        compose.onAllNodesWithTag(BETA_PLACE_TAG).assertCountEquals(0)
        absent("Your place in line")
        absent("Asked on ", substring = true)
    }

    @Test
    fun aPausedWaitlistGetsTheReasonLine() {
        frame(BetaCardUi.Waiting(place = BetaPlace(3L, 9L), requestTimeMillis = 0L, paused = BetaPauseReason.FIXING))
        shows("We've paused adding people to the beta while we fix a problem in the beta. You stay on the waitlist, and adding starts again once that's done.")
        absent("We add people every day. When you're in", substring = true)
        // the place still shows while paused
        shows("Your place in line")
    }

    @Test
    fun leavingTheWaitlistAsksFirst() {
        val card = BetaCardUi.Waiting(place = null, requestTimeMillis = 0L, paused = null)
        val calls = frame(card, action = BetaAction.CONFIRMING_LEAVE)
        compose.onNodeWithText("Leave the waitlist? You can ask again any time. A new request joins the list on the day you make it.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, calls.cancelLeave)
        // the dialog's own button, not the card's
        compose.onNodeWithTag(BETA_CONFIRM_LEAVE_TAG).assertTextEquals("Leave the waitlist").performClick()
        assertEquals(1, calls.leave)
    }

    @Test
    fun aMemberGetsTheirLinksSendFeedbackAndLeave() {
        val links = listOf(
            BetaLink(BetaLinkPlatform.APPLE, "https://testflight.example/join/abc"),
            BetaLink(BetaLinkPlatform.ANDROID, "https://play.example/apps/testing/app"),
            BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL),
        )
        val calls = frame(BetaCardUi.Member(links))
        shows("You're in the beta")
        shows("Burner and Bot are on for Harbor. Install the beta build on each device where you want them.")
        shows("iPhone, iPad and Mac")
        shows("Open in TestFlight")
        shows("Pro you already have stays with your account. Purchases in a TestFlight build are only tests, so buy or renew Pro in the App Store app or on ur.io.")
        shows("Google Play testing")
        shows("Open Play testing")
        shows("Beta mode is on")
        shows("Open ur.io/app")
        shows("Send feedback")
        shows("Leave the beta")
        absent("Request beta")
        absent("You're on the waitlist")

        compose.onNodeWithText("Open in TestFlight").performScrollTo().performClick()
        compose.onNodeWithText("Open ur.io/app").performScrollTo().performClick()
        assertEquals(listOf(links[0], links[2]), calls.links)
        compose.onNodeWithTag(BETA_FEEDBACK_TAG).performScrollTo().performClick()
        assertEquals(1, calls.support)
    }

    @Test
    fun aMemberWithoutStoreLinksGetsTheWebRowAlone() {
        frame(BetaCardUi.Member(listOf(BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL))))
        compose.onAllNodesWithTag(BETA_LINK_TAG).assertCountEquals(1)
        absent("Open in TestFlight")
        absent("Open Play testing")
    }

    @Test
    fun leavingTheBetaAsksFirst() {
        frame(BetaCardUi.Member(listOf(BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL))), action = BetaAction.CONFIRMING_LEAVE)
        compose.onNodeWithText(
            "Leave the beta? Burner and Bot turn off for this account in every app and in ur.io/app. Mail and logins already on your devices stay on them. To go back to the store build, reinstall URnetwork from the App Store or Google Play.",
        ).assertIsDisplayed()
    }

    @Test
    fun aGuestGetsTheGuestLineAndCreateAccount() {
        val calls = frame(BetaCardUi.Guest)
        shows("You're signed in as a guest. Guest accounts can't join the beta, because the beta stays with your account across devices. Create an account with an email, a phone, Apple, Google or a wallet, then request the beta.")
        absent("Request beta")
        compose.onNodeWithTag(BETA_CREATE_ACCOUNT_TAG).performScrollTo().performClick()
        assertEquals(1, calls.createAccount)
    }

    @Test
    fun aCallTheServerDidNotTakeSaysSo() {
        frame(BetaCardUi.Request(null), action = BetaAction.FAILED)
        shows("The service is busy right now. Try again in a moment.")
    }

    private fun explainer(area: BetaArea, ui: BetaExplainerUi): Calls {
        val calls = Calls()
        compose.setContent {
            URNetworkTheme {
                BetaExplainerFrame(
                    area = area,
                    ui = ui,
                    sending = false,
                    failed = false,
                    onRequest = { calls.request += 1 },
                    onCreateAccount = { calls.createAccount += 1 },
                )
            }
        }
        return calls
    }

    @Test
    fun burnersExplainerAsksForTheBeta() {
        val calls = explainer(BetaArea.BURNER, BetaExplainerUi.Request)
        shows("Burner is in beta")
        shows("You need to be in the beta to turn on Burner. Request the beta and we'll add you from the waitlist; we add people every day.")
        compose.onNodeWithTag(BETA_REQUEST_TAG).performClick()
        assertEquals(1, calls.request)
    }

    @Test
    fun botsExplainerTellsAGuestToCreateAnAccount() {
        val calls = explainer(BetaArea.BOT, BetaExplainerUi.Guest)
        shows("Bot is in beta")
        shows("You need to be in the beta to turn on Bot, and guest accounts can't join. Create an account, then request the beta.")
        compose.onNodeWithTag(BETA_CREATE_ACCOUNT_TAG).performClick()
        assertEquals(1, calls.createAccount)
    }

    @Test
    fun theExplainerShowsThePlaceAndThePause() {
        explainer(BetaArea.BOT, BetaExplainerUi.Waiting(place = BetaPlace(412L, 2_318L), paused = BetaPauseReason.CAPACITY))
        shows("You're on the waitlist. Your place: 412 of 2,318. We add people every day, and Bot turns on here when you're in.")
        shows("We've paused adding people to the beta while we add capacity. You stay on the waitlist, and adding starts again once that's done.")
        absent("Request beta")
    }

    @Test
    fun theExplainerForAMemberTheServerDoesNotServeSaysNotAvailable() {
        explainer(BetaArea.BURNER, BetaExplainerUi.NotAvailable)
        shows("Not available right now")
        absent("Request beta")
    }

    // the chain: the view model over BetaAccess over a fake sdk and the gate

    private class FakeSdk : BetaSdk {
        val availability = mutableListOf<(Boolean?) -> Unit>()
        val leaves = mutableListOf<(BetaCallResult) -> Unit>()
        val events = mutableListOf<BetaEvent>()
        var otherCalls = 0

        override fun followNetwork(onChange: (String?, () -> Boolean) -> Unit) = onChange("n1") { true }
        override fun readAvailability(answer: (Boolean?) -> Unit) {
            availability += answer
        }
        override fun request(answer: (BetaCallResult) -> Unit) {
            otherCalls += 1
        }
        override fun leave(answer: (BetaCallResult) -> Unit) {
            leaves += answer
        }
        override fun send(event: BetaEvent) {
            events += event
        }
    }

    private class Store : SidecarGateStore {
        var touched = 0
        override fun readDeveloperShell(): Boolean {
            touched += 1
            return false
        }
        override fun writeDeveloperShell(open: Boolean) {
            touched += 1
        }
    }

    @Test
    fun aVisibleCardCountsOnceForEachVisitAcrossAllStates() {
        val sdk = FakeSdk()
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = Store(), testChannel = true)
        val access = BetaAccess(testChannel = true, sdk = sdk, gate = gate, post = { it() })
        val viewModel = BetaViewModel(access)
        val visiting = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            URNetworkTheme {
                if (visiting.value) {
                    BetaScreen(
                        viewModel = viewModel,
                        networkName = "Harbor",
                        readPlan = {},
                        openSupport = {},
                        openCreateAccount = {},
                        onBack = {},
                    )
                }
            }
        }
        val visible = EarlyAccessView.entries.filter { it != EarlyAccessView.HIDDEN }
        visible.forEachIndexed { index, view ->
            compose.runOnIdle { access.beginPlanRead()!!(EarlyAccessState(view)) }
            compose.runOnIdle { visiting.value = true }
            compose.waitForIdle()
            assertEquals(index + 1, sdk.events.size)
            compose.runOnIdle { access.beginPlanRead()!!(EarlyAccessState(EarlyAccessView.REQUEST)) }
            compose.waitForIdle()
            assertEquals(index + 1, sdk.events.size)
            compose.runOnIdle { visiting.value = false }
            compose.waitForIdle()
        }
        assertEquals(visible.map { BetaEvent.CardShown }, sdk.events)
    }

    @Test
    fun theExplainerCountsEachAreaOnceWhileItsStateChanges() {
        val sdk = FakeSdk()
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = Store(), testChannel = true)
        val access = BetaAccess(testChannel = true, sdk = sdk, gate = gate, post = { it() })
        val viewModel = BetaViewModel(access)
        val area = androidx.compose.runtime.mutableStateOf(BetaArea.BURNER)
        access.beginPlanRead()!!(EarlyAccessState(EarlyAccessView.GUEST))
        compose.setContent {
            URNetworkTheme {
                BetaExplainerScreen(area.value, viewModel, readPlan = {}, openCreateAccount = {})
            }
        }
        compose.waitForIdle()
        assertEquals(listOf(BetaEvent.CardShown), sdk.events)
        for (state in listOf(EarlyAccessView.REQUEST, EarlyAccessView.WAITING, EarlyAccessView.PAUSED)) {
            compose.runOnIdle { access.beginPlanRead()!!(EarlyAccessState(state)) }
            compose.waitForIdle()
            assertEquals(listOf(BetaEvent.CardShown), sdk.events)
        }
        compose.runOnIdle { area.value = BetaArea.BOT }
        compose.waitForIdle()
        assertEquals(listOf(BetaEvent.CardShown, BetaEvent.CardShown), sdk.events)
    }

    @Test
    fun aMembersLeaveTurnsBurnerAndBotOffAndDeletesNothing() {
        val sdk = FakeSdk()
        val store = Store()
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = store, testChannel = true)
        val access = BetaAccess(testChannel = true, sdk = sdk, gate = gate, post = { it() })
        val viewModel = BetaViewModel(access)
        var planReads = 0
        access.beginPlanRead()?.invoke(EarlyAccessState(EarlyAccessView.ADMITTED))
        sdk.availability.removeAt(0)(true)
        assertTrue("on for a member", gate.open.value)

        compose.setContent {
            URNetworkTheme {
                BetaScreen(
                    viewModel = viewModel,
                    networkName = "Harbor",
                    readPlan = { planReads += 1 },
                    openSupport = {},
                    openCreateAccount = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithTag(BETA_LEAVE_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(BETA_CONFIRM_LEAVE_TAG).assertTextEquals("Leave the beta").performClick()
        compose.runOnIdle { sdk.leaves.removeAt(0)(BetaCallResult.TAKEN) }
        compose.waitForIdle()

        assertFalse("off once the server took the leave", gate.open.value)
        assertEquals(1, planReads)
        // The request card replaces the member card during the same visit.
        compose.onNodeWithTag(BETA_REQUEST_TAG).assertExists()
        assertEquals(listOf<BetaEvent>(BetaEvent.CardShown, BetaEvent.Left(fromBeta = true)), sdk.events)
        // Only the leave and its confirming plan read, with the switch's store untouched.
        assertEquals(0, sdk.otherCalls)
        assertEquals(0, store.touched)
    }

    @Test
    fun aBuildWithoutTheSwitchDrawsNoBetaString() {
        val sdk = FakeSdk()
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = Store())
        val access = BetaAccess(testChannel = false, sdk = sdk, gate = gate, post = { it() })
        // whatever the plan says, the production build reads none of it
        for (view in EarlyAccessView.entries) {
            access.beginPlanRead()?.invoke(EarlyAccessState(view))
        }
        val viewModel = BetaViewModel(access)
        var back = 0

        compose.setContent {
            URNetworkTheme {
                val card by viewModel.card.collectAsState()
                // MainNavHost's Account › Beta row, shown while the card is not hidden
                if (card != BetaCardUi.Hidden) {
                    AccountBetaRow(navigate = {}, selected = false)
                }
                BetaScreen(
                    viewModel = viewModel,
                    networkName = "Harbor",
                    readPlan = {},
                    openSupport = {},
                    openCreateAccount = {},
                    onBack = { back += 1 },
                )
                BetaExplainerScreen(area = BetaArea.BURNER, viewModel = viewModel, readPlan = {}, openCreateAccount = {})
                BetaExplainerScreen(area = BetaArea.BOT, viewModel = viewModel, readPlan = {}, openCreateAccount = {})
            }
        }
        compose.waitForIdle()

        // Account › Beta leaves at once, and nothing of the beta is drawn
        assertEquals(1, back)
        for (field in R.string::class.java.fields.filter { it.name.startsWith("beta_") }) {
            val text = application.getString(field.getInt(null))
            // a format string's words before its first argument
            val words = text.substringBefore('%').trim()
            if (words.length < 4) {
                continue
            }
            compose.onAllNodesWithText(words, substring = true).assertCountEquals(0)
        }
        assertFalse(gate.open.value)
        assertTrue(sdk.events.isEmpty())
        assertTrue(sdk.availability.isEmpty())
    }
}
