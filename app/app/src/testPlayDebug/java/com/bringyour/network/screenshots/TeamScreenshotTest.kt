package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.AccountTeam
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.TeamAddActions
import com.bringyour.network.ui.account.team.TeamAddFrame
import com.bringyour.network.ui.account.team.TeamAddUi
import com.bringyour.network.ui.account.team.TeamAuditActions
import com.bringyour.network.ui.account.team.TeamAuditEvent
import com.bringyour.network.ui.account.team.TeamAuditFrame
import com.bringyour.network.ui.account.team.TeamAuditUi
import com.bringyour.network.ui.account.team.TeamAuthKey
import com.bringyour.network.ui.account.team.TeamAuthKeysFrame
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
import com.bringyour.network.ui.account.team.TeamNetwork
import com.bringyour.network.ui.account.team.TeamNetworksActions
import com.bringyour.network.ui.account.team.TeamNetworksFrame
import com.bringyour.network.ui.account.team.TeamOverviewActions
import com.bringyour.network.ui.account.team.TeamOverviewFrame
import com.bringyour.network.ui.account.team.TeamPeopleActions
import com.bringyour.network.ui.account.team.TeamPeopleFrame
import com.bringyour.network.ui.account.team.TeamPeopleUi
import com.bringyour.network.ui.account.team.TeamPerson
import com.bringyour.network.ui.account.team.TeamProvider
import com.bringyour.network.ui.account.team.TeamSeats
import com.bringyour.network.ui.account.team.TeamSection
import com.bringyour.network.ui.account.team.TeamSignInActions
import com.bringyour.network.ui.account.team.TeamSignInFrame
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
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/** Team's pages under the Account tab, each drawn from the state a controller gives, with made-up people. */
class TeamScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnersTeam() = capture("team-overview-compact") { TeamOverviewFrame(owners(), host, selected = null, overview, onBack = {}) }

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
                ),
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

    // A4: what the Team plan adds. No store sells it yet, so no price and no button
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactPersonalNetwork() = capture("team-plan-compact") {
        TeamOverviewFrame(
            owners().copy(
                accountId = Sdk.SidecarTeamAccountPersonal, showJoin = true, seats = null, attention = emptyList(), sections = emptyList(),
                showAdd = false, showServices = false, showDelete = false,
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
        id = 1, device = waiting(KIM, "sam@example.test"), safetyNumber = groups, compared = true, canApprove = true, canRefuse = false, sending = false, error = null,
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
                        waiting(ALEX, "alex@example.test", mine = true),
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
        TeamWaitingRequestFrame(request((1..12).map { it.toString().padStart(5, '0') }), object : TeamWaitingActions {}, onBack = {})
    }

    // the number is compared by eye with the other device's: whole, on three lines, left to right in every language
    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactWaitingLargeTextRtl() {
        val groups = (1..12).map { it.toString().padStart(5, '0') }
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
                listOf(TeamProvider("1", "https://id.example.test", "urnetwork", Sdk.SidecarTeamAuthPrivateKeyJwt)),
                required = true, syncOn = true, syncUrl = "https://scim.example.test/v2", changeReasonId = "", groupsReasonId = "",
                form = null, sync = null,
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
                        TeamAuditEvent("3", noon, "alex@example.test", "member.role_set", "sam@example.test", "ok", Sdk.SidecarDayToday),
                        TeamAuditEvent("2", noon, "sam@example.test", "auth_key.create", "", "refused", Sdk.SidecarDayToday),
                        TeamAuditEvent("1", noon, "alex@example.test", "member.remove", "kim@example.test", "ok", Sdk.SidecarDayYesterday),
                    ),
                ),
                webhooksRead = content, webhooks = emptyList(), webhooksReasonId = "", webhooksFull = false, change = null,
            ),
            host,
            object : TeamAuditActions {},
            onBack = {},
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

    private fun join() = TeamJoinUi(
        content, addresses = listOf("alex@example.test"), networkName = "alex", signInReasonId = "", inviteErrorId = "", canJoin = true,
        stateId = "", error = null, roleId = "", opening = null,
    )

    private fun domains() = TeamDomainsUi(
        content,
        listOf(
            TeamDomain(
                "example.test", Sdk.SidecarTeamDomainVerified, hour, 0,
                listOf(TeamDomainRecord(Sdk.SidecarTeamRecordOwnership, "TXT", "_urnetwork.example.test", "ur-verify=0000")),
                recordsUnread = false,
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
                listOf(entry(Sdk.SidecarTeamRowPeople, 3), entry(Sdk.SidecarTeamRowDevices, 7), entry(Sdk.SidecarTeamRowWaiting, 1)),
            ),
            TeamSection(
                Sdk.SidecarTeamSectionAccess,
                listOf(
                    entry(Sdk.SidecarTeamRowAuthKeys),
                    entry(Sdk.SidecarTeamRowOauthClients),
                ),
            ),
            TeamSection(
                Sdk.SidecarTeamSectionSettings,
                listOf(
                    entry(Sdk.SidecarTeamRowIdentityProvider),
                    entry(Sdk.SidecarTeamRowCustomDomain),
                    entry(Sdk.SidecarTeamRowAuditLog),
                ),
            ),
        ),
        showAdd = true,
        addReasonId = "",
        showJoin = false,
        showServices = true,
        showDelete = true,
        deleteReasonId = "",
        deletion = null,
        networksRead = null,
        networks = emptyList(),
        networksMore = false,
        switch = null,
    )

    private fun people(body: KitBody, people: List<TeamPerson>) = TeamPeopleUi(
        PageRead(KitShown(body)), window(people), showSearch = false, query = "", owedMemberIds = emptyList(), person = null, removal = null,
    )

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
            TeamAuthKey("key-2", mine = false, uses = 0, maxUses = 1, expireMillis = 0, ephemeral = true, revokeReasonId = ""),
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
