package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Going to another network, which signs this phone out of the one it is in, a provider list cut short, and what a removal says before its yes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamSwitchFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))

    private fun count(@StringRes id: Int, expected: Int) =
        compose.onAllNodesWithText(application.getString(id), substring = true).assertCountEquals(expected)

    private val networks = TeamUi(
        read = content, accountId = Sdk.SidecarTeamAccountMember, networkName = "Example Team", roleId = Sdk.SidecarTeamRoleMember, tierId = "team",
        seats = null, attention = emptyList(), sections = emptyList(), charges = null, showAdd = false, addReasonId = "", showJoin = false,
        showServices = false, showDelete = false, deleteReasonId = "", deletion = null, networksRead = content,
        networks = listOf(
            TeamNetwork("1", "Example Team", Sdk.SidecarTeamRoleMember, "team", current = true),
            TeamNetwork("2", "alex", Sdk.SidecarTeamRoleOwner, "free", current = false),
        ),
        networksMore = false, networksClosed = emptyList(), switch = null,
    )

    private val joined = TeamJoinUi(
        content, addresses = listOf("alex@example.test"), networkName = "alex", signInReasonId = "", inviteErrorId = "", canJoin = false,
        stateId = Sdk.SidecarTeamStepDone, error = null, roleId = Sdk.SidecarTeamRoleMember, waitingForSeat = false, opening = null,
    )

    @Test
    fun theSwitcherSaysWhyAPersonWithoutTheirPhraseStays() {
        var ui by mutableStateOf(networks)
        var unsaved by mutableStateOf(false)
        compose.setContent {
            URNetworkTheme { TeamNetworksFrame(ui, SidecarHostState.Online, object : TeamNetworksActions {}, onBack = {}, phraseUnsaved = unsaved) }
        }
        count(R.string.team_open_phrase, 0)
        count(R.string.team_network_more, 0)
        compose.runOnIdle { unsaved = true }
        count(R.string.team_open_phrase, 1)
        // they chose again, having saved it meanwhile
        compose.runOnIdle { ui = networks.copy(switch = TeamSwitchUi("2", Sdk.SidecarTeamStepSending, "", error = null), networksMore = true) }
        count(R.string.team_open_phrase, 0)
        count(R.string.team_network_more, 1)
    }

    @Test
    fun joiningSaysWhyAPersonWithoutTheirPhraseStays() {
        var unsaved by mutableStateOf(false)
        compose.setContent { URNetworkTheme { TeamJoinFrame(joined, TextFieldValue(), object : TeamJoinActions {}, onBack = {}, phraseUnsaved = unsaved) } }
        count(R.string.team_open_phrase, 0)
        compose.runOnIdle { unsaved = true }
        count(R.string.team_open_phrase, 1)
        // the Team stays one tap away
        count(R.string.team_join_open, 1)
    }

    /** An account whose recovery phrase was never saved is not signed out: the one way to another network asks first. */
    @Test
    fun noSwitchSignsOutOfAnAccountWhosePhraseWasNeverSaved() {
        val team = listOf("", "app/", "app/app/").map { File(it + "src/main/java/com/bringyour/network/ui/account/team") }.first { it.isDirectory }
        val switches = team.walk().filter { it.extension == "kt" && ".switchNetwork(device" in it.readText() }.map { it.name }.toList()
        assertEquals(listOf("TeamViewModel.kt"), switches)
        val enter = File(team, "TeamViewModel.kt").readText().substringAfter("internal suspend fun enterNetwork(").substringBefore("\n}\n")
        val asked = enter.indexOf("application.pendingAccounts.offer(networkId) == PendingAccountOffer.ShowRecoveryPhrase")
        val stays = enter.indexOf("        stayed()\n        return false\n")
        val left = enter.indexOf("application.switchNetwork(")
        assertTrue("$asked $stays $left", asked in 0 until stays && stays < left)
        for (name in listOf("TeamViewModel.kt", "TeamJoinUi.kt")) {
            assertTrue(name, "phraseUnsaved = !enterNetwork(context, deviceManager, byJwt" in File(team, name).readText())
        }
    }

    @Test
    fun aListOfProvidersThatWasCutShortSaysSo() {
        val cut = TeamSignInUi(
            content, listOf(TeamProvider("1", "https://id.example.test", "urnetwork", Sdk.SidecarTeamAuthPrivateKeyJwt, used = true, canRenew = false)),
            required = null, syncOn = null, syncUrl = "", changeReasonId = Sdk.SidecarTeamNotRole, groupsReasonId = "", form = null, sync = null,
            accessDays = null, late = TeamLate(emptyList(), more = false, reasonId = ""), change = null, moreProviders = true,
        )
        var ui by mutableStateOf(cut)
        compose.setContent { URNetworkTheme { TeamSignInFrame(ui, SidecarHostState.Online, object : TeamSignInActions {}, onBack = {}) } }
        count(R.string.team_idp_more, 1)
        compose.runOnIdle { ui = cut.copy(moreProviders = false) }
        count(R.string.team_idp_more, 0)
    }

    @Test
    fun aRemovalSaysWhatStaysAndWhatIsDeletedBeforeItsYes() {
        val removal = TeamRemovalUi(
            id = 1, memberId = "m1", email = "sam@example.test", stateId = Sdk.SidecarTeamStepConfirm, signaturesNeeded = 1, deviceCount = 1,
            agentCount = 0, projectCount = 0, signatureId = "", keyStillAdmits = false, error = null,
        )
        compose.setContent { URNetworkTheme { TeamRemovalSheet(removal, object : TeamPeopleActions {}, emptyList()) } }
        count(R.string.team_remove_effect, 1)
        count(R.string.team_remove_keeps, 1)
        count(R.string.team_remove_services, 1)
    }
}
