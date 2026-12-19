package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.bringyour.network.ui.bot.agents.BotAgentCardRoute
import com.bringyour.network.ui.bot.programs.ProgramsPage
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

/** T13, opened from T1's programs pill (ProgramsPage and its review pages). */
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

/**
 * A run's session opened from another Bot page, an agent's card (T8), whose
 * [content] gets the opener: given a run and its agent's name, T1 takes the
 * agent of this device's Harness that holds the run's session and shows, or
 * Switch (T10) opens over the page for that session, ContinuePlan's answer
 * shown before the person's Switch, after which T1 takes the agent that
 * continues it. The reads and Switch run as T9's do, through the Harness T1
 * opened (BotSessionListViewModel), on a model of this page's own.
 */
@Composable
internal fun BotSessionOpener(
    navController: NavHostController,
    content: @Composable (open: (runId: String, label: String) -> Unit) -> Unit,
) {
    val viewModel: BotSessionListViewModel = hiltViewModel()
    val run = botRunViewModel(navController)
    val ui = viewModel.model.ui
    val selected = ui.selected
    LaunchedEffect(selected) {
        if (selected != null) {
            viewModel.selectedTaken()
            run?.selectSession(selected)
            navController.popBackStack(Route.BotHome, inclusive = false)
        }
    }
    content { runId, label -> viewModel.openRun(runId, label) }
    ui.switch?.let { BotSwitchSheet(it, ui.models, viewModel.settings, viewModel.actions) }
}

/** Only the agent already opened by the verified TalkPack call. Never create or send. */
@Composable
private fun skillTalk(navController: NavHostController): ((String) -> Unit)? {
    val run = botRunViewModel(navController) ?: return null
    return { agent ->
        run.selectSession(agent)
        navController.popBackStack(Route.BotHome, inclusive = false)
    }
}

/** The routes of T9, T2, T3 and T13, in the Bot tab's graph. */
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

                override fun file(path: String, agent: String) {
                    run?.openFile(path, agent)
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
            remote = hiltViewModel(),
            programs = hiltViewModel(),
            onTalk = skillTalk(navController),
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
        BotCreateHarnessFrame(R.string.bot_harnesses_create, R.string.bot_harnesses_create_line, onBack = { navController.popBackStack() })
    }
    composable<BotProgramsRoute>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) {
        val run = botRunViewModel(navController)
        BotSessionOpener(navController) { open ->
            ProgramsPage(
                openProblem = run?.threads?.problemRoute { navController.popBackStack() },
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack() },
                onRun = open,
                onTalk = skillTalk(navController),
                onAgent = { name -> navController.navigate(BotAgentCardRoute(name)) },
            )
        }
    }
}
