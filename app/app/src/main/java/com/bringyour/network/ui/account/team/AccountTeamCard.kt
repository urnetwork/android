package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.focusRing

/** The same local sign-in projection as Team, scoped to the visible compact or two-pane Account card. */
@Composable
internal fun AccountTeamCard(
    planAccountName: String,
    navigate: (Route) -> Unit,
    viewModel: TeamPeopleViewModel = hiltViewModel(key = "account-team-card"),
    networks: TeamNetworksViewModel = hiltViewModel(key = "account-team-networks"),
) {
    val owner = LocalLifecycleOwner.current
    val destination = remember(owner) {
        TeamPeopleDestination(teamDetails = false) { owner.lifecycle.currentState == Lifecycle.State.RESUMED }
    }
    LifecycleResumeEffect(viewModel, destination, lifecycleOwner = owner) {
        viewModel.show(destination)
        onPauseOrDispose { viewModel.hide(destination) }
    }
    val ownDevice = remember(owner) {
        TeamNetworksDestination(TeamNetworksPage.Card) { owner.lifecycle.currentState == Lifecycle.State.RESUMED }
    }
    LifecycleResumeEffect(networks, ownDevice, lifecycleOwner = owner) {
        networks.show(ownDevice)
        onPauseOrDispose { networks.hide(ownDevice) }
    }
    AccountTeamIdentity(viewModel.home.account as? TeamOverviewAccount.Team, planAccountName)
    AccountTeamNetworks(viewModel.home.account != null, networks.deviceWaiting, navigate)
}

/** The person's other networks, and what this device waits for in the one it is in. */
@Composable
private fun AccountTeamNetworks(signedIn: Boolean, deviceWaiting: String?, navigate: (Route) -> Unit) {
    if (!signedIn) return
    deviceWaiting?.let { TeamDeviceWaiting(it) }
    Column {
        for ((page, route) in listOf(TeamNetworksPage.Networks to Route.TeamNetworks, TeamNetworksPage.Join to Route.TeamJoin)) {
            TextButton(
                onClick = { navigate(route) },
                modifier = Modifier.heightIn(min = 48.dp).focusRing(shape = CircleShape),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            ) { Text(stringResource(page.title)) }
        }
    }
}

@Composable
internal fun AccountTeamIdentity(team: TeamOverviewAccount.Team?, planAccountName: String) {
    if (team != null) {
        Column(Modifier.semantics(mergeDescendants = true) { isSensitiveData = true }) {
            Text(stringResource(R.string.account_team), style = MaterialTheme.typography.labelMedium)
            if (team.networkName.isNotBlank() && team.networkName != planAccountName) {
                Text(team.networkName, style = MaterialTheme.typography.titleMedium)
            }
            Text(stringResource(R.string.team_people_role_unavailable), style = MaterialTheme.typography.bodySmall)
        }
    }
}
