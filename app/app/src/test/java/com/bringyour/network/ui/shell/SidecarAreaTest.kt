package com.bringyour.network.ui.shell

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.AccountSidecarRow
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
        // the tab roots are named as their tabs are
        assertEquals(R.string.tab_burner, SidecarArea.BURNER.nameId)
        assertEquals(R.string.tab_bot, SidecarArea.BOT.nameId)
    }

    @Test
    fun supportIsBuiltAndNoLongerAnAreaToCome() {
        // its tab draws the conversation, in every state of the host (ui/support)
        assertEquals(
            listOf("BURNER", "BOT", "COMPUTE_BALANCE", "TEAM", "BRIDGE", "CONNECTED_APPS", "STORAGE"),
            SidecarArea.entries.map { it.name },
        )
    }

    @Test
    fun accountsRowsAreLeaderboardThenTheShellsAreasInTheDesignsOrder() {
        assertEquals(
            listOf(
                AccountSidecarRow.LEADERBOARD,
                AccountSidecarRow.COMPUTE_BALANCE,
                AccountSidecarRow.TEAM,
                AccountSidecarRow.BRIDGE,
                AccountSidecarRow.CONNECTED_APPS,
                AccountSidecarRow.STORAGE,
            ),
            AccountSidecarRow.entries,
        )
        // Leaderboard opens today's screen inside Account (A2), no coming one
        assertEquals(Route.AccountLeaderboard, AccountSidecarRow.LEADERBOARD.route)
        assertEquals(R.string.leaderboard, AccountSidecarRow.LEADERBOARD.titleId)
        assertNull(AccountSidecarRow.LEADERBOARD.area)
    }

    @Test
    fun eachAreaRowOpensItsAreasComingScreenUnderItsName() {
        val expected = mapOf(
            AccountSidecarRow.COMPUTE_BALANCE to (Route.ComputeBalance to SidecarArea.COMPUTE_BALANCE),
            AccountSidecarRow.TEAM to (Route.Team to SidecarArea.TEAM),
            AccountSidecarRow.BRIDGE to (Route.Bridge to SidecarArea.BRIDGE),
            AccountSidecarRow.CONNECTED_APPS to (Route.ConnectedApps to SidecarArea.CONNECTED_APPS),
            AccountSidecarRow.STORAGE to (Route.Storage to SidecarArea.STORAGE),
        )
        for ((row, routeAndArea) in expected) {
            val (route, area) = routeAndArea
            assertEquals("$row", route, row.route)
            assertEquals("$row", area, row.area)
            assertEquals("$row", area.nameId, row.titleId)
        }
    }

    @Test
    fun theMigrationBarShowsNothingWithoutStorage() {
        assertEquals(MigrationBar.None, NoStorageBarSource().bar.value)
    }
}
