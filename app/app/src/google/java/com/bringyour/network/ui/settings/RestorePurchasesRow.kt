package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.PurchaseReportPolicy.RestoreOutcome
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.theme.TextMuted
import kotlinx.coroutines.launch

/**
 * "Restore purchases", under the balance codes as on apple: reports every
 * subscription Play has for the signed-in Google account again (PurchaseRestorer)
 * and says what came of it.
 */
@Composable
fun RestorePurchasesRow(
    planViewModel: PlanViewModel,
    snackbarHostState: SnackbarHostState,
    pollSubscriptionBalance: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isRestoring = planViewModel.isRestoringPurchases

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isRestoring, role = Role.Button) {
                planViewModel.restorePurchases { outcome ->
                    if (outcome == RestoreOutcome.Restored) {
                        pollSubscriptionBalance()
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = context.getString(restoreOutcomeLine(outcome)),
                            withDismissAction = true,
                        )
                    }
                }
            }
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = R.string.restore_purchases),
            style = MaterialTheme.typography.bodyMedium,
        )

        if (isRestoring) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
                color = TextMuted,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = TextMuted,
            )
        }
    }
}

@StringRes
internal fun restoreOutcomeLine(outcome: RestoreOutcome): Int = when (outcome) {
    RestoreOutcome.Restored -> R.string.purchase_found_confirming_your_plan
    RestoreOutcome.WrongNetwork -> R.string.subscription_purchased_under_different_account
    RestoreOutcome.Unverified -> R.string.purchase_could_not_be_verified
    RestoreOutcome.AwaitingApproval -> R.string.purchase_pending_body
    RestoreOutcome.Failed -> R.string.couldn_t_restore_purchases
    RestoreOutcome.NoneFound -> R.string.no_previous_purchases_were_found
}
