package com.bringyour.network.ui.bot.leftopen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.bot.balance.PlanRequests
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.git.GitPersonWaits
import com.bringyour.network.ui.bot.git.GitRoute
import com.bringyour.network.ui.bot.kept.KeptRoute
import com.bringyour.network.ui.bot.kept.KeptScreen
import com.bringyour.network.ui.bot.kept.KeptWaits
import com.bringyour.network.ui.bot.providers.ProviderCards
import com.bringyour.network.ui.bot.review.DeliveriesActions
import com.bringyour.network.ui.bot.review.DeliveriesUi
import com.bringyour.network.ui.bot.review.DeliveryCard
import com.bringyour.network.ui.bot.review.deliveriesController
import com.bringyour.network.ui.bot.sessions.BotSessionOpener
import com.bringyour.network.ui.bot.sessions.botPage
import com.bringyour.network.ui.bot.sessions.botRunViewModel
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.SidecarDeliveriesViewController
import kotlinx.serialization.Serializable

/**
 * T35, opened from T1's indicator. With an [itemKey] it opens at that item:
 * a problem of [programId], from T14, or work that [runId] of [agentId] left,
 * from what the run delivered (T29).
 */
@Serializable
internal data class BotLeftOpenRoute(
    val programId: String = "",
    val runId: String = "",
    val agentId: String = "",
    val itemKey: String = "",
)

/** The routes of T35 to T37, and of what this device keeps of sessions (T85), in the Bot tab's graph. [openPrivacy] is null where the app has no Privacy page. */
internal fun NavGraphBuilder.botLeftOpenScreens(navController: NavHostController, openPrivacy: (() -> Unit)?) {
    botPage<BotLeftOpenRoute> { entry ->
        val route = entry.toRoute<BotLeftOpenRoute>()
        val viewModel = hiltViewModel<BotLeftOpenViewModel>()
        val run = botRunViewModel(navController)
        val holder = viewModel.sidecar.holder
        // the item of the link, once: the person can go back from it to the list
        var opened by rememberSaveable { mutableStateOf(route.itemKey.isEmpty()) }
        LaunchedEffect(holder) {
            if (holder == null || opened) return@LaunchedEffect
            if (route.programId.isNotEmpty()) {
                viewModel.actions.openProblem(route.programId, route.itemKey)
            } else {
                viewModel.actions.openWork(route.runId, route.agentId, route.itemKey)
            }
            opened = true
        }
        // a draft opens in the editor, which is over T1
        val editing = run?.files?.shown?.collectAsStateWithLifecycle()?.value?.ui?.closed == false
        LaunchedEffect(editing) { if (editing) navController.popBackStack(Route.BotHome, inclusive = false) }
        val deliveries = botPageViewModel().controller(
            "deliveries", { sidecar, api -> sidecar.openDeliveriesViewController(api) }, ::deliveriesController, isLoading = { it.read.isLoading },
        )
        val refused = stringResource(R.string.delivery_review_failed)
        BotSessionOpener(navController) { open ->
            BotLeftOpenPage(
                viewModel = viewModel,
                pages = BotLeftOpenPages(
                    privacy = openPrivacy,
                    editor = run?.let { { item -> it.openLeftOpenDraft(item) { viewModel.sidecar.snapshot?.item?.row == item.row } } },
                ),
                onBack = { navController.popBackStack() },
                aside = {
                    BotWaitsBeside(
                        deliveries,
                        onOpenRun = { open(it, refused) },
                        onGitPerson = { navController.navigate(GitRoute(person = true)) },
                        onKept = { navController.navigate(KeptRoute) },
                    )
                },
            )
        }
    }
    botPage<KeptRoute> { KeptScreen(onBack = { navController.popBackStack() }) }
}

/**
 * What else waits on the person: a member's request for a plan (T66), what a
 * run would send though its review failed (T71), a provider's question, the
 * name an agent's commit wants, and the work this device alone has (T85).
 */
@Composable
private fun BotWaitsBeside(deliveries: SidecarPage<*, SidecarDeliveriesViewController, DeliveriesUi>, onOpenRun: (runId: String) -> Unit, onGitPerson: () -> Unit, onKept: () -> Unit) {
    val actions = object : DeliveriesActions {
        override fun send(key: String, revision: Long) = deliveries.controller?.send(key, revision) ?: Unit
        override fun refuse(key: String, revision: Long) = deliveries.controller?.refuse(key, revision) ?: Unit
        override fun openRun(runId: String) = onOpenRun(runId)
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        PlanRequests()
        deliveries.shown()?.deliveries?.forEach { DeliveryCard(it, actions) }
        ProviderCards(needsYouOnly = true)
        GitPersonWaits(onGitPerson)
        KeptWaits(onKept)
    }
}
