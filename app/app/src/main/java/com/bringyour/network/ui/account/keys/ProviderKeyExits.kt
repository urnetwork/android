package com.bringyour.network.ui.account.keys

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.models.ModelExitsPage
import com.bringyour.network.ui.bot.models.ModelSettingsActions
import com.bringyour.network.ui.bot.models.ModelSettingsUi
import com.bringyour.network.ui.bot.models.ModelSettingsViewModel
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown

/** T24 for the calls of one key, over the key's page. The settings of the models are its owner. */
@Composable
internal fun ProviderKeyExits(key: String, onBack: () -> Unit, viewModel: ModelSettingsViewModel = hiltViewModel()) {
    val host by viewModel.host.collectAsState()
    val ui = viewModel.page.shown() ?: ModelSettingsUi(read = pageReadOf(host))
    val close = {
        viewModel.closeExits()
        onBack()
    }
    // the settings' controller opens with the page, and another one after the app was away
    val controller = viewModel.page.controller
    LaunchedEffect(key, controller) { if (controller != null) viewModel.openExits(key) }
    ProviderKeyExitsFrame(ui, viewModel, host, close)
}

/** [ProviderKeyExits] drawn from state alone. */
@Composable
internal fun ProviderKeyExitsFrame(ui: ModelSettingsUi, actions: ModelSettingsActions, host: SidecarHostState, onBack: () -> Unit) {
    val words = pageWords(ui.read, host, empty = "", failed = stringResource(R.string.models_unread))
    BackHandler(onBack = onBack)
    KitScreen(title = stringResource(R.string.models_exits_title), onBack = onBack) {
        val exits = ui.exitsPage
        if (exits == null) {
            // without a controller nothing opens it, and the page says why
            KitColumn { read(ui.read.shown, words, onRetry = actions::refresh, skeletonRows = 3) { block("wait") { KitSkeleton(3) } } }
        } else {
            ModelExitsPage(ui, exits, actions, host, companies = false)
        }
    }
}
