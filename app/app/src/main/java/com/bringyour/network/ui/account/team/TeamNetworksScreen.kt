package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.shown

/** What the network switcher asks for. */
internal interface TeamNetworksActions {
    fun refresh() = Unit
    fun choose(network: TeamNetwork) = Unit
}

/** The person's networks, and going to another of them (A3). */
@Composable
internal fun TeamNetworksPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val controller = viewModel.overview.controller
    val ui = viewModel.overview.shown()
    LaunchedEffect(controller) { controller?.openNetworks() }
    var chosen by remember { mutableStateOf<TeamNetwork?>(null) }
    val actions = remember(viewModel) {
        object : TeamNetworksActions {
            override fun refresh() {
                viewModel.overview.controller?.openNetworks()
            }

            override fun choose(network: TeamNetwork) {
                chosen = network
            }
        }
    }
    val wanted = ui?.networks?.firstOrNull { it.id == viewModel.wantedNetwork && !it.current }
    LaunchedEffect(wanted) {
        if (wanted != null) {
            chosen = wanted
            viewModel.askedToSwitch()
        }
    }
    val byJwt = ui?.switch?.byJwt.orEmpty()
    LaunchedEffect(byJwt) { if (byJwt.isNotEmpty()) viewModel.enter(byJwt) }
    TeamNetworksFrame(ui, viewModel.hostState.now(), actions, onBack)
    chosen?.let { network ->
        TeamNetworkConfirm(
            network = network,
            leaves = ui?.networkName.orEmpty(),
            onConfirm = {
                viewModel.overview.controller?.switchNetwork(network.id)
                chosen = null
            },
            onDismiss = { chosen = null },
        )
    }
}

@Composable
internal fun TeamNetworksFrame(ui: TeamUi?, host: SidecarHostState, actions: TeamNetworksActions, onBack: () -> Unit) {
    val read = ui?.networksRead ?: pageReadOf(host)
    val words = teamWords(read, host)
    val switch = ui?.switch
    val going = switch != null && switch.error == null
    KitScreen(title = stringResource(R.string.team_network_switch), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 3) {
                rows(ui?.networks.orEmpty(), key = { it.id }) { network ->
                    KitRow(
                        title = network.name,
                        modifier = Modifier.semantics { isSensitiveData = true },
                        supporting = kitFacts(
                            // a network of the person's own has no roles to tell
                            if (network.tierId == TEAM_TIER) stringResource(teamRole(network.roleId)) else null,
                            teamTier(network.tierId),
                        ),
                        end = if (going && switch?.networkId == network.id) {
                            KitEnd.Busy(stringResource(R.string.team_network_switch))
                        } else {
                            KitEnd.Choice(network.current)
                        },
                        enabled = !going,
                        onClick = { if (!network.current) actions.choose(network) },
                    )
                }
                switch?.error?.let { error -> block("error") { KitNote(teamRefusalText(error)) } }
            }
        }
    }
}

@Composable
internal fun TeamNetworkConfirm(network: TeamNetwork, leaves: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    KitConfirm(
        title = network.name,
        body = stringResource(R.string.team_switch_effect, pageName(leaves)),
        confirm = KitAction(stringResource(R.string.team_network_switch), onClick = onConfirm),
        onDismiss = onDismiss,
    )
}

private const val TEAM_TIER = "team"
