package com.bringyour.network.ui.burner

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route

/**
 * Burner's screens, inside the Burner tab's graph (Route.BurnerContainer):
 * the home and every screen its rows open. A screen that is not built yet
 * draws its name and what it will do; its track puts the screen in its place
 * here, and nothing else of the app's navigation changes.
 */
internal fun NavGraphBuilder.burnerScreens(
    navController: NavController,
    // the profile's name, "" while it is not known (B2 fills it in)
    profileName: String,
) {
    composable<Route.BurnerHome> {
        BurnerHomeScreen(
            profileName = profileName,
            open = { route -> navController.navigate(route) { launchSingleTop = true } },
        )
    }
    burnerComingScreen<BurnerRoute.AllInboxes>(navController)
    burnerComingScreen<BurnerRoute.Inbox>(navController)
    burnerComingScreen<BurnerRoute.Search>(navController)
    burnerComingScreen<BurnerRoute.Category>(navController)
    burnerComingScreen<BurnerRoute.NewCategory>(navController)
    burnerComingScreen<BurnerRoute.NewGroup>(navController)
    burnerComingScreen<BurnerRoute.Group>(navController)
    burnerComingScreen<BurnerRoute.Indexer>(navController)
    burnerComingScreen<BurnerRoute.Compose>(navController)
}

private inline fun <reified T : BurnerRoute> NavGraphBuilder.burnerComingScreen(navController: NavController) {
    composable<T>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) { entry ->
        BurnerComingScreen(
            route = entry.toRoute<T>(),
            onBack = { navController.popBackStack() },
        )
    }
}
