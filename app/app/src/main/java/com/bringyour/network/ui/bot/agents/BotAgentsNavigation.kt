package com.bringyour.network.ui.bot.agents

import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
internal data object BotAgentsFeedRoute

// The selected name and its owner stay in the feed view model. A restored route alone carries no selection.
@Serializable
private data object BotAgentCardRoute

internal fun NavGraphBuilder.botAgentsScreens(navController: NavHostController) {
    composable<BotAgentsFeedRoute> { entry ->
        val viewModel: BotAgentsViewModel = hiltViewModel(entry)
        BotAgentsScreen(
            viewModel = viewModel,
            page = BotAgentsPage.Feed,
            onBack = { navController.popBackStack() },
            onAgent = { displayed, name ->
                if (viewModel.select(displayed, name)) {
                    navController.navigate(BotAgentCardRoute) { launchSingleTop = true }
                }
            },
        )
    }
    composable<BotAgentCardRoute> { entry ->
        val feedEntry = remember(entry) { navController.getBackStackEntry(BotAgentsFeedRoute) }
        val viewModel: BotAgentsViewModel = hiltViewModel(feedEntry)
        BotAgentsScreen(
            viewModel = viewModel,
            page = BotAgentsPage.Agent,
            onBack = { navController.popBackStack() },
        )
    }
}
