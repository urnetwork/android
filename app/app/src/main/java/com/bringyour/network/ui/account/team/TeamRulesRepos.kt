package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarTeamRulesRepoList

/** A repository whose readers a change of the rules moves (the sdk's SidecarTeamRulesRepo), in devices. */
@Immutable
internal data class TeamRulesRepo(
    val repoId: String,
    // that may read it from then on, and that may no longer
    val added: Long = 0,
    val removed: Long = 0,
    // that may read it and get no key, since all its seats are taken
    val unseated: Long = 0,
)

internal fun teamRulesRepos(repos: SidecarTeamRulesRepoList): List<TeamRulesRepo> =
    sdkValues(repos.len(), repos::get) { TeamRulesRepo(it.repoId, it.addedCount, it.removedCount, it.unseatedCount) }

/** One of them, with a line for each thing that the change does to it. */
@Composable
internal fun TeamRulesRepoRow(repo: TeamRulesRepo) = KitRow(
    title = pageAddress(repo.repoId),
    modifier = Modifier.semantics { isSensitiveData = true },
    titleLines = KIT_WHOLE,
    supporting = listOfNotNull(
        if (repo.added == 0L) null else stringResource(R.string.team_rules_repo_gains, kitCount(repo.added)),
        if (repo.removed == 0L) null else stringResource(R.string.team_rules_repo_loses, kitCount(repo.removed)),
        if (repo.unseated == 0L) null else stringResource(R.string.team_rules_repo_unseated, kitCount(repo.unseated)),
    ).joinToString("\n").ifEmpty { null },
)
