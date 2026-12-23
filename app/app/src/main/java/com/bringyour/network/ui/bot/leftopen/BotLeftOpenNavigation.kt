package com.bringyour.network.ui.bot.leftopen

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.bot.providers.ProviderCards
import com.bringyour.network.ui.bot.sessions.botPage
import com.bringyour.network.ui.bot.sessions.botRunViewModel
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

/** The route of T35 to T37, in the Bot tab's graph. [openPrivacy] is null where the app has no Privacy page. */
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
        val editing = run?.files?.ui?.collectAsStateWithLifecycle()?.value?.selection != null
        LaunchedEffect(editing) { if (editing) navController.popBackStack(Route.BotHome, inclusive = false) }
        BotLeftOpenPage(
            viewModel = viewModel,
            pages = BotLeftOpenPages(
                privacy = openPrivacy,
                editor = run?.let { { item -> it.openLeftOpenDraft(item) { viewModel.sidecar.snapshot?.item?.row == item.row } } },
            ),
            onBack = { navController.popBackStack() },
            aside = { ProviderCards(needsYouOnly = true) },
        )
    }
}
