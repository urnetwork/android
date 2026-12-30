package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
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

/** Roles that follow a provider's group, over made-up state. Who waits and what an act does is the controller's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class TeamGroupRolesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun counted(id: Int, count: Int) = application.resources.getQuantityString(id, count, count)
    private fun text(words: String) = compose.onNodeWithText(words, substring = true)
    private fun text(id: Int) = text(words(id))
    private fun button(words: String) = compose.onNode(hasText(words, substring = true) and hasClickAction())
    private fun button(id: Int) = button(words(id))

    private val content = PageRead(KitShown(KitBody.Content))
    private val admin = TeamAccessChoice("admin", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleAdmin)
    private val member = TeamAccessChoice("member", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleMember)
    private val support = TeamAccessChoice("support", KIND_OWN, name = "Support")
    private val kim = TeamGroupRolePerson("p1", "kim@example.test", "Engineering", admin)
    private val lee = TeamGroupRolePerson("p2", "lee@example.test", "Help desk", support)
    private val engineering = TeamProviderGroup("g1", "Engineering", personCount = 12, role = admin)
    private val sales = TeamProviderGroup("g2", "Sales", personCount = 3)

    private val some = TeamGroupRolesUi(
        content, connected = true, groups = KitWindow(listOf(engineering, sales), KitNewest.First), roles = listOf(admin, member, support),
    )
    private var ui by mutableStateOf(some)

    private val actions = object : TeamGroupRolesActions {
        override fun open(key: String) {
            asked += "open $key"
        }

        override fun openProvider() {
            asked += "provider"
        }

        override fun chooseRole(roleKey: String) {
            asked += "role $roleKey"
        }

        override fun choosePerson(key: String, on: Boolean) {
            asked += "person $key $on"
        }

        override fun chooseAll() {
            asked += "all"
        }

        override fun openGive() {
            asked += "give"
        }

        override fun openTake(key: String) {
            asked += "take $key"
        }

        override fun understood(id: Long, on: Boolean) {
            asked += "understood $id $on"
        }

        override fun losesKeys(id: Long, loses: Boolean) {
            asked += "loses $id $loses"
        }

        override fun confirmChange(id: Long) {
            asked += "yes $id"
        }

        override fun closeChange(id: Long) {
            asked += "close $id"
        }
    }

    private fun showList(state: TeamGroupRolesUi) {
        ui = state
        compose.setContent { URNetworkTheme { TeamGroupRolesFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    private fun showGroup(state: TeamGroupRolesUi) {
        ui = state
        compose.setContent { URNetworkTheme { TeamProviderGroupFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    // the list

    @Test
    fun withoutAProviderThePageLeadsToOne() {
        showList(TeamGroupRolesUi(content))
        text(R.string.team_groups_none).assertExists()
        button(R.string.team_provider_connect).performClick()
        assertEquals(listOf("provider"), asked)
    }

    @Test
    fun eachGroupSaysItsPeopleAndItsRole() {
        showList(some)
        text(R.string.team_groups_sign_ins_only).assertDoesNotExist()
        // with nobody waiting there is no word of it
        text(R.string.team_groups_waiting).assertDoesNotExist()
        text(R.string.team_groups_leaving).assertDoesNotExist()
        compose.onNode(hasText("Engineering") and hasText(words(R.string.team_people_role_admin), substring = true)).assertExists()
        text(counted(R.plurals.team_groups_people, 12)).assertExists()
        compose.onNode(hasText("Sales") and hasText(words(R.string.team_groups_no_role), substring = true)).performClick()
        assertEquals(listOf("open g2"), asked)
        compose.runOnIdle { ui = some.copy(signInsOnly = true, groups = KitWindow(listOf(engineering.copy(gone = true)), KitNewest.First)) }
        text(R.string.team_groups_sign_ins_only).assertExists()
        text(R.string.team_groups_gone).assertExists()
        text(R.string.team_groups_unsigned).assertDoesNotExist()
        compose.runOnIdle { ui = some.copy(groups = KitWindow(listOf(engineering.copy(unsigned = true)), KitNewest.First)) }
        text(R.string.team_groups_unsigned).assertExists()
    }

    @Test
    fun thoseWhoWaitAreChosenByName() {
        showList(some.copy(waiting = listOf(kim, lee.copy(reasonId = Sdk.SidecarTeamGroupNoDevice))))
        text(R.string.team_groups_waiting_text).assertExists()
        // whom the role can't be given now has no switch, and says why
        compose.onAllNodes(isToggleable()).assertCountEquals(1)
        text(R.string.team_groups_reason_no_device).assertExists()
        compose.onNode(hasText("kim@example.test", substring = true) and isToggleable()).performClick()
        button(R.string.burner_all).performClick()
        // nothing to give before the controller counts somebody
        assertEquals(listOf("person p1 true", "all"), asked)
        button(counted(R.plurals.team_groups_give, 1)).assertDoesNotExist()
        compose.runOnIdle { ui = ui.copy(waiting = listOf(kim.copy(chosen = true)), chosenCount = 1, moreWaiting = true) }
        text(R.string.team_late_more).assertExists()
        button(R.string.burner_all).assertDoesNotExist()
        button(counted(R.plurals.team_groups_give, 1)).performClick()
        assertEquals("give", asked.last())
    }

    @Test
    fun eachReasonHasItsWords() {
        val reasons = mapOf(
            Sdk.SidecarTeamGroupNoDevice to R.string.team_groups_reason_no_device,
            Sdk.SidecarTeamGroupWaits to R.string.team_groups_reason_waits,
            Sdk.SidecarTeamGroupSignatures to R.string.team_groups_reason_signatures,
            Sdk.SidecarTeamGroupOwner to R.string.team_groups_reason_owner,
            Sdk.SidecarTeamGroupOtherRole to R.string.team_groups_reason_other_role,
            Sdk.SidecarTeamNotRole to R.string.team_reason_role,
            Sdk.SidecarTeamNotUnsigned to R.string.team_reason_unsigned,
            Sdk.SidecarTeamNotOffline to R.string.bot_agent_status_offline,
        )
        showList(some.copy(waiting = reasons.keys.mapIndexed { index, id -> kim.copy(key = "p$index", reasonId = id) }))
        for (words in reasons.values) text(words).assertExists()
        compose.onAllNodes(isToggleable()).assertCountEquals(0)
        button(R.string.burner_all).assertDoesNotExist()
    }

    @Test
    fun whoLeftTheGroupKeepsTheRoleUntilItIsTaken() {
        showList(some.copy(leaving = listOf(kim.copy(reasonId = Sdk.SidecarTeamGroupSignatures, canTake = true))))
        text(R.string.team_groups_leaving_text).assertExists()
        text(R.string.team_groups_reason_signatures).assertExists()
        button(R.string.team_groups_take).performClick()
        assertEquals(listOf("take p1"), asked)
        // no button for somebody who may not do it, whatever the row's reason
        compose.runOnIdle { ui = ui.copy(leaving = listOf(kim.copy(reasonId = Sdk.SidecarTeamGroupSignatures))) }
        text(R.string.team_groups_reason_signatures).assertExists()
        button(R.string.team_groups_take).assertDoesNotExist()
    }

    // a group's page

    @Test
    fun aGroupStandsForOneRoleOrNone() {
        showGroup(some.copy(group = engineering.copy(outsideCount = 2)))
        text(counted(R.plurals.team_groups_outside, 2)).assertExists()
        text(R.string.team_groups_never_owner).assertExists()
        button(R.string.team_people_role_admin).assertIsSelected()
        button("Support").performClick()
        button(R.string.none).performClick()
        assertEquals(listOf("role support", "role "), asked)
        // the check stays until the change is made
        button(R.string.team_people_role_admin).assertIsSelected()
        // choosing it once more signs what isn't signed
        compose.runOnIdle { ui = ui.copy(group = engineering.copy(unsigned = true)) }
        text(R.string.team_groups_unsigned).assertExists()
        button(R.string.team_people_role_admin).performClick()
        assertEquals("role admin", asked.last())
        compose.runOnIdle { ui = ui.copy(changeReasonId = Sdk.SidecarTeamNotRole) }
        text(R.string.team_reason_role).assertExists()
        button("Support").assertIsNotEnabled()
    }

    // the question

    private val follow = TeamGroupRolesChangeUi(7, Sdk.SidecarTeamGroupFollow, Sdk.SidecarTeamStepConfirm, "Engineering", admin, canSend = true)
    private val give = TeamGroupRolesChangeUi(7, Sdk.SidecarTeamGroupGive, Sdk.SidecarTeamStepConfirm, people = listOf(kim, lee), canSend = true)
    private var change by mutableStateOf(follow)

    private fun ask(first: TeamGroupRolesChangeUi) {
        change = first
        compose.setContent { URNetworkTheme { TeamGroupRolesChangeSheet(change, actions) } }
    }

    private fun show(next: TeamGroupRolesChangeUi) {
        compose.runOnIdle { change = next }
        compose.waitForIdle()
    }

    @Test
    fun aRoleFollowsAGroupOnlyByTheButton() {
        ask(follow)
        text(words(R.string.team_groups_follow_title, words(R.string.team_people_role_admin), "Engineering")).assertExists()
        text(R.string.team_groups_follow_effect).assertExists()
        text(R.string.team_groups_follow_manages).assertDoesNotExist()
        text(counted(R.plurals.team_groups_signatures, 2)).assertDoesNotExist()
        show(follow.copy(manages = true, lackCount = 4, besideCount = 1, neededCount = 2))
        text(R.string.team_groups_follow_manages).assertExists()
        text(counted(R.plurals.team_groups_follow_lack, 4)).assertExists()
        text(counted(R.plurals.team_groups_follow_beside, 1)).assertExists()
        text(counted(R.plurals.team_groups_signatures, 2)).assertExists()
        button(R.string.cancel).performClick()
        assertEquals(listOf("close 7"), asked)
        button(R.string.save).assertIsEnabled().performClick()
        assertEquals(listOf("close 7", "yes 7"), asked)
    }

    /** Whoever loses the role as soon as it follows is named before the yes, and until when one keeps it for its keys. */
    @Test
    fun whoLosesARoleThatFollowsIsNamed() {
        ask(follow)
        text(R.string.team_groups_follow_by_sign_in).assertDoesNotExist()
        val losing = listOf(
            TeamGroupRolePerson("p8", "ana@example.test", "", null, keysUntilMillis = 1_766_000_000_000),
            TeamGroupRolePerson("p9", "bo@example.test", "", null, reasonId = Sdk.SidecarTeamGroupOtherRole),
        )
        show(follow.copy(losing = losing, bySignIn = true))
        text(counted(R.plurals.team_groups_follow_losing, 2)).assertExists()
        text(R.string.team_groups_follow_by_sign_in).assertExists()
        val until = words(R.string.team_groups_keys_until, "\u0000").substringBefore("\u0000")
        compose.onNode(hasText("ana@example.test") and hasText(until, substring = true)).assertExists()
        compose.onNode(hasText("bo@example.test") and hasText(words(R.string.team_groups_reason_other_role), substring = true)).assertExists()
        compose.onNode(hasText("bo@example.test") and hasText(until, substring = true)).assertDoesNotExist()
    }

    /** What may lose its keys with a role takes a yes of its own, and other addresses are said. */
    @Test
    fun aRoleTakenSaysWhatGoesWithIt() {
        ask(give.copy(actId = Sdk.SidecarTeamGroupTake, people = listOf(kim), asksLoseKeys = true, canSend = false))
        text(R.string.team_addresses_title).assertDoesNotExist()
        button(R.string.team_groups_take).assertIsNotEnabled()
        text(R.string.team_role_change_anyway).performClick()
        assertEquals(listOf("loses 7 true"), asked)
        show(
            change.copy(
                losesKeys = true, canSend = true,
                addresses = TeamAddressMoves(Sdk.SidecarTeamAddressesStay, updates = listOf(TeamSubject(deviceId = "d1", deviceName = "nas"))),
            ),
        )
        text(R.string.team_addresses_title).assertExists()
        text(R.string.team_role_moves_update).assertExists()
        text("nas").assertExists()
        button(R.string.team_groups_take).assertIsEnabled()
    }

    @Test
    fun unfollowingSaysWhichRoleAndWhichGroup() {
        ask(follow.copy(actId = Sdk.SidecarTeamGroupUnfollow))
        text(words(R.string.team_groups_unfollow_title, words(R.string.team_people_role_admin), "Engineering")).assertExists()
        text(R.string.team_groups_unfollow_effect).assertExists()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun givingNamesEverybodyWithTheirRole() {
        ask(give)
        text(R.string.team_groups_give_title).assertExists()
        compose.onNode(hasText("kim@example.test", substring = true) and hasText(words(R.string.team_people_role_admin), substring = true)).assertExists()
        compose.onNode(hasText("lee@example.test", substring = true) and hasText("Support", substring = true)).assertExists()
        button(counted(R.plurals.team_groups_give, 2)).performClick()
        assertEquals(listOf("yes 7"), asked)
    }

    /** Everybody who gets a role is read before it can be given to them. */
    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp")
    fun aLongListIsReadToItsEndFirst() {
        ask(give.copy(people = List(30) { kim.copy(key = "p$it", email = "person$it@example.test") }))
        val yes = button(counted(R.plurals.team_groups_give, 30))
        yes.assertIsNotEnabled().performClick()
        compose.onNodeWithText(words(R.string.approval_more_below)).performClick()
        yes.assertIsEnabled().performClick()
        assertEquals(listOf("yes 7"), asked)
    }

    @Test
    fun takingARoleSaysFromWhomAndCannotBeSentWhereItCannotBeDone() {
        ask(give.copy(actId = Sdk.SidecarTeamGroupTake, people = listOf(kim)))
        text(R.string.team_groups_take_title).assertExists()
        text(R.string.team_groups_take_effect).assertExists()
        text("kim@example.test").assertExists()
        show(change.copy(canSend = false))
        button(R.string.team_groups_take).assertIsNotEnabled()
        show(change.copy(stateId = Sdk.SidecarTeamStepSending))
        button(R.string.cancel).assertIsNotEnabled()
        // a refusal that can't be tried again leaves nothing to agree to
        show(change.copy(stateId = Sdk.SidecarTeamStepFailed, error = TeamRefusal(Sdk.SidecarTeamErrorRole, "")))
        button(R.string.team_groups_take).assertDoesNotExist()
        button(R.string.done).assertExists()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun whatWaitsForOthersSaysSoAndWhatIsDoneCloses() {
        ask(give.copy(stateId = Sdk.SidecarTeamStepDone, waits = true))
        text(R.string.team_groups_waits).assertExists()
        assertEquals(emptyList<String>(), asked)
        show(change.copy(waits = false))
        text(R.string.team_groups_waits).assertDoesNotExist()
        assertEquals(listOf("close 7"), asked)
    }

    @Test
    fun aWarningIsSaidAndTakesItsOwnYes() {
        ask(follow.copy(warnings = listOf(TeamWarning("you_lose")), needsUnderstood = true, canSend = false))
        text(R.string.team_rules_warn_you).assertExists()
        button(R.string.save).assertIsNotEnabled()
        text(R.string.bot_run_understand).performClick()
        assertEquals(listOf("understood 7 true"), asked)
        show(change.copy(understood = true, canSend = true))
        button(R.string.save).assertIsEnabled()
        // nobody agrees to a warning that this app has no words for
        show(change.copy(warnings = listOf(TeamWarning("made_up"))))
        button(R.string.save).assertIsNotEnabled()
    }

    @Test
    fun whatStoppedAChangeOrMayNotHaveArrivedIsSaid() {
        ask(follow.copy(stateId = Sdk.SidecarTeamStepFailed, error = TeamRefusal(Sdk.SidecarTeamGroupErrorPolicy, "")))
        text(R.string.team_groups_error_policy).assertExists()
        show(follow.copy(stateId = Sdk.SidecarTeamStepDone, pending = true))
        text(R.string.team_sign_pending).assertExists()
        text(R.string.team_groups_waits).assertDoesNotExist()
        assertEquals("what isn't known to have arrived stays until it is read", emptyList<String>(), asked)
    }

    @Test
    fun anActWithoutWordsIsNeverAsked() {
        ask(follow.copy(actId = "made_up"))
        button(R.string.save).assertDoesNotExist()
        assertEquals(emptyList<String>(), asked)
    }

    // the two ways in

    @Test
    fun theProvidersPageSaysHowManyWait() {
        var provider by mutableStateOf(
            TeamSignInUi(
                content, emptyList(), required = null, accessDays = null, late = TeamLate(emptyList(), more = false, reasonId = ""),
                syncOn = null, syncUrl = "", changeReasonId = "", form = null, sync = null, change = null,
            ),
        )
        compose.setContent {
            URNetworkTheme {
                TeamSignInFrame(
                    provider,
                    SidecarHostState.Online,
                    object : TeamSignInActions {
                        override fun openGroups() {
                            asked += "groups"
                        }
                    },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("0").assertDoesNotExist()
        compose.runOnIdle { provider = provider.copy(groupsWaitingCount = 2) }
        compose.onNode(hasText(words(R.string.team_groups_row)) and hasText("2")).performClick()
        assertEquals(listOf("groups"), asked)
    }

    @Test
    fun onlyARoleThatAGroupCanStandForLeadsThere() {
        val row = TeamRoleRow("r", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleMember)
        var canFollow by mutableStateOf(true)
        compose.setContent {
            URNetworkTheme {
                TeamRoleFrame(
                    TeamRolesUi(
                        content, hasPolicy = true, addresses = null, query = "", showSearch = false, roles = KitWindow(emptyList(), KitNewest.First), held = emptyList(),
                        role = TeamRoleUi(row.key, row, manages = emptyList(), canFollow = canFollow, owners = emptyList(), rules = emptyList()),
                        holderQuery = "", showHolderSearch = false, holders = KitWindow(emptyList(), KitNewest.First),
                    ),
                    SidecarHostState.Online,
                    object : TeamRolesActions {
                        override fun openGroups() {
                            asked += "groups"
                        }
                    },
                    onBack = {},
                )
            }
        }
        button(R.string.team_groups_follow).performClick()
        assertEquals(listOf("groups"), asked)
        // which role a group can give is the sdk's word, whatever kind of row it is
        compose.runOnIdle { canFollow = false }
        compose.onAllNodesWithText(words(R.string.team_groups_follow)).assertCountEquals(0)
    }
}
