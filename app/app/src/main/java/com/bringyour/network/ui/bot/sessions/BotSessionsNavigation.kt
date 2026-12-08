package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.bringyour.network.R
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.bot.BotRunViewModel
import com.bringyour.network.ui.bot.BotSlash
import kotlinx.serialization.Serializable

/** T9, opened from T1's session pill. */
@Serializable
internal data object BotSessionListRoute

/** T2, opened from T1's harness pill. */
@Serializable
internal data object BotHarnessesRoute

/** T3, opened from T2's Create remote harness: coming (AN-17). */
@Serializable
internal data object BotCreateHarnessRoute

/** T13, opened from T1's programs pill: coming (AN-19). */
@Serializable
internal data object BotProgramsRoute

/**
 * The run screen's model (T1), which holds the session T9 marks current and
 * takes the person's choice: the one of T1's page in the Bot tab's graph,
 * null where that page is not under this one.
 */
@Composable
private fun botRunViewModel(navController: NavHostController): BotRunViewModel? {
    val owner = LocalViewModelStoreOwner.current
    val home = remember(owner) { runCatching { navController.getBackStackEntry(Route.BotHome) }.getOrNull() }
    return home?.let { hiltViewModel<BotRunViewModel>(it) }
}

/** The routes of T9, T2, T3 and T13's entry, in the Bot tab's graph. */
internal fun NavGraphBuilder.botSessionsScreens(navController: NavHostController) {
    composable<BotSessionListRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        val viewModel: BotSessionListViewModel = hiltViewModel()
        val run = botRunViewModel(navController)
        BotSessionListPage(
            viewModel = viewModel,
            currentAgent = run?.ui?.sessionAgent,
            run = object : BotSessionListRunActions {
                override fun compact() {
                    run?.actions?.command(BotSlash.Compact(""))
                }

                override fun newSession() {
                    run?.actions?.command(BotSlash.New)
                }

                override fun select(agentId: String) {
                    run?.selectSession(agentId)
                }
            },
            onBack = { navController.popBackStack() },
        )
    }
    composable<BotHarnessesRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        BotHarnessesPage(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onCreate = { navController.navigate(BotCreateHarnessRoute) },
        )
    }
    composable<BotCreateHarnessRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        BotComingFrame(R.string.bot_harnesses_create, R.string.bot_harnesses_create_line, onBack = { navController.popBackStack() })
    }
    composable<BotProgramsRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        BotComingFrame(R.string.bot_programs_title, R.string.bot_programs_line, onBack = { navController.popBackStack() })
    }
}
