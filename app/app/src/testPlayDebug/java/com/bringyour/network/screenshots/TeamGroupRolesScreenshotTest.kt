package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.KIND_OWN
import com.bringyour.network.ui.account.team.TeamAccessChoice
import com.bringyour.network.ui.account.team.TeamGroupRolePerson
import com.bringyour.network.ui.account.team.TeamGroupRolesActions
import com.bringyour.network.ui.account.team.TeamGroupRolesChangeContent
import com.bringyour.network.ui.account.team.TeamGroupRolesChangeFoot
import com.bringyour.network.ui.account.team.TeamGroupRolesChangeUi
import com.bringyour.network.ui.account.team.TeamGroupRolesFrame
import com.bringyour.network.ui.account.team.TeamGroupRolesUi
import com.bringyour.network.ui.account.team.TeamProviderGroup
import com.bringyour.network.ui.account.team.TeamProviderGroupFrame
import com.bringyour.network.ui.account.team.teamGroupRolesTitle
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/** Roles that follow the groups of a Team's identity provider, drawn from invented people: the list, a group's page and the question. */
class TeamGroupRolesScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))
    private val admin = TeamAccessChoice("admin", Sdk.SidecarTeamAccessBuiltIn, roleId = Sdk.SidecarTeamRoleAdmin)
    private val support = TeamAccessChoice("support", KIND_OWN, name = "Support")
    private val roles = listOf(
        Sdk.SidecarTeamRoleAdmin, Sdk.SidecarTeamRoleNetworkAdmin, Sdk.SidecarTeamRoleItAdmin, Sdk.SidecarTeamRoleBillingAdmin,
        Sdk.SidecarTeamRoleAuditor, Sdk.SidecarTeamRoleMember,
    ).map { TeamAccessChoice(it, Sdk.SidecarTeamAccessBuiltIn, roleId = it) } + support

    private val groups = listOf(
        TeamProviderGroup("1", "Engineering", personCount = 12, outsideCount = 3, role = admin),
        TeamProviderGroup("2", "Help desk", personCount = 4, role = support),
        TeamProviderGroup("3", "Contractors 2025", personCount = 1, role = roles[4], gone = true),
        TeamProviderGroup("4", "Sales", personCount = 9),
        TeamProviderGroup("5", "Network", personCount = 2, role = roles[1], unsigned = true),
    )
    private val people = listOf(
        TeamGroupRolePerson("1", "noor@example.org", "Engineering", admin, chosen = true),
        TeamGroupRolePerson("2", "sam@example.com", "Help desk", support, chosen = true),
        TeamGroupRolePerson("3", "mara@example.org", "Engineering", admin, reasonId = Sdk.SidecarTeamGroupNoDevice),
    )
    private val quiet = TeamGroupRolesUi(content, connected = true, groups = KitWindow(groups, KitNewest.First), roles = roles)
    private val some = quiet.copy(
        waiting = people, chosenCount = 2, leaving = listOf(TeamGroupRolePerson("4", "kim@example.org", "Engineering", admin, reasonId = Sdk.SidecarTeamGroupSignatures)),
    )

    private val follow = TeamGroupRolesChangeUi(
        1, Sdk.SidecarTeamGroupFollow, Sdk.SidecarTeamStepConfirm, "Engineering", admin,
        manages = true, lackCount = 4, besideCount = 1, neededCount = 2, canSend = true,
    )
    private val give = TeamGroupRolesChangeUi(1, Sdk.SidecarTeamGroupGive, Sdk.SidecarTeamStepConfirm, people = people.take(2), canSend = true)

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = draw("team-groups-compact") { Groups(quiet) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun waiting() = draw("team-groups-waiting-compact") { Groups(some) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun waitingLight() = draw("team-groups-waiting-light-expanded", light = true) { Groups(some) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun waitingRightToLeft() = draw("team-groups-waiting-rtl") { Groups(some) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun waitingLargeFont() = draw("team-groups-waiting-large-font-compact") { Groups(some) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun notConnected() = draw("team-groups-none-light-compact", light = true) { Groups(TeamGroupRolesUi(content)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun signInsOnly() = draw("team-groups-sign-ins-compact") { Groups(quiet.copy(signInsOnly = true)) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun many() = draw("team-groups-many-expanded") {
        val hundred = List(100) { TeamProviderGroup("m$it", "Group ${it + 1}", personCount = it + 1L) }
        Groups(quiet.copy(showSearch = true, groups = KitWindow(hundred, KitNewest.First)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun oneGroup() = draw("team-group-role-compact") { Group(quiet.copy(group = groups[0])) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun oneGroupForbidden() = draw("team-group-role-forbidden-light-compact", light = true) {
        Group(quiet.copy(group = groups[2], changeReasonId = Sdk.SidecarTeamNotRole))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun following() = draw("team-groups-follow-compact") { Ask(follow) }

    // who loses the role as soon as it follows, one of them only once her keys have moved
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun followingTakesTheRole() = draw("team-groups-follow-losing-compact") {
        val losing = listOf(
            TeamGroupRolePerson("8", "noor@example.org", "", null, keysUntilMillis = 1_798_000_000_000),
            TeamGroupRolePerson("9", "kim@example.org", "", null),
        )
        Ask(follow.copy(losing = losing, bySignIn = true))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun unfollowing() = draw("team-groups-unfollow-light-compact", light = true) {
        Ask(TeamGroupRolesChangeUi(1, Sdk.SidecarTeamGroupUnfollow, Sdk.SidecarTeamStepConfirm, "Engineering", admin, canSend = true))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun giving() = draw("team-groups-give-compact") { Ask(give) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun givingLargeFont() = draw("team-groups-give-large-font-compact") { Ask(give.copy(neededCount = 2)) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun takingRightToLeft() = draw("team-groups-take-rtl") { Ask(give.copy(actId = Sdk.SidecarTeamGroupTake, people = some.leaving)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun waitsForOthers() = draw("team-groups-waits-compact") { Ask(follow.copy(stateId = Sdk.SidecarTeamStepDone, waits = true)) }

    @Composable
    private fun Groups(ui: TeamGroupRolesUi) = TeamGroupRolesFrame(ui, SidecarHostState.Online, object : TeamGroupRolesActions {}, onBack = {})

    @Composable
    private fun Group(ui: TeamGroupRolesUi) = TeamProviderGroupFrame(ui, SidecarHostState.Online, object : TeamGroupRolesActions {}, onBack = {})

    // a sheet's own window is in no picture, so its inside is drawn
    @Composable
    private fun Ask(change: TeamGroupRolesChangeUi) = SheetOver(page = { Groups(some) }) {
        val asked = if (change.asks) rememberKitAsked(change.request) else null
        KitSheetContent(
            teamGroupRolesTitle(change).orEmpty(),
            foot = { TeamGroupRolesChangeFoot(change, read = asked?.read == true, object : TeamGroupRolesActions {}) },
            asked = asked,
        ) { TeamGroupRolesChangeContent(change, object : TeamGroupRolesActions {}) }
    }

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
