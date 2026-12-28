package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.Composable
import com.bringyour.sdk.Api

/** GitHub and the dApp stores have no billing of their own: a card pays on Stripe's page and a coin on its invoice. */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun rememberPlanStore(api: () -> Api?, productIds: List<String> = emptyList()): PlanStore? = null
