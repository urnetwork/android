package com.bringyour.network

/**
 * Sanitizes SDK split-tunnel package ids before selecting Android VPN
 * allowlist/denylist mode. The VPN owner's sockets must never loop through its
 * own TUN. Removing it before the mode decision is essential: a stale
 * self-only allowlist must become the normal denylist mode, not an empty
 * Android UID set that silently routes no applications.
 */
internal fun sanitizeTunnelAppSplit(
    ownerPackageName: String,
    includedPackageNames: Set<String>,
    excludedPackageNames: Set<String>,
    isPackageInstalled: (String) -> Boolean = { true },
): Pair<Set<String>, Set<String>> {
    fun sanitize(packageNames: Set<String>): Set<String> =
        packageNames.filterTo(linkedSetOf()) {
            it.isNotBlank() && it != ownerPackageName && isPackageInstalled(it)
        }

    return Pair(
        sanitize(includedPackageNames),
        sanitize(excludedPackageNames),
    )
}

/**
 * The sdk's split tunnel plan as this adapter applies it (sdk SplitTunnelPlan,
 * from SplitTunnelEnforcement), read once over JNI. [appMode] is the plan's
 * SplitAppMode value: "allowlist" with [tunnelAppIds], "denylist" with
 * [bypassAppIds], or "none". [pinnedAppIds] are the apps held to one exit, the
 * ones PinnedAppFlowLookup answers for (empty below API 29).
 */
internal data class SplitTunnelAppSets(
    val appMode: String,
    val tunnelAppIds: Set<String>,
    val bypassAppIds: Set<String>,
    val pinnedAppIds: Set<String>,
) {
    /**
     * Whether the plan names [packageName]. Android resolves the builder's
     * packages to uids when the interface is established, so an install, a
     * reinstall (a new uid) or a removal of a named package changes what the
     * interface must be.
     */
    fun namesPackage(packageName: String): Boolean =
        packageName in tunnelAppIds || packageName in bypassAppIds || packageName in pinnedAppIds

    /** How many apps the plan names, a pinned one twice when it is in the tunnel's set too. */
    val appCount: Int
        get() = tunnelAppIds.size + bypassAppIds.size + pinnedAppIds.size

    /** Whether the tunnel depends on which apps are installed. */
    val namesApps: Boolean
        get() = appMode == APP_MODE_ALLOWLIST || 0 < appCount

    companion object {
        // the sdk's SplitAppModeAllowlist and SplitAppModeDenylist
        const val APP_MODE_ALLOWLIST = "allowlist"
        const val APP_MODE_DENYLIST = "denylist"
    }
}

/**
 * The VpnService builder's (allowed, disallowed) packages for the sdk's plan:
 * the allowlist's tunnel apps, or the denylist's bypass apps, each installed
 * and never this app ([sanitizeTunnelAppSplit]). The sets are the sdk's
 * (NewSplitTunnelPlan, which derives them as Android's tunnelAppSplit did);
 * only what the system knows is decided here.
 *
 * An allowlist none of whose tunnel apps is installed would be an empty
 * Android uid set, which puts every app in the tunnel, this one too. It is
 * built as the denylist the rules make without their include rules
 * ([denylistBypassAppIds]), as Android built it before the plan.
 */
internal fun tunnelAppSplitForPlan(
    ownerPackageName: String,
    sets: SplitTunnelAppSets?,
    denylistBypassAppIds: () -> Set<String>,
    isPackageInstalled: (String) -> Boolean,
): Pair<Set<String>, Set<String>> {
    if (sets == null) {
        return Pair(emptySet(), emptySet())
    }
    return when (sets.appMode) {
        SplitTunnelAppSets.APP_MODE_ALLOWLIST -> {
            val split = sanitizeTunnelAppSplit(ownerPackageName, sets.tunnelAppIds, emptySet(), isPackageInstalled)
            if (split.first.isNotEmpty()) {
                split
            } else {
                sanitizeTunnelAppSplit(ownerPackageName, emptySet(), denylistBypassAppIds(), isPackageInstalled)
            }
        }
        SplitTunnelAppSets.APP_MODE_DENYLIST ->
            sanitizeTunnelAppSplit(ownerPackageName, emptySet(), sets.bypassAppIds, isPackageInstalled)
        else -> Pair(emptySet(), emptySet())
    }
}
