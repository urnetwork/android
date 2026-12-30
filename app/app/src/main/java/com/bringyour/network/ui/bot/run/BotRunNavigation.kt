package com.bringyour.network.ui.bot.run

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.keys.openProviderKey
import com.bringyour.network.ui.account.storage.MOVE_TO_DEVICE
import com.bringyour.network.ui.bot.BotHomeScreen
import com.bringyour.network.ui.bot.BotRunDestinations
import com.bringyour.network.ui.bot.BotRunViewModel
import com.bringyour.network.ui.bot.agents.BotAgentsFeedRoute
import com.bringyour.network.ui.bot.agents.BotAgentsPane
import com.bringyour.network.ui.bot.attached.botAttachedScreens
import com.bringyour.network.ui.bot.kept.KeptRoute
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRoute
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.bot.programs.BotProgramsPage
import com.bringyour.network.ui.bot.programs.BotProgramsRoute
import com.bringyour.network.ui.bot.sessions.BotHarnessesRoute
import com.bringyour.network.ui.bot.sessions.BotSessionListRoute
import com.bringyour.network.ui.bot.sessions.SHOWN_AGENT
import com.bringyour.network.ui.bot.sessions.botPage
import com.bringyour.network.ui.bot.sessions.botRunViewModel
import com.bringyour.network.ui.burner.BurnerRoute
import kotlinx.serialization.Serializable

/** Another model for where the next session's own fails, chosen in the picker (T4). */
@Serializable
internal data object BotRunFallbackRoute

/**
 * The Bot tab's first page (T1), the plan of its run (T25) and the runs in
 * harnesses open elsewhere (T21, T22). [openPrivacy] is null where the app has
 * no Privacy page.
 */
internal fun NavGraphBuilder.botRunScreens(navController: NavHostController, openPrivacy: (() -> Unit)?) {
    composable<Route.BotHome> { home ->
        val run = hiltViewModel<BotRunViewModel>()
        val destinations = remember(navController, openPrivacy == null) {
            navController.runDestinations(openPrivacy) {
                // the picker opens on the task of the session it was opened from
                run.pages.run.snapshot?.session?.taskId?.takeIf { it.isNotEmpty() }?.let { home.savedStateHandle[PICKER_TASK] = it }
            }
        }
        // the picker leaves the task it was left on, which the next session is for
        val task by remember(home) { home.savedStateHandle.getStateFlow(PICKER_TASK, "") }.collectAsStateWithLifecycle()
        val holder = run.pages.run.holder
        LaunchedEffect(holder, task) { if (holder != null && task.isNotEmpty()) run.calls.setTask(task) }
        val shown by remember(home) { home.savedStateHandle.getStateFlow(SHOWN_AGENT, "") }.collectAsStateWithLifecycle()
        LaunchedEffect(holder, shown) {
            if (holder == null || shown.isEmpty()) return@LaunchedEffect
            run.selectSession(shown)
            home.savedStateHandle[SHOWN_AGENT] = ""
        }
        BotHomeScreen(destinations, agentsPane = { modifier -> BotAgentsPane(navController, modifier) })
    }
    botPage<BotRunFallbackRoute> {
        val run = botRunViewModel(navController)
        PickerScreen(
            target = remember { PickerTarget(choice = true) },
            onBack = { navController.popBackStack() },
            onDone = { model ->
                run?.calls?.setFallback(model)
                navController.popBackStack()
            },
        )
    }
    botRunPlanScreen(navController)
    botAttachedScreens(navController)
}

private fun NavHostController.runDestinations(openPrivacy: (() -> Unit)?, onModels: () -> Unit) = BotRunDestinations(
    routes = BotRunRoutes(
        sessions = { navigate(BotSessionListRoute()) },
        harnesses = { navigate(BotHarnessesRoute()) },
        models = {
            onModels()
            navigate(Route.BotModels)
        },
        agents = { navigate(BotAgentsFeedRoute) },
        balance = { navigate(Route.BotBalance) },
        programs = { navigate(BotProgramsRoute()) },
        leftOpen = { navigate(BotLeftOpenRoute()) },
        unsavedWork = { navigate(KeptRoute) },
        amplifiers = { agentId -> navigate(BotProgramsPage.Amplifiers(agentId)) },
        fallback = { navigate(BotRunFallbackRoute) },
        key = { openProviderKey(it) },
        plans = { navigate(Route.Plans) },
        service = { navigate(Route.ServiceAsked(it.serviceId, it.featureIds, it.connection)) },
        erase = { navigate(it) },
    ),
    privacy = openPrivacy,
    sessions = { words -> navigate(BotSessionListRoute(words)) },
    skills = { navigate(BotProgramsPage.Skills) },
    templates = { navigate(BotProgramsPage.Templates()) },
    leftOpenItem = { runId, agentId, itemKey -> navigate(BotLeftOpenRoute(runId = runId, agentId = agentId, itemKey = itemKey)) },
    attachedRuns = { navigate(it) },
    plan = { navigate(it) },
    cloudMachine = { key -> navigate(Route.CloudMachines(key)) },
    // off a computer that soon can't hold it: no move stands yet
    storageMove = { navigate(Route.StorageMove(MOVE_TO_DEVICE)) },
    mail = { messageId -> navigate(BurnerRoute.Message(messageId)) },
    build = { path -> navigate(BotProgramsPage.GoAppBuild(path)) },
    settingsToConfirm = { navigate(Route.SettingsToConfirm) },
    calendars = { navigate(Route.CalendarLinks) },
)

// where BotModels reads the task it opens on, and leaves the one it was left on
private const val PICKER_TASK = "picker_task"
