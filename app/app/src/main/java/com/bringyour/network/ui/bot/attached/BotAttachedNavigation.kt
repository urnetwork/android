package com.bringyour.network.ui.bot.attached

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.bringyour.network.ui.bot.sessions.botPage
import kotlinx.serialization.Serializable

/** The runs in harnesses open elsewhere (T21), at the run of [runKey] where there is one. */
@Serializable
internal data class BotAttachedRunsRoute(val runKey: String = "")

/** The route of T21 and T22, in the Bot tab's graph. */
internal fun NavGraphBuilder.botAttachedScreens(navController: NavHostController) {
    botPage<BotAttachedRunsRoute> { entry ->
        val route = entry.toRoute<BotAttachedRunsRoute>()
        val viewModel = hiltViewModel<BotAttachedViewModel>()
        // the run of the link, once: the person can go back from it to the list
        var opened by rememberSaveable { mutableStateOf(route.runKey.isEmpty()) }
        val holder = viewModel.sidecar.holder
        LaunchedEffect(holder) {
            if (holder == null || opened) return@LaunchedEffect
            viewModel.sidecar.controller?.openRun(route.runKey)
            opened = true
        }
        BotAttachedPage(viewModel, onBack = { navController.popBackStack() })
    }
}
