package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.ADDRESS_UNCONFIRMED
import com.bringyour.network.ui.account.team.AccountTeam
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.CHANGE_ROLE_RIGHTS
import com.bringyour.network.ui.account.team.NOT_ADMITTED
import com.bringyour.network.ui.account.team.RIGHT_DEVICES
import com.bringyour.network.ui.account.team.RIGHT_READ
import com.bringyour.network.ui.account.team.TeamAccessChoice
import com.bringyour.network.ui.account.team.TeamAddressesUi
import com.bringyour.network.ui.account.team.TeamAskActions
import com.bringyour.network.ui.account.team.TeamAskFrame
import com.bringyour.network.ui.account.team.TeamAskUi
import com.bringyour.network.ui.account.team.TeamCheckAnswer
import com.bringyour.network.ui.account.team.TeamCheckFrame
import com.bringyour.network.ui.account.team.TeamCheckUi
import com.bringyour.network.ui.account.team.TeamChoiceContent
import com.bringyour.network.ui.account.team.TeamLeftOut
import com.bringyour.network.ui.account.team.TeamPeopleActions
import com.bringyour.network.ui.account.team.TeamPeopleFrame
import com.bringyour.network.ui.account.team.TeamPeopleUi
import com.bringyour.network.ui.account.team.TeamPerson
import com.bringyour.network.ui.account.team.TeamPersonFrame
import com.bringyour.network.ui.account.team.TeamPersonUi
import com.bringyour.network.ui.account.team.TeamRemovalContent
import com.bringyour.network.ui.account.team.TeamRemovalUi
import com.bringyour.network.ui.account.team.TeamRightsMove
import com.bringyour.network.ui.account.team.TeamRoleChangeActions
import com.bringyour.network.ui.account.team.TeamRoleChangeContent
import com.bringyour.network.ui.account.team.TeamRoleChangeFoot
import com.bringyour.network.ui.account.team.TeamRoleChangeUi
import com.bringyour.network.ui.account.team.TeamRoleFrame
import com.bringyour.network.ui.account.team.TeamRoleHolder
import com.bringyour.network.ui.account.team.TeamRoleMove
import com.bringyour.network.ui.account.team.TeamRoleRow
import com.bringyour.network.ui.account.team.TeamRoleUi
import com.bringyour.network.ui.account.team.TeamRolesActions
import com.bringyour.network.ui.account.team.TeamRolesFrame
import com.bringyour.network.ui.account.team.TeamRolesUi
import com.bringyour.network.ui.account.team.TeamRuleFrame
import com.bringyour.network.ui.account.team.TeamRuleRow
import com.bringyour.network.ui.account.team.TeamRulesActions
import com.bringyour.network.ui.account.team.TeamRulesChangeContent
import com.bringyour.network.ui.account.team.TeamRulesChangeFoot
import com.bringyour.network.ui.account.team.TeamRulesChangeUi
import com.bringyour.network.ui.account.team.TeamRulesFrame
import com.bringyour.network.ui.account.team.TeamRulesUi
import com.bringyour.network.ui.account.team.TeamSignUi
import com.bringyour.network.ui.account.team.TeamSubject
import com.bringyour.network.ui.account.team.TeamWaitingChange
import com.bringyour.network.ui.account.team.TeamWaitingChangeFrame
import com.bringyour.network.ui.account.team.teamPort
import com.bringyour.network.ui.account.team.teamRoleChangeTitle
import com.bringyour.network.ui.account.team.teamRulesChangeAsked
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Who may do what in a Team: the roles (TM5) and one of them (TM6), the access
 * rules with the check and the admins' changes that wait (TM7), and a
 * newcomer's device that asks to be let in (TM2). Each is drawn from the state
 * a controller gives, with made-up people and addresses.
 */
class TeamAccessScreenshotTest : ScreenshotTest() {

    // ---------------------------------------------------------------- roles

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRoles() = drawRoles("team-roles-compact", roles())

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedRoles() = drawRoles("team-roles-expanded", roles())

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRolesGerman() = drawRoles("team-roles-german-compact", roles())

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactRolesLargeTextRtl() = drawRoles("team-roles-large-rtl", roles())

    // nobody wrote a policy, and the device was last online three hours ago
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRolesOffline() = drawRoles(
        "team-roles-offline-compact",
        roles().copy(
            read = PageRead(KitShown(KitBody.Content, KitStale.Offline, retry = true), updatedAtMillis = System.currentTimeMillis() - 3 * 60 * 60 * 1000),
            hasPolicy = false,
            roles = window(builtIn),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRolesLoading() = drawRoles("team-roles-loading-compact", null)

    // no policy is never drawn as an empty one
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRolesNotHeld() = drawRoles("team-roles-not-held-compact", unread(KitBody.Failed, Sdk.SidecarTeamAccessNotHeld))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRolesNewerPolicy() = drawRoles("team-roles-upgrade-compact", unread(KitBody.Unavailable, Sdk.SidecarTeamAccessUpgrade))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eachReasonForNoPolicyIsSaid() {
        val ui = mutableStateOf(unread(KitBody.Failed, ""))
        compose.setContent { Window { TeamRolesFrame(ui.value, host, rolesActions, onBack = {}) } }
        for ((id, words) in listOf(
            "" to "The team couldn’t be read.",
            Sdk.SidecarTeamAccessNotHeld to "This device hasn’t checked the team’s policy yet.",
            Sdk.SidecarTeamAccessForked to "The team’s log contradicts itself, so nothing from it is shown.",
        )) {
            ui.value = unread(KitBody.Failed, id)
            compose.waitForIdle()
            compose.onNodeWithText(words).assertExists()
        }
        ui.value = unread(KitBody.NotAllowed, Sdk.SidecarTeamNotRole)
        compose.waitForIdle()
        compose.onNodeWithText("Your role doesn’t include this.").assertExists()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRolesNoMatch() = drawRoles(
        "team-roles-no-match-compact",
        roles().copy(showSearch = true, query = "design-berlin", roles = window(emptyList())),
    )

    // the Team's own roles come later: until this app draws them, one is never shown as something else
    @Test
    fun aKindThatThisAppDoesNotKnowIsNotKnown() {
        assertTrue(policy.all { it.known } && builtIn.all { it.known })
        assertFalse(TeamRoleRow("own:1", "made_up_kind", name = "Support").known)
    }

    // ------------------------------------------------------------- one role

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAdmin() = drawRole(
        "team-role-admin-compact",
        TeamRoleUi(
            admin.key,
            admin,
            manages = listOf(
                Sdk.SidecarTeamManagesPeople, Sdk.SidecarTeamManagesDevices, Sdk.SidecarTeamManagesAccessRules, Sdk.SidecarTeamManagesAuthKeys,
                Sdk.SidecarTeamManagesSignIn, Sdk.SidecarTeamManagesDomains, Sdk.SidecarTeamManagesAuditLog, Sdk.SidecarTeamManagesAuditSending,
                "made_up_right",
            ),
            owners = emptyList(),
            rules = listOf(own, database),
        ),
        listOf(
            TeamRoleHolder(ALEX, isPerson = true, memberId = ALEX, email = "alex@example.test", me = true, deviceCount = 3),
            TeamRoleHolder(SAM, isPerson = true, memberId = SAM, email = "sam@example.test", deviceCount = 1),
        ),
    )

    // the page counts all the rules and shows the first, and names whoever the policy has and the Team hasn't
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactGroup() = drawRole("team-role-group-compact", design, designers)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactGroupGerman() = drawRole("team-role-group-german-compact", design, designers)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedTag() = drawRole("team-role-tag-expanded", servers, devices)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumTagLargeTextRtl() = drawRole("team-role-tag-medium-rtl", servers, devices)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEmptyRole() {
        val auditor = builtIn.first { it.roleId == Sdk.SidecarTeamRoleAuditor }
        drawRole("team-role-empty-compact", TeamRoleUi(auditor.key, auditor, listOf(Sdk.SidecarTeamManagesAuditLog), owners = emptyList(), rules = emptyList()), emptyList())
    }

    // the policy that came since has the group no more
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRoleGone() = drawRole("team-role-gone-compact", design.copy(row = null, rules = emptyList()), emptyList())

    // the page of a role shows the first of its rules, and leads to all of them
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRoleLeadsToAllItsRules() {
        val opened = mutableListOf<String>()
        val actions = object : TeamRolesActions {
            override fun openRules(key: String) {
                opened += key
            }
        }
        val ui = mutableStateOf(roles().copy(role = design))
        compose.setContent { Window { TeamRoleFrame(ui.value, host, actions, onBack = {}) } }
        compose.onNodeWithText("Show all").performScrollTo().performClick()
        assertEquals(listOf("group:design"), opened)
        // all of them are here already
        ui.value = roles().copy(role = design.copy(row = design.row?.copy(ruleCount = design.rules.size.toLong())))
        compose.waitForIdle()
        compose.onNodeWithText("Show all").assertDoesNotExist()
    }

    // --------------------------------------------------------- access rules

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRules() = drawRules("team-rules-compact", rules())

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedRules() = drawRules("team-rules-expanded", rules())

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRulesGerman() = drawRules("team-rules-german-compact", rules())

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactRulesLargeTextRtl() = drawRules("team-rules-large-rtl", rules())

    // nothing waits, one admin signs alone, and nobody wrote a policy that could be changed
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRulesOfEveryTeam() = drawRules(
        "team-rules-default-compact",
        rules().copy(
            read = PageRead(KitShown(KitBody.Content, KitStale.Offline, retry = true), updatedAtMillis = System.currentTimeMillis() - 3 * 60 * 60 * 1000),
            hasPolicy = false,
            ownSessionsReasonId = Sdk.SidecarTeamRulesNoPolicy,
            waiting = emptyList(),
            neededCount = 1,
            adminCount = 1,
            rules = KitWindow(listOf(own), KitNewest.First),
        ),
    )

    // the rules of one group, and a switch that is neither on nor off
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRulesOfAGroup() = drawRules(
        "team-rules-of-group-compact",
        rules().copy(ownSessions = Sdk.SidecarTeamOwnSessionsSome, computerUnlock = Sdk.SidecarTeamUnlockSome, waiting = emptyList(), of = designGroup, rules = KitWindow(listOf(database, ended), KitNewest.First)),
        of = designGroup.key,
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRulesNotHeld() = drawRules(
        "team-rules-not-held-compact",
        rules().copy(read = PageRead(KitShown(KitBody.Failed, retry = true), errorId = Sdk.SidecarTeamAccessNotHeld)),
    )

    // no rule is said in four ways, and the filter stays to be cleared
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eachReasonForNoRuleIsSaid() {
        val empty = rules().copy(waiting = emptyList(), rules = KitWindow(emptyList(), KitNewest.First))
        val shown = mutableStateOf(empty to "")
        compose.setContent { Window { TeamRulesFrame(shown.value.first, shown.value.second, host, rulesActions, onBack = {}) } }
        for ((state, words) in listOf(
            (empty to "") to "No rule lets anyone reach anything.",
            (empty.copy(query = "berlin", showSearch = true) to "") to "Nothing here matches.",
            (empty.copy(of = designGroup) to designGroup.key) to "No rule lets it reach anything.",
            // the policy that came since has the group no more
            (empty to designGroup.key) to "The policy doesn’t have this any more.",
        )) {
            shown.value = state
            compose.waitForIdle()
            compose.onNodeWithText(words).assertExists()
            compose.onNodeWithText("Show rules for").assertExists()
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactChooseWhoseRules() = capture("team-rules-choose-compact") {
        SheetOver(
            page = { TeamRulesFrame(rules(), "", host, rulesActions, onBack = {}) },
            sheet = {
                KitSheetContent("Show rules for") {
                    TeamChoiceContent("Search roles, groups and tags", choices.filterNot { it.isDevice }, more = true, chosen = "", onSearch = {}, onChoose = {}, every = "All roles, groups and tags")
                }
            },
        )
    }

    // ------------------------------------------------------------- one rule

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRule() = capture("team-rule-compact") { TeamRuleFrame(rules(), database.key, host, rulesActions, onBack = {}) }

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRequestRuleGerman() =
        capture("team-rule-request-german-compact") { TeamRuleFrame(rules(), request.key, host, rulesActions, onBack = {}) }

    // ----------------------------------------------------- a change that waits

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWaitingRoles() = capture("team-change-roles-compact") {
        TeamWaitingChangeFrame(rules(), rolesChange.key, host, rulesActions, onBack = {})
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumWaitingRemovalLargeTextRtl() = capture("team-change-device-medium-rtl") {
        TeamWaitingChangeFrame(rules(), deviceChange.key, host, rulesActions, onBack = {})
    }

    // no admin can stop an Owner's recovery, so the page never says that one can
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anOwnersRecoverySaysWhoCanStopIt() {
        val waiting = mutableStateOf(deviceChange.copy(recoveryOwner = true))
        compose.setContent { Window { TeamWaitingChangeFrame(rules().copy(waiting = listOf(waiting.value)), deviceChange.key, host, rulesActions, onBack = {}) } }
        compose.onNodeWithText("Only an Owner or another device of this person can stop it", substring = true).assertExists()
        waiting.value = deviceChange
        compose.onNodeWithText("Only an Owner or another device of this person can stop it", substring = true).assertDoesNotExist()
    }

    // a program behind the app that is too old is no "Coming soon"
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anOlderProgramAsksForANewerVersion() {
        val old = deviceChange.copy(reasonId = Sdk.SidecarViewUpdateRequired)
        compose.setContent { Window { TeamWaitingChangeFrame(rules().copy(waiting = listOf(old)), old.key, host, rulesActions, onBack = {}) } }
        compose.onNodeWithText("needs a newer version", substring = true).assertExists()
        compose.onNodeWithText("Coming soon").assertDoesNotExist()
    }

    // one that this app can't show is listed, and nobody could sign it here
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWaitingUnknown() = capture("team-change-other-compact") {
        TeamWaitingChangeFrame(rules(), otherChange.key, host, rulesActions, onBack = {})
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aChangeThatWaitsNoMoreSaysSo() {
        compose.setContent { Window { TeamWaitingChangeFrame(rules().copy(waiting = emptyList()), rolesChange.key, host, rulesActions, onBack = {}) } }
        compose.onNodeWithText("This change isn’t waiting anymore.").assertExists()
        compose.onNodeWithText("You signed this on this device.").assertDoesNotExist()
    }

    // a member's enclave says whose agents work on it, what it can do, until when it is let in and its key
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEnclave() = capture("team-sign-enclave-compact") {
        TeamWaitingChangeFrame(rules().copy(waiting = listOf(enclaveChange), sign = signing.copy(key = enclaveChange.key)), enclaveChange.key, host, rulesActions, onBack = {})
    }

    // the page is the question, and the button waits for its end
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSign() = capture("team-sign-compact") { TeamWaitingChangeFrame(toSign, open.key, host, rulesActions, onBack = {}) }

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactSignFailedGerman() = capture("team-sign-failed-german-compact") {
        TeamWaitingChangeFrame(
            toSign.copy(sign = signing.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarTeamErrorChanged)), open.key, host, rulesActions, onBack = {},
        )
    }

    // in force now, so that it waits no more
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSigned() = capture("team-signed-compact") {
        TeamWaitingChangeFrame(
            toSign.copy(waiting = emptyList(), sign = signing.copy(stateId = Sdk.SidecarTeamStepDone, signatureId = Sdk.SidecarTeamSignatureDone)),
            open.key, host, rulesActions, onBack = {},
        )
    }

    // what is signed is what stands on the page: a row that changed is asked about anew, and the id on the screen is the one signed
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aChangedRowIsAskedAboutAnew() {
        val asked = mutableListOf<String>()
        val signed = mutableListOf<Long>()
        val left = mutableListOf<Long>()
        val actions = object : TeamRulesActions {
            override fun openSign(key: String) {
                asked += key
            }

            override fun confirmSign(id: Long) {
                signed += id
            }

            override fun closeSign(id: Long) {
                left += id
            }
        }
        val ui = mutableStateOf<TeamRulesUi?>(toSign)
        compose.setContent { Window { ui.value?.let { TeamWaitingChangeFrame(it, open.key, host, actions, onBack = {}) } } }
        compose.waitForIdle()
        assertEquals(listOf(open.key), asked)
        ui.value = toSign.copy(waiting = listOf(open.copy(signedCount = 2, neededCount = 4)), sign = signing.copy(id = 8, completes = false, missingAfter = 1))
        compose.waitForIdle()
        assertEquals(listOf(open.key, open.key), asked)
        compose.onNodeWithText("Signatures still missing after yours: 1").assertExists()
        compose.onNode(hasText("Sign") and hasClickAction()).assertIsEnabled().performClick()
        assertEquals(listOf(8L), signed)
        ui.value = null
        compose.waitForIdle()
        assertEquals(listOf(7L, 8L), left)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun thatAnOwnerHasToSignIsSaidOnTheChangeAndBeforeOneIsMade() {
        val needed = mutableStateOf(true)
        val sheet = mutableStateOf(false)
        compose.setContent {
            Window {
                if (sheet.value) {
                    TeamRoleChangeContent(toAdmin.copy(toRoleId = Sdk.SidecarTeamRoleOwner, needsOwner = needed.value), roleActions)
                } else {
                    TeamWaitingChangeFrame(toSign.copy(waiting = listOf(open.copy(needsOwner = needed.value))), open.key, host, rulesActions, onBack = {})
                }
            }
        }
        for (shown in listOf(false, true)) {
            sheet.value = shown
            needed.value = true
            compose.waitForIdle()
            compose.onNodeWithText("An Owner has to sign it too.").assertExists()
            needed.value = false
            compose.waitForIdle()
            compose.onNodeWithText("An Owner has to sign it too.").assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eachReasonNotToSignIsSaid() {
        val reason = mutableStateOf("superseded")
        compose.setContent { Window { TeamWaitingChangeFrame(toSign.copy(waiting = listOf(open.copy(reasonId = reason.value)), sign = null), open.key, host, rulesActions, onBack = {}) } }
        for ((id, words) in listOf(
            "superseded" to "A newer change is waiting. Sign that one instead.",
            "on_approvals" to "Approve or deny this device in Approvals.",
            "no_device" to "They have no device in the team yet, so they can’t be an admin.",
            "owner_first" to "An Owner has to sign it too.",
            Sdk.SidecarTeamChangeNotCounted to "Your signature doesn’t count for this change.",
        )) {
            reason.value = id
            compose.waitForIdle()
            compose.onNodeWithText(words).assertExists()
            compose.onNode(hasText("Sign") and hasClickAction()).assertDoesNotExist()
        }
    }

    // no answer came, so it may have been signed: signing once more is no way to find out
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSignatureThatNobodyCanTellOfIsNotAskedForAgain() {
        val error = mutableStateOf(Sdk.SidecarTeamErrorFailed)
        compose.setContent {
            Window {
                val failed = signing.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = error.value)
                TeamWaitingChangeFrame(toSign.copy(sign = failed), open.key, host, rulesActions, onBack = {})
            }
        }
        compose.onNodeWithText("Try again").assertExists()
        error.value = Sdk.SidecarTeamErrorUnknown
        compose.waitForIdle()
        compose.onNodeWithText("It may have been done. Check the list before you try again.").assertExists()
        compose.onNodeWithText("Try again").assertDoesNotExist()
        compose.onNode(hasText("Sign") and hasClickAction()).assertDoesNotExist()
    }

    // ------------------------------------------------------- a person's role

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSingleOwnerIsAdvisedToNameASecond() {
        val ui = mutableStateOf(people(null).copy(oneOwner = true))
        compose.setContent { Window { TeamPeopleFrame(ui.value, host, peopleActions, onBack = {}) } }
        compose.onNodeWithText("This team has only one Owner.", substring = true).assertExists()
        ui.value = people(null)
        compose.waitForIdle()
        compose.onNodeWithText("This team has only one Owner.", substring = true).assertDoesNotExist()
    }

    // nobody of the Team let them in yet: the row says so, and leads nowhere
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPersonWhoWasntLetInHasNoRoleToChange() {
        val asked = mutableListOf<String>()
        val actions = object : TeamPeopleActions {
            override fun changeRole(memberId: String) {
                asked += memberId
            }
        }
        val reason = mutableStateOf(NOT_ADMITTED)
        compose.setContent { Window { TeamPersonFrame(people(TeamPersonUi(person, removeReasonId = "", roleReasonId = reason.value)), host, actions, onBack = {}) } }
        compose.onNodeWithText("Nobody has let them into the team yet, so their role can’t be changed.").assertExists()
        compose.onNodeWithText("Change role").performClick()
        assertEquals(emptyList<String>(), asked)
        reason.value = ""
        compose.waitForIdle()
        compose.onNodeWithText("Change role").performClick()
        assertEquals(listOf(person.key), asked)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun thatAnOwnerHasToSignARemovalIsSaidBeforeIt() {
        val removal = mutableStateOf(
            TeamRemovalUi(
                id = 1, memberId = person.key, email = person.email, stateId = Sdk.SidecarTeamStepConfirm, signaturesNeeded = 2, deviceCount = 1, agentCount = 0,
                projectCount = 0, signatureId = "", keyStillAdmits = false, error = null, needsOwner = true,
            ),
        )
        compose.setContent { Window { Column { TeamRemovalContent(removal.value) } } }
        compose.onNodeWithText("An Owner has to sign it too.").assertExists()
        removal.value = removal.value.copy(needsOwner = false)
        compose.waitForIdle()
        compose.onNodeWithText("An Owner has to sign it too.").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactChooseARole() = drawRoleChange("team-role-change-compact", toAdmin.copy(stateId = Sdk.SidecarTeamStepEdit, toRoleId = ""))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAgreeToARole() = drawRoleChange("team-role-change-confirm-compact", toAdmin)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumAgreeToARoleLargeTextRtl() = drawRoleChange("team-role-change-confirm-medium-rtl", toAdmin)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactRoleRefusedGerman() = drawRoleChange(
        "team-role-change-refused-german-compact",
        toAdmin.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = "no_device"),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRoleWaitsForOthers() = drawRoleChange(
        "team-role-change-waits-compact",
        toAdmin.copy(stateId = Sdk.SidecarTeamStepDone, signatureId = Sdk.SidecarTeamSignatureProposed, endsMillis = SIGNED_MILLIS),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRoleIsChangedOnceItsEffectWasRead() {
        val chosen = mutableListOf<String>()
        var changed = 0
        val actions = object : TeamRoleChangeActions {
            override fun choose(id: Long, roleId: String) {
                chosen += roleId
            }

            override fun confirm(id: Long) {
                changed += 1
            }
        }
        val change = mutableStateOf(toAdmin.copy(stateId = Sdk.SidecarTeamStepEdit, toRoleId = "", canConfirm = false))
        val read = mutableStateOf(true)
        compose.setContent {
            Window {
                Column {
                    TeamRoleChangeContent(change.value, actions)
                    TeamRoleChangeFoot(change.value, read.value, actions)
                }
            }
        }
        compose.onNodeWithText("Change role").assertIsNotEnabled()
        compose.onNodeWithText("Admin").performClick()
        assertEquals(listOf(Sdk.SidecarTeamRoleAdmin), chosen)
        change.value = toAdmin
        read.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Change role").assertIsNotEnabled()
        read.value = true
        compose.waitForIdle()
        compose.onNodeWithText("Change role").assertIsEnabled().performClick()
        assertEquals(1, changed)
    }

    // the core's own words are for its log
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eachReasonAgainstARoleIsSaid() {
        val error = mutableStateOf("")
        compose.setContent { Window { TeamRoleChangeContent(toAdmin.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = error.value), roleActions) } }
        for ((id, words) in listOf(
            "last_owner" to "This is the team’s last Owner. Make someone else an Owner first.",
            "member_first" to "An admin can’t get this role directly. Make them a Member first.",
            "no_device" to "They have no device in the team yet, so they can’t be an admin.",
            "too_few_admins" to "There aren’t enough other admins who can sign this.",
        )) {
            error.value = id
            compose.waitForIdle()
            compose.onNodeWithText(words).assertExists()
        }
    }

    // ------------------------------------------------------------ the check

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactCheck() = drawCheck("team-check-compact", TeamCheckUi(protocolId = Sdk.SidecarTeamAccessTcp))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactCheckAllowed() = drawCheck(
        "team-check-allowed-compact",
        asked.copy(answer = TeamCheckAnswer(Sdk.SidecarTeamAccessAllowed, Sdk.SidecarTeamAccessReasonRule, rule = database, asOfMillis = SIGNED_MILLIS)),
    )

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactCheckDeniedGerman() = drawCheck(
        "team-check-denied-german-compact",
        asked.copy(
            asker = choices.last(),
            answer = TeamCheckAnswer(Sdk.SidecarTeamAccessDenied, Sdk.SidecarTeamAccessReasonSuspended, ofHost = true, asOfMillis = SIGNED_MILLIS),
        ),
    )

    // what can't be told is never said to be a no
    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumCheckUnknownLargeTextRtl() = drawCheck(
        "team-check-unknown-medium-rtl",
        asked.copy(answer = TeamCheckAnswer(Sdk.SidecarTeamAccessUnknown, Sdk.SidecarTeamAccessReasonShared, rule = own, asOfMillis = SIGNED_MILLIS)),
    )

    @Test
    fun aPortIsOneThatExists() {
        assertEquals(listOf(443L, 65535L, 443L, 0L, 0L, 0L), listOf("443", "65535", "٤٤٣", "0", "65536", "").map(::teamPort))
    }

    // ------------------------------------------------- a change of the rules

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnSessionsOff() = drawChange("team-rules-change-compact", sessionsOff)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactUnlockOn() = drawChange("team-rules-change-unlock-compact", sessionsOff.copy(changeId = Sdk.SidecarTeamRulesUnlockOn, added = emptyList(), removed = emptyList()))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnSessionsSaved() = drawChange("team-rules-change-saved-compact", sessionsOff.copy(stateId = Sdk.SidecarTeamRulesStepDone))

    // nobody agrees to what this app can't say, nor to what is being worked out
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun saveWaitsForWhatItSaves() {
        var saved = 0
        val actions = object : TeamRulesActions {
            override fun confirm(id: Long) {
                saved += 1
            }
        }
        val change = mutableStateOf(sessionsOff.copy(stateId = Sdk.SidecarTeamRulesStepReading))
        val read = mutableStateOf(true)
        compose.setContent { Window { Column { TeamRulesChangeFoot(change.value, read.value, actions) } } }
        compose.onNodeWithText("Save").assertIsNotEnabled()
        change.value = sessionsOff.copy(changeId = "made_up_change")
        compose.waitForIdle()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        change.value = sessionsOff
        read.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        read.value = true
        compose.waitForIdle()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(1, saved)
    }

    // ----------------------------------------------------- ask to be let in

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAsk() = drawAsk("team-ask-compact", TeamAskUi(content, Sdk.SidecarTeamAskNone, number, canAsk = true), invite)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAskWaits() = drawAsk("team-ask-waits-compact", TeamAskUi(content, Sdk.SidecarTeamAskWaits, number))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedAskWaits() = drawAsk("team-ask-waits-expanded", TeamAskUi(content, Sdk.SidecarTeamAskWaits, number))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactAskWaitsLargeTextRtl() = drawAsk("team-ask-waits-large-rtl", TeamAskUi(content, Sdk.SidecarTeamAskWaits, number))

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactAskPartInvite() = drawAsk(
        "team-ask-part-german-compact",
        TeamAskUi(content, Sdk.SidecarTeamAskNone, number, inviteErrorId = Sdk.SidecarTeamAskPartInvite),
        invite,
    )

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun compactAskOtherTeamLargestTextRtl() = drawAsk(
        "team-ask-other-team-largest-rtl",
        TeamAskUi(content, Sdk.SidecarTeamAskNone, number, inviteErrorId = Sdk.SidecarTeamAskOtherTeam),
        invite,
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAskIn() = drawAsk("team-ask-in-compact", TeamAskUi(content, Sdk.SidecarTeamAskIn, number))

    // the read fails while this device is still being set up, and the page waits for that rather than say so
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAskWhileTheDeviceIsSetUp() =
        drawAsk("team-ask-starting-compact", TeamAskUi(PageRead(KitShown(KitBody.Failed, retry = true)), ""), invite, SidecarHostState.Starting)

    // another invitation can be asked with while the first one waits, behind a press
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun askingAgainBringsTheFieldBack() {
        compose.setContent {
            Window { TeamAskFrame(TeamAskUi(content, Sdk.SidecarTeamAskWaits, number), waiting, TextFieldValue(), askActions, onBack = {}) }
        }
        compose.onNodeWithText("Invitation").assertDoesNotExist()
        compose.onNodeWithText("Ask again").performClick()
        compose.onNodeWithText("Invitation").assertExists()
        // the one primary now, off until the field has a whole invitation
        compose.onNodeWithText("Ask again").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theButtonAsksOnce() {
        var asked = 0
        val actions = object : TeamAskActions {
            override fun ask() {
                asked += 1
            }
        }
        compose.setContent {
            Window { TeamAskFrame(TeamAskUi(content, Sdk.SidecarTeamAskNone, number, canAsk = true), waiting, invite, actions, onBack = {}) }
        }
        // the page's title has the same words
        compose.onNode(hasText("Ask to be let in") and hasClickAction()).assertIsEnabled().performClick()
        assertEquals(1, asked)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRightsToSign() = capture("team-change-rights-compact") {
        TeamWaitingChangeFrame(rules().copy(waiting = listOf(rightsChange), sign = signing.copy(key = rightsChange.key)), rightsChange.key, host, rulesActions, onBack = {})
    }

    // whose code it is and what it opens stand over Sign; the code itself never does
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactCodeToSign() = capture("team-change-code-compact") { CodeToSign(codeChange) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactCodeToSignInAnothersPlace() = capture("team-change-code-replaces-compact") { CodeToSign(codeChange.copy(replaces = true, compromised = true)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedCodeToSign() = capture("team-change-code-expanded") { CodeToSign(codeChange) }

    @Composable
    private fun CodeToSign(change: TeamWaitingChange) =
        TeamWaitingChangeFrame(rules().copy(waiting = listOf(change), sign = signing.copy(key = change.key)), change.key, host, rulesActions, onBack = {})

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCodeSaysWhetherItReplacesOne() {
        val change = mutableStateOf(codeChange)
        compose.setContent { Window { CodeToSign(change.value) } }
        val told = "Sign only if they told you themselves that they asked for it."
        compose.onNodeWithText("They have no recovery code yet.").assertExists()
        compose.onNodeWithText(told, substring = true).assertExists()
        compose.onNode(hasText("Sign") and hasClickAction()).assertExists()
        change.value = codeChange.copy(replaces = true, compromised = true)
        compose.onNodeWithText("It replaces the code they have now, which stops working.").assertExists()
        compose.onNodeWithText("They have no recovery code yet.").assertDoesNotExist()
        compose.onNodeWithText("Somebody else may have their old code.").assertExists()
        compose.onNodeWithText(told, substring = true).assertExists()
        // nobody's code is nobody's to sign
        change.value = codeChange.copy(subject = null, reasonId = Sdk.SidecarTeamChangeNotShown)
        compose.onNode(hasText("Sign") and hasClickAction()).assertDoesNotExist()
    }

    // the second admin reads whose address nobody confirms before they sign
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRolesToSignUnconfirmed() = capture("team-change-roles-unconfirmed-compact") {
        val change = open.copy(roles = open.roles.take(1).map { it.copy(devices = listOf("Sam’s laptop"), addressId = ADDRESS_UNCONFIRMED) })
        TeamWaitingChangeFrame(rules().copy(waiting = listOf(change), sign = signing), change.key, host, rulesActions, onBack = {})
    }

    // the sdk says why a change can't be signed, and only one without a reason has a button
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aChangeWithAReasonHasItsWordsAndNoSign() {
        val ui = mutableStateOf(open)
        compose.setContent {
            Window { TeamWaitingChangeFrame(rules().copy(waiting = listOf(ui.value), sign = signing), open.key, host, rulesActions, onBack = {}) }
        }
        compose.onNode(hasText("Sign") and hasClickAction()).assertExists()
        for ((reason, words) in mapOf(
            Sdk.SidecarTeamErrorAddressUnconfirmed to R.string.team_address_unconfirmed,
            Sdk.SidecarTeamChangeNoAnswer to R.string.team_sign_no_answer,
            Sdk.SidecarTeamChangeNotShown to R.string.team_change_not_shown,
            Sdk.SidecarTeamChangeSigned to R.string.team_change_signed,
        )) {
            ui.value = open.copy(reasonId = reason)
            compose.waitForIdle()
            compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(words)).assertExists()
            compose.onNode(hasText("Sign") and hasClickAction()).assertDoesNotExist()
        }
    }

    // a change that the page can't say whole has no Sign, though the controller would take one
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun onlyWhatIsSaidWholeIsSigned() {
        assertTrue(rightsChange.sayable && open.sayable)
        val ui = mutableStateOf(rightsChange)
        compose.setContent {
            Window { TeamWaitingChangeFrame(rules().copy(waiting = listOf(ui.value), sign = signing.copy(key = ui.value.key)), ui.value.key, host, rulesActions, onBack = {}) }
        }
        compose.onNode(hasText("Sign") and hasClickAction()).assertExists()
        for (part in listOf(
            rightsChange.copy(rights = listOf(TeamRightsMove(SAM, "sam@example.test", gains = listOf("later")))),
            rightsChange.copy(changeId = "later"),
        )) {
            assertFalse(part.sayable)
            ui.value = part
            compose.waitForIdle()
            compose.onNode(hasText("Sign") and hasClickAction()).assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRoleChangeOfAnAddressNobodyConfirms() =
        drawRoleChange("team-role-change-unconfirmed-compact", toAdmin.copy(canConfirm = false, devices = listOf("Sam’s laptop"), addressId = ADDRESS_UNCONFIRMED))

    // and one that a link brings stands in the field at once
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aLinksInvitationShowsWhileTheFirstOneWaits() {
        compose.setContent {
            Window { TeamAskFrame(TeamAskUi(content, Sdk.SidecarTeamAskWaits, number, canAsk = true), waiting, invite, askActions, onBack = {}) }
        }
        compose.onNodeWithText("Invitation").assertExists()
        compose.onNode(hasText("Ask again") and hasClickAction()).assertIsEnabled()
    }

    // nor does a device that waits show the line that led here while the page opens
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theWaitingLineIsNotShownWhileThePageOpens() {
        compose.setContent { Window { TeamAskFrame(null, waiting, invite, askActions, onBack = {}) } }
        compose.onNodeWithText("An admin must let this device in.", substring = true).assertDoesNotExist()
    }

    // between the answer and the next read the page doesn't ask for the invitation again
    @Test
    fun aDeviceThatAskedWaits() {
        val asked = TeamAskUi(content, Sdk.SidecarTeamAskNone, stateId = Sdk.SidecarTeamStepDone)
        assertTrue(asked.waits && asked.spent && !asked.letIn)
        val admitted = asked.copy(deviceId = Sdk.SidecarTeamAskIn)
        assertTrue(admitted.letIn && admitted.spent && !admitted.waits)
        assertFalse(TeamAskUi(content, Sdk.SidecarTeamAskWaits, canAsk = true).spent)
    }

    // -------------------------------------------------------------- fixtures

    private val host = SidecarHostState.Online
    private val waiting = SidecarHostState.Waiting(Sdk.SidecarWaitingByAdmin)
    private val content = PageRead(KitShown(KitBody.Content))
    private val rolesActions = object : TeamRolesActions {}
    private val askActions = object : TeamAskActions {}
    private val rulesActions = object : TeamRulesActions {}
    private val roleActions = object : TeamRoleChangeActions {}
    private val peopleActions = object : TeamPeopleActions {}
    private val person = TeamPerson("00000000-0000-4000-8000-000000000020", "sam@example.test", Sdk.SidecarTeamRoleMember, roleSigned = false, pending = false, me = false)

    private fun people(open: TeamPersonUi?) = TeamPeopleUi(
        content, KitWindow(listOf(person), KitNewest.First), showSearch = false, query = "", owedMemberIds = emptyList(), person = open, removal = null,
    )
    private val toSign by lazy { rules().copy(waiting = listOf(open), sign = signing) }
    private val invite = TextFieldValue("ur-invite-example")
    private val number = List(12) { group -> "%05d".format(Locale.ROOT, 10_427 + 7_331 * group) }

    private fun roles() = TeamRolesUi(
        read = content,
        hasPolicy = true,
        addresses = TeamAddressesUi("198.18.0.0/16", "198.18.0.0/24", deviceLimit = 32_510, takenCount = 14),
        query = "",
        showSearch = false,
        roles = window(builtIn + policy),
        held = builtIn + policy,
        role = null,
        holderQuery = "",
        showHolderSearch = false,
        holders = KitWindow(emptyList(), KitNewest.First),
    )

    private fun unread(body: KitBody, errorId: String) = roles().copy(
        read = PageRead(KitShown(body, retry = body == KitBody.Failed), errorId = errorId),
        addresses = null,
        roles = window(emptyList()),
    )

    private fun rules() = TeamRulesUi(
        read = content,
        hasPolicy = true,
        ownSessions = Sdk.SidecarTeamOwnSessionsOn,
        ownSessionsReasonId = "",
        computerUnlock = Sdk.SidecarTeamUnlockOn,
        change = null,
        check = asked,
        query = "",
        showSearch = false,
        of = null,
        rules = KitWindow(listOf(own, database, ended, request), KitNewest.First),
        waiting = listOf(rolesChange, deviceChange, otherChange),
        neededCount = 2,
        adminCount = 3,
    )

    private fun drawRules(name: String, ui: TeamRulesUi, of: String = "") = capture(name) { TeamRulesFrame(ui, of, host, rulesActions, onBack = {}) }

    private fun drawCheck(name: String, check: TeamCheckUi) = capture(name) {
        TeamCheckFrame(rules().copy(check = check), host, rulesActions, onBack = {})
    }

    private fun drawRoleChange(name: String, change: TeamRoleChangeUi) = capture(name) {
        SheetOver(
            page = { TeamRolesFrame(roles(), host, rolesActions, onBack = {}) },
            sheet = {
                KitSheetContent(
                    title = teamRoleChangeTitle(change),
                    foot = { TeamRoleChangeFoot(change, read = true, roleActions) },
                ) { TeamRoleChangeContent(change, roleActions) }
            },
        )
    }

    private fun drawChange(name: String, change: TeamRulesChangeUi) = capture(name) {
        SheetOver(
            page = { TeamRulesFrame(rules().copy(change = change), "", host, rulesActions, onBack = {}) },
            sheet = {
                val asked = teamRulesChangeAsked(change)
                KitSheetContent(
                    title = "Change the access rules?",
                    foot = { TeamRulesChangeFoot(change, asked?.read == true, rulesActions) },
                    asked = asked,
                ) { TeamRulesChangeContent(change) }
            },
        )
    }

    private fun window(rows: List<TeamRoleRow>) = KitWindow(rows, KitNewest.First)

    private fun drawRoles(name: String, ui: TeamRolesUi?) = capture(name) { TeamRolesFrame(ui, host, rolesActions, onBack = {}) }

    private fun drawRole(name: String, role: TeamRoleUi, holders: List<TeamRoleHolder>) = capture(name) {
        TeamRoleFrame(roles().copy(role = role, holders = KitWindow(holders, KitNewest.First)), host, rolesActions, onBack = {})
    }

    private fun drawAsk(name: String, ui: TeamAskUi, invite: TextFieldValue = TextFieldValue(), host: SidecarHostState = waiting) =
        capture(name) { TeamAskFrame(ui, host, invite, askActions, onBack = {}) }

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

        // 2100-01-01, so that a picture has the same words on any day
        const val SIGNED_MILLIS = 4_102_401_600_000

        fun builtIn(roleId: String, people: Long, rules: Long) = TeamRoleRow(
            "built_in:$roleId", Sdk.SidecarTeamAccessBuiltIn, roleId = roleId, personCount = people, ruleCount = rules, rangeId = Sdk.SidecarTeamRangeNone,
        )

        val admin = builtIn(Sdk.SidecarTeamRoleAdmin, people = 2, rules = 2)
        val builtIn = listOf(
            builtIn(Sdk.SidecarTeamRoleOwner, people = 1, rules = 2),
            admin,
            builtIn(Sdk.SidecarTeamRoleNetworkAdmin, people = 0, rules = 1),
            builtIn(Sdk.SidecarTeamRoleItAdmin, people = 1, rules = 1),
            builtIn(Sdk.SidecarTeamRoleBillingAdmin, people = 0, rules = 1),
            builtIn(Sdk.SidecarTeamRoleAuditor, people = 0, rules = 1),
            builtIn(Sdk.SidecarTeamRoleMember, people = 9, rules = 1),
        )
        val policy = listOf(
            TeamRoleRow(
                "group:design", Sdk.SidecarTeamAccessGroup, name = "design", directory = true, personCount = 3, ruleCount = 14, rangeId = Sdk.SidecarTeamRangeNone,
            ),
            TeamRoleRow("tag:db", Sdk.SidecarTeamAccessTag, name = "db", deviceCount = 5, ruleCount = 0, rangeId = Sdk.SidecarTeamRangeNone),
        )

        val own = TeamRuleRow("r1", number = 1, from = listOf("autogroup:member"), to = listOf("autogroup:self"), allow = listOf("dial", "route"))
        val database = TeamRuleRow(
            "r2", number = 2, name = "databases", from = listOf("group:design"), to = listOf("tag:db"), allow = listOf("dial"), ports = listOf("tcp:5432"),
            note = "Read copies only",
        )
        val request = TeamRuleRow(
            "r3", number = 1, from = listOf("group:design"), to = listOf("tag:db"), allow = listOf("ssh"), via = listOf("tag:gate"), request = true,
            approvers = listOf("autogroup:admin", "group:leads"), approverCount = 2, maxDurationMillis = 4 * 60 * 60 * 1000, expiresMillis = SIGNED_MILLIS,
        )
        val ended = TeamRuleRow(
            "r4", number = 7, from = listOf("group:design", "tag:build"), to = listOf("198.18.9.0/24", "198.18.10.0/24"), allow = listOf("route"), expiresMillis = 1_600_000_000_000, expired = true,
        )

        val design = TeamRoleUi(policy.first().key, policy.first(), manages = emptyList(), owners = emptyList(), rules = listOf(database, request, ended))
        val designers = listOf(
            TeamRoleHolder(SAM, isPerson = true, memberId = SAM, email = "sam@example.test", deviceCount = 1),
            TeamRoleHolder(KIM, isPerson = true, memberId = KIM, inForce = false, deviceCount = 2),
            TeamRoleHolder("robin", isPerson = true, email = "robin@example.test", inTeam = false, inForce = false),
        )

        val designGroup = TeamAccessChoice("group:design", Sdk.SidecarTeamAccessGroup, name = "design")
        val choices = listOf(
            TeamAccessChoice("built_in:admin", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleAdmin),
            TeamAccessChoice("built_in:member", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleMember),
            designGroup,
            TeamAccessChoice("tag:db", Sdk.SidecarTeamAccessTag, name = "db"),
            TeamAccessChoice(SAM, Sdk.SidecarTeamAccessDevice, name = "Sam’s laptop", email = "sam@example.test", address = "198.18.4.20"),
        )
        val asked = TeamCheckUi(
            asker = designGroup,
            host = TeamAccessChoice(ALEX, Sdk.SidecarTeamAccessDevice, name = "db-1", email = "alex@example.test", address = "198.18.4.10"),
            protocolId = Sdk.SidecarTeamAccessTcp,
            port = 5432,
            canCheck = true,
            stateId = Sdk.SidecarTeamAccessCheckDone,
            askers = choices,
            moreAskers = true,
        )

        val alex = TeamSubject(memberId = ALEX, email = "alex@example.test", me = true, deviceId = "a1", deviceName = "Alex’s phone")
        val rolesChange = TeamWaitingChange(
            "c1", Sdk.SidecarTeamChangeRoles,
            roles = listOf(
                TeamRoleMove(TeamSubject(memberId = SAM, email = "sam@example.test"), Sdk.SidecarTeamRoleMember, Sdk.SidecarTeamRoleAdmin),
                TeamRoleMove(TeamSubject(memberId = KIM), Sdk.SidecarTeamRoleAdmin, Sdk.SidecarTeamRoleMember),
            ),
            neededBefore = 1, neededAfter = 2, signers = listOf(alex), signedCount = 1, neededCount = 2, endsMillis = SIGNED_MILLIS,
            reasonId = Sdk.SidecarTeamChangeSigned,
        )
        // the same change on another admin's device
        val open = rolesChange.copy(signers = listOf(alex.copy(me = false)), reasonId = "")
        val rightsChange = TeamWaitingChange(
            "c4", CHANGE_ROLE_RIGHTS, roleName = "Design",
            rights = listOf(
                TeamRightsMove(SAM, "sam@example.test", gains = listOf(RIGHT_READ, RIGHT_DEVICES)),
                TeamRightsMove(KIM, loses = listOf(RIGHT_READ)),
            ),
            signers = listOf(alex.copy(me = false)), signedCount = 1, neededCount = 2, endsMillis = SIGNED_MILLIS,
        )
        val signing = TeamSignUi(id = 7, key = open.key, stateId = Sdk.SidecarTeamStepConfirm, completes = true)
        val toAdmin = TeamRoleChangeUi(
            id = 1, memberId = SAM, email = "sam@example.test", stateId = Sdk.SidecarTeamStepConfirm,
            choices = listOf(
                Sdk.SidecarTeamRoleOwner, Sdk.SidecarTeamRoleAdmin, Sdk.SidecarTeamRoleNetworkAdmin, Sdk.SidecarTeamRoleItAdmin,
                Sdk.SidecarTeamRoleBillingAdmin, Sdk.SidecarTeamRoleAuditor,
            ),
            fromRoleId = Sdk.SidecarTeamRoleMember, toRoleId = Sdk.SidecarTeamRoleAdmin, signaturesNeeded = 2, neededBefore = 1, neededAfter = 2,
            replacesWaiting = true, endsInvites = false, canConfirm = true,
        )
        val deviceChange = TeamWaitingChange(
            "c2", Sdk.SidecarTeamChangeDeviceRevoke,
            subject = TeamSubject(memberId = SAM, email = "sam@example.test", deviceId = SAM, deviceName = "Sam’s laptop"),
            compromised = true, signers = listOf(TeamSubject(memberId = KIM, email = "kim@example.test", recovery = true)),
            signedCount = 1, neededCount = 2, endsMillis = SIGNED_MILLIS, recoveryWait = true, reasonId = Sdk.SidecarTeamChangeNotCounted,
        )
        // somebody with rights by one of the Team's own roles asked for a recovery code
        val codeChange = TeamWaitingChange(
            "c5", Sdk.SidecarTeamChangeRecoveryCode, subject = TeamSubject(memberId = SAM, email = "sam@example.test"),
            signers = listOf(TeamSubject(memberId = SAM, email = "sam@example.test", deviceId = SAM, deviceName = "Sam’s laptop")), signedCount = 1, neededCount = 2,
            endsMillis = SIGNED_MILLIS,
        )
        val enclaveChange = TeamWaitingChange(
            "c6", Sdk.SidecarTeamChangeEnclaveAdmit, subject = TeamSubject(memberId = SAM, email = "sam@example.test", deviceId = KIM),
            enclaveEndsMillis = SIGNED_MILLIS, enclaveKeySha256 = "3f9a21c4".repeat(8), signedCount = 0, neededCount = 1, endsMillis = SIGNED_MILLIS,
        )
        val otherChange = TeamWaitingChange(
            "c3", Sdk.SidecarTeamChangeOther, signers = listOf(TeamSubject(memberId = KIM, email = "kim@example.test")),
            signedCount = 1, neededCount = 2, reasonId = Sdk.SidecarTeamChangeNotShown,
        )

        val sessionsOff = TeamRulesChangeUi(
            id = 1, changeId = Sdk.SidecarTeamRulesOwnSessionsOff, stateId = Sdk.SidecarTeamRulesStepConfirm,
            removed = listOf("{\"from\":[\"autogroup:member\"],\"to\":[\"autogroup:self\"],\"allow\":[\"session\"]}"),
            leftOut = listOf(TeamLeftOut("service_settings", TeamSubject(memberId = KIM, email = "kim@example.test"))),
        )

        val servers = TeamRoleUi(
            policy.last().key, policy.last(), manages = emptyList(), owners = listOf("autogroup:admin", "group:design"), rules = emptyList(),
        )
        val devices = listOf(
            TeamRoleHolder("d1", isPerson = false, email = "alex@example.test", deviceId = ALEX, deviceName = "db-1", address = "198.18.4.10"),
            TeamRoleHolder("d2", isPerson = false, deviceId = SAM, deviceName = "db-2", address = "198.18.4.11", ephemeral = true),
            TeamRoleHolder("d3", isPerson = false, deviceId = KIM, address = "198.18.4.12", stateId = Sdk.SidecarTeamAccessDeviceSuspended),
            TeamRoleHolder("d4", isPerson = false, deviceId = KIM, deviceName = "db-4", stateId = Sdk.SidecarTeamAccessDeviceParked),
            TeamRoleHolder("d5", isPerson = false, deviceId = KIM, deviceName = "db-5", stateId = Sdk.SidecarTeamAccessDeviceExpired),
        )
    }
}
