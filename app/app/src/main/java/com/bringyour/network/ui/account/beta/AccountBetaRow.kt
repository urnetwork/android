package com.bringyour.network.ui.account.beta

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.URNavListItem

/**
 * Account's Beta row, which opens Account › Beta (BetaScreen). Shown only
 * while the Burner and Bot beta's card is not hidden: in the Play testing
 * build, for an account the server offers the beta (AccountScreen's betaRow).
 */
@Composable
fun AccountBetaRow(
    navigate: (Route) -> Unit,
    selected: Boolean,
) {
    URNavListItem(
        icon = Icons.Outlined.Science,
        text = stringResource(id = R.string.beta_tag),
        onClick = { navigate(Route.Beta) },
        selected = selected,
    )
    HorizontalDivider()
}
