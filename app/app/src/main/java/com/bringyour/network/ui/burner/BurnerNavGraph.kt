package com.bringyour.network.ui.burner

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.burner.compose.BurnerComposePlace
import com.bringyour.network.ui.burner.compose.BurnerComposeScreen
import com.bringyour.network.ui.burner.compose.BurnerOutboxScreen
import com.bringyour.network.ui.burner.search.BurnerSearchScreen
import com.bringyour.network.ui.burner.category.BurnerCategoryScreen
import com.bringyour.network.ui.burner.category.CategoryPlace
import com.bringyour.network.ui.burner.group.BurnerGroupScreen
import com.bringyour.network.ui.burner.group.GroupPlace

/**
 * Burner's screens, inside the Burner tab's graph (Route.BurnerContainer):
 * the home and every screen its rows open. A screen that is not built yet
 * draws its name and what it will do; its track puts the screen in its place
 * here, and nothing else of the app's navigation changes.
 *
 * In a wide window the home, and where it fits the list of mail, stand beside
 * the NavHost (BurnerStartPanes), so their own places here draw nothing.
 */
internal fun NavGraphBuilder.burnerScreens(
    navController: NavController,
    // the profile's name, "" while it is not known (B2 fills it in)
    profileName: String,
) {
    composable<Route.BurnerHome> {
        if (1 < rememberBurnerPanes(navController).count) {
            BurnerPanePlaceholder()
        } else {
            BurnerHomeScreen(
                profileName = profileName,
                open = { route -> navController.navigate(route) { launchSingleTop = true } },
            )
        }
    }
    burnerScreen<BurnerRoute.AllInboxes> { BurnerMailListPlace(navController, BurnerMailPlace.AllInboxes) }
    burnerScreen<BurnerRoute.Inbox> { entry ->
        val route = entry.toRoute<BurnerRoute.Inbox>()
        BurnerMailListPlace(navController, BurnerMailPlace.Inbox(route.address, route.fromGroup, route.groupRepoId))
    }
    burnerScreen<BurnerRoute.CategoryInbox> { entry ->
        BurnerMailListPlace(navController, BurnerMailPlace.Category(entry.toRoute<BurnerRoute.CategoryInbox>().label))
    }
    burnerScreen<BurnerRoute.Message> { entry ->
        BurnerMessagePlace(navController, entry.toRoute<BurnerRoute.Message>().id)
    }
    burnerScreen<BurnerRoute.Search> { entry ->
        val place = entry.toRoute<BurnerRoute.Search>()
        BurnerSearchScreen(
            address = place.address,
            category = place.category,
            groupRepoId = place.groupRepoId,
            viewModel = hiltViewModel(),
            onCancel = { navController.popBackStack<BurnerRoute.Search>(inclusive = true) },
            open = { route -> navController.navigate(route) { launchSingleTop = true } },
        )
    }
    burnerCategoryScreen<BurnerRoute.Category>(navController) { CategoryPlace.Detail(it.label) }
    burnerCategoryScreen<BurnerRoute.NewCategory>(navController) { CategoryPlace.New }
    burnerCategoryScreen<BurnerRoute.CategoryLogin>(navController) { CategoryPlace.Login(it.label, it.entryId) }
    burnerGroupScreen<BurnerRoute.NewGroup>(navController) { GroupPlace.New }
    burnerGroupScreen<BurnerRoute.Group>(navController) { GroupPlace.Detail(it.address) }
    burnerGroupScreen<BurnerRoute.GroupPeople>(navController) { GroupPlace.AddPeople(it.address) }
    burnerComingScreen<BurnerRoute.Indexer>(navController)
    burnerScreen<BurnerRoute.Compose> { entry ->
        BurnerWritingPlace<BurnerRoute.Compose>(navController, BurnerComposePlace.New(entry.toRoute<BurnerRoute.Compose>().from))
    }
    burnerScreen<BurnerRoute.Reply> { entry ->
        BurnerWritingPlace<BurnerRoute.Reply>(navController, BurnerComposePlace.Reply(entry.toRoute<BurnerRoute.Reply>().id))
    }
    burnerScreen<BurnerRoute.Forward> { entry ->
        BurnerWritingPlace<BurnerRoute.Forward>(navController, BurnerComposePlace.Forward(entry.toRoute<BurnerRoute.Forward>().id))
    }
    burnerScreen<BurnerRoute.Kept> { entry ->
        BurnerWritingPlace<BurnerRoute.Kept>(navController, BurnerComposePlace.Kept(entry.toRoute<BurnerRoute.Kept>().id))
    }
    burnerScreen<BurnerRoute.Outbox> {
        BurnerOutboxScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack<BurnerRoute.Outbox>(inclusive = true) },
            open = { id -> navController.navigate(BurnerRoute.Kept(id)) { launchSingleTop = true } },
        )
    }
}

private inline fun <reified T : BurnerRoute> NavGraphBuilder.burnerCategoryScreen(
    navController: NavController,
    crossinline place: (T) -> CategoryPlace,
) {
    burnerScreen<T> { entry ->
        BurnerCategoryScreen(
            place = place(entry.toRoute<T>()),
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack<T>(inclusive = true) },
            open = { route -> navController.navigate(route) { launchSingleTop = true } },
        )
    }
}

private inline fun <reified T : BurnerRoute> NavGraphBuilder.burnerGroupScreen(
    navController: NavController,
    crossinline place: (T) -> GroupPlace,
) {
    burnerScreen<T> { entry ->
        val current = place(entry.toRoute<T>())
        BurnerGroupScreen(
            place = current,
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack<T>(inclusive = true) },
            open = { route ->
                navController.navigate(route) {
                    if (current == GroupPlace.New && route is BurnerRoute.Group) {
                        popUpTo<BurnerRoute.NewGroup> { inclusive = true }
                    }
                    launchSingleTop = true
                }
            },
        )
    }
}

/** A list of mail (B3, B4, B20), unless a pane at the start draws it. */
@Composable
private fun BurnerMailListPlace(navController: NavController, place: BurnerMailPlace) {
    if (BurnerPane.LIST in rememberBurnerPanes(navController).start) {
        BurnerPanePlaceholder()
    } else {
        BurnerMailListScreen(
            place = place,
            viewModel = hiltViewModel(),
            chosen = "",
            onBack = { navController.closeBurnerList(place) },
            open = { route -> navController.openFromBurnerList(route) },
        )
    }
}

/** A message (B12), with what stands beside it in the list it was opened from. */
@Composable
private fun BurnerMessagePlace(navController: NavController, id: String) {
    val viewModel: BurnerMessageViewModel = hiltViewModel()
    // the screen below it, while it is on top
    val below = remember { navController.previousBackStackEntry }
    val list = below?.takeIf { it.burnerPlace() != null }
    if (list != null) {
        val listViewModel: BurnerMailListViewModel = rememberEntryViewModel(list)
        // read here, so the message's neighbors follow the list
        val listed = listViewModel.model.ui
        LaunchedEffect(viewModel, listViewModel, listed) {
            viewModel.model.setNeighbors { listViewModel.model.neighbors(it) }
        }
    }
    BurnerMessageScreen(
        id = id,
        viewModel = viewModel,
        besideList = BurnerPane.LIST in rememberBurnerPanes(navController).start,
        // a second tap on its way out takes no other screen with it
        onBack = { navController.popBackStack<BurnerRoute.Message>(inclusive = true) },
        show = { next -> navController.openFromBurnerList(BurnerRoute.Message(next)) },
        open = { route -> navController.navigate(route) { launchSingleTop = true } },
    )
}

/** A message being written, and what became of it once it went. */
@Composable
private inline fun <reified T : BurnerRoute> BurnerWritingPlace(navController: NavController, place: BurnerComposePlace) {
    BurnerComposeScreen(
        place = place,
        viewModel = hiltViewModel(),
        // a second tap on its way out takes no other screen with it
        onBack = { navController.popBackStack<T>(inclusive = true) },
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

private inline fun <reified T : BurnerRoute> NavGraphBuilder.burnerComingScreen(navController: NavController) {
    burnerScreen<T> { entry ->
        BurnerComingScreen(
            route = entry.toRoute<T>(),
            onBack = { navController.popBackStack() },
        )
    }
}
