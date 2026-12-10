package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bringyour.network.R

/** The same local sign-in projection as Team, scoped to the visible compact or two-pane Account card. */
@Composable
internal fun AccountTeamCard(
    planAccountName: String,
    viewModel: TeamPeopleViewModel = hiltViewModel(key = "account-team-card"),
) {
    val owner = LocalLifecycleOwner.current
    val destination = remember(owner) {
        TeamPeopleDestination(teamDetails = false) { owner.lifecycle.currentState == Lifecycle.State.RESUMED }
    }
    LifecycleResumeEffect(viewModel, destination, lifecycleOwner = owner) {
        viewModel.show(destination)
        onPauseOrDispose { viewModel.hide(destination) }
    }
    AccountTeamIdentity(viewModel.home.account as? TeamOverviewAccount.Team, planAccountName)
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
            TeamComingRow(R.string.team_network_switch)
        }
    }
}
