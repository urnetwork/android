package com.bringyour.network.ui.account

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CardMembership
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.beta.AccountBetaRow
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URNavListItem
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.leaderboard.protocolPositionText
import com.bringyour.network.ui.leaderboard.rememberProtocolText
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

/** What Account's list draws with the five tabs (A1): the sdk's rows, and what isn't theirs to say. */
class AccountSidecarRowsState(
    // read while the list shows (AccountRowsViewModel)
    val rows: @Composable () -> List<AccountRow>,
    // the beta preview: Leaderboard alone, above today's list
    val preview: Boolean = false,
    // the Compute balance row's amount (ComputeBalanceViewModel), none while
    // it is not read
    val computeBalance: (@Composable () -> Unit)? = null,
    // the rows appeared or left: each appearance reads the balance again
    val setComputeBalanceShown: (Boolean) -> Unit = {},
)

/** A row's page and how the app draws it. The order, the groups and which rows there are is the sdk's. */
private class AccountRowPage(
    @StringRes val titleId: Int,
    val icon: AccountRowIcon,
    val route: Route,
    // a guest network adds a sign-in method first, as it does from today's list
    val signedIn: Boolean = false,
) {
    fun routeFor(guest: Boolean): Route = if (signedIn && guest) Route.GuestConversion else route
}

private sealed interface AccountRowIcon {
    class Vector(val image: ImageVector) : AccountRowIcon
    class Drawable(@DrawableRes val id: Int) : AccountRowIcon
}

private val accountRowPages: Map<String, AccountRowPage> = mapOf(
    Sdk.SidecarAccountRowAccount to page(R.string.account, R.drawable.nav_list_item_user, Route.AccountPages, signedIn = false),
    Sdk.SidecarAccountRowLeaderboard to page(R.string.leaderboard, Icons.Outlined.Leaderboard, Route.AccountLeaderboard),
    Sdk.SidecarAccountRowComputeBalance to page(R.string.account_compute_balance, Icons.Outlined.Toll, Route.ComputeBalance),
    Sdk.SidecarAccountRowTeam to page(R.string.account_team, Icons.Outlined.Groups, Route.Team),
    Sdk.SidecarAccountRowBridge to page(R.string.account_bridge, Icons.Outlined.Hub, Route.Bridge),
    Sdk.SidecarAccountRowConnectedApps to page(R.string.account_connected_apps, Icons.Outlined.Apps, Route.ConnectedApps),
    Sdk.SidecarAccountRowPlans to page(R.string.account_plans, Icons.Outlined.CardMembership, Route.Plans),
    Sdk.SidecarAccountRowStorage to page(R.string.account_storage, Icons.Outlined.Storage, Route.Storage),
    Sdk.SidecarAccountRowNetwork to page(R.string.network, Icons.Outlined.Public, Route.AccountNetwork),
    Sdk.SidecarAccountRowEarnings to page(R.string.earnings, R.drawable.nav_list_item_wallet, Route.Earnings),
    // a guest has pages of theirs there
    Sdk.SidecarAccountRowSettings to page(R.string.settings, R.drawable.nav_list_item_settings, Route.Settings, signedIn = false),
    Sdk.SidecarAccountRowDeveloper to page(R.string.developer, Icons.Outlined.Code, Route.Developer),
    // in the page of Account
    Sdk.SidecarAccountRowProfile to page(R.string.profile, R.drawable.nav_list_item_user, Route.Profile),
    Sdk.SidecarAccountRowSessions to page(R.string.sessions_title, R.drawable.nav_list_item_sessions, Route.Sessions),
    Sdk.SidecarAccountRowApiKeys to page(R.string.api_keys_title, R.drawable.nav_list_item_api_keys, Route.ApiKeys),
    Sdk.SidecarAccountRowDomains to page(R.string.team_custom_domain, Icons.Outlined.Language, Route.AccountDomains),
    Sdk.SidecarAccountRowReferrals to page(R.string.referrals, R.drawable.nav_list_item_refer, Route.Referrals),
)

private fun page(@StringRes titleId: Int, icon: ImageVector, route: Route) = AccountRowPage(titleId, AccountRowIcon.Vector(icon), route)

// the pages of today's list, which ask a guest to sign in
private fun page(@StringRes titleId: Int, @DrawableRes icon: Int, route: Route, signedIn: Boolean = true) =
    AccountRowPage(titleId, AccountRowIcon.Drawable(icon), route, signedIn)

/** The page a row opens, null for a row this app doesn't know. */
internal fun accountRowRoute(id: String): Route? = if (id == Sdk.SidecarAccountRowBeta) Route.Beta else accountRowPages[id]?.route

/** The page behind Account, the list's first row: the person's own pages (UI-87). [rows] is the sdk's too. */
@Composable
internal fun AccountPagesScreen(rows: List<AccountRow>, guest: Boolean, navigate: (Route) -> Unit, onBack: () -> Unit) {
    KitScreen(title = stringResource(R.string.account), onBack = onBack) {
        KitColumn {
            block("pages") {
                KitGroup {
                    rows.forEach { row ->
                        accountRowPages[row.id]?.let { page ->
                            KitRow(stringResource(page.titleId), end = KitEnd.Go(), onClick = { navigate(page.routeFor(guest)) })
                        }
                    }
                }
            }
        }
    }
}

/**
 * Account's list, each row through [navigate] (beside a detail pane it
 * replaces the chosen screen) and marked when its screen is the one beside the
 * list. Leaderboard shows the network's projected rank, "#173 projected", as
 * the Protocol card does, Compute balance the network's balance, "$12.40", Team
 * what waits for the person or the team's name, and Bridge how many devices
 * list what they offer. Nothing is drawn as a placeholder number.
 */
@Composable
internal fun AccountSidecarRows(
    rows: AccountSidecarRowsState,
    guest: Boolean,
    navigate: (Route) -> Unit,
    chosenRoute: Route?,
) {
    // while the list shows with the app started: the background reads nothing
    val setComputeBalanceShown by rememberUpdatedState(rows.setComputeBalanceShown)
    LifecycleStartEffect(Unit) {
        setComputeBalanceShown(true)
        onStopOrDispose { setComputeBalanceShown(false) }
    }
    var groupId: String? = null
    rows.rows().forEach { row ->
        if (row.id == Sdk.SidecarAccountRowBeta) {
            // the beta's own row (ui/account/beta), with its words
            key(row.id) { AccountBetaRow(navigate = navigate, selected = chosenRoute == Route.Beta) }
            return@forEach
        }
        val page = accountRowPages[row.id] ?: return@forEach
        // a space parts the groups, which have no titles
        if (groupId != null && groupId != row.groupId) Spacer(Modifier.height(24.dp))
        groupId = row.groupId
        key(row.id) {
            val title = stringResource(page.titleId)
            val selected = chosenRoute == page.route
            val open = { navigate(page.routeFor(guest)) }
            when (val icon = page.icon) {
                is AccountRowIcon.Drawable -> URNavListItem(iconResourceId = icon.id, text = title, onClick = open, selected = selected)
                is AccountRowIcon.Vector -> if (row.enabled) {
                    URNavListItem(
                        icon = icon.image,
                        text = title,
                        onClick = open,
                        selected = selected,
                        value = if (row.id == Sdk.SidecarAccountRowComputeBalance) rows.computeBalance else accountRowValue(row),
                    )
                } else {
                    AccountRowOff(icon.image, title)
                }
            }
            HorizontalDivider()
        }
    }
}

/** An area this build doesn't have: its row in its place, laid out as URNavListItem's, with the reason where the arrow is. */
@Composable
private fun AccountRowOff(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { disabled() }
            .padding(vertical = 12.dp, horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = TextMuted)
        Text(title, color = TextMuted, modifier = Modifier.weight(1f))
        AccountRowWords(stringResource(R.string.sidecar_state_unavailable))
    }
}

@Composable
private fun accountRowValue(row: AccountRow): (@Composable () -> Unit)? {
    val words = when (row.valueId) {
        Sdk.SidecarAccountValueLoading -> return { AccountRowSkeleton() }
        Sdk.SidecarAccountValueProjected -> return { AccountRowRank(row.count) }
        Sdk.SidecarAccountValueWaiting -> kitFacts(stringResource(R.string.network_menu_badge_waiting), kitCount(row.count))
        Sdk.SidecarAccountValueTeamName -> row.name
        Sdk.SidecarAccountValueDevices -> kitCount(row.count)
        else -> null
    }
    return if (words.isNullOrBlank()) null else ({ AccountRowWords(words) })
}

@Composable
private fun AccountRowWords(words: String) {
    Text(
        words,
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { isSensitiveData = true },
    )
}

/** The rank's placeholder, laid out unseen: the size of a rank in the reader's language. */
@Composable
private fun AccountRowSkeleton() = SkeletonGroup {
    SkeletonText(
        sample = "#000 " + stringResource(R.string.leaderboard_protocol_projected),
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** The position and "projected", as the Protocol card sets them, read as one: "#173 projected". */
@Composable
private fun AccountRowRank(position: Long) {
    val text = rememberProtocolText()
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (part in listOf(protocolPositionText(position, text), stringResource(R.string.leaderboard_protocol_projected))) {
            Text(part, style = MaterialTheme.typography.bodyMedium, color = TextMuted, maxLines = 1)
        }
    }
}
