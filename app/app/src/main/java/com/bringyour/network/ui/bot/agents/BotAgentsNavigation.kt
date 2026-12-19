package com.bringyour.network.ui.bot.agents

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.R
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.bot.sessions.BotSessionOpener
import com.bringyour.network.ui.components.LocalWindowLayout
import kotlinx.serialization.Serializable

/** T5, opened from T1's agent pill. */
@Serializable
internal data object BotAgentsFeedRoute

/**
 * T8 for the agent [name]. The card shows only what the current member's
 * Graph answers for that name under the current sign-in, read when the page
 * shows: a route restored for another sign-in shows that the agent is gone,
 * never another member's card.
 */
@Serializable
internal data class BotAgentCardRoute(val name: String)

/**
 * The model the Bot tab's agents pages share: the pane beside the run, the
 * feed and each card, scoped to the Bot tab's graph, so what the person
 * writes and the card they opened go from page to page and end with the tab.
 */
@Composable
internal fun botAgentsViewModel(navController: NavHostController): BotAgentsViewModel {
    val owner = LocalViewModelStoreOwner.current
    val tab = remember(owner) { navController.getBackStackEntry(Route.BotContainer) }
    return hiltViewModel(tab)
}

/** The routes of T5 and T8, in the Bot tab's graph. */
internal fun NavGraphBuilder.botAgentsScreens(navController: NavHostController) {
    composable<BotAgentsFeedRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        val viewModel = botAgentsViewModel(navController)
        val label = stringResource(R.string.delivery_review_failed)
        BotSessionOpener(navController) { open ->
            BotAgentsFeedPage(
                viewModel = viewModel,
                page = BotAgentsPages.FEED,
                onBack = { navController.popBackStack() },
                onAgent = { name, from ->
                    viewModel.returnTo(from)
                    navController.navigate(BotAgentCardRoute(name))
                },
                openDelivery = { run -> open(run, label) },
            )
        }
    }
    composable<BotAgentCardRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) { entry ->
        val name = remember(entry) { entry.toRoute<BotAgentCardRoute>().name }
        val viewModel = botAgentsViewModel(navController)
        // on a wide window the chat is the pane beside the run, which Message returns to
        val besideTheRun = LocalWindowLayout.current.widthDp >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND
        // a run's session opens in the run screen (T1), through Switch (T10) where this device's Harness doesn't hold it
        BotSessionOpener(navController) { open ->
            BotAgentCardPage(
                viewModel = viewModel,
                name = name,
                onBack = { navController.popBackStack() },
                actions = object : BotAgentCardActions {
                    override fun retry() = viewModel.retryAgent()

                    override fun openAgent(name: String) {
                        navController.navigate(BotAgentCardRoute(name))
                    }

                    override fun message(name: String) {
                        viewModel.messageAgent(name)
                        if (navController.popBackStack(BotAgentsFeedRoute, inclusive = false)) return
                        navController.popBackStack(Route.BotHome, inclusive = false)
                        if (!besideTheRun) navController.navigate(BotAgentsFeedRoute)
                    }

                    override fun openRun(run: String) = open(run, name)
                },
            )
        }
    }
}

/** T5 beside the run on a wide window (T1's home), its cards opened over it. */
@Composable
internal fun BotAgentsPane(navController: NavHostController, modifier: Modifier = Modifier) {
    val viewModel = botAgentsViewModel(navController)
    val label = stringResource(R.string.delivery_review_failed)
    BotSessionOpener(navController) { open ->
        BotAgentsFeedPage(
            viewModel = viewModel,
            page = BotAgentsPages.PANE,
            onBack = null,
            onAgent = { name, from ->
                viewModel.returnTo(from)
                navController.navigate(BotAgentCardRoute(name))
            },
            modifier = modifier,
            openDelivery = { run -> open(run, label) },
        )
    }
}
