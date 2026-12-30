package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.Repository
import com.bringyour.network.ui.account.storage.RepositoryActions
import com.bringyour.network.ui.account.storage.RepositoryFrame
import com.bringyour.network.ui.components.assertSwitchOnItsWay
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalAccess
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val UNTIL = 1_735_819_200_000L

/** A teammate's repository, over what the pages asked their controllers for. Who may ask, answer and end is the sdk's and the core's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamProjectsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val site = TeamProject("p1", "site", "The website\nand its pictures", "noor@example.org", "noor-desk", canAsk = true)
    private val mara = TeamProjectAccess("a1", "mara@example.org", "mara-laptop", accessId = Sdk.SidecarAccessReader, untilMillis = UNTIL)
    private var ui by mutableStateOf<TeamProjectsUi?>(TeamProjectsUi(content, listOf(site)))
    private val asked = mutableListOf<String>()

    private val actions = object : TeamProjectsActions {
        override fun more() = say("more")
        override fun search(text: String) = say("search $text")
        override fun startAsk(key: String) = say("start $key")
        override fun setAccess(id: Long, accessId: String) = say("access $id $accessId")
        override fun setHours(id: Long, hours: Long) = say("hours $id $hours")
        override fun setReason(id: Long, text: String) = say("reason $id $text")
        override fun send(id: Long) = say("send $id")
        override fun closeAsk() = say("close")
        override fun takeBack(key: String) = say("back $key")
        override fun dismissNotice() = say("read")
        override fun open(project: TeamProject) = say("open ${project.key}")
        override fun openFolders() = say("folders")
    }

    private val repositoryActions = object : RepositoryActions {
        override fun setShown(shown: Boolean) = say("shown $shown")
        override fun keepOffline(keep: Boolean) = say("offline $keep")
        override fun askEnd(accessKey: String) = say("end $accessKey")
        override fun cancelEnd() = say("cancel")
        override fun confirmEnd(id: Long) = say("confirm $id")
        override fun dismissNotice() = say("read")
        override fun openFolders() = say("folders")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun list() = compose.setContent { URNetworkTheme { TeamProjectsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }

    private var own by mutableStateOf(Repository("p9", "notes", "ur://sam-home/id:9"))
    private var storageActId by mutableStateOf("")

    private fun repository() = compose.setContent {
        URNetworkTheme { RepositoryFrame(own, ui, repositoryActions, onClose = {}, storageActId = storageActId) }
    }

    private fun sheet(first: TeamProjectAsk): (TeamProjectAsk) -> Unit {
        var shown by mutableStateOf(first)
        compose.setContent {
            URNetworkTheme {
                Column {
                    TeamProjectAskContent(shown, actions)
                    TeamProjectAskFoot(shown, actions)
                }
            }
        }
        return { next ->
            compose.runOnIdle { shown = next }
            compose.waitForIdle()
        }
    }

    private fun show(next: TeamProjectsUi?) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun has(name: String) = assertNotEquals(name, 0, compose.onAllNodesWithText(name, substring = true).fetchSemanticsNodes().size)

    private fun hasNot(name: String) = compose.onAllNodesWithText(name, substring = true).assertCountEquals(0)

    private fun noButton(name: String) = compose.onNode(hasText(name) and hasClickAction()).assertDoesNotExist()

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    @Test
    fun eachStateHasItsWordsAndItsButton() {
        list()
        has("The website")
        hasNot("and its pictures")
        val ask = words(R.string.repo_access_ask)
        val back = words(R.string.approvals_lasting_take_back)
        compose.onNodeWithText("noor@example.org", substring = true).assertExists()
        // the row leads to the repository's page, its button asks at once
        button("site").performClick()
        button(ask).performClick()
        assertAsked("open p1", "start p1")
        for ((project, line, offered) in listOf(
            Triple(site.copy(canAsk = false, closed = true), R.string.repo_access_closed, null),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectApproved, canAsk = false), R.string.repo_access_approved, null),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectDenied), R.string.repo_access_denied, ask),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectExpired), R.string.repo_access_expired, ask),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectEnded), R.string.repo_access_ended, ask),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectOwn, canAsk = false), R.string.bot_file_yours, null),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectAllowed, accessId = Sdk.SidecarAccessReader, untilMillis = UNTIL), R.string.team_rule_way_read, ask),
            Triple(site.copy(stateId = Sdk.SidecarTeamProjectAllowed, accessId = Sdk.SidecarAccessWriter, canAsk = false), R.string.team_rule_way_write, null),
        )) {
            show(TeamProjectsUi(content, listOf(project)))
            has(words(line))
            if (offered == null) noButton(ask) else button(offered).assertIsEnabled()
            noButton(back)
        }
        // one that waits says until when and where, and is taken back without a question
        asked.clear()
        val waiting = site.copy(stateId = Sdk.SidecarTeamProjectWaiting, answerUntilMillis = UNTIL, canAsk = false, canTakeBack = true)
        show(TeamProjectsUi(content, listOf(waiting)))
        has("noor-desk")
        button(back).performClick()
        assertAsked("back p1")
        show(TeamProjectsUi(content, listOf(waiting.copy(isTakingBack = true))))
        noButton(back)
        // a state of next year says nothing, and the repository stays
        show(TeamProjectsUi(content, listOf(site.copy(stateId = "made_up", canAsk = false))))
        has("site")
    }

    @Test
    fun aRepositorysOwnPageHasAllItsWordsAndLeadsToItsFoldersForWhoeverReadsIt() {
        var project by mutableStateOf(site)
        var notice by mutableStateOf<TeamProjectNotice?>(null)
        compose.setContent { URNetworkTheme { TeamProjectFrame(project, notice, actions, onBack = { say("back") }) } }
        has("and its pictures")
        has("noor@example.org")
        // one that they have nothing of has no way to its folders, and is asked for here too
        noButton(words(R.string.repo_folders_title))
        button("site").performClick()
        assertAsked("start p1")
        compose.runOnIdle {
            project = site.copy(stateId = Sdk.SidecarTeamProjectAllowed, accessId = Sdk.SidecarAccessReader, canAsk = false, canOpenFolders = true)
            notice = TeamProjectNotice(Sdk.SidecarTeamProjectActAsk)
        }
        has(words(R.string.repo_access_asked))
        button(words(R.string.repo_folders_title)).performClick()
        button(words(R.string.dismiss)).performClick()
        assertAsked("start p1", "folders", "read")
    }

    @Test
    fun aRepositoryThatMayOnlyBeFurtherDownIsNotTakenForGone() {
        val all = TeamProjectsUi(content, listOf(site))
        assertEquals(true, all.readsAll)
        for (part in listOf(all.copy(hasMore = true), all.copy(query = "s"), all.copy(read = PageRead(KitShown(KitBody.Skeleton))), all.copy(read = PageRead(KitShown(KitBody.Failed))))) {
            assertEquals(false, part.readsAll)
        }
    }

    @Test
    fun theRowToTheFoldersIsThereWhereTheSdkSaysSo() {
        ui = null
        repository()
        noButton(words(R.string.repo_folders_title))
        compose.runOnIdle { own = own.copy(canOpenFolders = true) }
        button(words(R.string.repo_folders_title)).performClick()
        assertAsked("folders")
    }

    @Test
    fun theSearchStandsWhereThereIsMuchToSearch() {
        list()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        show(TeamProjectsUi(content, listOf(site), showSearch = true, hasMore = true))
        compose.onNode(hasSetTextAction()).performTextInput("s")
        compose.waitUntil { "search s" in asked }
        show(TeamProjectsUi(content, showSearch = true, query = "zzz", noMatch = true))
        has(words(R.string.repo_access_no_match))
    }

    @Test
    fun whatCameOfAnActIsSaidUntilItWasRead() {
        list()
        show(ui!!.copy(notice = TeamProjectNotice(Sdk.SidecarTeamProjectActAsk, answeredOnName = "noor-desk")))
        has(words(R.string.repo_access_asked))
        has("noor-desk")
        button(words(R.string.dismiss)).performClick()
        assertAsked("read")
        // it is not known: neither done nor failed, and the row stays as it was
        show(ui!!.copy(notice = TeamProjectNotice(Sdk.SidecarTeamProjectActTakeBack, Sdk.SidecarTeamProjectErrorUnsure)))
        has(words(R.string.repo_access_error_unsure))
        hasNot(words(R.string.repo_access_taken_back))
        has("site")
    }

    private val form = TeamProjectAsk(
        7, site, accessIds = listOf(Sdk.SidecarAccessReader, Sdk.SidecarAccessWriter), accessId = Sdk.SidecarAccessReader,
        hourChoices = listOf(1, 24, 168, 720), hours = 24, canSend = true,
    )

    @Test
    fun theSheetAsksForWhatIsOnIt() {
        val show = sheet(form)
        compose.onNodeWithText(words(R.string.team_rule_way_write)).performClick()
        compose.onNodeWithText(words(R.string.filelink_week)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("for the launch")
        button(words(R.string.send)).performClick()
        assertAsked("access 7 writer", "hours 7 168", "reason 7 for the launch", "send 7")
        hasNot("You have access")
        // what a yes would end is always said
        show(form.copy(replaces = true))
        has(words(R.string.repo_access_replaces_yours_open))
        show(form.copy(reasonTooLong = true, canSend = false))
        has(words(R.string.repo_access_reason_long))
        button(words(R.string.send)).assertIsNotEnabled()
        show(form.copy(stateId = Sdk.SidecarTeamStepSending))
        button(words(R.string.cancel)).assertIsNotEnabled()
        show(form.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarTeamProjectErrorLimit))
        has(words(R.string.repo_access_error_limit))
        button(words(R.string.send)).assertIsEnabled()
    }

    @Test
    fun readAloneIsALineAndNoChoice() {
        sheet(form.copy(accessIds = listOf(Sdk.SidecarAccessReader)))
        compose.onNode(hasText(words(R.string.team_rule_way_read), substring = true) and hasClickAction()).assertDoesNotExist()
        has(words(R.string.team_rule_way_read))
    }

    private fun page(page: TeamProjectPage, notice: TeamProjectNotice? = null) = TeamProjectsUi(content, page = page, notice = notice)

    @Test
    fun aRepositorysPageSaysWhoHasAccessAndEndsItAfterAQuestion() {
        val managed = TeamProjectPage("p9", Sdk.SidecarReadContent, canManage = true, canShow = true, access = listOf(mara))
        ui = page(managed)
        repository()
        has(words(R.string.repo_access_show_note))
        compose.onNode(isToggleable()).performClick()
        button("mara@example.org").performClick()
        assertAsked("shown true", "end a1")
        show(page(managed.copy(shown = true, end = TeamProjectEnd(3, mara))))
        has(words(R.string.repo_access_end_line))
        has(words(R.string.storage_repository_for_team_note))
        compose.onNodeWithText(words(R.string.cancel)).performClick()
        assertAsked("shown true", "end a1", "cancel")
        // not known yet: the row stays
        show(page(managed, TeamProjectNotice(Sdk.SidecarTeamProjectActEnd, Sdk.SidecarTeamProjectErrorUnsure, "mara@example.org")))
        has(words(R.string.repo_access_error_unsure))
        has("mara@example.org")
        show(page(managed.copy(access = listOf(mara.copy(isEnding = true)))))
        noButton("mara@example.org")
        show(page(managed.copy(access = listOf(mara.copy(personName = "", oneDevice = true, untilMillis = 0)))))
        has(words(R.string.approvals_lasting_no_end))
        has("mara-laptop")
        show(page(managed.copy(access = emptyList())))
        has(words(R.string.repo_access_nobody))
    }

    @Test
    fun keepOfflineShowsWhatIsSavedAndNotThePress() {
        val keep = isToggleable() and hasText(words(R.string.storage_keep_offline))
        ui = null
        repository()
        compose.onNode(keep).assertDoesNotExist()
        compose.runOnIdle { own = own.copy(canKeepOffline = true) }
        compose.onNode(keep).assertIsOff().performClick()
        compose.onNode(keep).assertIsOff()
        assertAsked("offline true")
        compose.runOnIdle { storageActId = Sdk.SidecarStorageActOffline }
        compose.assertSwitchOnItsWay(keep, on = true)
        assertAsked("offline true")
        compose.runOnIdle {
            storageActId = ""
            own = own.copy(keepsOffline = true)
        }
        compose.onNode(keep).assertIsOn().performClick()
        assertAsked("offline true", "offline false")
    }

    @Test
    fun onlyTheDeviceThatDecidesHasTheSwitchAndTheList() {
        ui = page(TeamProjectPage("p9", Sdk.SidecarReadContent, answeredOnName = "studio", access = listOf(mara)))
        repository()
        has("studio")
        compose.onNode(isToggleable()).assertDoesNotExist()
        hasNot("mara")
        // switched off, there is no switch, and who has access is there to be ended
        show(page(TeamProjectPage("p9", Sdk.SidecarReadContent, canManage = true, access = listOf(mara))))
        compose.onNode(isToggleable()).assertDoesNotExist()
        has("mara@example.org")
        // nothing read, or another repository's: the rest of the page is there all the same
        for (other in listOf(null, page(TeamProjectPage("p9", Sdk.SidecarReadUnavailable)), page(TeamProjectPage("p8", Sdk.SidecarReadContent, canManage = true, canShow = true)))) {
            show(other)
            has("ur://sam-home/id:9")
            hasNot(words(R.string.repo_access_who))
            compose.onNode(isToggleable()).assertDoesNotExist()
        }
    }

    @Test
    fun everyReasonHasItsOwnWords() {
        val ids = listOf(
            Sdk.SidecarTeamProjectErrorLimit, Sdk.SidecarTeamProjectErrorClosed, Sdk.SidecarTeamProjectErrorGone, Sdk.SidecarTeamProjectErrorElsewhere,
            Sdk.SidecarTeamProjectErrorOff, Sdk.SidecarTeamProjectErrorUnsure, Sdk.SidecarTeamProjectErrorNotConfirmed, Sdk.SidecarTeamProjectErrorOffline,
            Sdk.SidecarTeamProjectErrorFailed,
        )
        var said = emptyList<String>()
        var unknown = ""
        compose.setContent {
            said = ids.map { repoAccessError(it, "noor-desk") }
            unknown = repoAccessError("made_up", "")
        }
        compose.runOnIdle {
            assertEquals(ids.size, said.distinct().size)
            assertEquals(said.last(), unknown)
        }
    }

    private val wanted = ApprovalAccess(
        "mara@example.org", "mara-laptop", "notes", Sdk.SidecarAccessWriter, oneDevice = true, askedUntilMillis = UNTIL, reason = "see https://example.org",
        hourChoices = listOf(1, 24),
    )
    private val request = ApprovalDetail(
        4, "k", Sdk.SidecarApprovalKindAccessRequest, deviceName = "mara-laptop", access = wanted, offersApprove = true, canApprove = true, canDeny = true,
        page = ApprovalPage(
            worded = true,
            fields = listOf(
                ApprovalField(Sdk.SidecarApprovalFieldAccess, "writer"), ApprovalField(Sdk.SidecarApprovalFieldReason, "see https://example.org"),
                ApprovalField(Sdk.SidecarApprovalFieldFiledBy, "mara's session"),
            ),
        ),
    )

    @Test
    fun theApprovalSaysWhoWantsWhatAndGivesNoMoreThanAsked() {
        var detail by mutableStateOf(request)
        val approvals = object : ApprovalsActions {
            override fun accessHours(detail: ApprovalDetail, hours: Long) = say("hours ${detail.version} $hours")
        }
        compose.setContent {
            URNetworkTheme {
                ApprovalsFrame(ApprovalsUi(content, KitWindow(emptyList(), KitNewest.First), detail), SidecarHostState.Online, approvals, onBack = {})
            }
        }
        has("asks for access to")
        has(words(R.string.team_rule_way_write))
        // the raw word of the core is not beside its own
        compose.onNodeWithText("writer").assertDoesNotExist()
        // what another person wrote is text, and what the words don't say stays
        has("see https://example.org")
        has("mara's session")
        compose.onNodeWithText(words(R.string.filelink_hour)).performClick()
        compose.runOnIdle { detail = request.copy(version = 5, access = wanted.copy(hours = 1)) }
        compose.onNode(hasText(words(R.string.repo_access_as_asked, "").trim(), substring = true) and hasClickAction()).performClick()
        assertAsked("hours 4 1", "hours 5 0")
        compose.runOnIdle { detail = request.copy(access = wanted.copy(replaces = true, replacesAccessId = Sdk.SidecarAccessWriter, replacesMore = true)) }
        compose.waitForIdle()
        compose.onNodeWithText(words(R.string.repo_access_replaces_less)).assertExists()
        // a device that can't answer it chooses nothing
        compose.runOnIdle { detail = request.copy(offersApprove = false, canApprove = false) }
        compose.waitForIdle()
        compose.onNodeWithText(words(R.string.filelink_hour)).assertDoesNotExist()
        // a target without a name keeps the request's own lines
        compose.runOnIdle { detail = request.copy(access = wanted.copy(projectName = "")) }
        compose.waitForIdle()
        hasNot("asks for access to")
        compose.onNodeWithText("writer", substring = true).assertExists()
    }

    @Test
    fun aTimeThePersonChoseIsTheSameRequestAndAnotherPersonIsNot() {
        assertEquals(request.asked, request.copy(version = 5, access = wanted.copy(hours = 24, replacesMore = true)).asked)
        assertNotEquals(request.asked, request.copy(access = wanted.copy(personName = "sam@example.com")).asked)
        assertNotEquals(request.asked, request.copy(access = wanted.copy(replaces = true)).asked)
    }
}
