package com.bringyour.network.screenshots

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.AccountSidecarRowsState
import com.bringyour.network.ui.account.LeaderboardRowRank
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.TeamSafetyNumberSettings
import com.bringyour.network.ui.account.team.teamSafetyNumber
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.account.team.AdmissionDecision
import com.bringyour.network.ui.account.team.TeamAdmission
import com.bringyour.network.ui.account.team.TeamAdmissionsUi
import com.bringyour.network.ui.account.team.TeamOverviewAccount
import com.bringyour.network.ui.account.team.TeamOverviewUi
import com.bringyour.network.ui.account.team.TeamPeoplePage
import com.bringyour.network.ui.account.team.TeamPeopleRole
import com.bringyour.network.ui.account.team.TeamPeopleStatus
import com.bringyour.network.ui.account.team.TeamPeopleUi
import com.bringyour.network.ui.account.team.TeamPerson
import com.bringyour.network.ui.account.team.TeamScreenContent
import com.bringyour.network.ui.account.team.TeamScreenController
import com.bringyour.network.ui.account.team.TeamSection
import com.bringyour.network.ui.components.LoginMode
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config

/** The normal Team content under the Account tab, driven by synthetic, in-memory screen state. */
class TeamScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamOverview() = capture("team-overview-compact", Fixture())

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumDirectoryRefusal() = capture(
        "team-people-refused-medium",
        Fixture(TeamSection.People, ui = TeamPeopleUi(TeamPeopleStatus.RoleRefused)),
    )

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedDirectory() = capture(
        "team-people-expanded",
        Fixture(TeamSection.People, ui = TeamPeopleUi(
            TeamPeopleStatus.Ready,
            peopleOpen = true,
            page = TeamPeoplePage(listOf(
                TeamPerson("00000000-0000-0000-0000-000000000010", "alex@example.test", TeamPeopleRole.Owner, true, false, true),
                TeamPerson("00000000-0000-0000-0000-000000000020", null, TeamPeopleRole.Member, false, true, false),
            ), null),
        )),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeightPlanInformation() = capture(
        "team-plan-compact-height",
        Fixture(TeamSection.Plan, TeamOverviewAccount.Memberless),
    )

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactWaitingLargeTextRtl() {
        val digits = (1..12).joinToString("") { group -> group.toString().padStart(5, '0') }
        val number = checkNotNull(teamSafetyNumber(digits, TeamSafetyNumberSettings.default()))
        capture(
            "team-waiting-large-rtl",
            Fixture(TeamSection.Waiting, waiting = TeamAdmissionsUi(rows = listOf(
                TeamAdmission(
                    "00000000-0000-0000-0000-000000000030",
                    "00000000-0000-0000-0000-000000000040",
                    "00000000-0000-0000-0000-000000000010",
                    number,
                    canApprove = true,
                    canRefuse = false,
                ),
            ))),
        )
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(number).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            assertTrue(it(results))
        }
        val layout = results.single()
        assertEquals(3, layout.lineCount)
        for (line in 0 until layout.lineCount) {
            val offsets = (layout.getLineStart(line) until layout.getLineEnd(line, visibleEnd = true))
                .filter { number[it].isDigit() }
            assertEquals(20, offsets.size)
            assertTrue("Safety digits on line ${line + 1} must read left to right", offsets.zipWithNext().all { (a, b) ->
                layout.getBoundingBox(a).left < layout.getBoundingBox(b).left
            })
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamAdminMethods() = capture("team-admin-add-compact", Fixture(TeamSection.Add, hasAdminStanding = true))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.MEDIUM, fontScale = 1.5f)
    fun mediumTeamAdminMethodsRtl() {
        capture("team-admin-add-medium-rtl", Fixture(TeamSection.Add, hasAdminStanding = true))
        val label = ApplicationProvider.getApplicationContext<Application>().getString(R.string.available_data_key)
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            assertTrue(it(results))
        }
        assertEquals("The Available legend label must move to a new row as one word", 1, results.single().lineCount)
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedTeamDomain() {
        viewModels.prepareMailDomain()
        capture("team-admin-domain-expanded", Fixture(TeamSection.Domain, hasAdminStanding = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumTeamIdentityProvider() = capture(
        "team-admin-idp-medium", Fixture(TeamSection.IdentityProvider, hasAdminStanding = true),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeightTeamAuthKeys() = capture(
        "team-admin-keys-compact-height", Fixture(TeamSection.AuthKeys, hasAdminStanding = true),
    )

    private fun capture(name: String, fixture: Fixture) {
        viewModels.account.setLoginMode(LoginMode.Authenticated)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                AccountListDetail(
                    viewModels,
                    chosenRoute = Route.Team,
                    sidecarRows = AccountSidecarRowsState(LeaderboardRowRank.None, setShown = {}),
                    teamIdentity = { AccountTeamIdentity(fixture.home.account as? TeamOverviewAccount.Team, it) },
                ) {
                    TeamScreenContent(fixture, current = { true }, pop = {}, openDevices = {}, providers = null)
                }
            }
        }
        compose.captureWindow(name)
    }

    private class Fixture(
        section: TeamSection = TeamSection.Overview,
        account: TeamOverviewAccount = TeamOverviewAccount.Member("Example Team"),
        override val ui: TeamPeopleUi = TeamPeopleUi(TeamPeopleStatus.Ready),
        override val waiting: TeamAdmissionsUi = TeamAdmissionsUi(),
        override val hasAdminStanding: Boolean = false,
    ) : TeamScreenController {
        override val home = TeamOverviewUi(account, section)
        override fun openAdmin(section: TeamSection) = Unit
        override fun openPeople() = Unit
        override fun openWaiting() = Unit
        override fun reloadWaiting() = Unit
        override fun compareAdmission(row: TeamAdmission, checked: Boolean) = Unit
        override fun decideAdmission(row: TeamAdmission?, decision: AdmissionDecision) = Unit
        override fun openServices(open: () -> Unit) = Unit
        override fun openPlan() = Unit
        override fun back() = false
        override fun next() = Unit
        override fun previous() = Unit
        override fun retry() = Unit
    }
}
