package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.ADDRESS_UNCONFIRMED
import com.bringyour.network.ui.account.team.AccountTeam
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.CHANGE_EDITS
import com.bringyour.network.ui.account.team.CHANGE_START
import com.bringyour.network.ui.account.team.FIELD_FROM
import com.bringyour.network.ui.account.team.FIELD_PORTS
import com.bringyour.network.ui.account.team.MARK_ADDED
import com.bringyour.network.ui.account.team.MARK_CHANGED
import com.bringyour.network.ui.account.team.MARK_CONFLICT
import com.bringyour.network.ui.account.team.MARK_MOVED
import com.bringyour.network.ui.account.team.MARK_REMOVED
import com.bringyour.network.ui.account.team.REVIEW_CONFLICT
import com.bringyour.network.ui.account.team.STEP_BLOCKED
import com.bringyour.network.ui.account.team.STEP_SAME
import com.bringyour.network.ui.account.team.TeamAccessChoice
import com.bringyour.network.ui.account.team.TeamAddressMove
import com.bringyour.network.ui.account.team.TeamAddressMoves
import com.bringyour.network.ui.account.team.TeamChangeItem
import com.bringyour.network.ui.account.team.TeamCheckUi
import com.bringyour.network.ui.account.team.TeamDraftUi
import com.bringyour.network.ui.account.team.TeamEffect
import com.bringyour.network.ui.account.team.TeamFailedCheck
import com.bringyour.network.ui.account.team.TeamGroupActions
import com.bringyour.network.ui.account.team.TeamGroupAddContent
import com.bringyour.network.ui.account.team.TeamGroupFrame
import com.bringyour.network.ui.account.team.TeamGroupPerson
import com.bringyour.network.ui.account.team.TeamGroupUi
import com.bringyour.network.ui.account.team.TeamLeftOut
import com.bringyour.network.ui.account.team.TeamNamedPerson
import com.bringyour.network.ui.account.team.TeamNewRuleContent
import com.bringyour.network.ui.account.team.TeamRuleEditActions
import com.bringyour.network.ui.account.team.TeamRuleEditFrame
import com.bringyour.network.ui.account.team.TeamRuleEditorUi
import com.bringyour.network.ui.account.team.TeamRuleFrame
import com.bringyour.network.ui.account.team.TeamRulePart
import com.bringyour.network.ui.account.team.TeamRuleParts
import com.bringyour.network.ui.account.team.TeamRuleProblem
import com.bringyour.network.ui.account.team.TeamRuleRow
import com.bringyour.network.ui.account.team.TeamRuleWay
import com.bringyour.network.ui.account.team.TeamRuleWays
import com.bringyour.network.ui.account.team.TeamRulesActions
import com.bringyour.network.ui.account.team.TeamRulesChangeUi
import com.bringyour.network.ui.account.team.TeamRulesFrame
import com.bringyour.network.ui.account.team.TeamRulesReviewFrame
import com.bringyour.network.ui.account.team.TeamRulesUi
import com.bringyour.network.ui.account.team.TeamSubject
import com.bringyour.network.ui.account.team.TeamWarning
import com.bringyour.network.ui.account.team.teamDayEnd
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * Changing a Team's access rules (TM7) and a group's people (TM6): the draft in
 * the list and on a rule's page, one rule being written, and the review before
 * the save. Each is drawn from made-up state, with made-up people and addresses.
 */
class TeamRuleEditScreenshotTest : ScreenshotTest() {

    // ------------------------------------------------------------- the draft

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactDraft() = drawRules("team-rules-draft-compact", drafted)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedDraft() = drawRules("team-rules-draft-expanded", drafted)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactDraftGerman() = drawRules("team-rules-draft-german-compact", drafted)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactDraftLargeTextRtl() = drawRules("team-rules-draft-large-rtl", drafted)

    // nothing is changed yet: what the policy has beside its rules, and who saved it
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEditable() = drawRules("team-rules-editable-compact", rules)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNoPolicyYet() = drawRules(
        "team-rules-start-compact",
        rules.copy(hasPolicy = false, editReasonId = Sdk.SidecarTeamRulesNoPolicy, rules = window(listOf(own)), savedBy = null, keptKeys = emptyList(), testCount = 0),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNewRule() = capture("team-rules-new-compact") {
        SheetOver(
            page = { TeamRulesFrame(rules, "", host, rulesActions, onBack = {}) },
            sheet = { KitSheetContent(title = "New rule") { TeamNewRuleContent {} } },
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactChangedRule() = drawRule("team-rule-changed-compact", database.copy(markId = MARK_CHANGED, canMoveUp = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactConflict() = drawRule("team-rule-conflict-compact", database.copy(markId = MARK_CONFLICT, wantedId = MARK_CHANGED))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aConflictStopsTheReview() {
        var reviews = 0
        val ui = mutableStateOf(drafted.copy(draft = TeamDraftUi(editCount = 3, conflictCount = 1, reviewReasonId = REVIEW_CONFLICT)))
        val actions = object : TeamRulesActions {
            override fun review() {
                reviews += 1
            }
        }
        compose.setContent { Window { TeamRulesFrame(ui.value, "", host, actions, onBack = {}) } }
        button("Review").assertIsNotEnabled()
        ui.value = drafted
        button("Review").assertIsEnabled().performClick()
        assertEquals(1, reviews)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun discardAsksFirst() {
        var discards = 0
        val actions = object : TeamRulesActions {
            override fun discard() {
                discards += 1
            }
        }
        compose.setContent { Window { TeamRulesFrame(drafted, "", host, actions, onBack = {}) } }
        button("Discard").performClick()
        compose.waitForIdle()
        assertEquals(0, discards)
    }

    // whoever may only read sees neither the plus, nor Edit, nor a draft's foot
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aReaderGetsNoWayToEdit() {
        val ui = mutableStateOf(rules.copy(editReasonId = Sdk.SidecarViewNotBuilt))
        compose.setContent { Window { TeamRuleFrame(ui.value, database.key, host, rulesActions, onBack = {}) } }
        compose.onNodeWithText("Edit").assertDoesNotExist()
        ui.value = rules
        button("Edit").assertIsEnabled()
    }

    // a rule that is taken out is only taken back
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRemovedRuleHasUndoAlone() {
        val undone = mutableListOf<String>()
        val actions = object : TeamRulesActions {
            override fun undoRule(key: String) {
                undone += key
            }
        }
        compose.setContent {
            Window { TeamRuleFrame(rules.copy(rules = window(listOf(database.copy(markId = MARK_REMOVED)))), database.key, host, actions, onBack = {}) }
        }
        compose.onNodeWithText("Edit").assertDoesNotExist()
        button("Undo").performClick()
        assertEquals(listOf(database.key), undone)
    }

    // ------------------------------------------------------------- one rule

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEditor() = drawEditor("team-rule-edit-compact", editor)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedEditor() = drawEditor("team-rule-edit-expanded", editor)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactEditorGerman() = drawEditor("team-rule-edit-german-compact", requestEditor)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactEditorLargeTextRtl() = drawEditor("team-rule-edit-large-rtl", editor)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRequestEditor() = drawEditor("team-rule-edit-request-compact", requestEditor)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNewEditor() = drawEditor("team-rule-edit-new-compact", TeamRuleEditorUi(id = 2, ways = ways.map { it.copy(on = false) }, changed = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEditorRefused() = drawEditor(
        "team-rule-edit-refused-compact",
        editor.copy(
            ports = emptyList(), via = listOf(gate), canKeep = false, changedMeanwhile = true, comment = "// asked for by the design team", keptKeys = listOf("srcPosture"),
            problem = TeamRuleProblem("via"),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactField() = drawField("team-rule-field-compact", title = "From") {
        TeamRuleParts(editor.copy(choiceFieldId = FIELD_FROM, choices = choices, moreChoices = true), FIELD_FROM, editActions)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactPorts() = drawField("team-rule-ports-compact", title = "Ports") {
        TeamRuleParts(editor.copy(ports = emptyList(), choiceFieldId = FIELD_PORTS), FIELD_PORTS, editActions)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWays() = drawField("team-rule-ways-compact", title = "Allows") { TeamRuleWays(ways + TeamRuleWay("something-new", on = true), editActions) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRuleIsKeptOnlyWhenThePolicyTakesIt() {
        var kept = 0
        val ui = mutableStateOf(editor.copy(canKeep = false))
        val actions = object : TeamRuleEditActions {
            override fun keep() {
                kept += 1
            }
        }
        compose.setContent { Window { TeamRuleEditFrame(ui.value, "databases", actions) } }
        button("Done").assertIsNotEnabled()
        ui.value = editor
        button("Done").assertIsEnabled().performClick()
        assertEquals(1, kept)
    }

    // a reason that this app has no words for is still a reason
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aReasonOfALaterVersionIsSaid() {
        compose.setContent { Window { TeamRuleEditFrame(editor.copy(canKeep = false, problem = TeamRuleProblem("later")), "databases", editActions) } }
        compose.onNodeWithText("later").assertDoesNotExist()
        button("Done").assertIsNotEnabled()
    }

    @Test
    fun aRuleIsInForceOnItsLastDay() {
        val day = LocalDate.of(2100, 1, 1)
        val end = teamDayEnd(day, ZoneOffset.UTC)
        assertEquals(day, java.time.Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate())
        assertEquals(day.plusDays(1), java.time.Instant.ofEpochMilli(end + 60_000).atZone(ZoneOffset.UTC).toLocalDate())
    }

    // ------------------------------------------------------------ the review

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReview() = drawReview("team-rules-review-compact", review)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedReview() = drawReview("team-rules-review-expanded", review)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactReviewGerman() = drawReview("team-rules-review-german-compact", review)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactReviewLargeTextRtl() = drawReview("team-rules-review-large-rtl", review)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReviewWarns() = drawReview("team-rules-review-warns-compact", warned)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReviewBlocked() = drawReview(
        "team-rules-review-blocked-compact",
        review.copy(
            stateId = STEP_BLOCKED, canConfirm = false,
            problems = listOf(TeamRuleProblem("no_group", FIELD_FROM, "group:sales", "r2")),
            failed = listOf(
                TeamFailedCheck("t1", designGroup, "tag:db:tcp:5432", wantsAllowed = true),
                TeamFailedCheck("t2", designGroup, "tag:db:tcp:22", wantsAllowed = false),
                TeamFailedCheck("t3", check = "tag:db:udp:53", unknown = true),
            ),
            departed = listOf("robin@example.test"),
        ),
    )

    // what others changed: the save puts some of it in force, and drops the rest
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReviewPending() = drawReview("team-rules-review-pending-compact", others)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedReviewPending() = drawReview("team-rules-review-pending-expanded", others)

    /** A role that follows a sign-in provider's group says so in its row; one that is taken out follows none. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReviewOfARole() = drawReview(
        "team-rules-review-role-compact",
        small.copy(
            items = listOf(
                TeamChangeItem(MARK_CHANGED, before = "{ role }", after = "{ follows }", group = "Night shift", followsGroup = "night-crew"),
                TeamChangeItem(MARK_REMOVED, before = "{ role }", group = "Day shift", followsGroup = "day-crew"),
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReviewAddresses() = drawReview(
        "team-rules-review-addresses-compact",
        TeamRulesChangeUi(
            id = 4, changeId = CHANGE_EDITS, stateId = Sdk.SidecarTeamRulesStepConfirm, canConfirm = true,
            addresses = TeamAddressMoves(
                Sdk.SidecarTeamAddressesTurnOn,
                moves = listOf(
                    TeamAddressMove(TeamSubject(deviceId = "d1", deviceName = "laptop"), "100.64.0.9", "100.64.8.0/24", roleId = Sdk.SidecarTeamRoleAdmin),
                    TeamAddressMove(TeamSubject(deviceId = "d2", deviceName = "nas"), "100.64.0.7", "100.64.9.0/24", roleName = "servers", waits = true),
                ),
                moveCount = 5,
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactReviewSaved() = drawReview("team-rules-review-saved-compact", review.copy(stateId = Sdk.SidecarTeamRulesStepDone, canConfirm = false))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactStart() = drawReview(
        "team-rules-review-start-compact",
        TeamRulesChangeUi(
            id = 3, changeId = CHANGE_START, stateId = Sdk.SidecarTeamRulesStepConfirm, canConfirm = true,
            items = listOf(TeamChangeItem(MARK_ADDED, after = "{\"from\":[\"autogroup:member\"],\"to\":[\"autogroup:self\"],\"allow\":[\"dial\"]}")),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eachEndOfAReviewIsSaid() {
        val ui = mutableStateOf(review)
        compose.setContent { Window { TeamRulesReviewFrame(ui.value, rulesActions) } }
        for (step in listOf(Sdk.SidecarTeamRulesStepDone, Sdk.SidecarTeamRulesStepChanged, STEP_SAME, Sdk.SidecarTeamRulesStepFailed)) {
            ui.value = review.copy(stateId = step, canConfirm = false)
            compose.waitForIdle()
            button("Done").assertIsEnabled()
            compose.onNodeWithText("Save").assertDoesNotExist()
        }
    }

    // the last line has to have been on screen, and the controller has to allow it
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun saveWaitsForTheEndOfTheReview() {
        val saved = mutableListOf<Long>()
        val ui = mutableStateOf(review)
        val actions = object : TeamRulesActions {
            override fun confirm(id: Long) {
                saved += id
            }
        }
        compose.setContent { Window { TeamRulesReviewFrame(ui.value, actions) } }
        button("Save").assertIsNotEnabled()
        compose.onAllNodesWithText("Rules").onFirst().performScrollTo()
        ui.value = small
        compose.waitForIdle()
        button("Save").assertIsEnabled().performClick()
        assertEquals(listOf(small.id), saved)
        ui.value = small.copy(canConfirm = false)
        button("Save").assertIsNotEnabled()
    }

    // what the save drops besides is part of what is agreed to
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theReviewSaysWhatIsLeftOut() {
        val ui = mutableStateOf(small)
        compose.setContent { Window { TeamRulesReviewFrame(ui.value, rulesActions) } }
        compose.onNodeWithText("Left out").assertDoesNotExist()
        ui.value = small.copy(leftOut = listOf(TeamLeftOut("service_settings", sam)))
        compose.waitForIdle()
        compose.onNodeWithText("Left out").assertExists()
        compose.onNodeWithText("Service settings", substring = true).assertExists()
        compose.onNodeWithText("These settings aren’t saved again", substring = true).assertExists()
    }

    // the save also puts in force what somebody else changed: which settings, and whose change it was
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theReviewSaysWhatElseTheSavePutsInForce() {
        val ui = mutableStateOf(small)
        compose.setContent { Window { TeamRulesReviewFrame(ui.value, rulesActions) } }
        compose.onNodeWithText("Saved with this").assertDoesNotExist()
        for ((record, name) in listOf(
            Sdk.SidecarTeamRecordServices to "Service settings",
            Sdk.SidecarTeamRecordVersions to "Rules for earlier versions",
            Sdk.SidecarTeamRecordPolicy to "Access rules",
            Sdk.SidecarTeamRecordBridge to "The team’s Bridge addresses",
            "later" to "Other settings",
        )) {
            ui.value = small.copy(pending = listOf(TeamLeftOut(record, sam)))
            compose.waitForIdle()
            compose.onNodeWithText("Saved with this").assertExists()
            compose.onNodeWithText("Saving puts them in force too.", substring = true).assertExists()
            compose.onNodeWithText(name, substring = true).assertExists()
            button("Save").assertIsEnabled()
        }
    }

    // nobody saves what the page can't say
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatALaterVersionAddsStopsTheSave() {
        val ui = mutableStateOf(small)
        compose.setContent { Window { TeamRulesReviewFrame(ui.value, rulesActions) } }
        // it can be saved but for the one thing without words
        button("Save").assertIsEnabled()
        for (later in listOf(
            small.copy(warnings = listOf(TeamWarning("later"))),
            small.copy(gains = listOf(TeamEffect("later", listOf(sam)))),
            small.copy(items = listOf(TeamChangeItem("later", after = AFTER))),
        )) {
            ui.value = later
            compose.waitForIdle()
            button("Save").assertIsNotEnabled()
            button("Cancel").assertIsEnabled()
        }
        // it is shown, and whom it is about
        ui.value = small.copy(warnings = listOf(TeamWarning("later", listOf(sam))), gains = emptyList(), loses = emptyList(), people = emptyList(), items = emptyList())
        compose.waitForIdle()
        compose.onNodeWithText("sam@example.test", substring = true).assertExists()
    }

    // -------------------------------------------------------- a group's people

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactGroup() = drawGroup("team-group-compact", group)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedGroup() = drawGroup("team-group-expanded", group)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactDirectoryGroup() =
        drawGroup("team-group-directory-compact", group.copy(editReasonId = "directory_group", draft = TeamDraftUi(), people = KitWindow(people.take(2), KitNewest.First)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEmptyGroup() =
        drawGroup("team-group-empty-compact", group.copy(draft = TeamDraftUi(), people = KitWindow(emptyList(), KitNewest.First)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactGroupAdd() = capture("team-group-add-compact") {
        SheetOver(
            page = { TeamGroupFrame(group, host, groupActions, onBack = {}) },
            sheet = { KitSheetContent(title = "Add people") { TeamGroupAddContent(group, groupActions) } },
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPersonInTheDraftIsTakenBack() {
        val done = mutableListOf<String>()
        val actions = object : TeamGroupActions {
            override fun remove(key: String) {
                done += "remove $key"
            }

            override fun undo(key: String) {
                done += "undo $key"
            }
        }
        compose.setContent {
            Window { TeamGroupFrame(group.copy(people = KitWindow(listOf(people[0], people[2]), KitNewest.First)), host, actions, onBack = {}) }
        }
        button("Remove").performClick()
        button("Undo").performClick()
        assertEquals(listOf("remove ${people[0].key}", "undo ${people[2].key}"), done)
    }

    // -------------------------------------------------------------- fixtures

    private val host = SidecarHostState.Online
    private val rulesActions = object : TeamRulesActions {}
    private val editActions = object : TeamRuleEditActions {}
    private val groupActions = object : TeamGroupActions {}

    private fun button(words: String) = compose.onNode(hasText(words) and hasClickAction())

    private fun drawRules(name: String, ui: TeamRulesUi) = capture(name) { TeamRulesFrame(ui, "", host, rulesActions, onBack = {}) }

    private fun drawRule(name: String, rule: TeamRuleRow) =
        capture(name) { TeamRuleFrame(drafted.copy(rules = window(listOf(own, rule))), rule.key, host, rulesActions, onBack = {}) }

    private fun drawEditor(name: String, ui: TeamRuleEditorUi) =
        capture(name) { TeamRuleEditFrame(ui, if (ui.isNew) "New rule" else ui.name.ifEmpty { "Rule 1" }, editActions) }

    private fun drawField(name: String, title: String, content: @Composable () -> Unit) = capture(name) {
        SheetOver(page = { TeamRuleEditFrame(editor, "databases", editActions) }, sheet = { KitSheetContent(title = title) { content() } })
    }

    private fun drawReview(name: String, change: TeamRulesChangeUi) = capture(name) { TeamRulesReviewFrame(change, rulesActions) }

    private fun drawGroup(name: String, ui: TeamGroupUi) = capture(name) { TeamGroupFrame(ui, host, groupActions, onBack = {}) }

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
        const val LEE = "00000000-0000-4000-8000-000000000050"

        // 2100-01-01, so that a picture has the same words on any day
        const val SAVED_MILLIS = 4_102_401_600_000

        fun window(rows: List<TeamRuleRow>) = KitWindow(rows, KitNewest.First)

        val content = PageRead(KitShown(KitBody.Content))
        val own = TeamRuleRow("r1", number = 1, from = listOf("autogroup:member"), to = listOf("autogroup:self"), allow = listOf("dial", "route"), canMoveDown = true)
        val database = TeamRuleRow(
            "r2", number = 2, name = "databases", from = listOf("group:design"), to = listOf("tag:db"), allow = listOf("dial"), ports = listOf("tcp:5432"),
            note = "Read copies only", canMoveUp = true,
        )
        val rules = TeamRulesUi(
            read = content,
            hasPolicy = true,
            ownSessions = Sdk.SidecarTeamOwnSessionsOn,
            ownSessionsReasonId = "",
            change = null,
            check = TeamCheckUi(protocolId = Sdk.SidecarTeamAccessTcp),
            query = "",
            showSearch = false,
            of = null,
            rules = window(listOf(own, database)),
            waiting = emptyList(),
            neededCount = 1,
            adminCount = 2,
            editReasonId = "",
            savedBy = TeamSubject(memberId = SAM, email = "sam@example.test"),
            savedAtMillis = SAVED_MILLIS,
            keptKeys = listOf("nodeAttrs", "autoApprovers"),
            testCount = 4,
        )
        val drafted = rules.copy(
            draft = TeamDraftUi(editCount = 4),
            rules = window(
                listOf(
                    own.copy(markId = MARK_MOVED),
                    database.copy(markId = MARK_CHANGED),
                    TeamRuleRow("r5", number = 3, name = "builds", from = listOf("tag:build"), to = listOf("tag:db"), allow = listOf("dial"), markId = MARK_ADDED),
                    TeamRuleRow("r6", number = 4, from = listOf("group:sales"), to = listOf("198.18.9.0/24"), allow = listOf("route"), markId = MARK_REMOVED),
                ),
            ),
        )

        val designGroup = TeamRulePart("group:design", Sdk.SidecarTeamAccessGroup, name = "design")
        val database5432 = TeamRulePart("tag:db", Sdk.SidecarTeamAccessTag, name = "db")
        val gate = TeamRulePart("tag:gate", Sdk.SidecarTeamAccessTag, name = "gate")
        val robin = TeamRulePart("robin@example.test", "person", name = "robin@example.test", gone = true)
        val choices = listOf(
            TeamRulePart("autogroup:member", "autogroup", name = "member"),
            TeamRulePart("group:sales", Sdk.SidecarTeamAccessGroup, name = "sales"),
            TeamRulePart("kim@example.test", "person", name = "kim@example.test"),
            TeamRulePart("198.18.4.20", Sdk.SidecarTeamAccessDevice, name = "Sam’s laptop", email = "sam@example.test"),
        )
        val ways = listOf("dial", "listen", "route", "publish", "read", "write", "ssh").map { TeamRuleWay(it, on = it == "dial") }
        val editor = TeamRuleEditorUi(
            id = 1, rowKey = "r2", name = "databases", note = "Read copies only", from = listOf(designGroup, robin), to = listOf(database5432), ways = ways,
            ports = listOf(TeamRulePart("tcp:5432", "port", name = "tcp:5432")), changed = true, canKeep = true,
        )
        val requestEditor = TeamRuleEditorUi(
            id = 4, rowKey = "r3", request = true, from = listOf(designGroup), to = listOf(database5432), ways = listOf(TeamRuleWay("ssh", on = true)),
            approvers = listOf(TeamRulePart("autogroup:admin", "autogroup", name = "admin")), approverCount = 2, maxDurationMillis = 4 * 60 * 60 * 1000,
            expiresMillis = SAVED_MILLIS, canKeep = true,
        )

        val alex = TeamSubject(memberId = ALEX, email = "alex@example.test", me = true)
        val sam = TeamSubject(memberId = SAM, email = "sam@example.test")
        val db = TeamSubject(memberId = KIM, email = "kim@example.test", deviceId = KIM, deviceName = "db-1")
        const val BEFORE = "{\"from\":[\"group:design\"],\"to\":[\"tag:db\"],\"allow\":[\"dial\"]}"
        const val AFTER = "{\"from\":[\"group:design\"],\"to\":[\"tag:db\"],\"allow\":[\"dial\"],\"ports\":[\"tcp:5432\"]}"
        val review = TeamRulesChangeUi(
            id = 5, changeId = CHANGE_EDITS, stateId = Sdk.SidecarTeamRulesStepConfirm, canConfirm = true,
            items = listOf(TeamChangeItem(MARK_CHANGED, before = BEFORE, after = AFTER), TeamChangeItem(MARK_REMOVED, before = BEFORE)),
            gains = listOf(TeamEffect("reach", listOf(sam, alex), whoCount = 5, to = listOf(db), ports = listOf("tcp:5432"))),
            loses = listOf(TeamEffect("route", listOf(sam), to = listOf(db)), TeamEffect("own", listOf(alex)), TeamEffect("tag", listOf(sam), what = gate), TeamEffect("approve", listOf(sam), what = database5432, ways = listOf("ssh")), TeamEffect("approve_own", listOf(alex), what = database5432, ways = listOf("dial"))),
            moreEffectCount = 3,
            people = listOf(TeamNamedPerson("kim@example.test", Sdk.SidecarTeamRoleMember, deviceCount = 2)),
            repoCount = 2,
        )
        val warned = review.copy(
            canConfirm = false, needsUnderstood = true,
            warnings = listOf(TeamWarning("you_lose"), TeamWarning("admins_lose", listOf(sam), subjectCount = 2), TeamWarning("outside", parts = listOf(robin))),
        )

        // it fits on one screen
        val small = TeamRulesChangeUi(
            id = 6, changeId = CHANGE_EDITS, stateId = Sdk.SidecarTeamRulesStepConfirm, canConfirm = true, items = listOf(TeamChangeItem(MARK_REMOVED, before = BEFORE)),
        )
        val others = small.copy(
            pending = listOf(TeamLeftOut(Sdk.SidecarTeamRecordVersions, sam), TeamLeftOut(Sdk.SidecarTeamRecordBridge, sam)),
            leftOut = listOf(TeamLeftOut(Sdk.SidecarTeamRecordServices, TeamSubject(memberId = KIM, email = "kim@example.test"))),
        )

        val people = listOf(
            TeamGroupPerson("p1", "alex@example.test", ALEX, me = true),
            TeamGroupPerson("p2", "robin@example.test", gone = true),
            TeamGroupPerson("p3", "kim@example.test", KIM, markId = MARK_ADDED),
            TeamGroupPerson("p5", "lee@example.test", LEE, addressId = ADDRESS_UNCONFIRMED),
            TeamGroupPerson("p4", "sam@example.test", SAM, markId = MARK_REMOVED),
        )
        val group = TeamGroupUi(
            read = content,
            role = TeamAccessChoice("group:design", Sdk.SidecarTeamAccessGroup, name = "design"),
            draft = TeamDraftUi(editCount = 2),
            people = KitWindow(people, KitNewest.First),
            choices = listOf(TeamRulePart("jo@example.test", "person", name = "jo@example.test"), TeamRulePart("lee@example.test", "person", name = "lee@example.test")),
            moreChoices = true,
        )
    }
}
