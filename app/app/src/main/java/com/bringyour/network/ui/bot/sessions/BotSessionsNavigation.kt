package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.bot.BotRunViewModel
import com.bringyour.network.ui.bot.BotSlash
import com.bringyour.network.ui.bot.agents.BotAgentCardRoute
import com.bringyour.network.ui.bot.harnesses.BotCreateHarnessScreen
import com.bringyour.network.ui.bot.harnesses.BotHarnessesPage
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRoute
import com.bringyour.network.ui.bot.programs.ProgramsPage
import com.bringyour.network.ui.kit.shown
import kotlinx.serialization.Serializable

/** T9, opened from T1's session pill. */
@Serializable
internal data object BotSessionListRoute

/** T2, opened from T1's harness pill. */
@Serializable
internal data object BotHarnessesRoute

/** T3, opened from T2's Create remote harness: the signed launch review on this device. */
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
internal fun botRunViewModel(navController: NavHostController): BotRunViewModel? {
    val owner = LocalViewModelStoreOwner.current
    val home = remember(owner) { runCatching { navController.getBackStackEntry(Route.BotHome) }.getOrNull() }
    return home?.let { hiltViewModel<BotRunViewModel>(it) }
}

private fun NavHostController.openInRun(run: BotRunViewModel?, agentId: String) {
    run?.selectSession(agentId)
    popBackStack(Route.BotHome, inclusive = false)
}

// one tap on a run, which may be the same run again
private class Opening(val runId: String, val label: String)

/**
 * A run's session opened from another Bot page, an agent's card (T8), whose
 * [content] gets the opener: given a run and its agent's name, T1 takes the
 * agent here that holds the run's session and shows, or Switch (T10) opens
 * over the page, after which T1 takes the agent that goes on with it. The
 * sessions are read only once a run is opened.
 */
@Composable
internal fun BotSessionOpener(
    navController: NavHostController,
    content: @Composable (open: (runId: String, label: String) -> Unit) -> Unit,
) {
    var opening by remember { mutableStateOf<Opening?>(null) }
    content { runId, label -> opening = Opening(runId, label) }
    val run = opening ?: return
    val viewModel: BotSessionsViewModel = hiltViewModel()
    val home = botRunViewModel(navController)
    val ui = viewModel.sidecar.shown()
    val holder = viewModel.sidecar.holder
    LaunchedEffect(holder, run) { if (holder != null) viewModel.actions.openRun(run.runId, run.label) }
    BotSessionSheets(ui, home?.models, viewModel.actions) { navController.openInRun(home, it) }
}

/** Only the agent already opened by the verified TalkPack call. Never create or send. */
@Composable
private fun skillTalk(navController: NavHostController): ((String) -> Unit)? {
    val run = botRunViewModel(navController) ?: return null
    return { agent -> navController.openInRun(run, agent) }
}

/** A page of the Bot tab, which slides in over the one it was opened from. */
internal inline fun <reified T : Any> NavGraphBuilder.botPage(crossinline page: @Composable (NavBackStackEntry) -> Unit) {
    composable<T>(
        enterTransition = NavigationAnimations.enterTransition(),
        exitTransition = NavigationAnimations.exitTransition(),
        popEnterTransition = NavigationAnimations.popEnterTransition(),
        popExitTransition = NavigationAnimations.popExitTransition(),
    ) { page(it) }
}

/** The routes of T9, T2, T3 and T13, in the Bot tab's graph. */
internal fun NavGraphBuilder.botSessionsScreens(navController: NavHostController) {
    botPage<BotSessionListRoute> {
        val run = botRunViewModel(navController)
        BotSessionsPage(
            viewModel = hiltViewModel(),
            currentAgent = run?.ui?.sessionAgent,
            models = run?.models,
            run = object : BotSessionsRunActions {
                override fun compact() {
                    run?.actions?.command(BotSlash.Compact(""))
                }

                override fun file(path: String, agentId: String) {
                    run?.openFile(path, agentId)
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
    botPage<BotHarnessesRoute> {
        BotHarnessesPage(
            viewModel = hiltViewModel(),
            programs = hiltViewModel(),
            onTalk = skillTalk(navController),
            onBack = { navController.popBackStack() },
            onCreate = { navController.navigate(BotCreateHarnessRoute) },
        )
    }
    botPage<BotCreateHarnessRoute> { BotCreateHarnessScreen(onBack = { navController.popBackStack() }) }
    botPage<BotProgramsRoute> {
        BotSessionOpener(navController) { open ->
            ProgramsPage(
                openProblem = { programId, itemKey -> navController.navigate(BotLeftOpenRoute(programId = programId, itemKey = itemKey)) },
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack() },
                onRun = open,
                onTalk = skillTalk(navController),
                onAgent = { name -> navController.navigate(BotAgentCardRoute(name)) },
            )
        }
    }
}
