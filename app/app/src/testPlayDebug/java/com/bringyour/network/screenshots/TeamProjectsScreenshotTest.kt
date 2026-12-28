package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.Repository
import com.bringyour.network.ui.account.storage.RepositoryActions
import com.bringyour.network.ui.account.storage.RepositoryFrame
import com.bringyour.network.ui.account.storage.repositoryEndTitle
import com.bringyour.network.ui.account.team.TeamProject
import com.bringyour.network.ui.account.team.TeamProjectAccess
import com.bringyour.network.ui.account.team.TeamProjectAsk
import com.bringyour.network.ui.account.team.TeamProjectAskContent
import com.bringyour.network.ui.account.team.TeamProjectAskFoot
import com.bringyour.network.ui.account.team.TeamProjectEnd
import com.bringyour.network.ui.account.team.TeamProjectFrame
import com.bringyour.network.ui.account.team.TeamProjectNotice
import com.bringyour.network.ui.account.team.TeamProjectPage
import com.bringyour.network.ui.account.team.TeamProjectsActions
import com.bringyour.network.ui.account.team.TeamProjectsFrame
import com.bringyour.network.ui.account.team.TeamProjectsUi
import com.bringyour.network.ui.account.team.teamProjectAskTitle
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalAccess
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalRow
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val AT = 1_735_819_200_000L
private const val DAY = 86_400_000L
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/** A teammate's repository, drawn from invented people: the Team's list, the sheet that asks, a repository's own page and the approval. */
class TeamProjectsScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content), AT)

    private fun project(key: String, name: String, stateId: String, description: String = "", person: String = "noor@example.org") =
        TeamProject(key, name, description, person, "noor-desk", stateId)

    // one of each state
    private val projects = listOf(
        project("a", "website", Sdk.SidecarTeamProjectNone, "The public website and its pictures").copy(canAsk = true),
        project("b", "billing", Sdk.SidecarTeamProjectWaiting).copy(answerUntilMillis = AT + DAY, canTakeBack = true),
        project("c", "infra", Sdk.SidecarTeamProjectApproved, person = "mara@example.org"),
        project("d", "mobile", Sdk.SidecarTeamProjectAllowed, "Phones and tablets").copy(accessId = Sdk.SidecarAccessReader, untilMillis = AT + 7 * DAY, canAsk = true),
        project("e", "research", Sdk.SidecarTeamProjectDenied, person = "").copy(canAsk = true),
        project("f", "archive", Sdk.SidecarTeamProjectExpired).copy(canAsk = true),
        project("g", "prototypes", Sdk.SidecarTeamProjectEnded).copy(canAsk = true),
        project("h", "old-site", Sdk.SidecarTeamProjectNone).copy(closed = true),
        project("i", "notes", Sdk.SidecarTeamProjectOwn, person = "sam@example.com"),
    )
    private val some = TeamProjectsUi(content, projects)

    private val ask = TeamProjectAsk(
        1, projects[0], accessIds = listOf(Sdk.SidecarAccessReader, Sdk.SidecarAccessWriter), accessId = Sdk.SidecarAccessReader,
        hourChoices = listOf(1, 24, 168, 720), hours = 24, reason = "I fix the start page before the launch.", canSend = true,
    )

    private val row = Repository("p", "website", "ur://noor-home/id:7c1e", canOpenFolders = true)
    private val people = listOf(
        TeamProjectAccess("1", "mara@example.org", "mara-laptop", accessId = Sdk.SidecarAccessWriter, untilMillis = AT + DAY),
        TeamProjectAccess("2", "sam@example.com", "sam-phone", oneDevice = true, accessId = Sdk.SidecarAccessReader, untilMillis = AT + 7 * DAY),
        TeamProjectAccess("3", "", "build-server", accessId = Sdk.SidecarAccessReader),
    )
    private val page = TeamProjectPage("p", Sdk.SidecarReadContent, canManage = true, shown = true, canShow = true, access = people)

    private val wanted = ApprovalAccess(
        "mara@example.org", "mara-laptop", "website", Sdk.SidecarAccessWriter, askedUntilMillis = AT + 7 * DAY,
        reason = "I fix the start page before the launch.\nSee https://example.org/plan", hourChoices = listOf(1, 24),
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = draw("team-repositories-compact") { Projects(some) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listLight() = draw("team-repositories-light-expanded", light = true) { Projects(some) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun listRightToLeft() = draw("team-repositories-rtl") { Projects(some) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun listLargeFont() = draw("team-repositories-large-font-compact") { Projects(some) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = draw("team-repositories-none-light-compact", light = true) { Projects(TeamProjectsUi(PageRead(KitShown(KitBody.Empty)))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun one() = draw("team-repositories-one-compact") {
        Projects(TeamProjectsUi(content, projects.take(1), notice = TeamProjectNotice(Sdk.SidecarTeamProjectActAsk, answeredOnName = "noor-desk")))
    }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun many() = draw("team-repositories-many-expanded") {
        val hundred = List(100) { project("m$it", "service-${it + 1}", Sdk.SidecarTeamProjectNone).copy(canAsk = true) }
        Projects(TeamProjectsUi(content, hundred, hasMore = true, showSearch = true))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun offline() = draw("team-repositories-offline-compact") { Projects(some.copy(read = PageRead(KitShown(KitBody.Content, KitStale.Offline), AT))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun asking() = draw("team-repository-ask-compact") { Ask(ask) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun askingLight() = draw("team-repository-ask-light-expanded", light = true) { Ask(ask) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun askingToRead() = draw("team-repository-ask-read-compact") { Ask(ask.copy(accessIds = listOf(Sdk.SidecarAccessReader), reason = "")) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun askingInPlace() = draw("team-repository-ask-replaces-compact") { Ask(ask.copy(replaces = true, replacesUntilMillis = AT + 7 * DAY)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun askingTooLong() = draw("team-repository-ask-long-large-font-compact") { Ask(ask.copy(reasonTooLong = true, canSend = false)) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun askingFailed() = draw("team-repository-ask-failed-rtl") {
        Ask(ask.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarTeamProjectErrorLimit))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun hidden() = draw("storage-repository-page-hidden-compact") { Own(page.copy(shown = false, access = emptyList())) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun shown() = draw("storage-repository-page-compact") { Own(page) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun shownLight() = draw("storage-repository-page-light-expanded", light = true) { Own(page) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun shownRightToLeft() = draw("storage-repository-page-rtl") { Own(page) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun shownLargeFont() = draw("storage-repository-page-large-font-compact") { Own(page) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun switchedOff() = draw("storage-repository-page-no-switch-compact") { Own(page.copy(shown = false, canShow = false)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun unsure() = draw("storage-repository-page-unsure-compact") {
        Own(page, TeamProjectNotice(Sdk.SidecarTeamProjectActEnd, Sdk.SidecarTeamProjectErrorUnsure, "mara@example.org"))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun elsewhere() = draw("storage-repository-page-elsewhere-light-compact", light = true) {
        Own(TeamProjectPage("p", Sdk.SidecarReadContent, answeredOnName = "noor-desk"))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ending() = draw("storage-repository-page-end-compact") {
        DialogOver(page = { Own(page) }) {
            KitConfirmContent(
                title = repositoryEndTitle(TeamProjectEnd(1, people[0]), row),
                body = stringResource(R.string.repo_access_end_line),
                confirm = KitAction(stringResource(R.string.repo_access_end), danger = true) {},
                onDismiss = {},
            )
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approval() = draw("settings-approval-access-compact") { Approval(wanted) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun approvalLight() = draw("settings-approval-access-light-expanded", light = true) { Approval(wanted.copy(oneDevice = true, hours = 24)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalReplaces() = draw("settings-approval-access-replaces-compact") { Approval(less) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun approvalLargeFont() = draw("settings-approval-access-replaces-large-font-compact") { Approval(less) }

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi", fontScale = 2f)
    fun approvalLargeFontSmall() = draw("settings-approval-access-replaces-large-font-small") { Approval(less) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun approvalRightToLeft() = draw("settings-approval-access-rtl") { Approval(less) }

    private val less = wanted.copy(hours = 1, replaces = true, replacesAccessId = Sdk.SidecarAccessWriter, replacesUntilMillis = AT + 3 * DAY, replacesMore = true)

    private val readable = projects[3].copy(
        description = "Phones and tablets.\nThe pictures of the stores are in their own folder, with the words beside them.", canOpenFolders = true,
    )

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun oneOfTheTeam() = draw("team-repository-page-compact") { Project(readable) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun oneOfTheTeamLight() = draw("team-repository-page-light-expanded", light = true) { Project(projects[1]) }

    @Composable
    private fun Project(project: TeamProject) = TeamProjectFrame(project, notice = null, object : TeamProjectsActions {}, onBack = {})

    @Composable
    private fun Projects(ui: TeamProjectsUi) = TeamProjectsFrame(ui, SidecarHostState.Online, object : TeamProjectsActions {}, onBack = {})

    @Composable
    private fun Ask(ask: TeamProjectAsk) = SheetOver(page = { Projects(some) }) {
        val actions = object : TeamProjectsActions {}
        KitSheetContent(teamProjectAskTitle(ask), foot = { TeamProjectAskFoot(ask, actions) }) { TeamProjectAskContent(ask, actions) }
    }

    @Composable
    private fun Own(page: TeamProjectPage, notice: TeamProjectNotice? = null) =
        RepositoryFrame(row, TeamProjectsUi(content, page = page, notice = notice), object : RepositoryActions {}, onClose = {})

    @Composable
    private fun Approval(access: ApprovalAccess) = ApprovalsFrame(
        ApprovalsUi(
            content,
            KitWindow(listOf(ApprovalRow("k", Sdk.SidecarApprovalKindAccessRequest, "", "mara-laptop", AT, subject = "website")), KitNewest.First),
            ApprovalDetail(
                1, "k", Sdk.SidecarApprovalKindAccessRequest, deviceName = "mara-laptop", atMillis = AT, page = ApprovalPage(worded = true),
                access = access, asksPresence = true, offersApprove = true, canApprove = true, canDeny = true,
            ),
        ),
        SidecarHostState.Online, object : ApprovalsActions {}, onBack = {},
    )

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
