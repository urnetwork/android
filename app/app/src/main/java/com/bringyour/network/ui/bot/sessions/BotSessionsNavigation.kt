package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.bringyour.network.ui.burner.BurnerRoute
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.bringyour.network.ui.NavigationAnimations
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.WANTED_REPOSITORY_PAGE
import com.bringyour.network.ui.account.bridge.BridgeDeviceUi
import com.bringyour.network.ui.account.bridge.BridgeHarnessUi
import com.bringyour.network.ui.bot.BotRunViewModel
import com.bringyour.network.ui.bot.agents.BotAgentCardRoute
import com.bringyour.network.ui.bot.attached.BotAttachedRunsRoute
import com.bringyour.network.ui.bot.balance.LocalPlanSheets
import com.bringyour.network.ui.bot.goapps.GoAppEditor
import com.bringyour.network.ui.bot.harnesses.BotHarnessesPage
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRoute
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.bot.programs.BotProgramsPage
import com.bringyour.network.ui.bot.programs.ProgramsRoutes
import com.bringyour.network.ui.bot.programs.botProgramsScreens
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.memory.SettingsMemoryRoute
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

/** T9, opened from T1's session pill, or with the words that /open looks for. */
@Serializable
internal data class BotSessionListRoute(val query: String = "")

/** The model that a session goes on with here (T10), chosen in the picker (T4). */
@Serializable
internal data object BotSwitchModelRoute

/** T2, opened from T1's harness pill, with the agents of the harness [open] over it. */
@Serializable
internal data class BotHarnessesRoute(val open: String = "")

/** A harness that Bridge lists, opened in Bot: its session, the agents at work in it, or the runs of a connected one. */
internal fun NavHostController.openHarness(row: BridgeHarnessUi, device: BridgeDeviceUi?) = when (row.openId) {
    Sdk.SidecarBridgeOpenRun -> if (device?.whoseId == "this_device") {
        navigate(Route.BotHome)
        currentBackStackEntry?.savedStateHandle?.set(SHOWN_AGENT, row.agentId)
    } else {
        navigate(BotRemoteSessionRoute(row.harnessKey, row.agentId, row.runId, device?.name.orEmpty(), row.text.ifEmpty { row.name }))
    }
    Sdk.SidecarBridgeOpenAgents -> navigate(BotHarnessesRoute(row.harnessKey))
    Sdk.SidecarBridgeOpenAttached -> navigate(BotAttachedRunsRoute(row.attachedRunId))
    Sdk.SidecarBridgeOpenAttachedRuns -> navigate(BotAttachedRunsRoute())
    else -> Unit
}

/** Where T1 reads the agent whose session a page of another tab opened. */
internal const val SHOWN_AGENT = "shown_agent"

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

// the model chosen for a switch, on the page that asked for it
private const val SWITCH_MODEL = "switch_model"

/** Opens the picker for the model of a switch, and tells the switch over this page what was chosen. */
@Composable
private fun switchModel(navController: NavHostController): SwitchModel {
    val page = LocalViewModelStoreOwner.current as? NavBackStackEntry
    val chosen = remember(page) { page?.savedStateHandle?.getStateFlow(SWITCH_MODEL, "") ?: MutableStateFlow("") }.collectAsStateWithLifecycle()
    return remember(page) {
        SwitchModel(
            chosen = chosen,
            onTaken = { page?.savedStateHandle?.set(SWITCH_MODEL, "") },
            onOpen = { navController.navigate(BotSwitchModelRoute) },
        )
    }
}

/**
 * A run's session opened from another Bot page, an agent's card (T8), whose
 * [content] gets the opener: given a run and its agent's name, T1 takes the
 * agent here that holds the run's session and shows, or Switch (T10) opens
 * over the page, after which T1 takes the agent that goes on with it. One that
 * another harness has open is watched on its own page. The sessions are read
 * only once a run is opened.
 */
@Composable
internal fun BotSessionOpener(
    navController: NavHostController,
    content: @Composable (open: (runId: String, label: String) -> Unit) -> Unit,
) {
    var opening by remember { mutableStateOf<Opening?>(null) }
    // the switch stays with the page while the model for it is chosen
    var used by rememberSaveable { mutableStateOf(false) }
    content { runId, label ->
        opening = Opening(runId, label)
        used = true
    }
    if (!used) return
    val viewModel: BotSessionsViewModel = hiltViewModel()
    val home = botRunViewModel(navController)
    val ui = viewModel.sidecar.shown()
    val holder = viewModel.sidecar.holder
    LaunchedEffect(holder, opening) {
        val run = opening
        if (holder != null && run != null) {
            viewModel.actions.openRun(run.runId, run.label)
            opening = null
        }
    }
    BotSessionSheets(ui, switchModel(navController), viewModel.actions, onJoin = { navController.navigate(it) }) { navController.openInRun(home, it) }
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

/** The routes of T9, T10's model, T2 and T13's pages, in the Bot tab's graph. */
internal fun NavGraphBuilder.botSessionsScreens(navController: NavHostController) {
    botPage<BotSessionListRoute> { entry ->
        val run = botRunViewModel(navController)
        BotSessionsPage(
            viewModel = hiltViewModel(),
            words = entry.toRoute<BotSessionListRoute>().query,
            currentAgent = run?.sessionAgent,
            onModel = switchModel(navController),
            run = object : BotSessionsRunActions {
                override fun compact() {
                    run?.calls?.openCompact()
                }

                override fun file(path: String, agentId: String) {
                    run?.openFile(path, agentId)
                }

                override fun newSession() {
                    run?.calls?.newSession()
                }

                override fun select(agentId: String) {
                    run?.selectSession(agentId)
                }
            },
            onJoin = { navController.navigate(it) },
            onErase = { navController.navigate(it) },
            onBack = { navController.popBackStack() },
            onHiddenTexts = { navController.navigate(BurnerRoute.HiddenTexts) },
        )
    }
    botPage<BotRemoteSessionRoute> {
        BotRemoteSessionPage(hiltViewModel(), onBack = { navController.popBackStack() }, openBalance = { navController.navigate(Route.BotBalance) }, onErase = { navController.navigate(it) })
    }
    botPage<BotSwitchModelRoute> {
        PickerScreen(
            target = remember { PickerTarget(choice = true) },
            onBack = { navController.popBackStack() },
            onDone = { model ->
                navController.previousBackStackEntry?.savedStateHandle?.set(SWITCH_MODEL, model)
                navController.popBackStack()
            },
        )
    }
    botPage<BotHarnessesRoute> { entry ->
        val plans = LocalPlanSheets.current
        BotHarnessesPage(
            viewModel = hiltViewModel(),
            onSkills = { navController.navigate(BotProgramsPage.Skills) },
            onImport = { name -> navController.navigate(BotProgramsPage.SkillImport(name)) },
            onSession = { navController.navigate(it) },
            onBack = { navController.popBackStack() },
            onCreate = plans?.let { { it.openEnclave(false) } },
            open = entry.toRoute<BotHarnessesRoute>().open,
        )
    }
    botProgramsScreens(navController) { page ->
        val run = botRunViewModel(navController)
        val plans = LocalPlanSheets.current
        BotSessionOpener(navController) { openRun ->
            page(
                object : ProgramsRoutes {
                    override val editor = run?.let { GoAppEditor(it.files, it.fileHost) }

                    override fun back() {
                        navController.popBackStack()
                    }

                    override fun run(runId: String, name: String) = openRun(runId, name)
                    override fun deadline(runId: String) = openRun(runId, "")
                    override fun agent(name: String) = navController.navigate(BotAgentCardRoute(name))

                    // only the agent that the verified TalkPack call opened: never one to create, or to send to
                    override fun talk(agentId: String) = navController.openInRun(run, agentId)
                    override fun problem(programId: String, key: String) = navController.navigate(BotLeftOpenRoute(programId = programId, itemKey = key))
                    override fun memory() = navController.navigate(SettingsMemoryRoute)
                    override fun approvals() = navController.navigate(Route.PendingApprovals)
                    override fun moveStorage() = navController.navigate(Route.StorageMove())
                    override fun modelRules() = navController.navigate(Route.BotModelSettings)
                    override fun enclave() { plans?.openEnclave(false) }
                    override fun connections() = navController.navigate(Route.ConnectedServices)

                    override fun repository(key: String) {
                        navController.navigate(Route.Storage)
                        navController.currentBackStackEntry?.savedStateHandle?.set(WANTED_REPOSITORY_PAGE, key)
                    }

                    override fun open(page: BotProgramsPage) = navController.navigate(page)
                },
            )
        }
    }
}
