package com.bringyour.network.ui.account

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CardMembership
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URNavListItem
import com.bringyour.network.ui.leaderboard.protocolPositionText
import com.bringyour.network.ui.leaderboard.rememberProtocolText
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme

/**
 * The rows the five-tab shell adds at the top of Account's list (A1; the
 * mockup's order, then A5, A6 and ST3): Leaderboard, moved in from the tab bar
 * and opening today's screen (A2), then the areas the sdk does not serve the
 * app yet, each opening its coming screen. Shown only while the sidecar gate
 * is open; today's list is unchanged below them.
 */
enum class AccountSidecarRow(
    val route: Route,
    @StringRes val titleId: Int,
    // the area whose coming screen the row opens; none for Leaderboard
    val area: SidecarArea?,
) {
    LEADERBOARD(Route.AccountLeaderboard, R.string.leaderboard, null),
    COMPUTE_BALANCE(Route.ComputeBalance, R.string.account_compute_balance, SidecarArea.COMPUTE_BALANCE),
    TEAM(Route.Team, R.string.account_team, SidecarArea.TEAM),
    BRIDGE(Route.Bridge, R.string.account_bridge, SidecarArea.BRIDGE),
    CONNECTED_APPS(Route.ConnectedApps, R.string.account_connected_apps, SidecarArea.CONNECTED_APPS),
    PLANS(Route.Plans, R.string.account_plans, SidecarArea.PLANS),
    STORAGE(Route.Storage, R.string.account_storage, SidecarArea.STORAGE),
}

/**
 * Account's shell rows while the sidecar gate is open: what they show beside
 * their titles, and how they say they show.
 */
class AccountSidecarRowsState(
    // the Leaderboard row's projected rank (AccountLeaderboardRankViewModel)
    val leaderboardRank: LeaderboardRowRank,
    // the rows appeared or left: each appearance reads the rank again
    val setShown: (Boolean) -> Unit,
    // the Compute balance row's amount (ComputeBalanceViewModel), none while
    // it is not read
    val computeBalance: (@Composable () -> Unit)? = null,
    // the rows appeared or left: each appearance reads the balance again
    val setComputeBalanceShown: (Boolean) -> Unit = {},
    // which rows show, in this order: all of them in the shell; Leaderboard
    // alone in the beta preview, whose bar has no Leaderboard tab
    // (TopLevelTabs.betaPreviewTabs)
    val rows: List<AccountSidecarRow> = AccountSidecarRow.entries,
)

/**
 * The shell's rows, each through [navigate] (beside a detail pane it replaces
 * the chosen screen) and marked when its screen is the one beside the list.
 * Leaderboard shows the network's projected rank, "#173 projected", as the
 * Protocol card does, and Compute balance the network's balance, "$12.40";
 * the other rows show no figure yet: the team's name and the devices' count
 * wait for their tracks, and none is drawn as a placeholder number.
 */
@Composable
fun AccountSidecarRows(
    rows: AccountSidecarRowsState,
    navigate: (Route) -> Unit,
    chosenRoute: Route?,
) {
    // while the list shows with the app started: the background reads nothing
    val setShown by rememberUpdatedState(rows.setShown)
    val setComputeBalanceShown by rememberUpdatedState(rows.setComputeBalanceShown)
    LifecycleStartEffect(Unit) {
        setShown(true)
        onStopOrDispose { setShown(false) }
    }
    LifecycleStartEffect(Unit) {
        setComputeBalanceShown(true)
        onStopOrDispose { setComputeBalanceShown(false) }
    }
    rows.rows.forEach { row ->
        URNavListItem(
            icon = when (row) {
                AccountSidecarRow.LEADERBOARD -> Icons.Outlined.Leaderboard
                AccountSidecarRow.COMPUTE_BALANCE -> Icons.Outlined.Toll
                AccountSidecarRow.TEAM -> Icons.Outlined.Groups
                AccountSidecarRow.BRIDGE -> Icons.Outlined.Hub
                AccountSidecarRow.CONNECTED_APPS -> Icons.Outlined.Apps
                AccountSidecarRow.PLANS -> Icons.Outlined.CardMembership
                AccountSidecarRow.STORAGE -> Icons.Outlined.Storage
            },
            text = stringResource(id = row.titleId),
            onClick = { navigate(row.route) },
            selected = chosenRoute == row.route,
            value = when (row) {
                AccountSidecarRow.LEADERBOARD -> leaderboardRankValue(rows.leaderboardRank)
                AccountSidecarRow.COMPUTE_BALANCE -> rows.computeBalance
                else -> null
            },
        )
        HorizontalDivider()
    }
}

/**
 * The Leaderboard row's value: the placeholder while the first read is on
 * its way, then the position and "projected" as the Protocol card sets them;
 * none for a network without a rank or a read that failed with no rank to
 * keep, since the board itself shows that failure and its retry.
 */
private fun leaderboardRankValue(rank: LeaderboardRowRank): (@Composable () -> Unit)? = when (rank) {
    LeaderboardRowRank.None -> null
    LeaderboardRowRank.Loading -> {
        {
            SkeletonGroup {
                SkeletonText(
                    // laid out unseen: the size of a rank in the reader's language
                    sample = "#000 " + stringResource(id = R.string.leaderboard_protocol_projected),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    is LeaderboardRowRank.Projected -> {
        {
            val text = rememberProtocolText()
            // read as one: "#173 projected"
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    protocolPositionText(rank.position, text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                )
                Text(
                    stringResource(id = R.string.leaderboard_protocol_projected),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Preview
@Composable
private fun AccountSidecarRowsRankPreview() {
    URNetworkTheme {
        Column {
            AccountSidecarRows(
                rows = AccountSidecarRowsState(
                    leaderboardRank = LeaderboardRowRank.Projected(173),
                    setShown = {},
                ),
                navigate = {},
                chosenRoute = null,
            )
        }
    }
}

@Preview
@Composable
private fun AccountSidecarRowsLoadingPreview() {
    URNetworkTheme {
        Column {
            AccountSidecarRows(
                rows = AccountSidecarRowsState(
                    leaderboardRank = LeaderboardRowRank.Loading,
                    setShown = {},
                ),
                navigate = {},
                chosenRoute = Route.AccountLeaderboard,
            )
        }
    }
}
