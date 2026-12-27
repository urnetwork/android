package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.presenceText
import com.bringyour.network.ui.settings.devices.DeviceLetIn
import com.bringyour.network.ui.settings.devices.deviceLetInLines
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A key that lets devices in: its form, its row, its end, and what a device says of it. Which key may is the sdk's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h2000dp")
class TeamKeyFormTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val servers = TeamAccessChoice("tag:servers", Sdk.SidecarTeamAccessTag, name = "servers")
    private var form by mutableStateOf(form(TeamKeyFields()))

    private val actions = object : TeamAddActions {
        override fun keyName(id: Long, name: String) = say("name $name")
        override fun keyRole(id: Long, key: String) = say("role $key")
        override fun preApproved(id: Long, on: Boolean) = say("lets in $on")
        override fun openEnd(wayId: String, targetId: String) = say("end $targetId")
        override fun confirmEnd(id: Long) = say("confirm $id")
    }

    private fun say(what: String) {
        asked += what
    }

    private fun form(key: TeamKeyFields, wayId: String = Sdk.SidecarTeamWayAuthKey, stateId: String = Sdk.SidecarTeamStepEdit, error: TeamRefusal? = null) = TeamAddFormUi(
        id = 1, wayId = wayId, stateId = stateId, email = "", emailErrorId = "", roleId = "", roles = emptyList(), expireDays = 0, expireDaysChoices = emptyList(),
        seatsFull = false, uses = 5, usesErrorId = "", expireSeconds = 30L * 24 * 60 * 60,
        expireSecondsChoices = listOf(1L, 30L, 90L).map { it * 24 * 60 * 60 }, ephemeral = false, key = key, scopes = emptyList(),
        chosenScopes = emptySet(), canSend = true, sendReasonId = "", secret = "", clientId = "", expireMillis = 0, error = error,
    )

    private fun open() = compose.setContent {
        URNetworkTheme { Column(Modifier.verticalScroll(rememberScrollState())) { TeamAddContent(form, actions) } }
    }

    private fun show(key: TeamKeyFields, wayId: String = Sdk.SidecarTeamWayAuthKey, stateId: String = Sdk.SidecarTeamStepEdit) {
        compose.runOnIdle { form = form(key, wayId, stateId) }
        compose.waitForIdle()
    }

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun letsIn() = compose.onNode(hasText(words(R.string.team_key_lets_in)) and hasClickAction())
    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    @Test
    fun whyAKeyCantLetDevicesInStandsUnderItsSwitch() {
        open()
        show(TeamKeyFields(roles = listOf(servers), preApprovedReasonId = Sdk.SidecarTeamKeyNeedsRole))
        letsIn().assertIsNotEnabled()
        compose.onNodeWithText(words(R.string.team_key_lets_in_needs_role), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.team_key_still_waits)).assertExists()
        show(TeamKeyFields(roles = listOf(servers), preApprovedReasonId = Sdk.SidecarTeamKeyNoStorage))
        letsIn().assertIsNotEnabled()
        compose.onNodeWithText(words(R.string.team_key_lets_in_no_storage), substring = true).assertExists()
        // the person's own devices, or a role's
        compose.onNodeWithText("servers").performScrollTo().performClick()
        compose.onNodeWithText(words(R.string.team_key_role_own)).performScrollTo().performClick()
        show(TeamKeyFields(role = servers, roles = listOf(servers)))
        letsIn().performScrollTo().assertIsEnabled().performClick()
        assertAsked("role tag:servers", "role ", "lets in true")
    }

    // the shared code asks for the phone's own unlock right after Make, and says why it didn't pass
    @Test
    fun aKeyThatThePhoneDidNotConfirmSaysWhy() {
        open()
        val key = TeamKeyFields(role = servers, roles = listOf(servers), preApproved = true)
        fun failed(presenceId: String) =
            form(key, stateId = Sdk.SidecarTeamStepFailed, error = teamRefusal(Sdk.SidecarTeamErrorPresence, "", presenceId))
        compose.runOnIdle { form = failed(Sdk.SidecarPresenceKeyLost) }
        compose.onNodeWithText(words(presenceText(Sdk.SidecarPresenceKeyLost)!!), substring = true).assertExists()
        compose.runOnIdle { form = failed("a reason of next year") }
        compose.onNodeWithText(words(R.string.settings_approvals_presence), substring = true).assertExists()
    }

    @Test
    fun whatItMeansStandsThereWhileItIsOn() {
        open()
        show(TeamKeyFields(role = servers, roles = listOf(servers), preApproved = true))
        compose.onNodeWithText(application.resources.getQuantityString(R.plurals.team_key_lets_in_note, 5, 5, "30 days")).assertExists()
        // its devices wait for nobody
        compose.onNodeWithText(words(R.string.team_key_still_waits)).assertDoesNotExist()
        show(TeamKeyFields(role = servers, preApproved = true, nameUnsaved = true), stateId = Sdk.SidecarTeamStepDone)
        compose.onNodeWithText(words(R.string.team_key_lets_in_done)).assertExists()
        compose.onNodeWithText(words(R.string.team_key_name_unsaved)).assertExists()
        // a code is for one device of the person's: it has no name, no role and no switch
        show(TeamKeyFields(roles = listOf(servers)), wayId = Sdk.SidecarTeamWayQrCode)
        letsIn().assertDoesNotExist()
        compose.onNodeWithText(words(R.string.team_key_role_own)).assertDoesNotExist()
    }

    @Test
    fun aRowSaysWhatItsKeyCanStillDo() {
        val key = TeamAuthKey(
            "key-1", mine = true, uses = 1, maxUses = 5, expireMillis = 0, ephemeral = false, revokeReasonId = "", name = "Build servers", role = servers,
            preApproved = true, admitsUntilMillis = 1_740_996_000_000, letInLeft = 4,
        )
        val content = PageRead(KitShown(KitBody.Content))
        compose.setContent {
            URNetworkTheme {
                TeamAuthKeysFrame(
                    TeamAddUi(content, emptyList(), null, content, listOf(key, key.copy(id = "key-2", name = "", onlyAdmits = true)), content, emptyList(), null, null),
                    SidecarHostState.Online, actions, onBack = {},
                )
            }
        }
        compose.onNodeWithText("Build servers").assertExists()
        compose.onNodeWithText(words(R.string.team_key_unnamed)).assertExists()
        // one that a copy still opens says so, and what tells it apart
        compose.onNodeWithText(words(R.string.team_key_only_admits), substring = true).assertExists()
        compose.onNodeWithText("key-2", substring = true).assertExists()
    }

    @Test
    fun endingAKeyThatLetsDevicesInSaysSo() {
        compose.setContent {
            URNetworkTheme { TeamKeyEndConfirm(TeamKeyEndUi(7, Sdk.SidecarTeamWayAuthKey, Sdk.SidecarTeamStepConfirm, false, null, letsIn = true), actions) }
        }
        compose.onNodeWithText(words(R.string.team_key_end_lets_in)).assertExists()
        compose.onNodeWithText(words(R.string.team_auth_key_end_effect)).assertDoesNotExist()
    }

    @Test
    fun everyWayInHasItsLines() {
        var lines = emptyMap<String, List<String>>()
        compose.setContent {
            lines = listOf("first", "own", "person", "key", "made_up").associateWith { way ->
                deviceLetInLines(DeviceLetIn(way, person = "sam@example.com", role = if (way == "key") "servers" else "", keyStands = way == "key"))
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(1, 1, 1, 3, 0), lines.values.map { it.size })
            assertEquals(words(R.string.device_let_in_key_stands), lines.getValue("key").last())
        }
    }
}
