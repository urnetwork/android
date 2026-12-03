package com.bringyour.network.ui.account

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.URNavListItem
import com.bringyour.network.ui.shell.SidecarArea

/**
 * The rows the five-tab shell adds at the top of Account's list (A1; the
 * mockup's order, then A5 and ST3): Leaderboard, moved in from the tab bar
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
    STORAGE(Route.Storage, R.string.account_storage, SidecarArea.STORAGE),
}

/**
 * The shell's rows, each through [navigate] (beside a detail pane it replaces
 * the chosen screen) and marked when its screen is the one beside the list.
 * No row shows a figure yet: Leaderboard's projected rank, the balance, the
 * team's name and the devices' count wait for their tracks, and none is
 * drawn as a placeholder number.
 */
@Composable
fun AccountSidecarRows(
    navigate: (Route) -> Unit,
    chosenRoute: Route?,
) {
    AccountSidecarRow.entries.forEach { row ->
        URNavListItem(
            icon = when (row) {
                AccountSidecarRow.LEADERBOARD -> Icons.Outlined.Leaderboard
                AccountSidecarRow.COMPUTE_BALANCE -> Icons.Outlined.Toll
                AccountSidecarRow.TEAM -> Icons.Outlined.Groups
                AccountSidecarRow.BRIDGE -> Icons.Outlined.Hub
                AccountSidecarRow.CONNECTED_APPS -> Icons.Outlined.Apps
                AccountSidecarRow.STORAGE -> Icons.Outlined.Storage
            },
            text = stringResource(id = row.titleId),
            onClick = { navigate(row.route) },
            selected = chosenRoute == row.route,
        )
        HorizontalDivider()
    }
}
