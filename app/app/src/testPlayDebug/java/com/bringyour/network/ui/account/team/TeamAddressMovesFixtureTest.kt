package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The review of a Team's changed roles says which devices take another address, or what has to be updated before any does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h2400dp")
class TeamAddressMovesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val laptop = TeamSubject(deviceId = "d1", deviceName = "laptop")
    private val nas = TeamSubject(deviceId = "d2", deviceName = "nas")
    private val review = TeamRulesChangeUi(id = 1, changeId = CHANGE_EDITS, stateId = Sdk.SidecarTeamRulesStepConfirm, canConfirm = true)
    private var change by mutableStateOf(review)

    private fun show(addresses: TeamAddressMoves?) {
        compose.runOnIdle { change = review.copy(addresses = addresses) }
        compose.waitForIdle()
    }

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)

    private fun has(text: String, count: Int = 1) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(count)

    @Test
    fun aChangedRoleSaysWhatItDoesToAddresses() {
        compose.setContent { URNetworkTheme { TeamRulesReviewFrame(change, object : TeamDraftActions {}) } }
        val title = words(R.string.team_addresses_title)
        has(title, 0)
        show(TeamAddressMoves(Sdk.SidecarTeamAddressesMove))
        has(title, 0)

        show(
            TeamAddressMoves(
                Sdk.SidecarTeamAddressesTurnOn,
                moves = listOf(
                    TeamAddressMove(laptop, "100.64.0.9", "100.64.8.0/24", roleId = Sdk.SidecarTeamRoleAdmin),
                    TeamAddressMove(nas, "100.64.0.7", "100.64.9.0/24", roleName = "servers", waits = true),
                ),
                moveCount = 5,
            ),
        )
        has(title)
        has(words(R.string.team_role_moves_save))
        has(words(R.string.team_address_moves_to, "100.64.0.9", words(teamRole(Sdk.SidecarTeamRoleAdmin)), "100.64.8.0/24"))
        has(words(R.string.team_address_waits, "100.64.0.7", "100.64.9.0/24"))
        has(words(R.string.team_rules_effects_more, "3"))
        has(words(R.string.team_addresses_reconnect))

        // it was on before: nothing is turned on, and one without a role has a range too
        show(TeamAddressMoves(Sdk.SidecarTeamAddressesMove, moves = listOf(TeamAddressMove(nas, "100.64.0.7", "100.64.0.0/22"))))
        has(words(R.string.team_role_moves_save), 0)
        has(words(R.string.team_address_moves_out, "100.64.0.7", "100.64.0.0/22"))
    }

    @Test
    fun allStayUntilTheListedDevicesAreUpdated() {
        compose.setContent { URNetworkTheme { TeamRulesReviewFrame(change, object : TeamDraftActions {}) } }
        show(TeamAddressMoves(Sdk.SidecarTeamAddressesStay, updates = listOf(laptop, nas), moreUpdates = true))
        for (line in listOf(words(R.string.team_role_moves_update), "laptop", "nas", words(R.string.team_role_moves_more))) has(line)
        has(words(R.string.team_role_moves_save), 0)
        has(words(R.string.team_addresses_reconnect), 0)
    }
}
