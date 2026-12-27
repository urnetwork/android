package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A removal that waits, and ending a person's access without it (owner decision 1446). When either is offered is the sdk's and the server's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamSuspensionFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val sam = TeamPerson("m1", "sam@example.test", Sdk.SidecarTeamRoleAdmin, roleSigned = true, pending = false, me = false)
    private val kim = TeamPerson("m2", "kim@example.test", Sdk.SidecarTeamRoleAdmin, roleSigned = true, pending = false, me = false)
    private val waits = TeamRemovalUi(
        id = 1, memberId = sam.key, email = sam.email, stateId = Sdk.SidecarTeamStepFailed, signaturesNeeded = 2, deviceCount = 1, agentCount = 0, projectCount = 0,
        signatureId = "", keyStillAdmits = false, error = TeamRefusal(Sdk.SidecarTeamErrorTooFewAdmins, "too few"), canSuspend = true,
    )
    private val asked = mutableListOf<String>()

    private val actions = object : TeamPeopleActions {
        override fun remove(memberId: String) = say("remove $memberId")
        override fun confirmRemoval(id: Long) = say("confirm $id")
        override fun losesKeys(id: Long, loses: Boolean) = say("loses $id $loses")
        override fun closeRemoval(id: Long) = say("close $id")
        override fun suspend(memberId: String) = say("suspend $memberId")
        override fun restore(memberId: String) = say("restore $memberId")
        override fun closeSuspension() = say("read")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int) = application.getString(id)

    private fun has(@StringRes id: Int) = assertNotEquals(words(id), 0, compose.onAllNodesWithText(words(id), substring = true).fetchSemanticsNodes().size)

    private fun hasNot(@StringRes id: Int) = compose.onAllNodesWithText(words(id), substring = true).assertCountEquals(0)

    private fun buttons(name: String) = compose.onAllNodes(hasText(name) and hasClickAction())

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    private fun people(person: TeamPersonUi? = null) = TeamPeopleUi(
        PageRead(KitShown(KitBody.Content)), KitWindow(listOf(sam, kim), KitNewest.First), showSearch = false, query = "", owedMemberIds = emptyList(),
        person = person, removal = null,
    )

    @Test
    fun aRemovalThatWaitsSaysWhyAndEndsTheAccessAfterAQuestion() {
        var removal by mutableStateOf(waits)
        var first by mutableStateOf(emptyList<TeamRemovalFirst>())
        compose.setContent { URNetworkTheme { TeamRemovalSheet(removal, actions, first) } }
        val suspend = words(R.string.team_suspend)
        for ((id, line) in listOf(
            Sdk.SidecarTeamErrorTooFewAdmins to R.string.team_remove_waits_too_few,
            Sdk.SidecarTeamErrorAdminsUnsigned to R.string.team_remove_waits_unsigned,
            Sdk.SidecarTeamErrorLogUnread to R.string.team_remove_waits_log,
        )) {
            compose.runOnIdle { removal = waits.copy(error = TeamRefusal(id, "")) }
            compose.waitForIdle()
            has(line)
            buttons(suspend).assertCountEquals(1)
        }
        // the removal that comes first is opened from here
        compose.runOnIdle { first = listOf(TeamRemovalFirst(kim.key, kim.email)) }
        buttons(kim.email).onLast().performClick()
        assertAsked("remove m2")
        buttons(suspend).onLast().performClick()
        has(R.string.team_suspend_effect)
        has(R.string.team_suspend_keeps)
        assertAsked("remove m2")
        buttons(suspend).onLast().performClick()
        assertAsked("remove m2", "suspend m1")
        // any other refusal offers no such thing
        compose.runOnIdle { removal = waits.copy(id = 2, canSuspend = false, error = TeamRefusal(Sdk.SidecarTeamErrorUnknown, "")) }
        compose.waitForIdle()
        buttons(suspend).assertCountEquals(0)
    }

    /** Where a shared inbox would lose its keys, each is named, and Remove waits for a yes of its own to that. */
    @Test
    fun aRemovalThatLosesKeysWaitsForAYesToThat() {
        val asks = waits.copy(
            stateId = Sdk.SidecarTeamStepConfirm, error = null, canSuspend = false, canConfirm = false, asksLoseKeys = true,
            losses = listOf(
                InboxKeysLoss(Sdk.SidecarInboxKindGroup, Sdk.SidecarInboxKeysNobody),
                InboxKeysLoss(Sdk.SidecarInboxKindRecord, Sdk.SidecarInboxKeysOthers),
                InboxKeysLoss(Sdk.SidecarInboxKindMoved, Sdk.SidecarInboxKeysWaiting, "Plans"),
            ),
        )
        var removal by mutableStateOf(asks)
        compose.setContent { URNetworkTheme { TeamRemovalSheet(removal, actions) } }
        for (line in listOf(
            R.string.team_loses_title, R.string.inbox_keys_group, R.string.inbox_keys_nobody, R.string.inbox_keys_record, R.string.inbox_keys_others,
            R.string.inbox_keys_moved_waiting,
        )) has(line)
        compose.onAllNodesWithText("Plans").assertCountEquals(1)
        val remove = words(R.string.remove)
        buttons(remove).onLast().assertIsNotEnabled()
        buttons(words(R.string.team_remove_anyway)).onLast().performClick()
        assertAsked("loses 1 true")
        compose.runOnIdle { removal = asks.copy(losesKeys = true, canConfirm = true) }
        buttons(remove).onLast().performClick()
        assertAsked("loses 1 true", "confirm 1")
        // none that holds it: they are named, and nothing more is asked
        compose.runOnIdle { removal = asks.copy(id = 2, asksLoseKeys = false, canConfirm = true, losses = asks.losses.drop(1).take(1)) }
        has(R.string.inbox_keys_others)
        hasNot(R.string.team_remove_anyway)
    }

    /** The same before a role is changed. */
    @Test
    fun aRoleThatLosesKeysWaitsForAYesToThat() {
        val asks = TeamRoleChangeUi(
            id = 3, memberId = sam.key, email = sam.email, stateId = Sdk.SidecarTeamStepConfirm, choices = listOf(Sdk.SidecarTeamRoleMember),
            fromRoleId = Sdk.SidecarTeamRoleAdmin, toRoleId = Sdk.SidecarTeamRoleMember, asksLoseKeys = true,
            losses = listOf(InboxKeysLoss(Sdk.SidecarInboxKindAdmin, Sdk.SidecarInboxKeysWaiting)),
        )
        var change by mutableStateOf(asks)
        val acts = object : TeamRoleChangeActions {
            override fun losesKeys(id: Long, loses: Boolean) = say("loses $id $loses")
            override fun confirm(id: Long) = say("confirm $id")
        }
        compose.setContent { URNetworkTheme { TeamRoleChangeSheet(change, acts) } }
        has(R.string.inbox_keys_admin)
        has(R.string.inbox_keys_waiting)
        val give = words(R.string.team_role_change)
        buttons(give).onLast().assertIsNotEnabled()
        buttons(words(R.string.team_role_change_anyway)).onLast().performClick()
        assertAsked("loses 3 true")
        compose.runOnIdle { change = asks.copy(losesKeys = true, canConfirm = true) }
        buttons(give).onLast().performClick()
        assertAsked("loses 3 true", "confirm 3")
    }

    @Test
    fun aSuspendedPersonWaitsForNobodyAndGetsTheirAccessBack() {
        val open = TeamPersonUi(sam.copy(suspended = true), removeReasonId = "", canRestore = true)
        var ui by mutableStateOf(people(open))
        compose.setContent { URNetworkTheme { TeamPersonFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        has(R.string.team_suspended)
        hasNot(R.string.team_people_pending)
        hasNot(R.string.team_suspended_removal_waits)
        val restore = words(R.string.team_restore)
        buttons(restore).onLast().performClick()
        assertAsked("restore m1")
        compose.runOnIdle { ui = people(open).copy(suspension = TeamSuspensionUi(sam.key, suspends = false, Sdk.SidecarTeamStepSending)) }
        buttons(restore).onLast().assertIsNotEnabled()
        compose.runOnIdle {
            ui = people(open).copy(suspension = TeamSuspensionUi(sam.key, suspends = false, Sdk.SidecarTeamStepFailed, TeamRefusal(Sdk.SidecarTeamErrorChanged, "")))
        }
        has(R.string.team_error_changed)
        buttons(words(R.string.dismiss)).onLast().performClick()
        assertAsked("restore m1", "read")
        // the identity provider's end of it goes on by itself, and nobody gives that access back here
        compose.runOnIdle { ui = people(TeamPersonUi(sam.copy(suspended = true, removalWaits = true), removeReasonId = "")) }
        has(R.string.team_suspended_removal_waits)
        buttons(restore).assertCountEquals(0)
    }

    @Test
    fun howTheAdminsStandIsSaidWhereRemovalsAreSigned() {
        var ui by mutableStateOf(people().copy(owedMemberIds = listOf(kim.key), adminsStandingId = Sdk.SidecarTeamAdminsOneLeft))
        compose.setContent { URNetworkTheme { TeamPeopleFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        has(R.string.team_removal_owed)
        has(R.string.team_admins_one_left)
        hasNot(R.string.team_admins_short)
        // too few are left: that is said without any removal in the list
        compose.runOnIdle { ui = people().copy(adminsStandingId = Sdk.SidecarTeamAdminsShort) }
        compose.waitForIdle()
        has(R.string.team_admins_short)
        hasNot(R.string.team_admins_one_left)
        compose.runOnIdle { ui = people().copy(adminsStandingId = "") }
        compose.waitForIdle()
        hasNot(R.string.team_admins_short)
    }
}
