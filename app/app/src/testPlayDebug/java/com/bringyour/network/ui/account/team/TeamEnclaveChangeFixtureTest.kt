package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A member's enclave and a role's group that wait for an admin's signature, and that nobody signs a change that this app has no words for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamEnclaveChangeFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val key = "3f9a21c4".repeat(8)
    private val waits = TeamWaitingChange(
        "c1", Sdk.SidecarTeamChangeEnclaveAdmit, subject = TeamSubject(memberId = "m1", email = "sam@example.test", deviceId = "d1"),
        enclaveEndsMillis = 1_798_156_800_000, enclaveKeySha256 = key, neededCount = 1, endsMillis = 1_798_000_000_000,
    )
    private var change by mutableStateOf(waits)
    private var signing by mutableStateOf(TeamSignUi(7, "c1", Sdk.SidecarTeamStepConfirm, completes = true))
    private val asked = mutableListOf<String>()
    private val actions = object : TeamRulesActions {
        override fun openSign(key: String) {
            asked += "open $key"
        }

        override fun confirmSign(id: Long) {
            asked += "sign $id"
        }
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(id: Int) = application.getString(id)

    private fun sign() = compose.onAllNodes(hasText(words(R.string.team_sign)) and hasClickAction())

    private fun page() = compose.setContent {
        URNetworkTheme {
            TeamWaitingChangeFrame(
                TeamRulesUi(
                    read = PageRead(KitShown(KitBody.Content)), hasPolicy = true, ownSessions = "", ownSessionsReasonId = "", change = null,
                    check = TeamCheckUi(protocolId = Sdk.SidecarTeamAccessTcp), query = "", showSearch = false, of = null,
                    rules = KitWindow(emptyList(), KitNewest.First), waiting = listOf(change),
                    sign = signing, neededCount = 1, adminCount = 2,
                ),
                change.key, SidecarHostState.Online, actions, onBack = {},
            )
        }
    }

    @Test
    fun itSaysWhoseItIsAndByWhichKey() {
        page()
        compose.onNodeWithText(words(R.string.team_change_enclave_admit)).assertExists()
        compose.onNodeWithText(words(R.string.team_change_enclave_admit_body)).assertExists()
        compose.onNodeWithText("sam@example.test", substring = true).assertExists()
        compose.onNodeWithText(key).assertExists()
        compose.onAllNodesWithText(words(R.string.team_change_device_admit)).assertCountEquals(0)
        sign().assertCountEquals(1)
        sign()[0].performClick()
        compose.runOnIdle { assertEquals(listOf("open c1", "sign 7"), asked) }
    }

    @Test
    fun aRoleAndTheGroupThatItFollowsAreSaidBeforeTheSignature() {
        change = TeamWaitingChange(
            "c1", Sdk.SidecarTeamChangeRoleFollow, roleId = Sdk.SidecarTeamRoleAdmin, follows = true, followGroup = "Engineering",
            neededCount = 2, endsMillis = 1_798_000_000_000,
        )
        page()
        compose.onNodeWithText(words(R.string.team_change_role_follow)).assertExists()
        val admin = words(R.string.team_people_role_admin)
        compose.onNodeWithText(application.getString(R.string.team_change_role_follow_to, admin, "Engineering")).assertExists()
        sign().assertCountEquals(1)
        // one of the Team's own roles, which follows none any more
        compose.runOnIdle { change = change.copy(roleId = "", roleName = "Support", follows = false, followGroup = "") }
        compose.waitForIdle()
        compose.onNodeWithText(application.getString(R.string.team_change_role_follow_none, "Support")).assertExists()
    }

    /** Nobody signs before the page names who loses the role, and who does is read from the provider first. */
    @Test
    fun whoLosesARoleIsNamedBeforeTheSignature() {
        change = TeamWaitingChange(
            "c1", Sdk.SidecarTeamChangeRoleFollow, roleId = Sdk.SidecarTeamRoleAdmin, follows = true, followGroup = "Engineering",
            neededCount = 2, endsMillis = 1_798_000_000_000,
        )
        signing = signing.copy(stateId = Sdk.SidecarTeamStepChecking)
        page()
        sign().assertCountEquals(0)
        compose.runOnIdle {
            signing = signing.copy(
                stateId = Sdk.SidecarTeamStepConfirm, losing = listOf(TeamGroupRolePerson("p1", "ana@example.test", "", null)), bySignIn = true,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("ana@example.test").assertExists()
        compose.onNodeWithText(application.resources.getQuantityString(R.plurals.team_groups_follow_losing, 1, 1)).assertExists()
        compose.onNodeWithText(words(R.string.team_groups_follow_by_sign_in)).assertExists()
        sign().assertCountEquals(1)
        // a signature without an answer may be there all the same
        compose.runOnIdle { change = change.copy(reasonId = Sdk.SidecarTeamChangeNoAnswer) }
        compose.waitForIdle()
        sign().assertCountEquals(0)
        compose.onNodeWithText(words(R.string.team_sign_no_answer)).assertExists()
    }

    @Test
    fun whatThisAppCannotSayIsNobodysToSign() {
        page()
        // an enclave without its key, its end or its owner is one that the sdk says isn't shown whole
        for (unsaid in listOf(waits.copy(changeId = "later"), waits.copy(enclaveKeySha256 = "", reasonId = Sdk.SidecarTeamChangeNotShown))) {
            compose.runOnIdle { change = unsaid }
            compose.waitForIdle()
            sign().assertCountEquals(0)
            compose.onNodeWithText(words(R.string.team_change_not_shown)).assertExists()
        }
    }
}
