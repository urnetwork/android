package com.bringyour.network.ui.bot.balance

import com.bringyour.sdk.Api

/** The build that owns billing is the only one that can open a store purchase. */
internal interface ComputePlanStore {
    val beta: Boolean

    suspend fun purchase(
        plans: ComputePlans,
        tier: String,
        network: String,
        api: Api,
        verify: () -> Unit,
        current: () -> Boolean,
    ): ComputeStoreResult
}
