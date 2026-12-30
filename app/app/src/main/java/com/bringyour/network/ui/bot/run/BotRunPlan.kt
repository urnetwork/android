package com.bringyour.network.ui.bot.run

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.bot.programs.PlanFrame
import com.bringyour.network.ui.bot.programs.PlanUi
import com.bringyour.network.ui.bot.programs.WorkNoPlanLine
import com.bringyour.network.ui.bot.programs.WorkStatusLines
import com.bringyour.network.ui.bot.programs.planActions
import com.bringyour.network.ui.bot.programs.planController
import com.bringyour.network.ui.bot.programs.workNoPlanShows
import com.bringyour.network.ui.bot.sessions.botPage
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.shown
import kotlinx.serialization.Serializable

/** The plan of a run that this device's harness holds (T25), opened from the run. */
@Serializable
internal data class BotRunPlanRoute(val agentId: String, val runId: String)

/** The route of the run's plan, in the Bot tab's graph. */
internal fun NavGraphBuilder.botRunPlanScreen(navController: NavHostController) {
    botPage<BotRunPlanRoute> { entry -> BotRunPlanPage(entry.toRoute(), onBack = { navController.popBackStack() }) }
}

@Composable
private fun BotRunPlanPage(route: BotRunPlanRoute, onBack: () -> Unit, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "run-plan", { sidecar, api -> sidecar.openRunPlanViewController(api, route.agentId, route.runId) }, ::planController,
        target = route.runId, isLoading = { it.read.isLoading },
    )
    // what waits for the person is the run itself, which is the page under this one
    PlanFrame(page.shown(), pages.host(), planActions(page), onBack, onNeedsYou = onBack)
}

/**
 * How far along the session's run is, and whether anything works on it now
 * (T26), under the run's head: a run without a plan has one line for what it
 * did so far, and none (null) where it did nothing and does nothing. A tap
 * opens its plan.
 */
internal fun botRunWork(plan: PlanUi?, onOpen: () -> Unit): (@Composable (low: Boolean) -> Unit)? {
    val status = plan?.status ?: return null
    if (!status.isRun || status.noPlan && !workNoPlanShows(status)) return null
    return { low ->
        val modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.bot_work_open_plan), onClick = onOpen)
            .padding(vertical = if (low) KitSpace.xs else KitSpace.s)
        if (status.noPlan) WorkNoPlanLine(status, modifier) else WorkStatusLines(status, modifier, short = low)
    }
}
