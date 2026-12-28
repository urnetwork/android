package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.TeamInvite
import com.bringyour.network.ui.account.team.TeamInvitesActions
import com.bringyour.network.ui.account.team.TeamInvitesFrame
import com.bringyour.network.ui.account.team.TeamInvitesUi
import com.bringyour.network.ui.account.team.TeamPersonFrame
import com.bringyour.network.ui.account.team.TeamPersonUi
import com.bringyour.network.ui.account.team.TeamRemovalContent
import com.bringyour.network.ui.account.team.TeamRemovalFirst
import com.bringyour.network.ui.account.team.TeamRemovalFoot
import com.bringyour.network.ui.account.team.TeamRemovalUi
import com.bringyour.network.ui.account.team.teamSuspendLines
import com.bringyour.network.ui.account.team.teamSuspendTitle
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.AccountTeam
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.DeviceApprovalFrame
import com.bringyour.network.ui.account.team.TeamAddActions
import com.bringyour.network.ui.account.team.TeamAddFrame
import com.bringyour.network.ui.account.team.TeamAccessChoice
import com.bringyour.network.ui.account.team.TeamAddContent
import com.bringyour.network.ui.account.team.TeamAddFoot
import com.bringyour.network.ui.account.team.TeamAddFormUi
import com.bringyour.network.ui.account.team.TeamKeyFields
import com.bringyour.network.ui.account.team.TeamAddUi
import com.bringyour.network.ui.account.team.TeamAuditActions
import com.bringyour.network.ui.account.team.TeamAuditDetails
import com.bringyour.network.ui.account.team.TeamAuditEvent
import com.bringyour.network.ui.account.team.TeamAuditFrame
import com.bringyour.network.ui.account.team.TeamAuditParty
import com.bringyour.network.ui.account.team.TeamAuditUi
import com.bringyour.network.ui.account.team.TeamAuthKey
import com.bringyour.network.ui.account.team.TeamAuthKeysFrame
import com.bringyour.network.ui.account.team.TeamChargesChange
import com.bringyour.network.ui.account.team.TeamChargesUi
import com.bringyour.network.ui.account.team.TeamDeletionQuestion
import com.bringyour.network.ui.account.team.TeamDeletionUi
import com.bringyour.network.ui.account.team.TeamLeaveContent
import com.bringyour.network.ui.account.team.TeamLeaveFoot
import com.bringyour.network.ui.account.team.TeamLeaveUi
import com.bringyour.network.ui.account.team.TeamRefusal
import com.bringyour.network.ui.account.team.teamLeaveTitle
import com.bringyour.network.ui.account.team.TeamDomain
import com.bringyour.network.ui.account.team.TeamDomainFrame
import com.bringyour.network.ui.account.team.TeamDomainRecord
import com.bringyour.network.ui.account.team.TeamDomainsActions
import com.bringyour.network.ui.account.team.TeamDomainsFrame
import com.bringyour.network.ui.account.team.TeamDomainsUi
import com.bringyour.network.ui.account.team.TeamEntry
import com.bringyour.network.ui.account.team.TeamJoinActions
import com.bringyour.network.ui.account.team.TeamJoinFrame
import com.bringyour.network.ui.account.team.TeamJoinUi
import com.bringyour.network.ui.account.team.TeamLate
import com.bringyour.network.ui.account.team.TeamNetwork
import com.bringyour.network.ui.account.team.TeamNetworksActions
import com.bringyour.network.ui.account.team.TeamNetworksFrame
import com.bringyour.network.ui.account.team.TeamOverviewActions
import com.bringyour.network.ui.account.team.TeamOverviewFrame
import com.bringyour.network.ui.account.team.TeamOwnKeysUi
import com.bringyour.network.ui.account.team.TeamPeopleActions
import com.bringyour.network.ui.account.team.TeamPeopleFrame
import com.bringyour.network.ui.account.team.TeamPeopleUi
import com.bringyour.network.ui.account.team.TeamPerson
import com.bringyour.network.ui.account.team.TeamProvider
import com.bringyour.network.ui.account.team.TeamSeats
import com.bringyour.network.ui.account.team.TeamSection
import com.bringyour.network.ui.account.team.TeamSignInActions
import com.bringyour.network.ui.account.team.TeamSignInFrame
import com.bringyour.network.ui.account.team.TeamSignInKeyUi
import com.bringyour.network.ui.account.team.TeamSignInKeysUi
import com.bringyour.network.ui.account.team.TeamSignInUi
import com.bringyour.network.ui.account.team.TeamUi
import com.bringyour.network.ui.account.team.TeamWaitingActions
import com.bringyour.network.ui.account.team.TeamWaitingDevice
import com.bringyour.network.ui.account.team.TeamWaitingFrame
import com.bringyour.network.ui.account.team.TeamWaitingRequest
import com.bringyour.network.ui.account.team.TeamWaitingRequestFrame
import com.bringyour.network.ui.account.team.TeamWaitingUi
import com.bringyour.network.ui.account.team.TeamWaits
import com.bringyour.network.ui.account.team.TeamWay
import com.bringyour.network.ui.account.team.teamRowTitle
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.bringyour.network.ui.account.team.TeamPlanSeats
import com.bringyour.network.ui.account.team.TeamPlanUi
import com.bringyour.network.ui.account.team.TeamSeatChange
import com.bringyour.network.ui.bot.balance.PlanButton
import com.bringyour.network.ui.bot.balance.PlanPurchase

/** Team's pages under the Account tab, each drawn from the state a controller gives, with made-up people. */
class TeamScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnersTeam() = capture("team-overview-compact") { TeamOverviewFrame(owners(), host, selected = null, overview, onBack = {}) }

    // the sdk names every row of the role, and one this app doesn't know is never another's name
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRowWithoutAPageStaysOut() {
        assertNull(teamRowTitle("made_up_row"))
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                TeamOverviewFrame(owners(), host, selected = null, overview, onBack = {})
            }
        }
        compose.onNodeWithText("OAuth clients").assertExists()
        compose.onNodeWithText("Billing").assertDoesNotExist()
        compose.onNodeWithText("made_up_row").assertDoesNotExist()
    }

    // a payment that failed is not first learned on the plan's own page: the row that opens it says so, once it is read
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aFailedPaymentStandsInTheRowOfThePlan() {
        val billing = owners().copy(sections = listOf(TeamSection(Sdk.SidecarTeamSectionSettings, listOf(entry(Sdk.SidecarTeamRowBilling)))))
        val due = TeamPlanUi(
            read = PageRead(KitShown(KitBody.Content)), team = true, planOn = true, subscriptions = emptyList(),
            seats = TeamPlanSeats(paid = 3, used = 3, next = 3, waitingCount = 2, neededSeats = 5, addReasonId = "", removeReasonId = "", least = 3, most = 9),
            terms = emptyList(), notes = emptyList(), buySeats = 0, buySeatsLeast = 0, buySeatsMost = 0, button = PlanButton(),
            purchase = PlanPurchase(), purchaseMessage = "", change = TeamSeatChange(), manageState = "", handoffs = emptyList(), paymentDue = true,
        )
        var plan by mutableStateOf<TeamPlanUi?>(due)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                TeamOverviewFrame(billing, host, selected = null, overview, onBack = {}, plan = plan)
            }
        }
        compose.onNodeWithText("Billing").assertExists()
        compose.onNodeWithText("The last payment failed", substring = true).assertExists()
        compose.onNodeWithText("Waiting for a seat: 2", substring = true).assertExists()
        for (quiet in listOf(null, due.copy(read = PageRead(KitShown(KitBody.Failed))), due.copy(paymentDue = false))) {
            compose.runOnIdle { plan = quiet }
            compose.onNodeWithText("The last payment failed", substring = true).assertDoesNotExist()
        }
    }

    // nor is something that waits for the person, whose id this app doesn't know, somebody's device
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAttentionWithoutAPageStaysOut() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                TeamOverviewFrame(owners().copy(attention = listOf(TeamWaits("made_up", 2))), host, selected = null, overview, onBack = {})
            }
        }
        compose.onNodeWithText("Example Team").assertExists()
        compose.onNodeWithText("Waiting for approval", substring = true).assertDoesNotExist()
    }

    // an invited person's first device: the Team is there, and the device isn't in it yet (TM2)
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNewcomersTeam() = capture("team-overview-newcomer-compact") {
        TeamOverviewFrame(
            owners().copy(
                roleId = Sdk.SidecarTeamRoleMember,
                seats = null,
                attention = emptyList(),
                sections = listOf(
                    TeamSection(Sdk.SidecarTeamSectionPeople, listOf(entry(Sdk.SidecarTeamRowDevices, 1))),
                    TeamSection(Sdk.SidecarTeamSectionAccess, listOf(entry(Sdk.SidecarTeamRowAuthKeys))),
                ),
                showAdd = false,
                showServices = false,
                showDelete = false,
            ),
            SidecarHostState.Waiting(Sdk.SidecarWaitingByAdmin),
            selected = null,
            overview,
            onBack = {},
        )
    }

    // a person who is no admin has their own rows, and no more
    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumMembersTeam() = capture("team-overview-member-medium") {
        TeamOverviewFrame(
            owners().copy(
                roleId = Sdk.SidecarTeamRoleMember,
                seats = null,
                attention = emptyList(),
                sections = listOf(
                    TeamSection(Sdk.SidecarTeamSectionPeople, listOf(entry(Sdk.SidecarTeamRowDevices, 2), entry(Sdk.SidecarTeamRowWaiting))),
                    TeamSection(Sdk.SidecarTeamSectionAccess, listOf(entry(Sdk.SidecarTeamRowAuthKeys))),
                    TeamSection(Sdk.SidecarTeamSectionSettings, listOf(entry(Sdk.SidecarTeamRowCharges))),
                ),
                // the Team pays, and they can't change it
                charges = TeamChargesUi(allowed = true, reasonId = Sdk.SidecarTeamNotRole, change = null),
                showAdd = false,
                showServices = false,
                showDelete = false,
            ),
            host,
            selected = null,
            overview,
            onBack = {},
        )
    }

    // what turning it off does is said before it is done, and that it takes a while after (decision 1145)
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamStopsPaying() = capture("team-charges-off-compact") {
        DialogOver(page = { TeamOverviewFrame(settings(TeamChargesUi(allowed = true, reasonId = "", change = null)), host, selected = null, overview, onBack = {}) }) {
            KitConfirmContent(
                title = stringResource(R.string.team_charges_off_title),
                body = stringResource(R.string.team_charges_off_effect),
                confirm = KitAction(stringResource(R.string.turn_off), danger = true, onClick = {}),
                onDismiss = {},
            )
        }
    }

    // members' own provider keys (decision 1210): on for the providers that the rules allow, and the question before it is off
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamStopsOwnKeys() = capture("team-own-keys-off-compact") {
        DialogOver(page = { TeamOverviewFrame(ownKeys(""), host, selected = null, overview, onBack = {}) }) {
            KitConfirmContent(
                title = stringResource(R.string.team_own_keys_off_title),
                body = stringResource(R.string.team_own_keys_off_effect),
                confirm = KitAction(stringResource(R.string.turn_off), danger = true, onClick = {}),
                onDismiss = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactOwnKeysOnAnotherDevice() = capture("team-own-keys-elsewhere-large-de") {
        TeamOverviewFrame(ownKeys(Sdk.SidecarTeamNotHere), host, selected = null, overview, onBack = {})
    }

    // one that couldn't be read is neither on nor off, and says nothing of the rules
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun ownKeysThatWereNotReadShowNoSwitch() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                TeamOverviewFrame(ownKeys(Sdk.SidecarTeamNotUnread), host, selected = null, overview, onBack = {})
            }
        }
        compose.onNodeWithText("Members’ own provider keys").assertExists()
        compose.onNodeWithText("Your team’s rules allow keys of some providers only.", substring = true).assertDoesNotExist()
    }

    private fun ownKeys(reasonId: String) = owners().copy(
        attention = emptyList(),
        sections = listOf(TeamSection(Sdk.SidecarTeamSectionSettings, listOf(entry(Sdk.SidecarTeamRowAuditLog), entry(Sdk.SidecarTeamRowOwnKeys)))),
        showServices = false,
        ownKeys = TeamOwnKeysUi(allowed = true, some = true, reasonId = reasonId, change = null),
    )

    // what is lost for good stands under the question, before the name is typed (decision 1167)
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactDeleteTeam() = capture("team-delete-compact") {
        TeamOverviewFrame(settings(TeamChargesUi(allowed = true, reasonId = "", change = null)), host, selected = null, overview, onBack = {})
        TeamDeletionQuestion(
            TeamDeletionUi(1, Sdk.SidecarTeamStepConfirm, "00000000-0000-4000-8000-000000000001", "Example Team", canConfirm = false, error = null),
            needsBackup = false, onBackUp = {}, onName = {}, onCancel = {}, onConfirm = {},
        )
    }

    // a person's own leaving (decision 1431): what ends and what stays, for a member
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactLeaveTeam() = capture("team-leave-compact") { Leaving(leaving) }

    // an admin with changes that wait for them, on the device that alone holds the Team's payout key
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAdminLeavesTeam() = capture("team-leave-admin-compact") {
        Leaving(leaving.copy(signsForAdmins = true, waitingCount = 2), needsBackup = true)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactLastOwnerStays() = capture("team-leave-last-owner-compact") {
        Leaving(leaving.copy(signsForAdmins = true, canConfirm = false, error = TeamRefusal(Sdk.SidecarTeamErrorLastOwner, "")))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactLeavingWithALostAnswer() = capture("team-leave-unknown-compact") {
        Leaving(leaving.copy(stateId = Sdk.SidecarTeamStepUnknown, canConfirm = false, error = TeamRefusal(Sdk.SidecarTeamErrorUnknown, "")))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun compactLeaveTeamLargeFont() = capture("team-leave-large-font-compact") { Leaving(leaving.copy(signsForAdmins = true, waitingCount = 1)) }

    private val leaving = TeamLeaveUi(
        id = 1, stateId = Sdk.SidecarTeamStepConfirm, networkId = "00000000-0000-4000-8000-000000000001", networkName = "Example Team",
        signsForAdmins = false, waitingCount = 0, canConfirm = true, error = null,
    )

    @Composable
    private fun Leaving(leave: TeamLeaveUi, needsBackup: Boolean = false) = SheetOver(
        page = {
            val member = owners().copy(attention = emptyList(), sections = emptyList(), showAdd = false, showServices = false, showDelete = false)
            TeamOverviewFrame(member, host, selected = null, overview, onBack = {})
        },
        sheet = {
            val asked = rememberKitAsked(leave.toString())
            KitSheetContent(teamLeaveTitle(leave), foot = { TeamLeaveFoot(leave, asked.read, {}, {}, {}) }, asked = asked) {
                TeamLeaveContent(leave, needsBackup, onBackUp = {})
            }
        },
    )

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactTeamPaysNoMoreRtl() = capture("team-charges-stopped-large-rtl") {
        val done = TeamChargesChange(id = 1, stateId = Sdk.SidecarTeamStepDone, error = null)
        TeamOverviewFrame(settings(TeamChargesUi(allowed = false, reasonId = "", change = done)), host, selected = null, overview, onBack = {})
    }

    // a Team whose page is short enough to show its last section
    private fun settings(charges: TeamChargesUi) = owners().copy(
        attention = emptyList(),
        sections = listOf(TeamSection(Sdk.SidecarTeamSectionSettings, listOf(entry(Sdk.SidecarTeamRowAuditLog), entry(Sdk.SidecarTeamRowCharges)))),
        showServices = false,
        charges = charges,
    )

    // A4: what the Team plan adds. No store sells it yet, so no price and no button
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactPersonalNetwork() = capture("team-plan-compact") {
        TeamOverviewFrame(
            owners().copy(
                accountId = Sdk.SidecarTeamAccountPersonal, showJoin = true, seats = null, attention = emptyList(), sections = emptyList(),
                showAdd = false, showServices = false, showLeave = false, showDelete = false,
            ),
            host,
            selected = null,
            overview,
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumDirectoryRefusal() = capture("team-people-refused-medium") {
        TeamPeopleFrame(people(KitBody.NotAllowed, emptyList()), host, object : TeamPeopleActions {}, onBack = {})
    }

    /** How the Team's admins stand, over the removals that wait and over the people (owner decision 1446). */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOneAdminLeft() = capture("team-admins-one-left-compact") {
        TeamOverviewFrame(
            owners().copy(attention = listOf(TeamWaits(Sdk.SidecarTeamAttentionRemovals, 1)), adminsStandingId = Sdk.SidecarTeamAdminsOneLeft),
            host, selected = null, overview, onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAdminsShort() = capture("team-people-admins-short-compact") {
        val suspended = TeamPerson(SAM, "sam@example.test", Sdk.SidecarTeamRoleAdmin, roleSigned = true, pending = false, me = false, suspended = true)
        TeamPeopleFrame(
            people(KitBody.Content, listOf(suspended)).copy(adminsStandingId = Sdk.SidecarTeamAdminsShort), host, object : TeamPeopleActions {}, onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSuspendedPerson() = capture("team-person-suspended-compact") {
        val suspended = TeamPerson(SAM, "sam@example.test", Sdk.SidecarTeamRoleMember, roleSigned = false, pending = false, me = false, suspended = true)
        TeamPersonFrame(
            people(KitBody.Content, listOf(suspended)).copy(person = TeamPersonUi(suspended, removeReasonId = "", canRestore = true)),
            host, object : TeamPeopleActions {}, onBack = {},
        )
    }

    private val waitingRemoval by lazy {
        TeamRemovalUi(
            id = 1, memberId = SAM, email = "sam@example.test", stateId = Sdk.SidecarTeamStepFailed, signaturesNeeded = 2, deviceCount = 1, agentCount = 0,
            projectCount = 0, signatureId = "", keyStillAdmits = false, error = TeamRefusal(Sdk.SidecarTeamErrorAdminsUnsigned, ""), canSuspend = true,
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRemovalThatWaits() = capture("team-remove-waits-compact") {
        SheetOver(page = { TeamPeopleFrame(people(KitBody.Content, emptyList()), host, object : TeamPeopleActions {}, onBack = {}) }) {
            KitSheetContent(stringResource(R.string.team_remove), foot = { TeamRemovalFoot(waitingRemoval, object : TeamPeopleActions {}) }) {
                TeamRemovalContent(waitingRemoval, listOf(TeamRemovalFirst(ALEX, "alex@example.test")), object : TeamPeopleActions {})
            }
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun compactSuspendQuestion() = capture("team-suspend-rtl") {
        DialogOver(page = { TeamPeopleFrame(people(KitBody.Content, emptyList()), host, object : TeamPeopleActions {}, onBack = {}) }) {
            KitConfirmContent(
                title = teamSuspendTitle(waitingRemoval.email),
                body = teamSuspendLines(),
                confirm = KitAction(stringResource(R.string.team_suspend), danger = true) {},
                onDismiss = {},
            )
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedDirectory() = capture("team-people-expanded") {
        TeamPeopleFrame(
            people(
                KitBody.Content,
                listOf(
                    TeamPerson(ALEX, "alex@example.test", Sdk.SidecarTeamRoleOwner, roleSigned = true, pending = false, me = true),
                    TeamPerson(SAM, "sam@example.test", Sdk.SidecarTeamRoleMember, roleSigned = false, pending = true, me = false),
                    TeamPerson(KIM, "", Sdk.SidecarTeamRoleMember, roleSigned = false, pending = false, me = false),
                ),
            ),
            host,
            object : TeamPeopleActions {},
            onBack = {},
        )
    }

    private fun waiting(key: String, email: String, reasonId: String = "", mine: Boolean = false) = TeamWaitingDevice(
        key = key, memberId = SAM, memberEmail = email, mine = mine, raisedMillis = 0, signatures = 0, signaturesNeeded = 1, reasonId = reasonId,
    )

    private fun request(groups: List<String>) = TeamWaitingRequest(
        id = 1, device = waiting(KIM, "sam@example.test"), safetyNumber = groups, canApprove = true, readsId = "", mismatch = false, canRefuse = true,
        sending = false, error = null,
    )

    private val number = (1..12).map { it.toString().padStart(5, '0') }

    // an invited person's first device: the yes lets them into the Team too
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactInvitedDevice() = capture("team-waiting-invited-compact") {
        val invited = waiting(KIM, "sam@example.test").copy(invited = true, invitedEmail = "sam@example.test", givesRoleId = Sdk.SidecarTeamRoleMember)
        TeamWaitingRequestFrame(request(number).copy(device = invited), object : TeamWaitingActions {}, onBack = {})
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOpenInvites() = capture("team-invites-compact") {
        TeamInvitesFrame(
            TeamInvitesUi(
                content,
                listOf(
                    TeamInvite("i1", "kim@example.test", Sdk.SidecarTeamRoleMember, mine = true, expireMillis = 1_800_000_000_000),
                    TeamInvite("i2", "lee@example.test", Sdk.SidecarTeamRoleAdmin, inviterEmail = "sam@example.test", expireMillis = 1_800_000_000_000),
                ),
                more = true,
            ),
            host, object : TeamInvitesActions {}, onBack = {},
        )
    }

    // the person's own new device, as Other devices opens it
    private fun own(readsId: String) = request(number).copy(device = waiting(KIM, "", mine = true), readsId = readsId)

    private fun ownDevice(name: String, ui: TeamWaitingUi) = capture(name) { DeviceApprovalFrame(ui, host, object : TeamWaitingActions {}, onBack = {}) }

    private fun open(request: TeamWaitingRequest) = TeamWaitingUi(content, window(emptyList()), request)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnDevice() = ownDevice("team-waiting-own-compact", open(own(Sdk.SidecarTeamDeviceReadsAll)))

    // what the site's code can do stands whole before the yes
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnBrowser() {
        val browser = own(Sdk.SidecarTeamDeviceReadsAll)
        ownDevice(
            "team-waiting-own-browser-compact",
            open(browser.copy(device = browser.device.copy(browser = true), browserNoteId = "does_admit_browser", browserNoteText = "This is a browser.")),
        )
    }

    // "It doesn't match" warns, and says that nothing was refused
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnDeviceMismatch() =
        ownDevice("team-waiting-mismatch-compact", open(own(Sdk.SidecarTeamDeviceReadsAll).copy(canApprove = false, mismatch = true)))

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumOwnDeviceAdmitted() = ownDevice(
        "team-waiting-admitted-medium",
        open(own("").copy(device = waiting(KIM, "", Sdk.SidecarTeamWaitingAdmitted, mine = true), safetyNumber = emptyList(), canApprove = false)),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWaiting() = capture("team-waiting-compact") {
        TeamWaitingFrame(
            TeamWaitingUi(
                content,
                window(
                    listOf(
                        waiting(SAM, "sam@example.test"),
                        waiting(ALEX, "alex@example.test", mine = true).copy(browser = true),
                        waiting(KIM, "kim@example.test", Sdk.SidecarTeamWaitingNoNumber),
                    ),
                ),
                approvedId = Sdk.SidecarTeamApprovedColleague,
            ),
            host,
            object : TeamWaitingActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWaitingRequest() = capture("team-waiting-request-compact") {
        TeamWaitingRequestFrame(request(number), object : TeamWaitingActions {}, onBack = {})
    }

    // the number is compared by eye with the other device's: whole, on three lines, left to right in every language
    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactWaitingLargeTextRtl() {
        val groups = number
        capture("team-waiting-large-rtl") {
            TeamWaitingRequestFrame(request(groups), object : TeamWaitingActions {}, onBack = {})
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(groups.first(), substring = true) and hasText(groups.last(), substring = true), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
        val layout = results.single()
        val number = layout.layoutInput.text
        assertEquals(3, layout.lineCount)
        for (line in 0 until layout.lineCount) {
            val offsets = (layout.getLineStart(line) until layout.getLineEnd(line, visibleEnd = true)).filter { number[it].isDigit() }
            assertEquals(20, offsets.size)
            assertTrue("Safety digits on line ${line + 1} must read left to right", offsets.zipWithNext().all { (a, b) ->
                layout.getBoundingBox(a).left < layout.getBoundingBox(b).left
            })
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWaysIn() = capture("team-admin-add-compact") { TeamAddFrame(add(), host, object : TeamAddActions {}, onBack = {}) }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumWaysInLargeTextRtl() = capture("team-admin-add-medium-rtl") { TeamAddFrame(add(), host, object : TeamAddActions {}, onBack = {}) }

    /** A key that lets devices in says what that means under its switch, wherever the switch is on. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aKeyThatLetsDevicesIn() = capture("team-key-lets-in-compact") {
        val actions = object : TeamAddActions {}
        val form = TeamAddFormUi(
            id = 1, wayId = Sdk.SidecarTeamWayAuthKey, stateId = Sdk.SidecarTeamStepEdit, email = "", emailErrorId = "", roleId = "", roles = emptyList(),
            expireDays = 0, expireDaysChoices = emptyList(), seatsFull = false, uses = 10, usesErrorId = "", expireSeconds = 30L * 24 * 60 * 60,
            expireSecondsChoices = listOf(1L, 30L, 90L).map { it * 24 * 60 * 60 }, ephemeral = false,
            key = TeamKeyFields(name = "Build servers", role = servers, roles = listOf(servers), preApproved = true),
            scopes = emptyList(), chosenScopes = emptySet(), canSend = true, sendReasonId = "", secret = "", clientId = "", expireMillis = 0, error = null,
        )
        SheetOver(page = { TeamAuthKeysFrame(add(), host, actions, onBack = {}) }) {
            KitSheetContent(stringResource(R.string.team_auth_keys), foot = { TeamAddFoot(form, actions) }) { TeamAddContent(form, actions) }
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeightAuthKeys() = capture("team-admin-keys-compact-height") {
        TeamAuthKeysFrame(add(), host, object : TeamAddActions {}, onBack = {})
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedDomains() = capture("team-admin-domain-expanded") {
        TeamDomainsFrame(domains(), host, object : TeamDomainsActions {}, onBack = {})
    }

    // one domain: whether the network holds it, its records to copy, and its mail
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactDomain() = capture("team-domain-compact") {
        val domains = domains()
        TeamDomainFrame(domains, domains.domains.first(), host, object : TeamDomainsActions {}, onBack = {})
    }

    // TM2: joining from the invitation, before and after
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactJoin() = capture("team-join-compact") {
        TeamJoinFrame(join(), TextFieldValue("ur-invite-example"), object : TeamJoinActions {}, onBack = {})
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactJoined() = capture("team-joined-compact") {
        TeamJoinFrame(
            join().copy(stateId = Sdk.SidecarTeamStepDone, canJoin = false, roleId = Sdk.SidecarTeamRoleMember),
            TextFieldValue(),
            object : TeamJoinActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactJoinedWithoutASeat() = capture("team-joined-no-seat-german-compact") {
        TeamJoinFrame(
            join().copy(stateId = Sdk.SidecarTeamStepDone, canJoin = false, roleId = Sdk.SidecarTeamRoleBillingAdmin, waitingForSeat = true),
            TextFieldValue(),
            object : TeamJoinActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumJoinRefusedLargeTextRtl() = capture("team-join-refused-medium-rtl") { JoinRefused() }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun compactJoinRefusedLargestTextRtl() = capture("team-join-refused-largest-rtl") { JoinRefused() }

    @Composable
    private fun JoinRefused() = TeamJoinFrame(
        join().copy(addresses = emptyList(), signInReasonId = Sdk.SidecarTeamJoinNoAddress, inviteErrorId = Sdk.SidecarTeamFieldInvalid, canJoin = false),
        TextFieldValue("example"),
        object : TeamJoinActions {},
        onBack = {},
    )

    // A3: the person's networks, this device's marked
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNetworks() = capture("team-networks-compact") {
        TeamNetworksFrame(
            owners().copy(
                networksRead = content,
                networks = listOf(
                    TeamNetwork("1", "Example Team", Sdk.SidecarTeamRoleOwner, "team", current = true),
                    TeamNetwork("2", "alex", Sdk.SidecarTeamRoleOwner, "free", current = false),
                ),
            ),
            host,
            object : TeamNetworksActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumIdentityProvider() = capture("team-admin-idp-medium") {
        TeamSignInFrame(
            TeamSignInUi(
                content,
                listOf(TeamProvider("1", "https://id.example.test", "urnetwork", Sdk.SidecarTeamAuthPrivateKeyJwt, used = true, canRenew = false)),
                required = true, syncOn = true, syncUrl = "https://scim.example.test/v2", changeReasonId = "",
                form = null, sync = null, accessDays = null, late = TeamLate(emptyList(), more = false, reasonId = ""), change = null, groupsWaitingCount = 3,
            ),
            host,
            object : TeamSignInActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSignInKey() = capture("team-admin-idp-key-compact") {
        val made = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        TeamSignInFrame(
            TeamSignInUi(
                content,
                listOf(TeamProvider("1", "https://id.example.test", "urnetwork", Sdk.SidecarTeamAuthPrivateKeyJwt, used = true, canRenew = false)),
                required = true, syncOn = null, syncUrl = "", changeReasonId = "",
                form = null, sync = null, accessDays = null, late = TeamLate(emptyList(), more = false, reasonId = ""), change = null,
                keys = TeamSignInKeysUi(
                    shown = true, url = "https://keys.example.test/k/7f3a",
                    keys = listOf(
                        TeamSignInKeyUi("1", Sdk.SidecarTeamKeyUsed, made, 0, "-"),
                        TeamSignInKeyUi("2", Sdk.SidecarTeamKeyNext, made, 0, "-", canUse = true),
                    ),
                ),
            ),
            host,
            object : TeamSignInActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAuditLog() = capture("team-audit-compact") {
        TeamAuditFrame(
            TeamAuditUi(
                content,
                window(
                    listOf(
                        audit("6", Sdk.SidecarTeamAuditRolesChanged, "config.admin_set", TeamAuditParty("sidecar", ALEX, "")),
                        audit("5", Sdk.SidecarTeamAuditAuthKeyCreated, "auth_key.create", sam, TeamAuditParty("auth_key", KIM, "")),
                        // one this app doesn't know has the server's word
                        audit("4", "", "member.role_set", alex, sam),
                        removed,
                        audit("2", Sdk.SidecarTeamAuditDomainDropped, "domain.drop", TeamAuditParty("system", "", ""), day = Sdk.SidecarDayYesterday),
                        audit(
                            "1", Sdk.SidecarTeamAuditCertificateChanged, "tls.custom", TeamAuditParty("system", "", ""),
                            day = Sdk.SidecarDayYesterday, result = "tls_custom_queue_stalled",
                        ),
                    ),
                ),
                webhooksRead = content, webhooks = emptyList(), webhooksReasonId = "", webhooksFull = false, change = null,
            ),
            host,
            object : TeamAuditActions {},
            onBack = {},
        )
    }

    // an event opened: whole ids, and the server's own words
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactAuditEvent() = capture("team-audit-event-compact") {
        SheetOver(
            page = {
                TeamAuditFrame(
                    TeamAuditUi(
                        content, window(listOf(removed)),
                        webhooksRead = null, webhooks = emptyList(), webhooksReasonId = "", webhooksFull = false, change = null,
                    ),
                    host,
                    object : TeamAuditActions {},
                    onBack = {},
                )
            },
            sheet = { KitSheetContent("Person removed") { TeamAuditDetails(removed) } },
        )
    }

    // no Sidecar on this device yet: the page says so, and asks for nothing
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamBeforeTheHost() = capture("team-overview-unavailable-compact") {
        TeamOverviewFrame(null, SidecarHostState.Unavailable("not_preview"), selected = null, overview, onBack = {})
    }

    private val host = SidecarHostState.Online
    private val content = PageRead(KitShown(KitBody.Content))
    private val overview = object : TeamOverviewActions {}

    // long enough ago that its words don't change while the test runs
    private val hour = System.currentTimeMillis() - 90 * 60 * 1000
    // its time is told, and its day is the group's
    private val noon = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val alex = TeamAuditParty("user", ALEX, "alex@example.test")
    private val sam = TeamAuditParty("user", SAM, "sam@example.test")
    private val removed = audit("3", Sdk.SidecarTeamAuditPersonRemoved, "member.remove", alex, TeamAuditParty("member", KIM, ""))

    private fun audit(
        key: String,
        wordId: String,
        actionId: String,
        actor: TeamAuditParty,
        target: TeamAuditParty = TeamAuditParty("network", "", ""),
        day: String = Sdk.SidecarDayToday,
        result: String = "ok",
    ) = TeamAuditEvent(
        key, noon, wordId, actor, actionId, target, targetShown = target.id.isNotEmpty(), resultId = result, resultTold = result == "ok", group = day,
    )

    private fun join() = TeamJoinUi(
        content, addresses = listOf("alex@example.test"), networkName = "alex", signInReasonId = "", inviteErrorId = "", canJoin = true,
        stateId = "", error = null, roleId = "", waitingForSeat = false, opening = null,
    )

    private fun domains() = TeamDomainsUi(
        content,
        listOf(
            TeamDomain(
                "example.test", Sdk.SidecarTeamDomainVerified, hour, 0,
                listOf(TeamDomainRecord(Sdk.SidecarTeamRecordOwnership, "TXT", "_urnetwork.example.test", "ur-verify=0000")),
                recordsUnread = false, mailWayId = Sdk.SidecarTeamMailZone, mailWayIds = listOf(Sdk.SidecarTeamMailZone, Sdk.SidecarTeamMailNames), zoneSet = true,
            ),
            TeamDomain("new.example.test", Sdk.SidecarTeamDomainMissing, 0, 0, emptyList(), recordsUnread = false),
        ),
        whole = true, changeReasonId = "", full = false, form = null, check = null, removal = null,
    )

    private fun entry(id: String, count: Long? = null, reasonId: String = "") =
        TeamEntry(id, count, countOver = false, enabled = reasonId.isEmpty(), reasonId = reasonId)

    private fun owners() = TeamUi(
        read = content,
        accountId = Sdk.SidecarTeamAccountMember,
        networkName = "Example Team",
        roleId = Sdk.SidecarTeamRoleOwner,
        tierId = "team",
        seats = TeamSeats(paid = 5, used = 3),
        attention = listOf(TeamWaits(Sdk.SidecarTeamAttentionWaiting, 1)),
        sections = listOf(
            TeamSection(
                Sdk.SidecarTeamSectionPeople,
                // who waits is in the card alone
                listOf(entry(Sdk.SidecarTeamRowPeople, 3), entry(Sdk.SidecarTeamRowDevices, 7)),
            ),
            TeamSection(
                Sdk.SidecarTeamSectionAccess,
                listOf(
                    entry(Sdk.SidecarTeamRowAuthKeys),
                    entry(Sdk.SidecarTeamRowOauthClients),
                    entry(Sdk.SidecarTeamRowRoles),
                    entry(Sdk.SidecarTeamRowAccessRules),
                    // one that a newer sdk has and this app has no page for
                    entry("made_up_row"),
                ),
            ),
            TeamSection(
                Sdk.SidecarTeamSectionSettings,
                listOf(
                    entry(Sdk.SidecarTeamRowIdentityProvider),
                    entry(Sdk.SidecarTeamRowCustomDomain),
                    entry(Sdk.SidecarTeamRowAuditLog),
                    entry(Sdk.SidecarTeamRowCharges),
                ),
            ),
        ),
        charges = TeamChargesUi(allowed = true, reasonId = "", change = null),
        showAdd = true,
        addReasonId = "",
        showJoin = false,
        showServices = true,
        showLeave = true,
        showDelete = true,
        deleteReasonId = "",
        deletion = null,
        networksRead = null,
        networks = emptyList(),
        networksMore = false,
        networksClosed = emptyList(),
        switch = null,
    )

    // the controller of a page that was away for long begins anew: the words that stand in the field are searched for again
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSearchForPeopleOutlivesALongAbsence() {
        val asked = mutableListOf<String>()
        val ui = mutableStateOf(people(KitBody.Content, emptyList()).copy(showSearch = true))
        val actions = object : TeamPeopleActions {
            override fun search(query: String) {
                asked += query
                ui.value = ui.value.copy(query = query)
            }
        }
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { TeamPeopleFrame(ui.value, host, actions, onBack = {}) }
        }
        compose.onNode(hasSetTextAction()).performTextInput("kim")
        compose.waitForIdle()
        assertEquals(listOf("kim"), asked)
        ui.value = ui.value.copy(query = "")
        compose.waitForIdle()
        assertEquals(listOf("kim", "kim"), asked)
    }

    private fun people(body: KitBody, people: List<TeamPerson>) = TeamPeopleUi(
        PageRead(KitShown(body)), window(people), showSearch = false, query = "", owedMemberIds = emptyList(), person = null, removal = null,
    )

    private val servers = TeamAccessChoice("tag:servers", Sdk.SidecarTeamAccessTag, name = "servers")

    private fun add() = TeamAddUi(
        read = content,
        ways = listOf(
            TeamWay(Sdk.SidecarTeamWayInvite, ""),
            TeamWay(Sdk.SidecarTeamWayAuthKey, ""),
            TeamWay(Sdk.SidecarTeamWayOauthClient, ""),
            TeamWay(Sdk.SidecarTeamWayWaiting, ""),
        ),
        waiting = 1,
        keysRead = content,
        keys = listOf(
            TeamAuthKey("key-1", mine = true, uses = 1, maxUses = 5, expireMillis = 0, ephemeral = false, revokeReasonId = ""),
            TeamAuthKey(
                "key-2", mine = false, uses = 0, maxUses = 10, expireMillis = 0, ephemeral = true, revokeReasonId = "", name = "Build servers", role = servers,
                preApproved = true, admitsUntilMillis = hour, letInLeft = 10,
            ),
        ),
        clientsRead = content,
        clients = emptyList(),
        form = null,
        end = null,
    )

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private fun capture(name: String, page: @Composable () -> Unit) {
        viewModels.account.setLoginMode(LoginMode.Authenticated)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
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
    }
}
