package com.bringyour.network

import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SplitTunnelCapabilities
import com.bringyour.sdk.SplitTunnelPlan

/*
 * Android's part of the split tunnel model (sdk SPLIT-TUNNEL.md): the rules,
 * their modes, the app sets and the screens' logic are the sdk's; Android
 * says what it can enforce (its capabilities) and applies the plan with the
 * VpnService builder (MainService) and the pinned-app flow lookup
 * (PinnedAppFlowLookup).
 */

/**
 * What Android can enforce of the split tunnel rules at [apiLevel] (the sdk's
 * matrix: bypass and include apps, pin from API 29, host rules), with this
 * app as its own: never in a rule, a row or a set.
 */
internal fun androidSplitTunnelCapabilities(apiLevel: Int): SplitTunnelCapabilities {
    val capabilities = Sdk.newSplitTunnelCapabilities(Sdk.SplitPlatformAndroid, apiLevel.toLong())
    capabilities.selfAppIds = listToSdkStringList(listOf(BuildConfig.APPLICATION_ID))
    return capabilities
}

/** [SplitTunnelAppSets] of a plan the sdk handed. */
internal fun splitTunnelAppSetsOf(plan: SplitTunnelPlan): SplitTunnelAppSets =
    SplitTunnelAppSets(
        appMode = plan.appMode ?: "",
        tunnelAppIds = sdkStringListToList(plan.tunnelAppIds).toSet(),
        bypassAppIds = sdkStringListToList(plan.bypassAppIds).toSet(),
        pinnedAppIds = sdkStringListToList(plan.pinnedAppIds).toSet(),
    )
