package com.bringyour.network.ui.shell

import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.analytics.OnboardingLink
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two tab sets and the rules MainNavHost carries out for them: which tabs
 * show and in what order, what a tap does, which tab a screen selects, what
 * a change of the gate leaves selected, where widget, notification and email
 * links land under each set, and that every route's name resolves to that
 * route. Today's four tabs must behave exactly as before the shell.
 */
class TopLevelTabsTest {

    private val connect = TopLevelScaffoldRoutes.CONNECT_CONTAINER
    private val account = TopLevelScaffoldRoutes.ACCOUNT_CONTAINER
    private val leaderboard = TopLevelScaffoldRoutes.LEADERBOARD
    private val support = TopLevelScaffoldRoutes.SUPPORT
    private val burner = TopLevelScaffoldRoutes.BURNER_CONTAINER
    private val bot = TopLevelScaffoldRoutes.BOT_CONTAINER
    private val conversation = TopLevelScaffoldRoutes.SUPPORT_CONVERSATION

    @Test
    fun theClosedGateShowsTodaysFourTabsInTheirOrderWithoutTitles() {
        assertEquals(listOf(connect, account, leaderboard, support), TopLevelTabs.forGate(false))
        assertEquals(TopLevelTabs.closed, TopLevelTabs.forGate(false))
        assertFalse(TopLevelTabs.titled(false))
    }

    @Test
    fun theOpenGateShowsTheFiveTabsInTheDesignsOrderWithTitles() {
        // DESIGN-UI.md Tabs: Connect, Burner, Bot, Support, Account (Q-UI-18)
        assertEquals(listOf(connect, burner, bot, conversation, account), TopLevelTabs.forGate(true))
        assertEquals(TopLevelTabs.open, TopLevelTabs.forGate(true))
        assertTrue(TopLevelTabs.titled(true))
        // Leaderboard moved into Account, and the survey into Settings
        assertFalse(leaderboard in TopLevelTabs.open)
        assertFalse(support in TopLevelTabs.open)
    }

    @Test
    fun eachTabHasItsOwnRouteRootAndTag() {
        assertEquals(Route.ConnectContainer, connect.route)
        assertEquals(Route.Connect, connect.root)
        assertEquals(Route.AccountContainer, account.route)
        assertEquals(Route.Account, account.root)
        assertEquals(Route.Leaderboard, leaderboard.root)
        assertEquals(Route.Support, support.root)
        assertEquals(Route.BurnerContainer, burner.route)
        assertEquals(Route.BurnerHome, burner.root)
        assertEquals(Route.BotContainer, bot.route)
        assertEquals(Route.BotHome, bot.root)
        assertEquals(Route.SupportConversation, conversation.route)
        assertEquals(Route.SupportConversation, conversation.root)

        val all = TopLevelScaffoldRoutes.entries
        assertEquals(all.size, all.map { it.route }.toSet().size)
        assertEquals(all.size, all.map { it.testTag }.toSet().size)
        // each title is a string, and the shell's two Supports share the name
        assertEquals(support.descriptionId, conversation.descriptionId)
        assertNotEquals(burner.descriptionId, bot.descriptionId)
    }

    @Test
    fun aTapOnAnotherTabGoesToItUnderBothSets() {
        for (tabs in listOf(TopLevelTabs.closed, TopLevelTabs.open)) {
            for (current in tabs) {
                for (selected in tabs.filter { it != current }) {
                    assertEquals(
                        "$current -> $selected",
                        TabSelection.Navigate(selected.route),
                        tabSelection(current, selected, current.root),
                    )
                }
            }
        }
    }

    @Test
    fun aTapOnTheSelectedTabReturnsItToItsFirstScreen() {
        // today's: Account and Connect, as before the shell
        assertEquals(TabSelection.PopToRoot(Route.Account), tabSelection(account, account, Route.Profile))
        assertEquals(TabSelection.PopToRoot(Route.Account), tabSelection(account, account, Route.Settings))
        assertEquals(TabSelection.PopToRoot(Route.Connect), tabSelection(connect, connect, Route.BrowseLocations))
        // the shell's: Account's new screens, and Burner and Bot below a
        // screen pushed on them
        assertEquals(TabSelection.PopToRoot(Route.Account), tabSelection(account, account, Route.AccountLeaderboard))
        assertEquals(TabSelection.PopToRoot(Route.Account), tabSelection(account, account, Route.RateUrnetwork))
        assertEquals(TabSelection.PopToRoot(Route.BurnerHome), tabSelection(burner, burner, Route.Upgrade))
        assertEquals(TabSelection.PopToRoot(Route.BotHome), tabSelection(bot, bot, Route.Upgrade))
    }

    @Test
    fun aTapOnTheSelectedTabOnItsFirstScreenLeavesItAsItIs() {
        assertEquals(TabSelection.CollapseConnectDrawer, tabSelection(connect, connect, Route.Connect))
        assertEquals(TabSelection.Navigate(Route.AccountContainer), tabSelection(account, account, Route.Account))
        assertEquals(TabSelection.Navigate(Route.Leaderboard), tabSelection(leaderboard, leaderboard, Route.Leaderboard))
        assertEquals(TabSelection.Navigate(Route.Support), tabSelection(support, support, Route.Support))
        assertEquals(TabSelection.Navigate(Route.BurnerContainer), tabSelection(burner, burner, Route.BurnerHome))
        assertEquals(TabSelection.Navigate(Route.BotContainer), tabSelection(bot, bot, Route.BotHome))
        assertEquals(
            TabSelection.Navigate(Route.SupportConversation),
            tabSelection(conversation, conversation, Route.SupportConversation),
        )
        // a single-screen tab with a screen pushed on it goes to the tab again,
        // as today's Leaderboard and Support tabs do
        assertEquals(TabSelection.Navigate(Route.Support), tabSelection(support, support, Route.Upgrade))
    }

    @Test
    fun aScreenSelectsItsTabWhenReached() {
        assertEquals(connect, tabForDestination(Route.Connect))
        assertEquals(support, tabForDestination(Route.Support))
        assertEquals(account, tabForDestination(Route.AccountContainer))
        assertEquals(burner, tabForDestination(Route.BurnerHome))
        assertEquals(bot, tabForDestination(Route.BotHome))
        assertEquals(conversation, tabForDestination(Route.SupportConversation))
        // the rest keep the selected tab, as today
        for (route in listOf(Route.Account, Route.Leaderboard, Route.AccountLeaderboard, Route.Settings, Route.RateUrnetwork, Route.Upgrade, null)) {
            assertNull("$route", tabForDestination(route))
        }
    }

    @Test
    fun aGateChangeKeepsATabBothSetsHaveAndElseGoesToConnect() {
        assertEquals(connect, TopLevelTabs.afterGateChange(connect, gateOpen = true))
        assertEquals(account, TopLevelTabs.afterGateChange(account, gateOpen = true))
        assertEquals(connect, TopLevelTabs.afterGateChange(leaderboard, gateOpen = true))
        assertEquals(connect, TopLevelTabs.afterGateChange(support, gateOpen = true))
        assertEquals(connect, TopLevelTabs.afterGateChange(connect, gateOpen = false))
        assertEquals(account, TopLevelTabs.afterGateChange(account, gateOpen = false))
        assertEquals(connect, TopLevelTabs.afterGateChange(burner, gateOpen = false))
        assertEquals(connect, TopLevelTabs.afterGateChange(bot, gateOpen = false))
        assertEquals(connect, TopLevelTabs.afterGateChange(conversation, gateOpen = false))
        // no change of set, no change of tab
        for (tab in TopLevelTabs.open) {
            assertEquals(tab, TopLevelTabs.afterGateChange(tab, gateOpen = true))
        }
        for (tab in TopLevelTabs.closed) {
            assertEquals(tab, TopLevelTabs.afterGateChange(tab, gateOpen = false))
        }
    }

    @Test
    fun widgetAndOnboardingLinksLandAsTheyDidUnderBothSets() {
        for (gateOpen in listOf(false, true)) {
            val land = { route: String -> linkLanding(route, gateOpen) }
            assertEquals(LinkLanding.ConnectTab, land(QuickConnectActivity.ROUTE_CONNECT))
            assertEquals(LinkLanding.ConnectTab, land(OnboardingLink.ROUTE_PREFIX + OnboardingLink.STEP_CONNECT))
            assertEquals(LinkLanding.UpgradeForBalanceBlock, land(QuickConnectActivity.ROUTE_UPGRADE))
            assertEquals(LinkLanding.EarningsKey, land(QuickConnectActivity.ROUTE_EARNINGS_KEY))
            assertEquals(LinkLanding.Account(listOf(Route.Settings)), land(QuickConnectActivity.ROUTE_SUBSCRIPTION))
            assertEquals(LinkLanding.Account(listOf(Route.Widgets)), land(OnboardingLink.ROUTE_PREFIX + OnboardingLink.STEP_WIDGETS))
            assertEquals(LinkLanding.EmailOffer, land(OnboardingLink.ROUTE_PREFIX + OnboardingLink.STEP_OFFER))
            assertEquals(LinkLanding.Connect(Route.ProviderLocations), land(QuickConnectActivity.ROUTE_PROVIDER_LOCATIONS))
            assertEquals(LinkLanding.Connect(Route.ContractStats(provider = false)), land(QuickConnectActivity.ROUTE_CONTRACT_STATS))
            // a route no one knows: the Connect tab as it was left
            assertEquals(LinkLanding.Connect(null), land("no_such_route"))
            assertEquals(LinkLanding.Connect(null), land(OnboardingLink.ROUTE_PREFIX + "no_such_step"))
        }
    }

    @Test
    fun aSupportReplysNotificationOpensTheConversationsTabWhereThereIsOne() {
        assertEquals(LinkLanding.SupportTab, linkLanding(QuickConnectActivity.ROUTE_SUPPORT, gateOpen = true))
        // one still shown after the gate closed: the conversation's tab is
        // gone, and today's Support tab is the survey, not the conversation
        assertEquals(LinkLanding.ConnectTab, linkLanding(QuickConnectActivity.ROUTE_SUPPORT, gateOpen = false))
    }

    @Test
    fun aDeliveryAlertCanOnlyOpenTheCurrentListWhenTheShellIsAvailable() {
        val route = QuickConnectActivity.ROUTE_NEEDS_YOU
        assertEquals(LinkLanding.NeedsYou, linkLanding(route, gateOpen = true))
        assertEquals(LinkLanding.ConnectTab, linkLanding(route, gateOpen = false))
    }

    @Test
    fun theFeedbackLinkOpensTheSurveyWhereEachSetKeepsIt() {
        val feedback = OnboardingLink.ROUTE_PREFIX + OnboardingLink.STEP_FEEDBACK
        // today: from Account, the Support tab's survey
        assertEquals(LinkLanding.Account(listOf(Route.Support)), linkLanding(feedback, gateOpen = false))
        // the shell: Account › Settings › Rate URnetwork (Q-UI-16)
        assertEquals(LinkLanding.Account(listOf(Route.Settings, Route.RateUrnetwork)), linkLanding(feedback, gateOpen = true))
        assertEquals(feedbackSurvey(gateOpen = true), linkLanding(feedback, gateOpen = true))
    }

    @Test
    fun everyLandingsTabIsInBothSets() {
        // a link never selects a tab the bar does not show
        for (tab in listOf(connect, account)) {
            assertTrue(tab in TopLevelTabs.closed)
            assertTrue(tab in TopLevelTabs.open)
        }
    }

    @Test
    fun everyRoutesNameResolvesToThatRoute() {
        // a destination's route is its serial name; a route whose name begins
        // with another's (AccountContainer and Account, SupportConversation
        // and Support, ConnectedApps and Connect) must still resolve to itself
        val objects = Route::class.sealedSubclasses.mapNotNull { it.objectInstance }
        assertTrue(objects.size > 40)
        for (route in objects) {
            val name = serializer(route::class.java).descriptor.serialName
            assertEquals(name, route, Route.fromString(name))
        }
        for (route in listOf(Route.AccountLeaderboard, Route.SupportConversation, Route.ConnectedApps, Route.ConnectContainer, Route.AccountContainer)) {
            val name = serializer(route::class.java).descriptor.serialName
            assertEquals(route, Route.fromString(name))
        }
    }
}
