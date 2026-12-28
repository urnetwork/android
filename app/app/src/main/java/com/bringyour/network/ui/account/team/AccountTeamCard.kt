package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** The Team page's controller, for its name and the role on Account's card (A3), and for who may buy its plan. */
@HiltViewModel
internal class AccountTeamViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val team = sidecarPage(
        host, access, { sidecar, api -> sidecar.openTeamViewController(api) }, ::teamController, enrolled = false, isLoading = { it.read.isLoading },
    )
}

/** Nothing in a network of the person's own, or while it isn't known which it is. */
@Composable
internal fun AccountTeamCard(
    planAccountName: String,
    viewModel: AccountTeamViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val team = viewModel.team.shown() ?: return
    AccountTeamIdentity(team.identity() ?: return, planAccountName)
}

/** [open] for whoever may buy this Team's plan, null for anybody else and while it isn't known. */
@Composable
internal fun teamPlanWay(
    open: () -> Unit,
    viewModel: AccountTeamViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
): (() -> Unit)? = open.takeIf { viewModel.team.shown()?.buysPlan == true }

internal val TeamUi.buysPlan: Boolean get() = hasRow(Sdk.SidecarTeamRowBilling)

internal fun TeamUi.hasRow(id: String): Boolean = sections.any { section -> section.rows.any { it.id == id } }

/** The Team of this sign-in; [roleId] is "" where no device has verified it. */
@Immutable
internal data class AccountTeam(val networkName: String, val roleId: String)

private fun TeamUi.identity(): AccountTeam? =
    if (accountId == Sdk.SidecarTeamAccountMember || accountId == Sdk.SidecarTeamAccountStanding) AccountTeam(networkName, roleId) else null

@Composable
internal fun AccountTeamIdentity(team: AccountTeam, planAccountName: String) {
    Column(Modifier.semantics(mergeDescendants = true) { isSensitiveData = true }) {
        Text(stringResource(R.string.account_team), style = MaterialTheme.typography.labelMedium)
        if (team.networkName.isNotBlank() && team.networkName != planAccountName) {
            Text(team.networkName, style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(teamRole(team.roleId)), style = MaterialTheme.typography.bodySmall)
    }
}
