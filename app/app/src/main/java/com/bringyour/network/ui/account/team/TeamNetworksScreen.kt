package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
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
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.signInAgain
import com.bringyour.sdk.Sdk

/** What the network switcher asks for. */
internal interface TeamNetworksActions {
    fun refresh() = Unit
    fun choose(network: TeamNetwork) = Unit
    fun repair(networkId: String) = Unit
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

            override fun repair(networkId: String) {
                viewModel.overview.controller?.repairSignIn(networkId)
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
    val repairs = ui?.switch?.stateId == Sdk.SidecarTeamStepRepair
    LaunchedEffect(repairs) { if (repairs) viewModel.openRepair() }
    // alone, with no way into the rest of the Team
    viewModel.repair?.let {
        TeamRepairPage(it, onClose = viewModel::closeRepair)
        return
    }
    TeamNetworksFrame(ui, viewModel.hostState.now(), actions, onBack, viewModel.phraseUnsaved)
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
internal fun TeamNetworksFrame(
    ui: TeamUi?,
    host: SidecarHostState,
    actions: TeamNetworksActions,
    onBack: () -> Unit,
    // the account this phone would be signed out of has a recovery phrase that nobody saved
    phraseUnsaved: Boolean = false,
) {
    val read = ui?.networksRead ?: pageReadOf(host)
    val words = teamWords(read, host)
    val switch = ui?.switch
    val going = switch != null && switch.error == null
    val closed = ui?.networksClosed.orEmpty()
    val closedTitle = stringResource(R.string.team_networks_closed)
    val more = stringResource(R.string.team_network_more)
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
                if (ui?.networksMore == true) note(more, key = "networks-more")
                if (phraseUnsaved && switch == null) block("phrase-unsaved") { KitNote(stringResource(R.string.team_open_phrase)) }
                val refused = switch?.error
                if (refused != null) {
                    block("error") { KitNote(teamRefusalText(refused)) }
                    if (refused.id == Sdk.SidecarTeamErrorSignInAgain) block("sign-in-again") { KitButton(signInAgain(), KitWeight.Text) }
                    // a closed Team below has the button in its own row
                    if (switch.canRepair && closed.none { it.id == switch.networkId }) {
                        group("repair") { TeamRepairRow(enabled = true) { actions.repair(switch.networkId) } }
                    }
                }
                if (closed.isNotEmpty()) {
                    title(closedTitle, key = "closed-title")
                    closed.forEach { network ->
                        group("closed:${network.id}") {
                            KitRow(
                                title = network.name,
                                modifier = Modifier.semantics { isSensitiveData = true },
                                supporting = teamClosedReason(network.reasonId)?.let { stringResource(it) },
                            )
                            if (network.canRepair) TeamRepairRow(enabled = !going) { actions.repair(network.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamRepairRow(enabled: Boolean, onRepair: () -> Unit) {
    KitRow(stringResource(R.string.team_repair_open), end = KitEnd.Go(), enabled = enabled, onClick = onRepair)
}

/** Why a Team of the person's is closed to them; null where the server gave a reason this app doesn't know. */
@StringRes
internal fun teamClosedReason(id: String): Int? = when (id) {
    Sdk.SidecarTeamClosedAwaitsAdmin -> R.string.team_sso_waiting_text
    Sdk.SidecarTeamClosedAwaitsSeat -> R.string.team_seat_waiting_self
    Sdk.SidecarTeamClosedSignInDue -> R.string.team_sso_access_ended
    else -> null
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
