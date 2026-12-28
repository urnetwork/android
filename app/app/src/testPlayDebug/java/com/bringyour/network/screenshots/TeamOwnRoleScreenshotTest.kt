package com.bringyour.network.screenshots

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.ADDRESS_UNCONFIRMED
import com.bringyour.network.ui.account.team.AccountTeam
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.KIND_OWN
import com.bringyour.network.ui.account.team.MARK_ADDED
import com.bringyour.network.ui.account.team.RANGE_OWN
import com.bringyour.network.ui.account.team.RIGHT_BILLING
import com.bringyour.network.ui.account.team.RIGHT_DEVICES
import com.bringyour.network.ui.account.team.RIGHT_KEYS
import com.bringyour.network.ui.account.team.RIGHT_PEOPLE
import com.bringyour.network.ui.account.team.RIGHT_POLICY
import com.bringyour.network.ui.account.team.RIGHT_READ
import com.bringyour.network.ui.account.team.ROLE_HAS_RIGHTS
import com.bringyour.network.ui.account.team.TeamDraftUi
import com.bringyour.network.ui.account.team.TeamOwnRoleActions
import com.bringyour.network.ui.account.team.TeamOwnRoleFrame
import com.bringyour.network.ui.account.team.TeamOwnRoleUi
import com.bringyour.network.ui.account.team.TeamRangeSizes
import com.bringyour.network.ui.account.team.TeamRightHolder
import com.bringyour.network.ui.account.team.TeamRightUi
import com.bringyour.network.ui.account.team.TeamRightsChangeContent
import com.bringyour.network.ui.account.team.TeamRightsChangeFoot
import com.bringyour.network.ui.account.team.TeamRightsChangeUi
import com.bringyour.network.ui.account.team.TeamRightsFrame
import com.bringyour.network.ui.account.team.TeamRightsMove
import com.bringyour.network.ui.account.team.TeamRoleFrame
import com.bringyour.network.ui.account.team.TeamRoleHolder
import com.bringyour.network.ui.account.team.TeamRoleRow
import com.bringyour.network.ui.account.team.TeamRoleUi
import com.bringyour.network.ui.account.team.TeamRolesActions
import com.bringyour.network.ui.account.team.TeamRolesFrame
import com.bringyour.network.ui.account.team.TeamRolesUi
import com.bringyour.network.ui.account.team.TeamRuleRow
import com.bringyour.network.ui.account.team.TeamSubject
import com.bringyour.network.ui.account.team.TeamTurnOnContent
import com.bringyour.network.ui.account.team.TeamTurnOnFoot
import com.bringyour.network.ui.account.team.TeamTurnOnUi
import com.bringyour.network.ui.account.team.teamHoldersFound
import com.bringyour.network.ui.account.team.teamRolesShown
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The roles that a Team makes itself (TM5, TM6): in the list and on their page,
 * the role being written, and the rights that it gives with the people who have
 * them. Each is drawn from made-up state, with made-up people and addresses.
 */
class TeamOwnRoleScreenshotTest : ScreenshotTest() {

    // ------------------------------------------------------------- the roles

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRoles() = drawRoles("team-own-roles-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedRoles() = drawRoles("team-own-roles-expanded")

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRolesGerman() = drawRoles("team-own-roles-german-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRole() = drawRole("team-own-role-compact", page)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactRoleLargeTextRtl() = drawRole("team-own-role-large-rtl", page)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRoleStillHasRights() = drawRole("team-own-role-has-rights-compact", page.copy(errorId = ROLE_HAS_RIGHTS))

    // the built-in roles have a heading only where the Team has roles of its own, and a later kind stays out
    @Test
    fun theHeadingsFollowTheTeamsOwnRoles() {
        assertEquals(listOf(""), teamRolesShown(listOf(member)).map { it.group })
        assertEquals(2, teamRolesShown(listOf(design, member)).map { it.group }.distinct().size)
        assertEquals(listOf(member), teamRolesShown(listOf(TeamRoleRow("later:1", "later"), member)))
    }

    // whoever may only read gets no plus and no menu
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aReaderChangesNoRole() {
        val ui = mutableStateOf(roles.copy(editReasonId = Sdk.SidecarTeamNotRole))
        compose.setContent { Window { TeamRoleFrame(ui.value.copy(role = page), host, rolesActions, onBack = {}) } }
        compose.onNodeWithText("Can manage").assertExists()
        compose.onNodeWithText("Change who is in it").assertDoesNotExist()
        ui.value = roles
        compose.onNodeWithText("Change who is in it").assertExists()
    }

    // --------------------------------------------------------- one being written

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNewRole() = drawOwn("team-own-role-new-compact", TeamOwnRoleUi(read = content, key = "new", forPeople = true, isNew = true, rangeSizes = sizes))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEditRole() = drawOwn("team-own-role-edit-compact", own)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactEditRoleGerman() = drawOwn("team-own-role-edit-german-compact", own.copy(nameErrorId = "taken"))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRange() = capture("team-own-role-range-compact") {
        SheetOver(
            page = { TeamOwnRoleFrame(own, host, ownActions, onBack = {}) },
            sheet = { KitSheetContent(title = "Address range") { TeamRangeSizes(own) {} } },
        )
    }

    // the last one that is on stays on, and says why
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRoleIsForSomebody() {
        val ui = mutableStateOf(own.copy(forPeople = true, forDevices = false))
        compose.setContent { Window { TeamOwnRoleFrame(ui.value, host, ownActions, onBack = {}) } }
        compose.onNodeWithText("A role is for people, for devices or for both.").assertExists()
        ui.value = own.copy(forPeople = true, forDevices = true)
        compose.waitForIdle()
        compose.onNodeWithText("A role is for people, for devices or for both.").assertDoesNotExist()
    }

    // ------------------------------------------------------------ the rights

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRights() = drawRights("team-rights-compact", own)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedRights() = drawRights("team-rights-expanded", own)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRightsGerman() = drawRights("team-rights-german-compact", own)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactRightsLargeTextRtl() = drawRights("team-rights-large-rtl", own)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRightsForAReader() = drawRights(
        "team-rights-reader-compact",
        own.copy(rights = own.rights.map { it.copy(chosen = it.on, reasonId = "no_admin") }, holders = own.holders.map { it.copy(chosen = it.on, reasonId = "no_admin") }),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRightsChange() = drawChange("team-rights-change-compact", change)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRightsChangeGerman() = drawChange("team-rights-change-german-compact", change)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRightsChangeUnconfirmed() = drawChange("team-rights-change-unconfirmed-compact", unconfirmed)

    // by an address that may be another person's nobody gets a right, and anybody can lose one
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anUnconfirmedAddressGetsNothing() {
        val ui = mutableStateOf(unconfirmed)
        compose.setContent { Window { Column { KitSheetContent(title = "", foot = { TeamRightsChangeFoot(ui.value, read = true, ownActions) }) { TeamRightsChangeContent(ui.value) } } } }
        button("Change").assertIsNotEnabled()
        ui.value = change.copy(people = listOf(TeamRightsMove(SAM, "sam@example.test", addressId = ADDRESS_UNCONFIRMED, loses = listOf(RIGHT_READ))))
        button("Change").assertIsEnabled()
        val reason = Sdk.SidecarTeamErrorAddressUnconfirmed
        assertFalse(TeamRightHolder(SAM, addressId = ADDRESS_UNCONFIRMED, reasonId = reason).offered)
        assertTrue(TeamRightHolder(SAM, on = true, addressId = ADDRESS_UNCONFIRMED, reasonId = reason).offered)
        // switched off on the page, they can still be put back to what was signed
        assertTrue(TeamRightHolder(SAM, on = true, chosen = false, addressId = ADDRESS_UNCONFIRMED, reasonId = reason).offered)
        // what keeps the whole role as it is keeps each switch
        assertFalse(TeamRightHolder(SAM, on = true, reasonId = "not_yours").offered)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun thatAnOwnerHasToSignIsSaidBeforeRightsChange() {
        val ui = mutableStateOf(change)
        compose.setContent { Window { TeamRightsChangeContent(ui.value) } }
        compose.onNodeWithText("An Owner has to sign it too.").assertDoesNotExist()
        ui.value = change.copy(needsOwner = true)
        compose.waitForIdle()
        compose.onNodeWithText("An Owner has to sign it too.").assertExists()
    }

    // it changes what the next one who gets the role may do
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRoleThatNobodyHasSaysWhatChanges() {
        val nobody = change.copy(before = emptyList(), after = listOf(RIGHT_READ), people = emptyList())
        val ui = mutableStateOf(nobody)
        compose.setContent { Window { Column { KitSheetContent(title = "", foot = { TeamRightsChangeFoot(ui.value, read = true, ownActions) }) { TeamRightsChangeContent(ui.value) } } } }
        compose.onNodeWithText("Can manage").assertExists()
        compose.onNodeWithText("Now None, then", substring = true).assertExists()
        button("Change").assertIsEnabled()
        // one of a later version, which has no words here
        ui.value = nobody.copy(after = listOf(RIGHT_READ, "later"))
        button("Change").assertIsNotEnabled()
        ui.value = nobody.copy(after = emptyList())
        button("Change").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRightsWait() = drawChange(
        "team-rights-waits-compact",
        change.copy(stateId = Sdk.SidecarTeamStepDone, signatureId = Sdk.SidecarTeamSignatureProposed, endsMillis = ENDS_MILLIS),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTurnOn() = capture("team-own-roles-turn-on-compact") {
        SheetOver(
            page = { TeamRolesFrame(roles, host, rolesActions, onBack = {}) },
            sheet = {
                KitSheetContent(title = "Turn on the team’s own roles?", foot = { TeamTurnOnFoot(turnOn, read = true, ownActions) }) { TeamTurnOnContent(turnOn) }
            },
        )
    }

    // a right that can't be given is shown with its reason, and nothing is asked before something differs
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRightThatCantBeGivenIsShown() {
        var asked = 0
        val same = own.copy(rights = own.rights.map { it.copy(chosen = it.on) }, holders = own.holders.map { it.copy(chosen = it.on) }, rightsDiffer = false)
        val ui = mutableStateOf(same)
        val actions = object : TeamOwnRoleActions {
            override fun openRights() {
                asked += 1
            }
        }
        compose.setContent { Window { TeamRightsFrame(ui.value, host, actions, onBack = {}) } }
        compose.onNodeWithText("See and change the plan, seats and payment").performScrollTo().assertExists()
        button("Review the rights").assertIsNotEnabled()
        ui.value = own
        button("Review the rights").assertIsEnabled().performClick()
        assertEquals(1, asked)
    }

    // what was chosen isn't lost by a step back that nobody confirmed
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun leavingAsksAboutWhatWasChosen() {
        var dropped = 0
        val actions = object : TeamOwnRoleActions {
            override fun dropRights() {
                dropped += 1
            }
        }
        lateinit var back: OnBackPressedDispatcher
        compose.setContent {
            back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            Window { TeamRightsFrame(own, host, actions, onBack = {}) }
        }
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Nobody’s rights change.").assertExists()
        assertEquals(0, dropped)
        button("Discard").performClick()
        assertEquals(1, dropped)
    }

    // the field has the saved name again once the draft is gone, and what is typed stands until then
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aDiscardedNameIsGoneFromTheField() {
        val saved = own.copy(name = "Design", draft = TeamDraftUi())
        val ui = mutableStateOf(saved)
        val actions = object : TeamOwnRoleActions {
            override fun name(text: String) {
                ui.value = saved.copy(name = text, draft = TeamDraftUi(editCount = 1))
            }
        }
        compose.setContent { Window { TeamOwnRoleFrame(ui.value, host, actions, onBack = {}) } }
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("Drawing")
        compose.waitForIdle()
        button("Discard").performClick()
        compose.onAllNodes(hasText("Discard") and hasClickAction()).onLast().performClick()
        compose.waitForIdle()
        field.assertTextContains("Drawing")
        ui.value = saved
        compose.waitForIdle()
        field.assertTextContains("Design")
    }

    // nobody signs before the end was on screen, nor for a right that this app has no name for
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSignatureWaitsForWhatIsSigned() {
        val read = mutableStateOf(false)
        val ui = mutableStateOf(change)
        val signed = mutableListOf<Long>()
        val actions = object : TeamOwnRoleActions {
            override fun confirmRights(id: Long) {
                signed += id
            }
        }
        compose.setContent { Window { Column { KitSheetContent(title = "", foot = { TeamRightsChangeFoot(ui.value, read.value, actions) }) { TeamRightsChangeContent(ui.value) } } } }
        button("Change").assertIsNotEnabled()
        read.value = true
        button("Change").assertIsEnabled().performClick()
        assertEquals(listOf(change.id), signed)
        ui.value = change.copy(people = listOf(TeamRightsMove(SAM, "sam@example.test", gains = listOf(RIGHT_READ, "later"))))
        assertFalse(ui.value.sayable)
        button("Change").assertIsNotEnabled()
        button("Cancel").assertIsEnabled()
    }

    @Test
    fun aHolderIsFoundByAddressOrId() {
        assertEquals(own.holders, teamHoldersFound(own.holders, " "))
        assertEquals(listOf(SAM), teamHoldersFound(own.holders, "SAM@").map { it.memberId })
        // somebody without an address, by the id that stands for one
        assertEquals(listOf(KIM), teamHoldersFound(own.holders, KIM.dropLast(1)).map { it.memberId })
        assertTrue(teamHoldersFound(own.holders, "nobody").isEmpty())
    }

    // -------------------------------------------------------------- fixtures

    private val host = SidecarHostState.Online
    private val rolesActions = object : TeamRolesActions {}
    private val ownActions = object : TeamOwnRoleActions {}

    private fun button(words: String) = compose.onNode(hasText(words) and hasClickAction())

    private fun drawRoles(name: String) = capture(name) { TeamRolesFrame(roles, host, rolesActions, onBack = {}) }

    private fun drawRole(name: String, role: TeamRoleUi) = capture(name) {
        TeamRoleFrame(roles.copy(role = role, holders = KitWindow(people, KitNewest.First)), host, rolesActions, onBack = {})
    }

    private fun drawOwn(name: String, ui: TeamOwnRoleUi) = capture(name) { TeamOwnRoleFrame(ui, host, ownActions, onBack = {}) }

    private fun drawRights(name: String, ui: TeamOwnRoleUi) = capture(name) { TeamRightsFrame(ui, host, ownActions, onBack = {}) }

    private fun drawChange(name: String, change: TeamRightsChangeUi) = capture(name) {
        SheetOver(
            page = { TeamRightsFrame(own, host, ownActions, onBack = {}) },
            sheet = {
                KitSheetContent(title = "Change who can manage what?", foot = { TeamRightsChangeFoot(change, read = true, ownActions) }) {
                    TeamRightsChangeContent(change)
                }
            },
        )
    }

    @Composable
    private fun Window(page: @Composable () -> Unit) =
        AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { page() }

    private fun capture(name: String, page: @Composable () -> Unit) {
        viewModels.account.setLoginMode(LoginMode.Authenticated)
        compose.setContent {
            Window {
                AccountListDetail(
                    viewModels,
                    chosenRoute = Route.Team,
                    sidecarRows = shellAccountRows,
                    teamIdentity = { AccountTeamIdentity(AccountTeam("Example Team", Sdk.SidecarTeamRoleOwner), it) },
                    detail = page,
                )
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        const val ALEX = "00000000-0000-4000-8000-000000000010"
        const val SAM = "00000000-0000-4000-8000-000000000020"
        const val KIM = "00000000-0000-4000-8000-000000000030"
        const val ROBIN = "00000000-0000-4000-8000-000000000040"
        const val LEE = "00000000-0000-4000-8000-000000000050"

        // 2100-01-01, so that a picture has the same words on any day
        const val ENDS_MILLIS = 4_102_401_600_000

        val content = PageRead(KitShown(KitBody.Content))
        val sizes = listOf(14L, 30L, 62L, 254L, 1_022L, 4_094L)
        val design = TeamRoleRow("own:1", KIND_OWN, name = "Design", personCount = 3, ruleCount = 2, rangeId = RANGE_OWN, range = "198.18.16.0/24", rangeSize = 254, rangeTaken = 5)
        val builds = TeamRoleRow("own:2", KIND_OWN, name = "Build machines", deviceCount = 4, ruleCount = 1, rangeId = Sdk.SidecarTeamRangeNone, markId = MARK_ADDED)
        val member = TeamRoleRow("built_in:member", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleMember, personCount = 9, ruleCount = 1, rangeId = Sdk.SidecarTeamRangeNone)
        val rows = teamRolesShown(
            listOf(
                design,
                builds,
                TeamRoleRow("built_in:owner", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleOwner, personCount = 1, ruleCount = 2, rangeId = Sdk.SidecarTeamRangeNone),
                member,
                TeamRoleRow("tag:db", Sdk.SidecarTeamAccessTag, name = "db", deviceCount = 5, rangeId = Sdk.SidecarTeamRangeNone),
            ),
        )
        val roles = TeamRolesUi(
            read = content,
            hasPolicy = true,
            addresses = null,
            query = "",
            showSearch = false,
            roles = KitWindow(rows, KitNewest.First),
            held = rows,
            role = null,
            holderQuery = "",
            showHolderSearch = false,
            holders = KitWindow(emptyList(), KitNewest.First),
            editReasonId = "",
            draft = TeamDraftUi(editCount = 1),
        )
        val page = TeamRoleUi(
            design.key, design, manages = emptyList(), owners = emptyList(),
            rules = listOf(TeamRuleRow("r2", number = 2, name = "databases", from = listOf("group:design"), to = listOf("tag:db"), allow = listOf("dial"), ports = listOf("tcp:5432"))),
            rights = listOf(RIGHT_READ, RIGHT_DEVICES),
        )
        val people = listOf(
            TeamRoleHolder(SAM, isPerson = true, memberId = SAM, email = "sam@example.test", deviceCount = 1),
            TeamRoleHolder(KIM, isPerson = true, memberId = KIM, email = "kim@example.test", deviceCount = 2),
        )
        val own = TeamOwnRoleUi(
            read = content, key = design.key, name = "Design", forPeople = true, forDevices = true, rangeSize = 254, rangeSizes = sizes,
            rights = listOf(
                TeamRightUi(RIGHT_READ, on = true, reasonId = "needs_read"),
                TeamRightUi(RIGHT_POLICY),
                TeamRightUi(RIGHT_DEVICES, on = true),
                TeamRightUi(RIGHT_PEOPLE, on = false, chosen = true),
                TeamRightUi(RIGHT_KEYS),
                TeamRightUi(RIGHT_BILLING, reasonId = "not_yours"),
            ),
            holders = listOf(
                TeamRightHolder(ALEX, "alex@example.test", me = true, on = true),
                TeamRightHolder(SAM, "sam@example.test", chosen = true, accessOnly = true),
                TeamRightHolder(KIM, accessOnly = true, reasonId = "no_device"),
                TeamRightHolder(ROBIN, "robin@example.test", on = true, inRole = false),
                TeamRightHolder(LEE, "lee@example.test", accessOnly = true, addressId = ADDRESS_UNCONFIRMED),
            ),
        )
        val change = TeamRightsChangeUi(
            id = 8, stateId = Sdk.SidecarTeamStepConfirm,
            before = listOf(RIGHT_READ, RIGHT_DEVICES), after = listOf(RIGHT_READ, RIGHT_DEVICES, RIGHT_PEOPLE),
            people = listOf(
                TeamRightsMove(ALEX, "alex@example.test", me = true, roleId = Sdk.SidecarTeamRoleAdmin, devices = listOf("Alex’s phone"), gains = listOf(RIGHT_PEOPLE)),
                TeamRightsMove(
                    SAM, "sam@example.test", roleId = Sdk.SidecarTeamRoleMember, devices = listOf("Sam’s laptop", "db-1"),
                    gains = listOf(RIGHT_READ, RIGHT_DEVICES, RIGHT_PEOPLE),
                ),
                TeamRightsMove(KIM, loses = listOf(RIGHT_READ, RIGHT_DEVICES)),
            ),
            signaturesNeeded = 2, replacesWaiting = true,
        )
        val unconfirmed = change.copy(people = change.people.map { if (it.memberId == SAM) it.copy(addressId = ADDRESS_UNCONFIRMED) else it })
        val turnOn = TeamTurnOnUi(
            id = 9, stateId = Sdk.SidecarTeamStepConfirm,
            devices = listOf(TeamSubject(memberId = SAM, email = "sam@example.test", deviceId = SAM, deviceName = "Sam’s laptop"), TeamSubject(memberId = KIM, email = "kim@example.test", deviceId = KIM, deviceName = "db-1")),
            deviceCount = 5,
        )
    }
}
