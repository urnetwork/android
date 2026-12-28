package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Test

class TunnelAppSplitTest {
    @Test
    fun selfOnlyAllowlistFallsBackToEmptyIncludedSet() {
        val split = sanitizeTunnelAppSplit(
            "com.bringyour.network",
            setOf("com.bringyour.network"),
            emptySet(),
        )

        assertEquals(emptySet<String>(), split.first)
        assertEquals(emptySet<String>(), split.second)
    }

    @Test
    fun selfIsRemovedWithoutDroppingOtherIncludedApps() {
        val split = sanitizeTunnelAppSplit(
            "com.bringyour.network",
            setOf("com.bringyour.network", "com.example.browser"),
            emptySet(),
        )

        assertEquals(setOf("com.example.browser"), split.first)
    }

    @Test
    fun selfAndBlankIdsAreRemovedFromBothDirections() {
        val split = sanitizeTunnelAppSplit(
            "com.bringyour.network",
            setOf("", "com.example.remote"),
            setOf(" ", "com.bringyour.network", "com.example.local"),
        )

        assertEquals(setOf("com.example.remote"), split.first)
        assertEquals(setOf("com.example.local"), split.second)
    }

    @Test
    fun uninstalledOnlyAllowlistFallsBackToEmptyIncludedSet() {
        val split = sanitizeTunnelAppSplit(
            "com.bringyour.network",
            setOf("com.example.uninstalled"),
            emptySet(),
            isPackageInstalled = { false },
        )

        assertEquals(emptySet<String>(), split.first)
    }

    @Test
    fun installedAllowlistEntriesSurviveUninstalledStaleEntries() {
        val split = sanitizeTunnelAppSplit(
            "com.bringyour.network",
            setOf("com.example.browser", "com.example.uninstalled"),
            emptySet(),
            isPackageInstalled = { it == "com.example.browser" },
        )

        assertEquals(setOf("com.example.browser"), split.first)
    }

    private fun sets(
        appMode: String,
        tunnelAppIds: Set<String> = emptySet(),
        bypassAppIds: Set<String> = emptySet(),
        pinnedAppIds: Set<String> = emptySet(),
    ) = SplitTunnelAppSets(appMode, tunnelAppIds, bypassAppIds, pinnedAppIds)

    @Test
    fun theAllowlistPlanAllowsItsInstalledTunnelApps() {
        val split = tunnelAppSplitForPlan(
            "com.bringyour.network",
            sets(SplitTunnelAppSets.APP_MODE_ALLOWLIST, tunnelAppIds = setOf("com.example.browser", "com.example.pinned")),
            denylistBypassAppIds = { error("an allowlist with an installed app needs no denylist") },
            isPackageInstalled = { true },
        )

        assertEquals(setOf("com.example.browser", "com.example.pinned"), split.first)
        assertEquals(emptySet<String>(), split.second)
    }

    @Test
    fun anAllowlistWithNoInstalledTunnelAppIsTheRulesDenylist() {
        val split = tunnelAppSplitForPlan(
            "com.bringyour.network",
            sets(SplitTunnelAppSets.APP_MODE_ALLOWLIST, tunnelAppIds = setOf("com.example.uninstalled")),
            denylistBypassAppIds = { setOf("com.example.bypass") },
            isPackageInstalled = { it != "com.example.uninstalled" },
        )

        assertEquals(emptySet<String>(), split.first)
        assertEquals(setOf("com.example.bypass"), split.second)
    }

    @Test
    fun theDenylistPlanDisallowsItsInstalledBypassAppsNeverTheOwner() {
        val split = tunnelAppSplitForPlan(
            "com.bringyour.network",
            sets(SplitTunnelAppSets.APP_MODE_DENYLIST, bypassAppIds = setOf("com.bringyour.network", "com.example.bypass", "com.example.uninstalled")),
            denylistBypassAppIds = { emptySet() },
            isPackageInstalled = { it != "com.example.uninstalled" },
        )

        assertEquals(emptySet<String>(), split.first)
        assertEquals(setOf("com.example.bypass"), split.second)
    }

    @Test
    fun noPlanAndNoAppRulesTunnelEveryApp() {
        for (plan in listOf(null, sets("none", pinnedAppIds = setOf("com.example.pinned")))) {
            val split = tunnelAppSplitForPlan("com.bringyour.network", plan, { emptySet() }, { true })
            assertEquals(emptySet<String>(), split.first)
            assertEquals(emptySet<String>(), split.second)
        }
    }

    @Test
    fun thePlanNamesEveryPackageItHolds() {
        val plan = sets(
            SplitTunnelAppSets.APP_MODE_ALLOWLIST,
            tunnelAppIds = setOf("com.example.included"),
            bypassAppIds = setOf("com.example.bypass"),
            pinnedAppIds = setOf("com.example.pinned"),
        )
        for (packageName in listOf("com.example.included", "com.example.bypass", "com.example.pinned")) {
            assertEquals(packageName, true, plan.namesPackage(packageName))
        }
        assertEquals(false, plan.namesPackage("com.example.other"))
    }
}
