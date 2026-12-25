package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What an admin reads of a team's own role, its devices' addresses and a change to it before their device signs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h2400dp")
class TeamRolesContentTest {
    @get:Rule val compose = createComposeRule()

    private val laptop = "00000000-0000-0000-0000-000000000010"
    private val server = "00000000-0000-0000-0000-000000000020"
    private val anaId = "00000000-0000-0000-0000-0000000000a1"
    private val support = TeamOwnRole(
        "00000000-0000-0000-0000-000000000001", "support", "100.64.4.0/24", hostCount = 254, heldCount = 1, managementName = "",
        people = listOf(TeamRolePerson("ana@acme.example", anaId, "admin", rightsDue = false)),
        reach = listOf(TeamRoleReach(listOf("tag:build"), listOf("tcp:22"), listOf("dial"))), further = false,
        devices = listOf(TeamRoleDevice(laptop, "100.64.4.7", inRange = true), TeamRoleDevice(server, "100.64.200.9", inRange = false)),
    )
    private val waiting = TeamAddressMoves(TeamAddressMovesState.Waiting, listOf(server))
    private val all = TeamOwnRoles(listOf(support), waiting)
    private val plan = TeamRolePlan(
        "ab".repeat(32), previewOnly = false, previous = support, role = support, moves = waiting, failedTests = 0,
        names = listOf(TeamRoleName("ben@acme.example", laptop, null, "", 0, person = true, stranger = true)),
        readers = emptyList(), unseated = emptyList(), enclaves = emptyList(), rulesAdded = 1, rulesRemoved = 0,
    )

    private inner class Actions(val asked: MutableList<String> = mutableListOf()) : TeamRolesActions {
        override fun reload() { asked += "reload" }
        override fun show(role: TeamOwnRole) { asked += "show " + role.name }
        override fun edit(role: TeamOwnRole?) { asked += "edit " + role?.name }
        override fun draft(draft: TeamRoleDraft) { asked += "draft " + draft.people }
        override fun review() { asked += "review" }
        override fun takeAway(role: TeamOwnRole) { asked += "take away " + role.name }
        override fun save() { asked += "save" }
    }

    private fun show(page: TeamRolesPage, busy: Boolean = false): Actions {
        val actions = Actions()
        compose.setContent { URNetworkTheme { LazyColumn { teamRolesItems(TeamRolesUi(page = page, busy = busy), actions) } } }
        return actions
    }

    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())

    @Test
    fun aDeviceKeepsItsAddressUntilTheNamedDevicesUpdate() {
        val actions = show(TeamRolesPage.Role(all, support))
        compose.onNodeWithText("support").assertIsDisplayed()
        compose.onNodeWithText("100.64.4.0/24", substring = true).assertIsDisplayed()
        compose.onNodeWithText("1 of 254 addresses in use").assertIsDisplayed()
        compose.onNodeWithText("100.64.200.9", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Outside the range", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Devices keep their addresses until these are updated:").assertIsDisplayed()
        // the server is named as the role's device and as one to update
        compose.onAllNodesWithText(server, substring = true).assertCountEquals(2)
        button("Change role").performClick()
        button("Take role away").performClick()
        compose.runOnIdle { assertEquals(listOf("edit support", "take away support"), actions.asked) }
    }

    @Test
    fun aPlanIsReadWholeBeforeItIsSigned() {
        val change = TeamRoleChange("support", addPeople = listOf("ben@acme.example"))
        val actions = show(TeamRolesPage.Review(TeamRolesPage.Role(all, support), change, plan))
        compose.onNodeWithText("which isn’t a member of this network", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Access rules: 1 added, 0 removed").assertIsDisplayed()
        button("Sign and save").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("save"), actions.asked) }
    }

    @Test
    fun aPlanWhoseTestsFailCannotBeSigned() {
        val change = TeamRoleChange("support", addPeople = listOf("ben@acme.example"))
        val actions = show(TeamRolesPage.Review(TeamRolesPage.Role(all, support), change, plan.copy(failedTests = 2)))
        compose.onNodeWithText("This can’t be saved: 2 of the team’s tests of its access rules would fail.").assertIsDisplayed()
        button("Sign and save").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions.asked) }
    }

    @Test
    fun aNewRoleIsReviewedOnceItHasAName() {
        val actions = show(TeamRolesPage.Edit(all, null, TeamRoleDraft()))
        button("Review").assertIsNotEnabled()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText) and hasText("Add people by email"))
            .performTextInput("ben@acme.example")
        compose.runOnIdle { assertEquals(listOf("draft ben@acme.example"), actions.asked) }
    }
}
