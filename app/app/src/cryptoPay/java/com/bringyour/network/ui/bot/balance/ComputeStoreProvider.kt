package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel

/** GitHub and the dApp stores have no Play billing client. */
@Composable
internal fun rememberComputePlanStore(balance: SubscriptionBalanceViewModel): ComputePlanStore? = null
