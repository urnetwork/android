package com.bringyour.network.ui.shell

import java.io.File
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarGateStore
import com.bringyour.network.sidecar.SidecarSignIns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The five-tab shell as wired into the app, read from the sources: the bar
 * draws the gate's tab set, the shell's screens are in the graph (Account's
 * inside its graph, so they open beside its list), what only the shell shows
 * waits on the gate, the developer switch is a debug build's alone, and the
 * screenshot frame keeps today's four tabs. The compose tree needs a device,
 * which these JVM tests do not have; the rules are TopLevelTabsTest's.
 */
class ShellWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun theBarDrawsTheGatesTabSetWithTitlesOnlyInTheShell() {
        val host = source("ui/MainNavHost.kt")
        val items = between(host, "navigationSuiteItems = {", "colors = navItemColors,")
        // the beta preview's set is the Play testing build's alone (BetaWiringTest)
        assertTrue(items.contains("TopLevelTabs.forGate(sidecarShell, betaPreview).forEach { screen ->"))
        assertTrue(items.contains("val titled = TopLevelTabs.titled(sidecarShell, betaPreview)"))
        // a titled tab's icon says nothing more; today's icons keep their names
        assertTrue(items.contains("contentDescription = if (titled) null else stringResource(id = screen.descriptionId),"))
        assertTrue(items.contains("label = if (titled) {"))
        assertFalse(host.contains("TopLevelScaffoldRoutes.entries.forEach"))
        // the gate is the view model's, read from SidecarAppGate
        assertTrue(host.contains("val sidecarShell by mainNavViewModel.sidecarShell.collectAsState()"))
        assertTrue(source("ui/MainNavViewModel.kt").contains("val sidecarShell: StateFlow<Boolean> = sidecarAppGate.open"))
    }

    @Test
    fun aReleaseBuildFollowsAvailabilityBetweenTheTwoTabSets() {
        val gate = SidecarAppGate(false, object : SidecarGateStore {
            override fun readDeveloperShell() = true
            override fun writeDeveloperShell(open: Boolean) = Unit
        })
        val signIns = SidecarSignIns<Any>()
        val device = Any()
        signIns.set(device)
        val binding = signIns.bind(device, { true }, { it })
        assertEquals(TopLevelTabs.closed, TopLevelTabs.forGate(gate.open.value))
        gate.refreshAvailability(binding) { _, answer -> answer(true) }
        assertEquals(TopLevelTabs.open, TopLevelTabs.forGate(gate.open.value))
        assertTrue(TopLevelTabs.titled(gate.open.value))
        gate.refreshAvailability(binding) { _, answer -> answer(false) }
        assertEquals(TopLevelTabs.closed, TopLevelTabs.forGate(gate.open.value))
        assertFalse(TopLevelTabs.titled(gate.open.value))
    }

    @Test
    fun tabTapsScreensAndLinksGoThroughTheShellsRules() {
        val host = source("ui/MainNavHost.kt")
        assertTrue(host.contains("when (val selection = tabSelection(currentTopLevelRoute, screen, currentRoute)) {"))
        assertTrue(host.contains("tabForDestination(route)?.let { tab ->"))
        assertTrue(host.contains("openLinkLanding(linkLanding(route, gateOpen = sidecarShell))"))
        assertTrue(host.contains("val tab = TopLevelTabs.afterGateChange(currentTopLevelRoute, sidecarShell, betaPreview)"))
        // the welcome-back sheet's Something else opens the survey where the set keeps it
        assertTrue(host.contains("openFeedback = openFeedbackSurvey,"))
        val survey = between(host, "val openFeedbackSurvey: () -> Unit = {", "\n    }\n")
        assertTrue(survey.contains("openLinkLanding(feedbackSurvey(gateOpen = true))"))
        assertTrue(survey.contains("selectTopLevelRoute(TopLevelScaffoldRoutes.SUPPORT)"))
    }

    @Test
    fun theShellsTabsAreInTheGraph() {
        val host = source("ui/MainNavHost.kt")
        val burner = between(host, "navigation<Route.BurnerContainer>(", "navigation<Route.BotContainer>(")
        assertTrue(burner.contains("startDestination = Route.BurnerHome,"))
        // the home and the screens it opens (BurnerWiringTest)
        assertTrue(burner.contains("burnerScreens("))
        val bot = between(host, "navigation<Route.BotContainer>(", "composable<Route.SupportConversation>(")
        assertTrue(bot.contains("startDestination = Route.BotHome,"))
        assertTrue(bot.contains("BotHomeScreen("))
        assertTrue(bot.contains("openAgents = { navController.navigate(BotAgentsFeedRoute) },"))
        // T5 beside the run on a wide window
        assertTrue(bot.contains("agentsPane = { modifier -> BotAgentsPane(navController, modifier) },"))
        assertTrue(bot.contains("botAgentsScreens(navController)"))
        assertTrue(between(host, "composable<Route.SupportConversation>(", "composable<Route.GuestConversion>")
            .contains("SupportConversationScreen(openFeedback = openFeedbackSurvey)"))
    }

    @Test
    fun accountsNewScreensAreInTheAccountGraphBesideItsList() {
        val host = source("ui/MainNavHost.kt")
        val accountGraph = between(host, "navigation<Route.AccountContainer>(", "object NavigationAnimations")
        // Leaderboard from Account (A2), with the tab's cross-links
        val leaderboard = between(accountGraph, "composable<Route.AccountLeaderboard>(", "composable<Route.ComputeBalance>(")
        assertTrue(leaderboard.contains("AccountLeaderboardScreen("))
        assertTrue(leaderboard.contains("onOpenEarnings = openEarningsTop200,"))
        assertTrue(leaderboard.contains("onProtocolTabShown = consumeProtocolTabRequest,"))
        val team = between(accountGraph, "composable<Route.Team>(", "composable<Route.Bridge>(")
        assertTrue(team.contains("TeamScreen(navController = navController, entry = entry)"))
        // the switcher and Join a Team, from Account's card (A3)
        for ((route, page) in listOf("TeamNetworks" to "Networks", "TeamJoin" to "Join")) {
            assertTrue(route, between(accountGraph, "composable<Route.$route>(", "\n                }\n")
                .contains("TeamNetworksScreen(navController = navController, entry = entry, page = TeamNetworksPage.$page)"))
            assertTrue(route, source("ui/account/team/AccountTeamCard.kt").contains("TeamNetworksPage.$page to Route.$route"))
        }
        assertTrue(source("ui/account/AccountScreen.kt").contains("AccountTeamCard(planAccountName = it, navigate = navigate)"))
        val bridge = between(accountGraph, "composable<Route.Bridge>(", "composable<Route.ConnectedApps>(")
        val openBridge = between(bridge, "if (sidecarShell) {", "} else {")
        assertTrue(openBridge.contains("BridgeScreen("))
        assertTrue(openBridge.contains("viewModel = hiltViewModel(),"))
        assertTrue(openBridge.contains("onBack = { navController.popBackStack() }"))
        assertTrue(bridge.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        val storage = between(accountGraph, "composable<Route.Storage>(", "\n                }\n")
        assertTrue(storage.contains("StorageScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() }, onChooseStore = burnerStoreAction())"))
        // Compute balance (T7) opens in the shell; outside it the route leaves at once
        val computeBalance = between(accountGraph, "composable<Route.ComputeBalance>(", "composable<Route.Team>(")
        val openComputeBalance = between(computeBalance, "if (sidecarShell) {", "} else {")
        assertTrue(openComputeBalance.contains("ComputeBalanceScreen(onBack = { navController.popBackStack() })"))
        assertTrue(computeBalance.contains("if (currentEntry === entry) navController.popBackStack()"))
        val connectedApps = between(accountGraph, "composable<Route.ConnectedApps>(", "composable<Route.Storage>(")
        val openConnectedApps = between(connectedApps, "if (sidecarShell) {", "} else {")
        assertTrue(openConnectedApps.contains("ConnectedAppsScreen("))
        assertTrue(openConnectedApps.contains("onBack = { navController.popBackStack() }"))
        assertTrue(connectedApps.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        // Rate URnetwork: today's survey under Settings (Q-UI-16)
        val rate = between(accountGraph, "composable<Route.RateUrnetwork>(", "composable<Route.AccountLeaderboard>(")
        assertTrue(rate.contains("RateUrnetworkScreen("))
        assertTrue(source("ui/feedback/RateUrnetworkScreen.kt").contains("FeedbackScreen(\n                overlayViewModel = overlayViewModel,"))
        // the Top 200 tile's cross-link opens Account › Leaderboard in the shell
        val boardLink = between(host, "openProtocolLeaderboard = {", "},")
        assertTrue(boardLink.contains("navController.navigate(Route.AccountLeaderboard) {"))
    }

    @Test
    fun whatOnlyTheShellShowsWaitsOnTheGate() {
        val host = source("ui/MainNavHost.kt")
        // Account's rows (A1), none while the gate is closed
        val rows = between(host, "sidecarRows = if (sidecarShell) {", "\n            },")
        assertTrue(rows.contains("AccountSidecarRowsState("))
        assertTrue(rows.contains("} else {\n                null"))
        val account = source("ui/account/AccountScreen.kt")
        assertTrue(between(account, "if (sidecarRows != null) {", "}").contains("AccountSidecarRows("))
        // Settings' Rate URnetwork row
        assertTrue(between(host, "openRateUrnetwork = if (sidecarShell) {", "},").contains("navController.navigate(Route.RateUrnetwork)"))
        val settings = source("ui/settings/SettingsScreen.kt")
        assertTrue(between(settings, "if (openRateUrnetwork != null) {", "Spacer(").contains("R.string.settings_rate_urnetwork"))
        // the migration bar's slot (ST1)
        // its Move, Open and Review open Account › Storage until the wizard (ST7) exists
        assertTrue(
            between(host, "Column {", "MainNavContent(").contains(
                "if (sidecarShell) {\n                                MigrationBarSlot(\n" +
                    "                                    bar = migrationBar,\n" +
                    "                                    onOpen = { navController.navigate(Route.Storage) },\n",
            ),
        )
        // the wrong clock's line, beside it and behind the same gate
        assertTrue(
            between(host, "Column {", "MainNavContent(").contains(
                "                                )\n                                // a wrong clock, named as why nothing connects or syncs\n" +
                    "                                DeviceClockSlot(deviceClock)\n                            }\n",
            ),
        )
    }

    @Test
    fun accountsLeaderboardRowReadsItsRankOnlyWhileItShows() {
        val rows = source("ui/account/AccountSidecarRows.kt")
        val shown = between(rows, "LifecycleStartEffect(Unit) {", "\n    }\n")
        assertTrue(shown.contains("setShown(true)"))
        assertTrue(shown.contains("onStopOrDispose { setShown(false) }"))
        assertTrue(rows.contains("AccountSidecarRow.LEADERBOARD -> leaderboardRankValue(rows.leaderboardRank)"))
        // the view model follows the device from the row's first appearance,
        // which only the shell has: closed, the gate leaves it idle
        val viewModel = source("ui/account/AccountLeaderboardRankViewModel.kt")
        assertTrue(between(viewModel, "fun setShown(shown: Boolean) {", "\n    }\n")
            .contains("if (shown && removeDeviceChangeListener == null) {"))
        assertFalse(viewModel.contains("init {"))
        assertTrue(source("ui/MainNavHost.kt").contains("setShown = accountLeaderboardRankViewModel::setShown,"))
    }

    @Test
    fun accountsLeaderboardGoesByItsPaneAndLeavesItsTitleToTheTopBar() {
        val screen = source("ui/leaderboard/AccountLeaderboardScreen.kt")
        val board = between(screen, "BoxWithConstraints(", "\n        }\n")
        assertTrue(board.contains("listDetail = paneListDetail(maxWidth.value),"))
        assertTrue(board.contains("showTitle = false,"))
        // the Leaderboard tab keeps the window's rule and its title
        val leaderboard = source("ui/leaderboard/LeaderboardScreen.kt")
        assertTrue(leaderboard.contains("listDetail: Boolean = LocalWindowLayout.current.isMediumWidthOrWider,"))
        assertTrue(leaderboard.contains("showTitle: Boolean = true,"))
        assertFalse(leaderboard.contains("val listDetail = windowLayout.isMediumWidthOrWider"))
    }

    @Test
    fun theDeveloperSwitchIsADebugBuildsAlone() {
        val developer = source("ui/settings/DeveloperScreen.kt")
        assertTrue(developer.contains("if (BetaChannel.developerShellAllowed) {\n        SidecarShellSetting("))
        assertTrue(developer.contains("setOn = developerViewModel.setSidecarShell,"))
        val gate = source("sidecar/SidecarAppGate.kt")
        assertTrue(gate.contains("developerSwitchAllowed = BetaChannel.developerShellAllowed,"))
        val beta = source("ui/account/beta/BetaAccess.kt")
        assertTrue(beta.contains("get() = BuildConfig.DEBUG && !testChannel"))
    }

    @Test
    fun theShellReachesTheSdkOnlyThroughTheHostAndBindsItsSeams() {
        val module = source("sidecar/SidecarModule.kt")
        // android-ui-host's host, which opens the sdk's Sidecar behind the gate
        assertTrue(module.contains("abstract fun bindSidecarHost(host: SdkSidecarHost): SidecarHost"))
        assertTrue(module.contains("abstract fun bindSidecarSdkAccess(host: SdkSidecarHost): SidecarSdkAccess"))
        // the migration bar over the sdk's Storage() (android-ui-storage)
        assertTrue(module.contains("abstract fun bindStorageBarSource(source: SdkStorageBarSource): StorageBarSource"))
        // the wrong clock over the sdk's Sidecar
        assertTrue(module.contains("abstract fun bindDeviceClockSource(source: SdkDeviceClockSource): DeviceClockSource"))
        // nothing of the shell, or of the host's seams and rules, reaches the
        // sdk, so a JVM test loads none of its gomobile classes
        for (path in listOf(
            "sidecar/SidecarAppGate.kt",
            "sidecar/SidecarHost.kt",
            "sidecar/UnavailableSidecarHost.kt",
            "sidecar/SidecarModule.kt",
            "sidecar/SidecarLifecycle.kt",
            "sidecar/SidecarAnswers.kt",
            "sidecar/SidecarJson.kt",
            "sidecar/SidecarStatePresentation.kt",
            "sidecar/SidecarSurface.kt",
            "sidecar/DeviceClock.kt",
            "ui/shell/TopLevelTabs.kt",
            "ui/shell/SidecarArea.kt",
            "ui/shell/ComingScreen.kt",
            "ui/shell/MigrationBarSlot.kt",
            "ui/shell/DeviceClockSlot.kt",
            "ui/account/AccountSidecarRows.kt",
            "ui/account/AccountLeaderboardRankModel.kt",
            "ui/account/storage/StorageController.kt",
            "ui/account/storage/StorageJson.kt",
            "ui/account/storage/StoragePresentation.kt",
            "ui/account/storage/StorageScreenModel.kt",
            "ui/account/storage/StorageBarReader.kt",
            "ui/account/storage/StorageSyncStatusPresentation.kt",
        )) {
            // any reference to an sdk type or member, imported or qualified
            assertFalse(path, Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(source(path)))
        }
    }

    @Test
    fun theScreenshotFrameKeepsTodaysFourTabs() {
        val frame = moduleFile("src/testPlayDebug/java/com/bringyour/network/screenshots/ScreenshotApp.kt").readText()
        assertTrue(frame.contains("tabs: List<TopLevelScaffoldRoutes> = TopLevelTabs.closed"))
        assertTrue(frame.contains("tabs.forEach { route ->"))
        assertFalse(frame.contains("TopLevelScaffoldRoutes.entries.forEach"))
    }
}
