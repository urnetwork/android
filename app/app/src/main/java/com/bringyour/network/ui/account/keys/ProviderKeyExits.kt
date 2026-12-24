package com.bringyour.network.ui.account.keys

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.bot.models.ModelExitsPage
import com.bringyour.network.ui.bot.models.ModelSettingsUi
import com.bringyour.network.ui.bot.models.ModelSettingsViewModel
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.pageReadOf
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
    // the settings' controller opens with the page, and again after the app was away
    val opened = viewModel.page.controller != null
    LaunchedEffect(key, opened) { if (opened) viewModel.openExits(key) }
    BackHandler(onBack = close)
    KitScreen(title = stringResource(R.string.models_exits_title), onBack = close) {
        val exits = ui.exitsPage
        if (exits == null) {
            KitColumn { block("wait") { KitSkeleton(3) } }
        } else {
            ModelExitsPage(ui, exits, viewModel, host, companies = false)
        }
    }
}
