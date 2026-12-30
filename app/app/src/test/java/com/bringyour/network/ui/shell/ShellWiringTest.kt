package com.bringyour.network.ui.shell

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The five-tab shell as wired into the app, read from the sources: the bar
 * draws the tabs the sdk's shell says, the shell's screens are in the graph (Account's
 * inside its graph, so they open beside its list), what only the shell shows
 * waits on the gate, the developer switch is a debug build's alone, and the
 * screenshot frame keeps today's four tabs. The compose tree needs a device,
 * which these JVM tests do not have; the rules are the sdk's
 * (sidecar_shell_rules_test.go).
 */
class ShellWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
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
    fun theBarDrawsTheShellsTabsWithTheirTitlesAndBadges() {
        val host = source("ui/MainNavHost.kt")
        val items = between(host, "navigationSuiteItems = {", "\n                        }\n")
        assertTrue(items.contains("shell.tabs.forEach { tab ->"))
        assertTrue(items.contains("val titled = navigation.named"))
        // a low rail's smaller icons and lower tabs (ShellNavigationTest)
        assertTrue(host.contains("shellNavigation(windowLayout, shell.titled, shell.tabs.size)"))
        assertTrue(items.contains("modifier = Modifier.testTag(screen.testTag),\n" + " ".repeat(48) + "size = navigation.icon,"))
        assertTrue(items.contains("modifier = navigation.tab,"))
        // a titled tab's icon says nothing more; an icon alone keeps its name
        assertTrue(items.contains("contentDescription = if (titled) null else shellTabSpoken(tab, stringResource(id = screen.descriptionId)),"))
        assertTrue(items.contains("label = if (titled) {"))
        // always there, so that the icon is not made anew when a count or the dot comes
        assertTrue(items.contains("badge = { ShellTabBadge(tab) },"))
        assertTrue(items.contains("working = tab.working,"))
        assertTrue(source("sidecar/SdkSidecarShell.kt").contains("it.badgeOver, it.working, it.needsYou)"))
        assertTrue(host.contains("val shell by mainNavViewModel.shell.collectAsState()"))
        assertTrue(source("ui/MainNavViewModel.kt").contains("val shell: StateFlow<ShellUi> = gate.ui"))
    }

    @Test
    fun tapsAndLinksGoWhereTheSdksShellSays() {
        val host = source("ui/MainNavHost.kt")
        assertTrue(host.contains("when (mainNavViewModel.tabTap(currentTopLevelRoute, screen, currentRoute == screen.root)) {"))
        assertTrue(host.contains("mainNavViewModel.landing(route)?.let(openLanding)"))
        // the tab that shows already is not built again, which would close what is open on its page
        assertTrue(between(host, "val openLanding: (ShellLanding) -> Unit = { landing ->", "\n    }\n")
            .contains("} else if (tab != currentTopLevelRoute) {"))
        assertTrue(host.contains("val tabId = mainNavViewModel.tabAfterChange(currentTopLevelRoute)"))
        // the welcome-back sheet's Something else opens the survey where the set keeps it
        assertTrue(host.contains("openFeedback = openFeedbackSurvey,"))
        val survey = between(host, "val openFeedbackSurvey: () -> Unit = {", "\n    }\n")
        assertTrue(survey.contains("mainNavViewModel.surveyLanding()?.let(openLanding)"))
        assertTrue(survey.contains("selectTopLevelRoute(TopLevelScaffoldRoutes.SUPPORT)"))
    }

    // a link to a section (Q-UI-34), whatever store the app is from: signed in the open app shows,
    // signed out it waits, and it lands once the shell knows which tabs show
    @Test
    fun aLinkToASectionWaitsForTheSignInAndTheTabs() {
        for (flavor in listOf("google", "ungoogle", "solana_dapp")) {
            val login = moduleFile("src/$flavor/java/com/bringyour/network/LoginActivity.kt").readText()
            val branch = between(login, "} else if (SectionLinks.deliver(u.toString())) {", "} else if (")
            assertTrue(flavor, branch.contains("if (app.device != null) {\n                        navigateToMain()\n                        return\n"))
        }
        val host = source("ui/MainNavHost.kt")
        assertTrue(host.contains("val sectionLink = askedInFront(SectionLinks.waiting)"))
        val landing = between(host, "LaunchedEffect(sectionLink, shell.settled) {", "\n    }\n")
        assertTrue(landing.contains("if (sectionLink == null || !shell.settled) {\n            return@LaunchedEffect"))
        assertTrue(landing.contains("mainNavViewModel.landing(section)?.let(openLanding)"))
        assertTrue(source("sidecar/SdkSidecarShell.kt").contains("controller.snapshot.toUi(settled = controller.isSettled)"))
    }

    // each screen the sdk's shell can name, but the tabs' own first screens
    @Test
    fun everyScreenALinkOpensIsMapped() {
        val opener = between(source("ui/MainNavHost.kt"), "private fun NavController.openShellScreen(", "private fun NavController.openSidecarSetting(")
        for (screenId in listOf(
            "settings", "survey", "widgets", "needs_you", "provider_locations", "contract_stats", "storage",
            "storage_move", "upgrade_for_balance", "upgrade_for_email", "earnings_key",
        )) {
            assertTrue(screenId, opener.contains("\"$screenId\" -> "))
        }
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
        // the run and the screens it opens (BotWiringTest)
        assertTrue(bot.contains("botRunScreens(navController, "))
        // T5 beside the run on a wide window
        val run = source("ui/bot/run/BotRunNavigation.kt")
        assertTrue(run.contains("composable<Route.BotHome> {"))
        assertTrue(run.contains("BotHomeScreen(destinations, agentsPane = { modifier -> BotAgentsPane(navController, modifier) })"))
        assertTrue(bot.contains("botAgentsScreens(navController)"))
        assertTrue(between(host, "composable<Route.SupportConversation>(", "composable<Route.GuestConversion>")
            .contains("SupportRoute(entry.savedStateHandle, openRate = openFeedbackSurvey)"))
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
        assertTrue(team.contains("TeamScreen("))
        assertTrue(team.contains("viewModel = hiltViewModel(entry),"))
        assertTrue(team.contains("onBack = { if (shows()) navController.popBackStack() },"))
        // joining a Team waits on no gate: the invitation's link opens it for anyone, once, and nothing of it is in the route (TM2)
        val join = between(accountGraph, "composable<Route.TeamJoin>(", "composable<Route.Bridge>(")
        assertTrue(join.contains("TeamJoinScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })"))
        assertTrue(source("ui/MainNavViewModel.kt").contains("@Serializable object TeamJoin : Route()"))
        assertTrue(between(host, "LaunchedEffect(teamInvite) {", "\n    }\n").contains("navController.navigate(Route.TeamJoin) {"))
        // asking to be let in: the invitation follows the person into the Team they joined with it, once they are signed in there,
        // ends with that sign-in, and is in no route either
        assertTrue(source("ui/MainNavViewModel.kt").contains("@Serializable object TeamAsk : Route()"))
        assertTrue(between(host, "LaunchedEffect(teamJoinedWith, sidecarShell) {", "\n    }\n").contains("openTeamAsk()"))
        assertTrue(between(host, "val openTeamAsk = {", "\n    }\n").contains("navController.navigate(Route.TeamAsk) {"))
        val application = source("MainApplication.kt")
        val switched = between(application, "private fun signInToNetwork(", "openSignInScreen()")
        assertTrue(between(switched, "if (completion is LoginClientCompletion.Ready) {", "}").contains("TeamInviteLinks.joined(invite)"))
        // signed out of the first network, an app that stops goes on with the one the person chose; a failure they were told of is not tried again
        assertTrue(switched.contains("pendingAccounts.opening(byJwt)"))
        assertTrue(source("ui/login/NetworkSwitchStep.kt").contains("application.pendingAccounts.notOpened(switch.byJwt)"))
        assertTrue(between(application, "private fun logoutInternal() {", "clearSignedOutNetworkState(").contains("TeamInviteLinks.signedOut()"))
        val bridge = between(accountGraph, "composable<Route.Bridge>(", "composable<Route.ConnectedApps>(")
        val openBridge = between(bridge, "if (sidecarShell) {", "} else {")
        assertTrue(openBridge.contains("BridgeScreen("))
        assertTrue(openBridge.contains("viewModel = hiltViewModel(),"))
        assertTrue(openBridge.contains("onBack = { navController.popBackStack() }"))
        assertTrue(bridge.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        val storage = between(accountGraph, "composable<Route.Storage>(", "\n                }\n")
        assertTrue(storage.contains("StorageScreen("))
        assertTrue(storage.contains("pair = { navController.navigate(Route.StoragePairing) },"))
        // "New repository" from the Team's repositories opens the form of Storage, once
        assertTrue(team.contains("currentBackStackEntry?.savedStateHandle?.set(WANTED_REPOSITORY, true)"))
        assertTrue(storage.contains("wantsRepository = wantsRepository,"))
        assertTrue(storage.contains("onRepositoryOpened = { entry.savedStateHandle[WANTED_REPOSITORY] = false },"))
        // a template's repository leads to its page there, once
        assertTrue(storage.contains("wantedPage = wantedPage,"))
        assertTrue(storage.contains("onPageOpened = { entry.savedStateHandle[WANTED_REPOSITORY_PAGE] = \"\" },"))
        for ((link, route) in listOf(
            "join" to "StorageJoin", "copies" to "StorageCopies", "bringBack" to "StorageBringBack", "moveHome" to "StorageMove(MOVE_HOME)",
            "moveToDevice" to "StorageMove(MOVE_TO_DEVICE)",
        )) {
            assertTrue(link, storage.contains("$link = { navController.navigate(Route.$route) },"))
        }
        // the export opens on the page of Storage, once
        assertTrue(storage.contains("planEnd = navController.storageLinks(),"))
        assertTrue(storage.contains("wantsExport = wantsExport,"))
        assertTrue(storage.contains("onExportOpened = { entry.savedStateHandle[WANTED_EXPORT] = false },"))
        assertTrue(between(host, "private fun NavController.storageLinks(", "\n)\n").contains("currentBackStackEntry?.savedStateHandle?.set(WANTED_EXPORT, true)"))
        // the question of this phone's own files opens by itself, over whatever page is open
        assertTrue(host.contains("if (sidecarShell) StorageJoinFirstSheet(opens = shell.opensStorageJoin)"))
        for (page in listOf("Storage", "StoragePairing", "StorageMove", "StorageJoin", "StorageBringBack", "StorageCopies")) {
            // Storage's page also has no way to itself for a signed-out network's row (b6b3ed663)
            val gate = if (page == "Storage") {
                "if (sidecarShell) CompositionLocalProvider(LocalSignedOutStorage provides null) {"
            } else {
                "if (sidecarShell) {"
            }
            assertTrue(page, between(accountGraph, "composable<Route.$page>(", "\n                }\n").contains(gate))
        }
        // Compute balance (T7) opens in the shell; outside it the route leaves at once
        val computeBalance = between(accountGraph, "composable<Route.ComputeBalance>(", "composable<Route.Team>(")
        val openComputeBalance = between(computeBalance, "if (sidecarShell) {", "} else {")
        for (argument in listOf(
            "onBack = { navController.popBackStack() },", "openStorage = { navController.navigate(Route.Storage) },", "storageLinks = navController.storageLinks(),",
        )) assertTrue(argument, openComputeBalance.contains(argument))
        assertTrue(computeBalance.contains("if (currentEntry === entry) navController.popBackStack()"))
        val connectedApps = between(accountGraph, "composable<Route.ConnectedApps>(", "composable<Route.Applications>(")
        val openConnectedApps = between(connectedApps, "if (sidecarShell) {", "} else {")
        assertTrue(openConnectedApps.contains("ConnectedAppsScreen("))
        assertTrue(openConnectedApps.contains("onBack = { navController.popBackStack() }"))
        assertTrue(connectedApps.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        assertTrue(openConnectedApps.contains("openApplications = { navController.navigate(Route.Applications)"))
        val applications = between(accountGraph, "composable<Route.Applications>(", "composable<Route.Storage>(")
        assertTrue(between(applications, "if (sidecarShell) {", "} else {").contains("ApplicationsScreen("))
        assertTrue(applications.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        // Rate URnetwork: today's survey under Settings (Q-UI-16)
        val rate = between(accountGraph, "composable<Route.RateUrnetwork>(", "composable<Route.AccountLeaderboard>(")
        assertTrue(rate.contains("RateUrnetworkScreen("))
        assertTrue(source("ui/feedback/RateUrnetworkScreen.kt").contains("FeedbackScreen(\n                overlayViewModel = overlayViewModel,"))
        // the Top 200 tile's cross-link opens Account › Leaderboard in the shell
        val boardLink = between(host, "openProtocolLeaderboard = {", "},")
        assertTrue(boardLink.contains("navController.navigate(Route.AccountLeaderboard) {"))
    }

    // the first run (START-1), from every page that waits for the account's first device
    @Test
    fun theFirstSetUpOpensInTheShellAndStaysOpenOverItsNewEnrollments() {
        val host = source("ui/MainNavHost.kt")
        val setUp = between(host, "composable<Route.SetUp>(", "composable<Route.Waiting>(")
        assertTrue(between(setUp, "if (sidecarShell) {", "} else {").contains("SetUpScreen("))
        assertTrue(setUp.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        assertTrue(host.contains("LocalSetUp provides setUp"))
        // a restore whose last step is a new code opens it over itself
        assertTrue(between(setUp, "RestoreScreen(", "} else {").contains("onNewCode = { navController.navigate(Route.SetUp) { launchSingleTop = true } }"))
        assertTrue(source("ui/account/setup/SetUpUi.kt").contains("followsEnrollment = false"))
        val page = source("ui/account/setup/SetUpScreen.kt")
        assertTrue(page.contains("ConfirmedSetUp(viewModel, scope"))
        assertTrue(page.contains("BittensorDeviceAuthenticator.authenticate("))
    }

    // the ways back for a device that lost its keys (DESIGN.md 5.9), from every page that then has nothing to show
    @Test
    fun theLostKeysPagesOpenInTheShell() {
        val host = source("ui/MainNavHost.kt")
        for ((page, screen) in listOf(
            between(host, "composable<Route.LostKeys>(", "composable<Route.TakeBack>(") to "LostKeysScreen(",
            between(host, "composable<Route.TakeBack>(", "composable<Route.Upgrade>(") to "TakeBackScreen(",
        )) {
            assertTrue(between(page, "if (sidecarShell) {", "} else {").contains(screen))
            assertTrue(page.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        }
        assertTrue(host.contains("LocalLostKeys provides lostKeys"))
        assertTrue(host.contains("LocalTeamPlan provides teamPlan"))
    }

    // signing out leaves the network first; a sign-in that ended by itself deletes nothing (D-UI-151, D-UI-76)
    @Test
    fun signOutAsksAndASignInThatEndedDoesNot() {
        val switcher = source("ui/components/AccountSwitcher.kt")
        assertTrue(between(switcher, "internal fun rememberSignOut()", "\n}\n").contains("it.beginSignOut()"))
        assertTrue(source("ui/kit/SidecarPage.kt").contains("val signOut = rememberAppSignOut()"))
        val application = source("MainApplication.kt")
        assertTrue(between(application, "private fun leaveAccount(", "\n    }\n").contains("logout(signedOutDevice)"))
        assertTrue(between(application, "private fun logoutInternal() {", "\n    }\n").contains("sidecarSignOut.forget()"))
        assertTrue(between(source("ui/MainNavHost.kt"), "LocalSignOutLinks provides signOutLinks", "MainNavContent(").contains("SignOutQuestionHost()"))
    }

    // a page signs this device out through the question alone, whatever leads there (owner decision 1250)
    @Test
    fun noPageSignsOutWithoutTheQuestion() {
        val plain = Regex("""\blogout\s*\(|\brememberAppSignOut\s*\(|::logout\b""")
        val pages = moduleFile("$SOURCE_DIR/ui").walkTopDown().filter { it.extension == "kt" }.associate { file ->
            file.name to file.readLines().filter { plain.containsMatchIn(it) && !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") }.map { it.trim() }
        }.filterValues { it.isNotEmpty() }
        val expected = mapOf(
            // the app's own sign-out, which rememberSignOut puts the question before
            "AccountSwitcher.kt" to listOf(
                "return rememberAppSignOut(first = application?.let { { it.beginSignOut() } })",
                "internal fun rememberAppSignOut(first: (() -> Unit)? = null): () -> Unit {",
                "application?.logout()",
            ),
            // a sign-in that ended by itself: what this phone has of the network stays
            "SidecarPage.kt" to listOf("val signOut = rememberAppSignOut()"),
            // buying asks for the account's own sign-in, in the same question (291eb9433), and what this phone has stays there too
            "PlanHost.kt" to listOf("val signOut = rememberAppSignOut()"),
            // the server deleted the network, as the person confirmed
            "SettingsScreen.kt" to listOf("if (application?.logout(signedOutDevice) == true) {"),
            // a guest network's conversion, whose contract is that it never signs out
            "GuestAccount.kt" to listOf("fun logout()"),
            "GuestConversionSheet.kt" to listOf("override fun logout() {}"),
        )
        assertEquals(expected, pages)
        val application = source("MainApplication.kt")
        assertTrue(between(application, "internal fun switchNetwork(", "\n    }\n").contains("leaveForAnother(stayed) { signInToNetwork(byJwt, invite) }"))
        assertTrue(source("ui/login/SwitchAccountScreen.kt").contains("application.leaveForAnother {"))
        assertTrue(source("ui/account/SessionsViewModel.kt").contains("beginSignOut(confirmed = true)"))
        assertTrue(between(source("ui/account/SessionsScreenModel.kt"), "if (target.row.current) {", "}").contains("signOutHere()"))
    }

    // a device that waits to be let in, from every page that waits for that
    @Test
    fun theWaitingPageOpensInTheShellAndStaysOpenAsItIsLetIn() {
        val host = source("ui/MainNavHost.kt")
        val waiting = between(host, "composable<Route.Waiting>(", "composable<Route.Upgrade>(")
        assertTrue(between(waiting, "if (sidecarShell) {", "} else {").contains("WaitingScreen("))
        assertTrue(waiting.contains("LaunchedEffect(navController) { navController.popBackStack() }"))
        assertTrue(host.contains("LocalWaiting provides waiting"))
        val page = source("ui/account/setup/WaitingUi.kt")
        assertTrue(page.contains("followsEnrollment = false"))
        // the recovery code: in no saved state, and wiped after the call
        assertFalse(page.contains("SavedStateHandle"))
        assertTrue(page.contains("words.fill(0)"))
    }

    @Test
    fun whatOnlyTheShellShowsWaitsOnTheGate() {
        val host = source("ui/MainNavHost.kt")
        // Account's rows (A1), none while the gate is closed
        val rows = between(host, "sidecarRows = if (accountRowsViewModel != null) {", "\n            },")
        assertTrue(rows.contains("AccountSidecarRowsState("))
        assertTrue(rows.contains("} else {\n                null"))
        val account = source("ui/account/AccountScreen.kt")
        assertTrue(between(account, "if (sidecarRows != null) {", "}").contains("AccountSidecarRows("))
        // Settings' Rate URnetwork row
        assertTrue(between(host, "openRateUrnetwork = if (sidecarShell) {", "},").contains("navController.navigate(Route.RateUrnetwork)"))
        val settings = source("ui/settings/SettingsScreen.kt")
        assertTrue(between(settings, "if (openRateUrnetwork != null) {", "Spacer(").contains("R.string.settings_rate_urnetwork"))
        // that the network needs a newer version (decision 1264) stands over every tab, whichever the gate shows
        assertTrue(between(host, "Column(Modifier.shellLinesTop(", "ShellBarLine(").contains("ShellUpdateLine(shell.updateRequired) { openAppUpdate(navHostContext) }"))
        // so does the limit of connected devices that holds this one off, which names a bigger plan only where the app sells it
        assertTrue(between(host, "Column(Modifier.shellLinesTop(", "ShellBarLine(").contains("CompositionLocalProvider(LocalSellsBiggerPlan provides sellsBiggerPlan) { ShellLimitLine(shell.deviceLimit) }"))
        // the wrong clock's line, beside them: only an open Sidecar measures it
        assertTrue(between(host, "Column(Modifier.shellLinesTop(", "MainNavContent(").contains("DeviceClockSlot(deviceClock)"))
        // and while it stands, the Connect tab doesn't say it again
        assertTrue(between(host, "Column(Modifier.shellLinesTop(", "MainNavContent(").contains("LocalDeviceClockSaid provides (deviceClock != null)"))
        // the migration bar (ST1), whose button opens the screen it names
        assertTrue(between(host, "Column(Modifier.shellLinesTop(", "MainNavContent(").contains("ShellBarLine(shell.bar) { screenId ->"))
        // what is lost with this device alone: over Storage, and over Burner's home where a code gets the person back in
        assertTrue(between(host, "Column(Modifier.shellLinesTop(", "MainNavContent(").contains("if (warns) ShellWarningLine(shell.warningId, onCreateCode = setUp) { navController.navigate(Route.OtherDevices) { launchSingleTop = true } }"))
        assertTrue(host.contains("val warns = warnsOnTop(navController, shell.warningId)"))
        assertTrue(host.contains("shown.hasRoute<Route.Storage>() || warningId == com.bringyour.sdk.Sdk.SidecarShellWarningOnlyDevice && shown.hasRoute<Route.BurnerHome>()"))
        // whichever of them stands, it begins below the system's bar
        assertTrue(host.contains("Column(Modifier.shellLinesTop(shown = shell.updateRequired || deviceClock != null || shell.deviceLimit != null || shell.bar != null || warns)) {"))
    }

    @Test
    fun accountsListIsTheSdksAndRunsOnlyWhileItShows() {
        val host = source("ui/MainNavHost.kt")
        // made in the shell alone: with the gate closed nothing of it is
        assertTrue(host.contains("val accountRowsViewModel: AccountRowsViewModel? = if (sidecarShell) hiltViewModel() else null"))
        assertTrue(host.contains("sidecarRows = if (accountRowsViewModel != null) {"))
        val viewModel = source("ui/account/AccountRowValues.kt")
        assertTrue(viewModel.contains("return (open.holder.shown() ?: open.rows).list"))
        // today's rows stand while the sdk has no list
        assertTrue(source("ui/account/AccountScreen.kt").contains("if (sidecarRows == null) {"))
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
        val beta = source("sidecar/BetaChannel.kt")
        assertTrue(beta.contains("get() = BuildConfig.DEBUG && !testChannel"))
    }

    @Test
    fun theShellReachesTheSdkOnlyThroughTheHostAndBindsItsSeams() {
        val module = source("sidecar/SidecarModule.kt")
        // android-ui-host's host, which opens the sdk's Sidecar behind the gate
        assertTrue(module.contains("abstract fun bindSidecarHost(host: SdkSidecarHost): SidecarHost"))
        assertTrue(module.contains("abstract fun bindSidecarSdkAccess(host: SdkSidecarHost): SidecarSdkAccess"))
        // the wrong clock over the sdk's Sidecar
        assertTrue(module.contains("abstract fun bindDeviceClockSource(source: SdkDeviceClockSource): DeviceClockSource"))
        // nothing of the shell, or of the host's seams and rules, reaches the
        // sdk, so a JVM test loads none of its gomobile classes
        for (path in listOf(
            "sidecar/SidecarHost.kt",
            "sidecar/UnavailableSidecarHost.kt",
            "sidecar/SidecarModule.kt",
            "sidecar/SidecarAnswers.kt",
            "sidecar/SidecarJson.kt",
            "sidecar/SidecarStatePresentation.kt",
            "sidecar/SidecarSurface.kt",
            "ui/shell/ShellUi.kt",
            "ui/shell/ShellStatus.kt",
            "sidecar/DeviceClock.kt",
            "ui/shell/DeviceClockSlot.kt",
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
