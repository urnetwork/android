package com.bringyour.network.ui.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel

/** No "Restore purchases": the dapp builds sell nothing through a store. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun RestorePurchasesRow(
    planViewModel: PlanViewModel,
    snackbarHostState: SnackbarHostState,
    pollSubscriptionBalance: () -> Unit,
) {
}
