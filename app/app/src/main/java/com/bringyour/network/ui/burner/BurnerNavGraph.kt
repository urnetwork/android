package com.bringyour.network.ui.burner

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.cloud.CloudEntry
import com.bringyour.network.ui.bot.balance.EnclaveOffer
import com.bringyour.network.ui.burner.category.CategoryScreen
import com.bringyour.network.ui.burner.category.NewCategoryScreen
import com.bringyour.network.ui.burner.compose.BurnerOutboxScreen
import com.bringyour.network.ui.burner.compose.ComposePlace
import com.bringyour.network.ui.burner.compose.ComposeScreen
import com.bringyour.network.ui.burner.deletions.HiddenTextsScreen
import com.bringyour.network.ui.burner.deletions.RemovedDeletionsScreen
import com.bringyour.network.ui.burner.forwarding.ForwardingScreen
import com.bringyour.network.ui.burner.group.GroupScreen
import com.bringyour.network.ui.burner.group.NewGroupScreen
import com.bringyour.network.ui.burner.indexer.IndexerPlaces
import com.bringyour.network.ui.burner.indexer.IndexerScreen
import com.bringyour.network.ui.burner.mail.MailListScreen
import com.bringyour.network.ui.burner.mail.MailListViewModel
import com.bringyour.network.ui.burner.mail.MailPlace
import com.bringyour.network.ui.burner.mail.MessageScreen
import com.bringyour.network.ui.burner.mailtools.MailToolsScreen
import com.bringyour.network.ui.burner.records.RecordsScreen
import com.bringyour.network.ui.burner.rules.RulesScreen
import com.bringyour.network.ui.burner.search.SearchScreen
import com.bringyour.network.ui.burner.senders.BlockedScreen
import com.bringyour.network.ui.burner.senders.CleanupPlace
import com.bringyour.network.ui.burner.senders.CleanupScreen
import com.bringyour.network.ui.burner.spam.SpamScreen
import com.bringyour.network.ui.burner.tools.BurnerSetupActivity
import com.bringyour.network.ui.kit.shown

/**
 * Burner's screens, inside the Burner tab's graph (Route.BurnerContainer):
 * the home and every screen its rows open. A screen that is not built yet
 * draws its name and what it will do; its track puts the screen in its place
 * here, and nothing else of the app's navigation changes.
 *
 * In a wide window the home, and where it fits the list of mail, stand beside
 * the NavHost (BurnerStartPanes), so their own places here draw nothing.
 */
internal fun NavGraphBuilder.burnerScreens(navController: NavController) {
    val open: (BurnerRoute) -> Unit = { route -> navController.navigate(route) { launchSingleTop = true } }
    composable<Route.BurnerHome> {
        if (1 < rememberBurnerPanes(navController).count) {
            BurnerPanePlaceholder()
        } else {
            BurnerHomeScreen(open = open, onPair = rememberPair())
        }
    }
    burnerScreen<BurnerRoute.AllInboxes> { MailPlaceScreen(navController, MailPlace.AllInboxes) }
    burnerScreen<BurnerRoute.Inbox> { entry -> MailPlaceScreen(navController, entry.mailPlace() ?: MailPlace.AllInboxes) }
    burnerScreen<BurnerRoute.CategoryInbox> { entry -> MailPlaceScreen(navController, entry.mailPlace() ?: MailPlace.AllInboxes) }
    burnerScreen<BurnerRoute.Message> { entry -> MessagePlace(navController, entry.toRoute<BurnerRoute.Message>().id, open) }
    burnerScreen<BurnerRoute.Search> { entry ->
        SearchScreen(entry.toRoute(), hiltViewModel(), navController.backFrom<BurnerRoute.Search>(), open)
    }
    burnerScreen<BurnerRoute.Category> { entry ->
        val route = entry.toRoute<BurnerRoute.Category>()
        CategoryScreen(route.label, hiltViewModel(), navController.backFrom<BurnerRoute.Category>(), open, route.addSite)
    }
    burnerScreen<BurnerRoute.NewCategory> {
        // what was made takes the form's place
        val next = { route: BurnerRoute ->
            navController.navigate(route) {
                if (route is BurnerRoute.Category) popUpTo<BurnerRoute.NewCategory> { inclusive = true }
                launchSingleTop = true
            }
        }
        NewCategoryScreen(hiltViewModel(), navController.backFrom<BurnerRoute.NewCategory>(), next, rememberPair())
    }
    burnerScreen<BurnerRoute.NewGroup> {
        val next = { route: BurnerRoute ->
            navController.navigate(route) {
                if (route is BurnerRoute.Group) popUpTo<BurnerRoute.NewGroup> { inclusive = true }
                launchSingleTop = true
            }
        }
        NewGroupScreen(
            hiltViewModel(), navController.backFrom<BurnerRoute.NewGroup>(), next, onTeam = { navController.navigate(Route.Team) }, onPair = rememberPair(),
        )
    }
    burnerScreen<BurnerRoute.Group> { entry ->
        GroupScreen(
            entry.toRoute<BurnerRoute.Group>().address, hiltViewModel(), navController.backFrom<BurnerRoute.Group>(), open,
            onTeam = { navController.navigate(Route.Team) },
        )
    }
    burnerScreen<BurnerRoute.MailTools> { entry ->
        val route = entry.toRoute<BurnerRoute.MailTools>()
        MailToolsScreen(
            route.address, route.groupRepoId, hiltViewModel(), navController.backFrom<BurnerRoute.MailTools>(), open,
            openApprovals = { navController.navigate(Route.AutomaticApprovals) },
        )
    }
    burnerScreen<BurnerRoute.Cleanup> { entry ->
        val place = CleanupPlace.Senders(entry.toRoute<BurnerRoute.Cleanup>().spam)
        CleanupScreen(place, hiltViewModel(), navController.backFrom<BurnerRoute.Cleanup>(), open)
    }
    burnerScreen<BurnerRoute.BlockSender> { entry ->
        val place = CleanupPlace.Sender(entry.toRoute<BurnerRoute.BlockSender>().messageId)
        CleanupScreen(place, hiltViewModel(), navController.backFrom<BurnerRoute.BlockSender>(), open)
    }
    burnerScreen<BurnerRoute.ChangeSender> { entry ->
        val place = entry.toRoute<BurnerRoute.ChangeSender>().let { CleanupPlace.Change(it.key, it.choice) }
        CleanupScreen(place, hiltViewModel(), navController.backFrom<BurnerRoute.ChangeSender>(), open)
    }
    burnerScreen<BurnerRoute.Blocked> { entry ->
        BlockedScreen(entry.toRoute<BurnerRoute.Blocked>().filter, hiltViewModel(), navController.backFrom<BurnerRoute.Blocked>(), open)
    }
    burnerScreen<BurnerRoute.Rules> {
        RulesScreen(hiltViewModel(), navController.backFrom<BurnerRoute.Rules>(), open, openModels = { navController.navigate(Route.BotModels) })
    }
    burnerScreen<BurnerRoute.Spam> {
        SpamScreen(hiltViewModel(), navController.backFrom<BurnerRoute.Spam>(), openModels = { navController.navigate(Route.BotModels) })
    }
    burnerScreen<BurnerRoute.Forwarding> {
        ForwardingScreen(hiltViewModel(), navController.backFrom<BurnerRoute.Forwarding>())
    }
    burnerScreen<BurnerRoute.Records> {
        RecordsScreen(
            hiltViewModel(), navController.backFrom<BurnerRoute.Records>(),
            openIndexer = { open(BurnerRoute.Indexer) }, openTools = { open(BurnerRoute.MailTools("", "")) },
        )
    }
    burnerScreen<BurnerRoute.RemovedDeletions> {
        RemovedDeletionsScreen(hiltViewModel(), navController.backFrom<BurnerRoute.RemovedDeletions>())
    }
    burnerScreen<BurnerRoute.HiddenTexts> {
        HiddenTextsScreen(hiltViewModel(), navController.backFrom<BurnerRoute.HiddenTexts>())
    }
    burnerScreen<BurnerRoute.Indexer> {
        val onPair = rememberPair()
        val places = remember(navController, onPair) {
            IndexerPlaces(
                onCloud = { store -> navController.navigate(Route.CloudSetup((if (store) CloudEntry.STORE else CloudEntry.INDEXER).name)) },
                onPair = onPair,
                onMove = { navController.navigate(Route.Storage) },
                onCredits = { navController.navigate(Route.ComputeBalance) },
                onRecords = { open(BurnerRoute.Records) },
                sellers = { EnclaveOffer(indexer = true) },
            )
        }
        IndexerScreen(hiltViewModel(), navController.backFrom<BurnerRoute.Indexer>(), places)
    }
    burnerScreen<BurnerRoute.Compose> { entry ->
        ComposeScreen(ComposePlace.New(entry.toRoute<BurnerRoute.Compose>().from), hiltViewModel(), navController.backFrom<BurnerRoute.Compose>())
    }
    burnerScreen<BurnerRoute.ComposeLink> { entry ->
        val place = entry.toRoute<BurnerRoute.ComposeLink>()
        ComposeScreen(ComposePlace.Link(place.id, place.link), hiltViewModel(), navController.backFrom<BurnerRoute.ComposeLink>())
    }
    burnerScreen<BurnerRoute.Reply> { entry ->
        ComposeScreen(ComposePlace.Reply(entry.toRoute<BurnerRoute.Reply>().id), hiltViewModel(), navController.backFrom<BurnerRoute.Reply>())
    }
    burnerScreen<BurnerRoute.Forward> { entry ->
        ComposeScreen(ComposePlace.Forward(entry.toRoute<BurnerRoute.Forward>().id), hiltViewModel(), navController.backFrom<BurnerRoute.Forward>())
    }
    burnerScreen<BurnerRoute.Kept> { entry ->
        ComposeScreen(ComposePlace.Kept(entry.toRoute<BurnerRoute.Kept>().id), hiltViewModel(), navController.backFrom<BurnerRoute.Kept>())
    }
    burnerScreen<BurnerRoute.Outbox> {
        BurnerOutboxScreen(hiltViewModel(), navController.backFrom<BurnerRoute.Outbox>()) { key -> open(BurnerRoute.Kept(key)) }
    }
}

/** Leaves the screen of [T]: a second tap on its way out takes no other screen with it. */
private inline fun <reified T : BurnerRoute> NavController.backFrom(): () -> Unit = { popBackStack<T>(inclusive = true) }

/** Pairs this device with the one that has the mail (ST18), a screen of its own over the app. */
@Composable
internal fun rememberPair(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { BurnerSetupActivity.openPair(context) } }
}

/** A list of mail (B3, B4, B14, B20), unless a pane at the start draws it. */
@Composable
private fun MailPlaceScreen(navController: NavController, place: MailPlace) {
    val start = rememberBurnerPanes(navController).start
    if (BurnerPane.LIST in start) {
        BurnerPanePlaceholder()
    } else {
        MailListScreen(
            place = place,
            viewModel = hiltViewModel(),
            chosen = "",
            onBack = { navController.closeBurnerList() },
            besideHome = BurnerPane.HOME in start,
            open = { route -> navController.openFromBurnerList(route) },
            openApproval = navController::openApproval,
        )
    }
}

/** One approval, over the page that waits for it. */
internal fun NavController.openApproval(approvalId: String) = navigate(Route.WaitingApproval(approvalId)) { launchSingleTop = true }

/** A message (B12), with what stands beside it in the list it was opened from. */
@Composable
private fun MessagePlace(navController: NavController, id: String, open: (BurnerRoute) -> Unit) {
    // the screen below it, while it is on top
    val below = remember { navController.previousBackStackEntry }
    val list = below?.takeIf { it.mailPlace() != null }?.let { rememberEntryViewModel<MailListViewModel>(it) }
    MessageScreen(
        id = id,
        viewModel = hiltViewModel(),
        besideList = BurnerPane.LIST in rememberBurnerPanes(navController).start,
        onBack = navController.backFrom<BurnerRoute.Message>(),
        neighbor = { key, older -> list?.mail?.controller?.neighborKey(key, older).orEmpty() },
        // read here, so the message's neighbors follow the list
        listed = list?.mail?.shown()?.window,
        show = { next -> navController.openFromBurnerList(BurnerRoute.Message(next)) },
        open = open,
        openApproval = navController::openApproval,
    )
}

private inline fun <reified T : BurnerRoute> NavGraphBuilder.burnerScreen(
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable<T>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
        content = content,
    )
}
