package com.bringyour.network.ui.shell

import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.analytics.OnboardingLink
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes

/**
 * The app's top-level navigation as two tab sets, chosen by the sidecar gate
 * (question android-ui-plan-shell-gate). Closed, today's four tabs exactly:
 * Connect, Account, Leaderboard and Support (the feedback survey), icons
 * alone. Open, DESIGN-UI.md's five: Connect, Burner, Bot, Support (the
 * conversation, S1) and Account, each with an icon and a title (Q-UI-18),
 * with Leaderboard moving into Account (A1, A2) and the survey into Account ›
 * Settings › Rate URnetwork (Q-UI-16).
 *
 * Pure rules: MainNavHost draws the set and carries out what these decide,
 * so they are tested on the JVM (TopLevelTabsTest).
 */
object TopLevelTabs {
    val closed: List<TopLevelScaffoldRoutes> = listOf(
        TopLevelScaffoldRoutes.CONNECT_CONTAINER,
        TopLevelScaffoldRoutes.ACCOUNT_CONTAINER,
        TopLevelScaffoldRoutes.LEADERBOARD,
        TopLevelScaffoldRoutes.SUPPORT,
    )

    val open: List<TopLevelScaffoldRoutes> = listOf(
        TopLevelScaffoldRoutes.CONNECT_CONTAINER,
        TopLevelScaffoldRoutes.BURNER_CONTAINER,
        TopLevelScaffoldRoutes.BOT_CONTAINER,
        TopLevelScaffoldRoutes.SUPPORT_CONVERSATION,
        TopLevelScaffoldRoutes.ACCOUNT_CONTAINER,
    )

    /**
     * The beta's Play testing build, while the signed-in account is offered
     * the Burner and Bot beta and is not in it (ui/account/beta, BetaStatus's
     * preview; spec §4's "Burner and Bot tabs show the explainer"): the
     * shell's order with Burner and Bot drawing the explainer, today's
     * Support tab (the survey: the conversation needs the sidecar, which stays
     * off, Q1) and Leaderboard moved into Account as in the shell. Never in a
     * production build (Q15).
     */
    val betaPreviewTabs: List<TopLevelScaffoldRoutes> = listOf(
        TopLevelScaffoldRoutes.CONNECT_CONTAINER,
        TopLevelScaffoldRoutes.BETA_BURNER,
        TopLevelScaffoldRoutes.BETA_BOT,
        TopLevelScaffoldRoutes.SUPPORT,
        TopLevelScaffoldRoutes.ACCOUNT_CONTAINER,
    )

    /** The tabs the bar shows, in order: the gate's set, or the beta preview's while the gate is closed. */
    fun forGate(gateOpen: Boolean, betaPreview: Boolean = false): List<TopLevelScaffoldRoutes> = when {
        gateOpen -> open
        betaPreview -> betaPreviewTabs
        else -> closed
    }

    /** Whether each tab shows its title under its icon: the shell's and the beta preview's. */
    fun titled(gateOpen: Boolean, betaPreview: Boolean = false): Boolean = gateOpen || betaPreview

    /**
     * The tab to show after the gate opened or closed (or the beta preview
     * came or went): the same one where the new set has it, Burner or Bot
     * for its explainer and the other way round, else Connect, the first tab
     * of every set.
     */
    fun afterGateChange(
        current: TopLevelScaffoldRoutes,
        gateOpen: Boolean,
        betaPreview: Boolean = false,
    ): TopLevelScaffoldRoutes {
        val tabs = forGate(gateOpen, betaPreview)
        val counterpart = when (current) {
            TopLevelScaffoldRoutes.BURNER_CONTAINER -> TopLevelScaffoldRoutes.BETA_BURNER
            TopLevelScaffoldRoutes.BETA_BURNER -> TopLevelScaffoldRoutes.BURNER_CONTAINER
            TopLevelScaffoldRoutes.BOT_CONTAINER -> TopLevelScaffoldRoutes.BETA_BOT
            TopLevelScaffoldRoutes.BETA_BOT -> TopLevelScaffoldRoutes.BOT_CONTAINER
            else -> null
        }
        return when {
            current in tabs -> current
            counterpart != null && counterpart in tabs -> counterpart
            else -> TopLevelScaffoldRoutes.CONNECT_CONTAINER
        }
    }
}

/** What a tap on a tab does. */
sealed interface TabSelection {
    // back to the tab's first screen, keeping the tab
    data class PopToRoot(val root: Route) : TabSelection

    // the Connect screen is already showing: its drawer folds
    data object CollapseConnectDrawer : TabSelection

    // to the tab, restoring the screens it last showed
    data class Navigate(val route: Route) : TabSelection
}

/**
 * What a tap on [selected] does while [current] is the selected tab and
 * [currentRoute] the screen showing. Another tab is navigated to. The
 * selected tab again, on a screen other than its first, returns to its first
 * screen when the tab holds a stack of screens (Connect, Account, Burner,
 * Bot); on its first screen, Connect folds its drawer, and any other tab is
 * navigated to again, which leaves it as it is. Today's four tabs behave
 * exactly as before the shell.
 */
fun tabSelection(
    current: TopLevelScaffoldRoutes,
    selected: TopLevelScaffoldRoutes,
    currentRoute: Route?,
): TabSelection = when {
    current != selected -> TabSelection.Navigate(selected.route)
    selected == TopLevelScaffoldRoutes.CONNECT_CONTAINER && currentRoute == Route.Connect ->
        TabSelection.CollapseConnectDrawer
    selected.route != selected.root && currentRoute != selected.root -> TabSelection.PopToRoot(selected.root)
    else -> TabSelection.Navigate(selected.route)
}

/**
 * The tab a screen selects when the navigation reaches it by any way (back,
 * a link, a cross-link), or null for a screen that keeps the selected tab.
 */
fun tabForDestination(route: Route?): TopLevelScaffoldRoutes? = when (route) {
    Route.Connect -> TopLevelScaffoldRoutes.CONNECT_CONTAINER
    Route.Support -> TopLevelScaffoldRoutes.SUPPORT
    Route.AccountContainer -> TopLevelScaffoldRoutes.ACCOUNT_CONTAINER
    Route.BurnerHome -> TopLevelScaffoldRoutes.BURNER_CONTAINER
    Route.BotHome -> TopLevelScaffoldRoutes.BOT_CONTAINER
    Route.SupportConversation -> TopLevelScaffoldRoutes.SUPPORT_CONVERSATION
    Route.BetaBurner -> TopLevelScaffoldRoutes.BETA_BURNER
    Route.BetaBot -> TopLevelScaffoldRoutes.BETA_BOT
    else -> null
}

/** Where a home screen widget, a notification or a campaign email link lands. */
sealed interface LinkLanding {
    // what a tap on the Connect tab does
    data object ConnectTab : LinkLanding

    // the Connect tab, then the upgrade a start connect blocked by
    // insufficient balance offers in place of Connect
    data object UpgradeForBalanceBlock : LinkLanding

    // Earnings with its payout key screen (BittensorKeyScreenRequests)
    data object EarningsKey : LinkLanding

    // the Account tab, then these screens in order
    data class Account(val push: List<Route>) : LinkLanding

    // the Account tab, then Get Pro as the campaign email's link opens it
    data object EmailOffer : LinkLanding

    // The authenticated Bot list, with a fresh read of pending decisions.
    data object NeedsYou : LinkLanding

    // the Bot tab, then this program's page (T14)
    data class Program(val programId: String) : LinkLanding

    // the shell's Support tab, at the conversation (S1)
    data object SupportTab : LinkLanding

    // the Connect tab as it was left, then this screen if any
    data class Connect(val push: Route?) : LinkLanding
}

/**
 * Where [route] (MainApplication.widgetRoute: QuickConnectActivity's routes
 * and OnboardingLink's) lands. The same under both tab sets but for two. The
 * feedback email's link: the survey is the Support tab with the gate closed,
 * and Account › Settings › Rate URnetwork with it open (Q-UI-16). And a
 * support reply's notification, which only the shell posts: one still shown
 * after the gate closed lands on Connect, since the conversation's tab is
 * gone.
 */
fun linkLanding(route: String, gateOpen: Boolean): LinkLanding {
    if (route == QuickConnectActivity.ROUTE_CONNECT ||
        route == OnboardingLink.ROUTE_PREFIX + OnboardingLink.STEP_CONNECT
    ) {
        return LinkLanding.ConnectTab
    }
    if (route == QuickConnectActivity.ROUTE_UPGRADE) {
        return LinkLanding.UpgradeForBalanceBlock
    }
    if (route == QuickConnectActivity.ROUTE_EARNINGS_KEY) {
        return LinkLanding.EarningsKey
    }
    if (route == QuickConnectActivity.ROUTE_SUBSCRIPTION) {
        // the trial reminder: Settings, where the plan row shows the trial
        return LinkLanding.Account(listOf(Route.Settings))
    }
    if (route == QuickConnectActivity.ROUTE_NEEDS_YOU) {
        return if (gateOpen) LinkLanding.NeedsYou else LinkLanding.ConnectTab
    }
    if (route.startsWith(QuickConnectActivity.ROUTE_PROGRAM)) {
        return if (gateOpen) LinkLanding.Program(route.removePrefix(QuickConnectActivity.ROUTE_PROGRAM)) else LinkLanding.ConnectTab
    }
    if (route == QuickConnectActivity.ROUTE_SUPPORT) {
        return if (gateOpen) LinkLanding.SupportTab else LinkLanding.ConnectTab
    }
    val step = OnboardingLink.stepForRoute(route)
    if (step != null) {
        return when (step) {
            OnboardingLink.STEP_WIDGETS -> LinkLanding.Account(listOf(Route.Widgets))
            OnboardingLink.STEP_OFFER -> LinkLanding.EmailOffer
            OnboardingLink.STEP_FEEDBACK -> feedbackSurvey(gateOpen)
            else -> LinkLanding.Account(listOf())
        }
    }
    return when (route) {
        QuickConnectActivity.ROUTE_PROVIDER_LOCATIONS -> LinkLanding.Connect(Route.ProviderLocations)
        QuickConnectActivity.ROUTE_CONTRACT_STATS -> LinkLanding.Connect(Route.ContractStats(provider = false))
        else -> LinkLanding.Connect(null)
    }
}

/**
 * Where the feedback survey is: today's Support tab, reached from Account as
 * the feedback email's link always reached it, or Account › Settings › Rate
 * URnetwork in the shell.
 */
fun feedbackSurvey(gateOpen: Boolean): LinkLanding.Account = if (gateOpen) {
    LinkLanding.Account(listOf(Route.Settings, Route.RateUrnetwork))
} else {
    LinkLanding.Account(listOf(Route.Support))
}
