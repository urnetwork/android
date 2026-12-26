package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.R
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.bot.programs.BotProgramsPage
import com.bringyour.network.ui.bot.sessions.BotSessionOpener
import com.bringyour.network.ui.components.LocalWindowLayout
import kotlinx.serialization.Serializable

/** T5, opened from T1's agent pill. */
@Serializable
internal data object BotAgentsFeedRoute

/**
 * T8 for the agent [name]. The page shows only what the current member's
 * agents are read to be under the current sign-in: a route restored for
 * another sign-in shows that the agent is gone, never another member's.
 */
@Serializable
internal data class BotAgentCardRoute(val name: String)

/**
 * The model the pane beside the run and the feed share, scoped to the Bot
 * tab's graph, so what the person writes goes from page to page and ends with
 * the tab.
 */
@Composable
private fun botAgentsViewModel(navController: NavHostController): BotAgentsViewModel {
    val owner = LocalViewModelStoreOwner.current
    val tab = remember(owner) { navController.getBackStackEntry(Route.BotContainer) }
    return hiltViewModel(tab)
}

@Composable
private fun BotAgentsHere(navController: NavHostController, onBack: (() -> Unit)?) {
    val viewModel = botAgentsViewModel(navController)
    val label = stringResource(R.string.delivery_review_failed)
    BotSessionOpener(navController) { open ->
        BotAgentsPage(
            viewModel = viewModel,
            onBack = onBack,
            onAgent = { name -> navController.navigate(BotAgentCardRoute(name)) },
            onOpenRun = { run -> open(run, label) },
            onSettingsToConfirm = { navController.navigate(Route.SettingsToConfirm) },
        )
    }
}

/** The routes of T5 and T8, in the Bot tab's graph. */
internal fun NavGraphBuilder.botAgentsScreens(navController: NavHostController) {
    composable<BotAgentsFeedRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) { BotAgentsHere(navController) { navController.popBackStack() } }
    composable<BotAgentCardRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        val feed = botAgentsViewModel(navController)
        val viewModel: BotAgentViewModel = hiltViewModel()
        // on a wide window the feed is the pane beside the run, which Message returns to
        val besideTheRun = LocalWindowLayout.current.widthDp >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND
        // a run's session opens in the run screen (T1), through Switch (T10) where this device's harness doesn't hold it
        BotSessionOpener(navController) { open ->
            BotAgentPage(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onAgent = { name -> navController.navigate(BotAgentCardRoute(name)) },
                onMessage = {
                    feed.actions.messageAgent(viewModel.name)
                    if (!navController.popBackStack(BotAgentsFeedRoute, inclusive = false)) {
                        navController.popBackStack(Route.BotHome, inclusive = false)
                        if (!besideTheRun) navController.navigate(BotAgentsFeedRoute)
                    }
                },
                onRun = { run -> open(run, viewModel.name) },
                onReviewer = { navController.navigate(BotProgramsPage.Reviewer(agent = viewModel.name)) },
                onAmplifiers = { agentId -> navController.navigate(BotProgramsPage.Amplifiers(agentId)) },
            )
        }
    }
}

/** T5 beside the run on a wide window (T1's home), its agents opened over it. */
@Composable
internal fun BotAgentsPane(navController: NavHostController, modifier: Modifier = Modifier) {
    Box(modifier) { BotAgentsHere(navController, onBack = null) }
}
