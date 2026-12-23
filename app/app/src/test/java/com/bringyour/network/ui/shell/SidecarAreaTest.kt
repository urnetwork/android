package com.bringyour.network.ui.shell

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.accountRowRoute
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The areas the shell draws as coming: each in every state the host can be
 * in, each with its own name and line, the tab roots and Account's rows on
 * the areas they open, and the migration bar, which shows nothing without
 * the sdk's Storage().
 */
class SidecarAreaTest {

    private val hostStates = listOf(
        SidecarHostState.Off,
        SidecarHostState.NotSignedIn,
        SidecarHostState.Paused,
        SidecarHostState.Starting,
        SidecarHostState.Locked,
        SidecarHostState.Unenrolled("expired"),
        SidecarHostState.Offline(""),
        SidecarHostState.Online,
        SidecarHostState.Revoked,
        SidecarHostState.Unavailable("not_preview"),
    )

    @Test
    fun everyAreaIsComingInEveryStateOfTheHost() {
        for (area in SidecarArea.entries) {
            for (state in hostStates) {
                assertEquals("$area $state", AreaUi.Coming(area), areaUiFor(area, state))
            }
        }
    }

    @Test
    fun everyAreaHasItsOwnNameAndLine() {
        val areas = SidecarArea.entries
        assertEquals(areas.size, areas.map { it.nameId }.toSet().size)
        assertEquals(areas.size, areas.map { it.lineId }.toSet().size)
        // the tab root is named as its tab is
        assertEquals(R.string.tab_bot, SidecarArea.BOT.nameId)
    }

    @Test
    fun supportAndBurnerAreBuiltAndNoLongerAreasToCome() {
        // their tabs draw their own screens, in every state of the host
        // (ui/support, ui/burner)
        assertEquals(
            listOf("BOT", "COMPUTE_BALANCE", "TEAM", "BRIDGE", "CONNECTED_APPS", "PLANS", "STORAGE"),
            SidecarArea.entries.map { it.name },
        )
    }

    // which rows there are, their groups and their order is the sdk's (sidecar_account_rows_view_controller_test.go)
    @Test
    fun everyRowOfTheSdksAccountListOpensItsPage() {
        val expected = mapOf(
            Sdk.SidecarAccountRowAccount to Route.AccountPages,
            Sdk.SidecarAccountRowLeaderboard to Route.AccountLeaderboard,
            Sdk.SidecarAccountRowComputeBalance to Route.ComputeBalance,
            Sdk.SidecarAccountRowTeam to Route.Team,
            Sdk.SidecarAccountRowBridge to Route.Bridge,
            Sdk.SidecarAccountRowConnectedApps to Route.ConnectedApps,
            Sdk.SidecarAccountRowPlans to Route.Plans,
            Sdk.SidecarAccountRowStorage to Route.Storage,
            Sdk.SidecarAccountRowBeta to Route.Beta,
            Sdk.SidecarAccountRowProfile to Route.Profile,
            Sdk.SidecarAccountRowSessions to Route.Sessions,
            Sdk.SidecarAccountRowApiKeys to Route.ApiKeys,
            Sdk.SidecarAccountRowReferrals to Route.Referrals,
            Sdk.SidecarAccountRowNetwork to Route.AccountNetwork,
            Sdk.SidecarAccountRowEarnings to Route.Earnings,
            Sdk.SidecarAccountRowSettings to Route.Settings,
            Sdk.SidecarAccountRowDeveloper to Route.Developer,
        )
        for ((id, route) in expected) assertEquals(id, route, accountRowRoute(id))
    }

    @Test
    fun theMigrationBarShowsNothingWithoutStorage() {
        assertEquals(MigrationBar.None, NoStorageBarSource().bar.value)
    }
}
