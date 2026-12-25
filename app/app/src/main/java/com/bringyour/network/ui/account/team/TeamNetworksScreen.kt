package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.BittensorKeySignOut
import com.bringyour.network.ui.wallet.BittensorKeySignOutDialog
import com.bringyour.network.ui.wallet.PayoutKeyOwner

/** Account's two pages of the person's networks: Join a Team, and Switch network (DESIGN-UI.md A3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeamNetworksScreen(
    navController: NavController,
    entry: NavBackStackEntry,
    page: TeamNetworksPage,
    viewModel: TeamNetworksViewModel = hiltViewModel(entry),
) {
    val shellOpen by viewModel.shellOpen.collectAsState()
    val top by navController.currentBackStackEntryAsState()
    val destination = remember(navController, entry, page) {
        TeamNetworksDestination(page) {
            navController.currentBackStackEntry === entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED
        }
    }
    LaunchedEffect(top, shellOpen) {
        if (navController.currentBackStackEntry === entry && !viewModel.shellOpen.value) navController.popBackStack()
    }
    if (!shellOpen || top !== entry) return
    LifecycleResumeEffect(destination, lifecycleOwner = entry) {
        viewModel.show(destination)
        onPauseOrDispose { viewModel.hide(destination) }
    }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(page.title), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(
                        onClick = { if (destination.current()) navController.popBackStack() },
                        modifier = Modifier.focusRing(shape = CircleShape),
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back)) }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                !viewModel.ready -> item { TeamPeopleStatusText(R.string.sidecar_state_unavailable) }
                page == TeamNetworksPage.Join -> teamJoinItems(viewModel.ui, viewModel::join, viewModel::open)
                else -> teamNetworkItems(viewModel.ui, viewModel::open, viewModel::reload)
            }
        }
    }
}

/** Join a Team: the invite, then what joining gave and the way into the Team. */
internal fun LazyListScope.teamJoinItems(ui: TeamNetworksUi, join: (String) -> Unit, open: (String) -> Unit) {
    item {
        val state = ui.join
        // one field over the whole attempt, so a refused invite is still there to correct
        if (state is TeamJoinState.Joined) TeamJoined(state, ui, open)
        else TeamJoinInvite(state as? TeamJoinState.Invite ?: TeamJoinState.Invite(), joining = state == TeamJoinState.Joining, join)
    }
}

@Composable
private fun TeamJoinInvite(state: TeamJoinState.Invite, joining: Boolean, join: (String) -> Unit) {
    // a credential: in this screen's memory alone, never its saved state
    var invite by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.team_join_note))
        OutlinedTextField(
            value = invite,
            onValueChange = { invite = it },
            modifier = Modifier.fillMaxWidth().semantics { isSensitiveData = true },
            label = { Text(stringResource(R.string.team_join_invite)) },
            enabled = !joining,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
            minLines = 3,
            maxLines = 6,
        )
        state.problem?.let { problem ->
            TeamNetworksFailure(
                when (problem) {
                    TeamJoinProblem.Malformed -> R.string.team_join_malformed
                    TeamJoinProblem.Here -> R.string.team_join_here
                    TeamJoinProblem.NotKept -> R.string.team_join_not_kept
                    TeamJoinProblem.Failed -> R.string.team_join_failed
                },
                state.message,
            )
        }
        TeamNetworksButton(
            stringResource(if (joining) R.string.loading else R.string.team_join), { join(invite) },
            enabled = !joining && invite.isNotBlank(), primary = true,
        )
    }
}

@Composable
private fun TeamJoined(state: TeamJoinState.Joined, ui: TeamNetworksUi, open: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.team_join_done),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
        )
        state.role?.let { Text(stringResource(it.label())) }
        if (state.waitingForSeat) Text(stringResource(R.string.team_join_seat))
        Text(stringResource(R.string.team_open_note))
        TeamNetworkOpen(stringResource(R.string.team_join_open), state.networkId, ui, open)
    }
}

/** Switch network: every network the person signs in to. */
internal fun LazyListScope.teamNetworkItems(ui: TeamNetworksUi, open: (String) -> Unit, reload: () -> Unit) {
    val networks = ui.networks
    if (networks == null) {
        item {
            Text(
                stringResource(if (ui.listFailed) R.string.sidecar_state_unavailable else R.string.loading),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    } else {
        if (networks.any { !it.here }) item { Text(stringResource(R.string.team_open_note)) }
        items(networks, key = { it.id }) { network ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { isSensitiveData = true }) {
                    Text(network.name, style = MaterialTheme.typography.titleMedium)
                    if (network.team) Text(stringResource(network.role.label()), style = MaterialTheme.typography.bodyMedium)
                    if (network.here) Text(stringResource(R.string.team_network_here), style = MaterialTheme.typography.labelMedium)
                }
                if (!network.here) TeamNetworkOpen(stringResource(R.string.team_network_open, network.name), network.id, ui, open)
                HorizontalDivider()
            }
        }
        if (ui.more) item { Text(stringResource(R.string.team_network_more)) }
    }
    if (ui.listFailed) item { TeamNetworksButton(stringResource(R.string.retry), reload, enabled = !ui.busy) }
}

/** Opening signs this device out, so an unsaved payout key is backed up first, as at any sign-out. */
@Composable
private fun TeamNetworkOpen(label: String, networkId: String, ui: TeamNetworksUi, open: (String) -> Unit) {
    val context = LocalContext.current
    var unsaved by remember(networkId) { mutableStateOf<PayoutKeyOwner?>(null) }
    ui.openFailure?.takeIf { it.networkId == networkId }?.let { failure ->
        TeamNetworksFailure(
            when (failure.problem) {
                TeamOpenProblem.PhraseUnsaved -> R.string.team_open_phrase
                TeamOpenProblem.Failed -> R.string.team_open_failed
            },
            failure.message,
        )
    }
    TeamNetworksButton(
        if (ui.opening == networkId) stringResource(R.string.loading) else label,
        {
            val owner = (context.applicationContext as? MainApplication)?.let { PayoutKeyOwner.active(it.deviceManager) }
            if (owner != null && BittensorKeySignOut.needsBackup(context, owner.networkId)) unsaved = owner else open(networkId)
        },
        enabled = !ui.busy, primary = true,
    )
    unsaved?.let { owner ->
        BittensorKeySignOutDialog(
            onBackUpFirst = {
                unsaved = null
                BittensorKeyScreenRequests.request(owner)
            },
            onSignOut = {
                unsaved = null
                if (owner.current()) open(networkId)
            },
            onDismiss = { unsaved = null },
        )
    }
}

/** This device waits for the Team to let it in, and [number] is what whoever approves it compares. */
@Composable
internal fun TeamDeviceWaiting(number: String) {
    Column(Modifier.fillMaxWidth().semantics { isSensitiveData = true }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.team_device_waiting), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text(stringResource(R.string.team_wait_number), style = MaterialTheme.typography.labelMedium)
        if (number.isEmpty()) Text(stringResource(R.string.sidecar_state_unavailable))
        else Text(number, style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun TeamNetworksFailure(@StringRes line: Int, message: String?) {
    Text(
        listOfNotNull(stringResource(line), message).joinToString("\n"),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun TeamNetworksButton(label: String, click: () -> Unit, enabled: Boolean, primary: Boolean = false) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing(shape = CircleShape)
    if (primary) Button(onClick = click, enabled = enabled, modifier = modifier) { Text(label) }
    else OutlinedButton(onClick = click, enabled = enabled, modifier = modifier) { Text(label) }
}
