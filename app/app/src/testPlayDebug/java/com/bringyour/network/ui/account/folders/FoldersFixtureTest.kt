package com.bringyour.network.ui.account.folders

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.assertSwitchOnItsWay
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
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

private const val AT = 1_735_819_200_000L

/** Who can change files in which folders, over made-up state. What a rule comes to and what an act does is the controller's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h4000dp")
class FoldersFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private val content = PageRead(KitShown(KitBody.Content))
    private val reads = listOf(Sdk.SidecarFoldersNoteReadsAll)
    private val noor = FoldersWho("k1", Sdk.SidecarFoldersWhoPerson, "noor@example.test")
    private val rule = FoldersRule("k1", noor, folders = listOf("docs", "site/pictures"), canChange = true)
    private val top = FoldersBrowse(readId = Sdk.SidecarReadContent, names = listOf("docs", "site"))
    private val free = FoldersUi("r1", "website", content, noteIds = reads, canChange = true, canStart = true)
    private val held = free.copy(stateId = Sdk.SidecarFoldersHeld, rules = listOf(rule), canSetOthers = true, canLift = true)
    private val sheet = FoldersSheet(7, isNew = true, choices = listOf(noor), browse = top, noteIds = reads)
    private var ui by mutableStateOf<FoldersUi?>(held)

    private val actions = object : FoldersActions {
        override fun refresh() = say("refresh")
        override fun searchPeople(query: String) = say("people $query")
        override fun morePeople() = say("more people")
        override fun openFolder(path: String) = say("folder '$path'")
        override fun closeFolder() = say("close folder")
        override fun startRule() = say("start")
        override fun startRuleFor(path: String) = say("start $path")
        override fun editRule(key: String) = say("edit $key")
        override fun askRemove(key: String) = say("remove? $key")
        override fun askLift() = say("lift?")
        override fun askOthersWrite(on: Boolean) = say("others? $on")
        override fun askReset(branchKey: String) = say("reset? $branchKey")
        override fun confirm(questionId: Long) = say("yes $questionId")
        override fun cancel() = say("no")
        override fun updateRoles() = say("roles")
        override fun putBack() = say("put back")
        override fun dismissNotice() = say("read")
        override fun searchWho(sheetId: Long, query: String) = say("who $sheetId $query")
        override fun moreChoices(sheetId: Long) = say("more $sheetId")
        override fun setWho(sheetId: Long, key: String) = say("set $sheetId '$key'")
        override fun browseTo(sheetId: Long, path: String) = say("browse $sheetId '$path'")
        override fun addFolder(sheetId: Long, path: String) = say("add $sheetId $path")
        override fun removeFolder(sheetId: Long, path: String) = say("take $sheetId $path")
        override fun save(sheetId: Long) = say("save $sheetId")
        override fun closeSheet() = say("close sheet")
    }

    private fun say(what: String) {
        asked += what
    }

    private fun page(first: FoldersUi?) {
        ui = first
        compose.setContent { URNetworkTheme { FoldersFrame(ui, SidecarHostState.Online, actions, onNewRepository = { say("new") }, onBack = { say("back") }) } }
    }

    private fun show(next: FoldersUi?) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun counted(id: Int, count: Int) = application.resources.getQuantityString(id, count, count)
    private fun has(words: String) = assertNotEquals(words, 0, compose.onAllNodesWithText(words, substring = true).fetchSemanticsNodes().size)
    private fun has(id: Int) = has(words(id))
    private fun hasNot(words: String) = compose.onAllNodesWithText(words, substring = true).assertCountEquals(0)
    private fun hasNot(id: Int) = hasNot(words(id))
    private fun button(words: String) = compose.onNode(hasText(words) and hasClickAction() and !hasSetTextAction() and !hasAnyAncestor(isDialog()))
    private fun button(id: Int) = button(words(id))
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun field() = compose.onAllNodes(hasSetTextAction()).onFirst()
    private fun adds() = compose.onAllNodes(hasText(words(R.string.repo_folders_add_folder)) and hasClickAction() and !hasSetTextAction())

    private fun assertAsked(vararg expected: String) {
        compose.runOnIdle { assertEquals(expected.toList(), asked) }
        asked.clear()
    }

    @Test
    fun thatEverybodyStillReadsAllOfItStandsInEveryState() {
        page(free)
        for (state in listOf(Sdk.SidecarFoldersFree, Sdk.SidecarFoldersHeld, Sdk.SidecarFoldersWaiting, Sdk.SidecarFoldersUpdate)) {
            show(held.copy(stateId = state))
            has(R.string.repo_folders_note_reads_all)
            show(held.copy(stateId = state, sheet = sheet))
            has(R.string.repo_folders_note_reads_all)
        }
        // the way to what not everybody may read is the app's own
        hasNot(R.string.repo_folders_new_repository)
        show(free.copy(offersRepository = true))
        has(R.string.repo_folders_new_repository)
        button(R.string.storage_repository_new).performClick()
        assertAsked("new")
    }

    @Test
    fun eachStateSaysWhatHoldsAndOffersWhatItMay() {
        page(free)
        has(R.string.repo_folders_free)
        hasNot(R.string.repo_folders_others)
        hasNot(R.string.repo_folders_lift)
        button(R.string.repo_folders_start).performClick()
        show(held)
        hasNot(R.string.repo_folders_free)
        has("site/pictures")
        button(R.string.repo_folders_lift).performClick()
        assertAsked("start", "lift?")
        // another act runs, or a question stands
        show(held.copy(canStart = false))
        button(R.string.repo_folders_start).assertIsNotEnabled()
        // somebody who only reads the rules
        show(held.copy(canChange = false, canStart = false, canSetOthers = false, canLift = false, rules = listOf(rule.copy(canChange = false))))
        button(R.string.repo_folders_start).assertDoesNotExist()
        button(R.string.repo_folders_lift).assertDoesNotExist()
        button("noor@example.test").assertDoesNotExist()
        compose.onNode(isToggleable()).assertIsNotEnabled()
        // nothing but the history beside a state in which nobody knows what holds
        val past = held.copy(changes = listOf(FoldersChange("c", "sam@example.test")), people = listOf(FoldersPerson("p", "kim@example.test")))
        for ((state, line) in listOf(Sdk.SidecarFoldersWaiting to R.string.repo_folders_waiting, Sdk.SidecarFoldersUpdate to R.string.repo_folders_update)) {
            show(past.copy(stateId = state))
            has(line)
            has(words(R.string.repo_folders_change, "sam@example.test"))
            hasNot("site/pictures")
            hasNot("kim@example.test")
            button(R.string.repo_folders_start).assertDoesNotExist()
        }
        // a read that failed is tried again
        show(FoldersUi("r1", "website", PageRead(KitShown(KitBody.Failed, retry = true))))
        button(R.string.retry).performClick()
        assertAsked("refresh")
    }

    @Test
    fun whatThePersonMayDoThemselfIsSaid() {
        page(held)
        val own = FoldersPerson("p", "sam@example.test", own = true)
        for ((state, line) in listOf(
            own to R.string.repo_folders_own_all,
            own.copy(writesId = Sdk.SidecarFoldersWritesSome, folders = listOf("music")) to R.string.repo_folders_own_some,
            own.copy(writesId = Sdk.SidecarFoldersWritesNone) to R.string.repo_folders_own_none,
            own.copy(writesId = Sdk.SidecarFoldersWritesNone, whyId = Sdk.SidecarFoldersWhyReads) to R.string.repo_folders_own_reads,
        )) {
            show(held.copy(own = state))
            has(line)
        }
        show(held.copy(own = own.copy(writesId = Sdk.SidecarFoldersWritesSome, folders = listOf("music"))))
        has("music")
    }

    @Test
    fun eachKindOfWhoHasItsName() {
        page(held)
        fun of(kind: String, name: String = "", roleId: String = "") = FoldersWho("k", kind, name, roleId, peopleCount = 3, deviceCount = 2)
        for ((who, name) in listOf(
            of(Sdk.SidecarFoldersWhoPerson, "noor@example.test") to "noor@example.test",
            of(Sdk.SidecarFoldersWhoRole, "Support") to "Support",
            of(Sdk.SidecarFoldersWhoRole, "owner", Sdk.SidecarTeamRoleOwner) to words(R.string.team_people_role_owner),
            of(Sdk.SidecarFoldersWhoRole, "admin", Sdk.SidecarTeamRoleAdmin) to words(R.string.team_people_role_admin),
            of(Sdk.SidecarFoldersWhoRole, "auditor", Sdk.SidecarTeamRoleAuditor) to words(R.string.team_people_role_auditor),
            of(Sdk.SidecarFoldersWhoDevice, "studio") to "studio",
            of(Sdk.SidecarFoldersWhoTag, "tag:build") to "tag:build",
            of(Sdk.SidecarFoldersWhoEveryone) to words(R.string.repo_folders_who_everyone),
            of(Sdk.SidecarFoldersWhoPeople) to words(R.string.repo_folders_who_people),
            of(Sdk.SidecarFoldersWhoServers) to words(R.string.repo_folders_who_servers),
            of(Sdk.SidecarFoldersWhoTemporary) to words(R.string.repo_folders_who_temporary),
            of(Sdk.SidecarFoldersWhoPerson) to words(R.string.repo_folders_who_unnamed),
            of(Sdk.SidecarFoldersWhoRole) to words(R.string.repo_folders_who_unnamed),
            of(Sdk.SidecarFoldersWhoDevice) to words(R.string.repo_folders_who_unnamed),
        )) {
            show(held.copy(rules = listOf(rule.copy(who = who))))
            button(name).assertExists()
            // the same in the question and in the notice
            show(held.copy(notice = FoldersNotice(Sdk.SidecarFoldersActSave, who = who)))
            has(words(R.string.repo_folders_done_save, name))
        }
        show(held.copy(rules = listOf(rule.copy(who = of(Sdk.SidecarFoldersWhoRole, "Support").copy(canChangeRules = true, gone = true)))))
        has(counted(R.plurals.repo_folders_who_people_count, 3))
        has(R.string.repo_folders_who_changes_rules)
        has(R.string.repo_folders_who_gone)
        show(held.copy(rules = listOf(rule.copy(who = of(Sdk.SidecarFoldersWhoTag, "tag:build")))))
        has(counted(R.plurals.repo_folders_who_device_count, 2))
        show(held.copy(rules = listOf(rule.copy(who = noor.copy(own = true)))))
        has(R.string.team_people_you)
        show(held.copy(rules = listOf(rule.copy(who = of(Sdk.SidecarFoldersWhoDevice, "studio").copy(own = true)))))
        has(R.string.manage_devices_this_device)
    }

    @Test
    fun aNameOfSomebodyElseMakesNoLinesAndTurnsNoWords() {
        page(held.copy(rules = listOf(rule.copy(who = noor.copy(name = "no\u202Eor\nYou can change everything")))))
        button("noor You can change everything").assertExists()
        hasNot("\u202E")
    }

    @Test
    fun aRuleIsChangedByATapAndTakenAwayFromItsMenu() {
        page(held)
        button("noor@example.test").performClick()
        compose.onNode(hasContentDescription(words(R.string.burner_more)) and hasClickAction()).performClick()
        compose.onNode(hasText(words(R.string.repo_folders_take_away)) and hasClickAction()).performClick()
        assertAsked("edit k1", "remove? k1")
        show(held.copy(rules = listOf(rule.copy(everywhere = true, folders = emptyList(), isChanging = true))))
        has(R.string.repo_folders_writes_all)
        button("noor@example.test").assertDoesNotExist()
    }

    @Test
    fun theSwitchTurnsOnlyWithTheSnapshot() {
        page(held)
        compose.onNode(isToggleable()).assertIsOn().performClick()
        compose.onNode(isToggleable()).assertIsOn()
        assertAsked("others? false")
        compose.runOnIdle { ui = held.copy(savesOthers = true, canSetOthers = false) }
        compose.assertSwitchOnItsWay(isToggleable(), on = false)
        // nothing more was asked
        assertAsked()
        show(held.copy(othersWrite = false))
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.onNode(isToggleable()).assertIsOff()
        assertAsked("others? true")
    }

    @Test
    fun aRoleWhosePeopleChangedIsSaidAndUpdated() {
        page(held.copy(roleChangeId = Sdk.SidecarFoldersRolesSoon))
        has(R.string.repo_folders_roles_soon)
        button(R.string.repo_folders_roles_update).assertDoesNotExist()
        show(held.copy(roleChangeId = Sdk.SidecarFoldersRolesElsewhere))
        has(R.string.repo_folders_roles_elsewhere)
        button(R.string.repo_folders_roles_update).assertDoesNotExist()
        show(held.copy(roleChangeId = Sdk.SidecarFoldersRolesAsk))
        has(R.string.repo_folders_roles_ask)
        button(R.string.repo_folders_roles_update).performClick()
        assertAsked("roles")
        show(held.copy(roleChangeId = Sdk.SidecarFoldersRolesAsk, updatesRoles = true))
        button(R.string.repo_folders_roles_update).assertDoesNotExist()
    }

    @Test
    fun peopleAreSearchedAndSayWhatTheRulesComeTo() {
        val some = FoldersPerson(
            "p1", "kim@example.test", writesId = Sdk.SidecarFoldersWritesSome, folders = listOf("music/scores"), whyId = Sdk.SidecarFoldersWhyRole, deviceDiffers = true,
        )
        page(held.copy(rules = emptyList(), people = listOf(some), morePeople = true))
        has("music/scores")
        has(R.string.repo_folders_why_role)
        has(R.string.repo_folders_device_differs)
        field().performTextInput("k")
        compose.waitUntil { "people k" in asked }
        compose.waitUntil { "more people" in asked }
        for ((person, lines) in listOf(
            some.copy(writesId = Sdk.SidecarFoldersWritesAll, whyId = Sdk.SidecarFoldersWhyOthers) to listOf(R.string.repo_folders_writes_all, R.string.repo_folders_why_others),
            some.copy(writesId = Sdk.SidecarFoldersWritesNone, whyId = Sdk.SidecarFoldersWhyReads) to listOf(R.string.repo_folders_writes_none, R.string.repo_folders_why_reads),
            some.copy(name = "", whyId = Sdk.SidecarFoldersWhyRule) to listOf(R.string.repo_folders_who_unnamed, R.string.repo_folders_why_rule),
        )) {
            show(held.copy(rules = emptyList(), people = listOf(person)))
            lines.forEach { has(it) }
        }
        show(held.copy(people = emptyList(), personQuery = "zzz"))
        has(R.string.bot_agents_no_match)
    }

    @Test
    fun aFoldersPageSaysWhoCanChangeItAndLeadsOnAndUp() {
        val kim = FoldersPerson("p1", "kim@example.test", whyId = Sdk.SidecarFoldersWhyRule)
        val lee = FoldersPerson("p2", "lee@example.test", writesId = Sdk.SidecarFoldersWritesSome, folders = listOf("site/pictures/raw"))
        page(held)
        button(R.string.repo_folders_folder_look).performClick()
        assertAsked("folder ''")
        val open = FoldersFolder("site/pictures", writers = listOf(kim), partly = listOf(lee), browse = FoldersBrowse("site/pictures", Sdk.SidecarReadContent, listOf("raw"), more = true))
        show(held.copy(folder = open))
        has("site/pictures")
        has(R.string.repo_folders_folder_writers)
        has(R.string.repo_folders_folder_partly)
        has("site/pictures/raw")
        has(R.string.repo_folders_browse_more)
        button("raw").performClick()
        button("site").performClick()
        button(R.string.repo_folders_start).performClick()
        assertAsked("folder 'site/pictures/raw'", "folder 'site'", "start site/pictures")
        // servers and devices have rules of their own there
        show(held.copy(folder = open.copy(rules = listOf(rule.copy(who = FoldersWho("s", Sdk.SidecarFoldersWhoServers))))))
        has(R.string.repo_folders_folder_rules)
        has(R.string.repo_folders_who_servers)
        show(held.copy(folder = open.copy(everybody = true)))
        has(R.string.repo_folders_folder_everybody)
        hasNot("kim@example.test")
        show(held.copy(folder = open.copy(writers = emptyList(), partly = emptyList(), browse = FoldersBrowse("site/pictures", Sdk.SidecarReadEmpty))))
        has(R.string.repo_folders_folder_nobody)
        has(R.string.repo_folders_folder_none)
        // the top has no folder over it, and a rule for all of it starts on the page before
        show(held.copy(folder = FoldersFolder("", everybody = true, browse = FoldersBrowse(readId = Sdk.SidecarReadUnavailable))))
        has(R.string.repo_folders_folder_top)
        has(R.string.repo_folders_browse_unavailable)
        button(R.string.repo_folders_start).assertDoesNotExist()
        compose.onNode(hasContentDescription(words(R.string.back)) and hasClickAction()).performClick()
        assertAsked("close folder")
    }

    @Test
    fun aSheetTakesWhoAndFolders() {
        page(held.copy(sheet = sheet.copy(moreChoices = true)))
        button("noor@example.test").performClick()
        field().performTextInput("n")
        compose.waitUntil { asked.containsAll(listOf("set 7 'k1'", "who 7 n", "more 7")) }
        asked.clear()
        val chosen = sheet.copy(who = noor, folders = listOf("music"), canSave = true)
        show(held.copy(sheet = chosen))
        // a new rule's who can be chosen again, that of a rule there is can't
        button("noor@example.test").performClick()
        button("docs").performClick()
        // the first is of the field, and each folder has its own
        adds()[2].performClick()
        button(R.string.save).performClick()
        assertAsked("set 7 ''", "browse 7 'docs'", "add 7 site", "save 7")
        show(held.copy(sheet = chosen.copy(isNew = false, browse = top.copy(path = "site", names = listOf("raw")))))
        has(R.string.repo_folders_edit)
        button("noor@example.test").assertDoesNotExist()
        button("raw").performClick()
        button(R.string.repo_folders_folder_top).performClick()
        assertAsked("browse 7 'site/raw'", "browse 7 ''")
        show(held.copy(sheet = chosen.copy(canSave = false)))
        button(R.string.save).assertIsNotEnabled()
    }

    @Test
    fun aWrittenFolderLeavesTheFieldOnceTheRuleHasIt() {
        val chosen = sheet.copy(who = noor, browse = FoldersBrowse(readId = Sdk.SidecarReadUnavailable))
        page(held.copy(sheet = chosen))
        val add = button(R.string.repo_folders_add_folder)
        add.assertIsNotEnabled()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("new/one")
        add.assertIsEnabled().performClick()
        assertAsked("add 7 new/one")
        for ((id, line) in listOf(
            Sdk.SidecarFoldersPathName to R.string.repo_folders_path_name,
            Sdk.SidecarFoldersPathDeep to R.string.repo_folders_path_deep,
            Sdk.SidecarFoldersPathTwice to R.string.repo_folders_path_twice,
        )) {
            show(held.copy(sheet = chosen.copy(pathErrorId = id)))
            has(line)
            // what was refused is there to be put right
            field.assertTextContains("new/one")
        }
        show(held.copy(sheet = chosen))
        add.performClick()
        show(held.copy(sheet = chosen.copy(folders = listOf("new/one"))))
        assertAsked("add 7 new/one")
        add.assertIsNotEnabled()
        compose.onAllNodes(hasText("new/one") and hasSetTextAction()).assertCountEquals(0)
        has("new/one")
        compose.onNode(hasText(words(R.string.remove)) and hasClickAction()).performClick()
        assertAsked("take 7 new/one")
    }

    @Test
    fun aSheetThatIsSentCannotBeChangedAndOneThatFailedSaysWhy() {
        val chosen = sheet.copy(who = noor, folders = listOf("docs"), canSave = true)
        page(held.copy(sheet = chosen.copy(stateId = Sdk.SidecarTeamStepSending, canSave = false)))
        compose.onAllNodes(hasSetTextAction() and isEnabled()).assertCountEquals(0)
        button("noor@example.test").assertIsNotEnabled()
        button("site").assertIsNotEnabled()
        show(held.copy(sheet = chosen.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarFoldersErrorMoved)))
        has(R.string.repo_folders_error_moved)
        has("docs")
        button(R.string.save).assertIsEnabled()
    }

    @Test
    fun everyNoteOfTheSheetIsOnItOnceSaveWorks() {
        val ids = listOf(
            Sdk.SidecarFoldersNoteReadsAll, Sdk.SidecarFoldersNoteChangesRules, Sdk.SidecarFoldersNoteRoleFollows, Sdk.SidecarFoldersNoteServers,
            Sdk.SidecarFoldersNoteAgents, Sdk.SidecarFoldersNoteOthersAll, Sdk.SidecarFoldersNoteOthersNone,
        )
        page(held.copy(sheet = sheet.copy(who = noor, canSave = true, noteIds = ids)))
        for (id in ids) has(foldersNote(id)!!)
        button(R.string.save).assertIsEnabled()
        assertEquals(ids.size, ids.mapNotNull { foldersNote(it) }.distinct().size)
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp")
    fun saveWaitsUntilTheNotesWereOnScreen() {
        val many = List(30) { "folder$it" }
        page(held.copy(sheet = sheet.copy(who = noor, folders = many, canSave = true, noteIds = reads + Sdk.SidecarFoldersNoteAgents)))
        button(R.string.save).assertIsNotEnabled()
        repeat(12) { compose.onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1000f) } }
        has(R.string.repo_folders_note_agents)
        button(R.string.save).assertIsEnabled()
    }

    @Test
    fun onlyItsButtonAnswersAQuestion() {
        page(held)
        for ((question, title, body, yes) in listOf(
            Asks(FoldersQuestion(3, Sdk.SidecarFoldersActRemove, noor), words(R.string.repo_folders_ask_remove, "noor@example.test"), R.string.repo_folders_ask_remove_others_on, R.string.repo_folders_take_away),
            Asks(FoldersQuestion(4, Sdk.SidecarFoldersActLift), words(R.string.repo_folders_ask_lift), R.string.repo_folders_ask_lift_text, R.string.repo_folders_lift),
            Asks(FoldersQuestion(5, Sdk.SidecarFoldersActOthersOn), words(R.string.repo_folders_ask_others_on), R.string.repo_folders_ask_others_on_text, R.string.repo_folders_others_on),
            Asks(FoldersQuestion(6, Sdk.SidecarFoldersActOthersOff), words(R.string.repo_folders_ask_others_off), R.string.repo_folders_ask_others_off_text, R.string.repo_folders_others_off),
            Asks(FoldersQuestion(8, Sdk.SidecarFoldersActReset, branchName = "main"), words(R.string.repo_folders_ask_reset, "main"), R.string.repo_folders_ask_reset_text, R.string.repo_folders_reset),
        )) {
            show(held.copy(question = question))
            has(title)
            has(body)
            assertAsked()
            inQuestion(R.string.cancel).performClick()
            inQuestion(yes).performClick()
            assertAsked("no", "yes ${question.id}")
        }
        // without the others a rule that goes takes more with it
        show(held.copy(othersWrite = false, question = FoldersQuestion(9, Sdk.SidecarFoldersActRemove, noor)))
        has(R.string.repo_folders_ask_remove_others_off)
        // nobody says yes to what this build has no words for
        show(held.copy(question = FoldersQuestion(9, "made_up")))
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    private data class Asks(val question: FoldersQuestion, val title: String, val body: Int, val yes: Int)

    @Test
    fun aBranchSaysHowItStandsAndIsSetBackAfterAQuestion() {
        val stopped = FoldersBranch("b1", "main", Sdk.SidecarFoldersBranchStopped, "lee@example.test", "lee-laptop", "site/index.html", canReset = true)
        fun branch(branch: FoldersBranch) = show(held.copy(branches = listOf(branch)))
        page(held)
        hasNot(R.string.skills_branches)
        branch(stopped)
        has(R.string.skills_branches)
        has(words(R.string.repo_folders_branch_stopped, "lee@example.test", "site/index.html"))
        has("lee-laptop")
        button(R.string.repo_folders_reset).performClick()
        assertAsked("reset? b1")
        branch(stopped.copy(canReset = false, resetElsewhere = true))
        has(R.string.repo_folders_reset_elsewhere)
        button(R.string.repo_folders_reset).assertDoesNotExist()
        // another act runs: neither the button nor somebody else
        branch(stopped.copy(canReset = false))
        hasNot(R.string.repo_folders_reset_elsewhere)
        button(R.string.repo_folders_reset).assertDoesNotExist()
        branch(stopped.copy(canReset = false, isResetting = true))
        button(R.string.repo_folders_reset).assertDoesNotExist()
        branch(stopped.copy(path = ""))
        has(words(R.string.repo_folders_branch_stopped_no_path, "lee@example.test"))
        branch(stopped.copy(personName = "", path = ""))
        has(words(R.string.repo_folders_branch_stopped_no_path, words(R.string.repo_folders_somebody)))
        // a repository without git has its files in place of a branch
        branch(FoldersBranch("b2", "", Sdk.SidecarFoldersBranchHeld))
        has(R.string.repo_folders_branch_files)
        has(R.string.repo_folders_branch_held)
        branch(FoldersBranch("b2", "dev", Sdk.SidecarFoldersBranchNext))
        has(R.string.repo_folders_branch_next)
    }

    @Test
    fun changesAgainstTheRulesArePutBackWithoutAQuestion() {
        val breach = FoldersBreach("1", "docs/plan.md", Sdk.SidecarFoldersBreachChanged, "lee@example.test", "lee-laptop", AT)
        page(held)
        hasNot(R.string.repo_folders_breaches)
        show(
            held.copy(
                breaches = listOf(breach, breach.copy(key = "2", kindId = Sdk.SidecarFoldersBreachAdded), breach.copy(key = "3", kindId = Sdk.SidecarFoldersBreachRemoved, personName = "")),
                breachCount = 240, canPutBack = true,
            ),
        )
        has(R.string.repo_folders_breaches_note)
        has("240")
        has(words(R.string.repo_folders_breach_changed, "lee@example.test", "docs/plan.md"))
        has(words(R.string.repo_folders_breach_added, "lee@example.test", "docs/plan.md"))
        has(words(R.string.repo_folders_breach_removed, words(R.string.repo_folders_somebody), "docs/plan.md"))
        has("lee-laptop")
        button(R.string.repo_folders_put_back).performClick()
        assertAsked("put back")
        show(held.copy(breaches = listOf(breach), breachCount = 1))
        button(R.string.repo_folders_put_back).assertDoesNotExist()
    }

    @Test
    fun theHistorySaysWhoAndWhatHoldsNow() {
        page(
            held.copy(
                changes = listOf(FoldersChange("1", "noor@example.test", "studio", AT, now = true), FoldersChange("2", unreadable = true)),
            ),
        )
        has(R.string.repo_folders_changes)
        has(words(R.string.repo_folders_change, "noor@example.test"))
        has("studio")
        has(R.string.repo_folders_change_now)
        has(words(R.string.repo_folders_change, words(R.string.repo_folders_somebody)))
        has(R.string.repo_folders_change_unreadable)
    }

    @Test
    fun eachNoticeHasItsWordsUntilItWasRead() {
        page(held)
        for ((notice, line) in listOf(
            FoldersNotice(Sdk.SidecarFoldersActSave, who = noor) to words(R.string.repo_folders_done_save, "noor@example.test"),
            FoldersNotice(Sdk.SidecarFoldersActRemove, who = noor) to words(R.string.repo_folders_done_remove, "noor@example.test"),
            FoldersNotice(Sdk.SidecarFoldersActLift) to words(R.string.repo_folders_done_lift),
            FoldersNotice(Sdk.SidecarFoldersActOthersOn) to words(R.string.repo_folders_done_others_on),
            FoldersNotice(Sdk.SidecarFoldersActOthersOff) to words(R.string.repo_folders_done_others_off),
            FoldersNotice(Sdk.SidecarFoldersActRoles) to words(R.string.repo_folders_done_roles),
            FoldersNotice(Sdk.SidecarFoldersActReset) to words(R.string.repo_folders_done_reset),
            FoldersNotice(Sdk.SidecarFoldersActPutBack) to words(R.string.repo_folders_done_put_back_none),
            FoldersNotice(Sdk.SidecarFoldersActPutBack, count = 5) to counted(R.plurals.repo_folders_done_put_back, 5),
            FoldersNotice(Sdk.SidecarFoldersActPutBack, count = 5, leftCount = 2) to counted(R.plurals.repo_folders_left_put_back, 2),
            FoldersNotice(Sdk.SidecarFoldersActLift, Sdk.SidecarFoldersErrorOffline) to words(R.string.repo_folders_error_offline),
        )) {
            show(held.copy(notice = notice))
            has(line)
        }
        button(R.string.dismiss).performClick()
        assertAsked("read")
        val errors = listOf(
            Sdk.SidecarFoldersErrorMoved, Sdk.SidecarFoldersErrorGone, Sdk.SidecarFoldersErrorElsewhere, Sdk.SidecarFoldersErrorWaiting, Sdk.SidecarFoldersErrorUpdate,
            Sdk.SidecarFoldersErrorTooMany, Sdk.SidecarFoldersErrorFull, Sdk.SidecarFoldersErrorOff, Sdk.SidecarFoldersErrorNotConfirmed, Sdk.SidecarFoldersErrorOffline,
            Sdk.SidecarFoldersErrorNotAllowed, Sdk.SidecarFoldersErrorUnsure, Sdk.SidecarFoldersErrorFailed,
        ).map { foldersError(it) }
        assertEquals(errors.size, errors.distinct().size)
        assertEquals(errors.last(), foldersError("made_up"))
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp")
    fun aNoticeComesIntoViewOnce() {
        val many = held.copy(rules = List(40) { rule.copy(key = "k$it", who = noor.copy(name = "person$it@example.test")) })
        fun down() = repeat(3) { compose.onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1000f) } }
        page(many)
        down()
        hasNot(R.string.repo_folders_note_reads_all)
        show(many.copy(notice = FoldersNotice(Sdk.SidecarFoldersActPutBack, count = 5)))
        has(counted(R.plurals.repo_folders_done_put_back, 5))
        // the person goes on below while it stands
        down()
        show(many.copy(notice = FoldersNotice(Sdk.SidecarFoldersActPutBack, count = 5), canPutBack = true))
        hasNot(R.string.repo_folders_note_reads_all)
    }

    @Test
    fun backLeavesWhatIsOnTopFirst() {
        val folder = FoldersFolder("docs", browse = FoldersBrowse("docs", Sdk.SidecarReadEmpty))
        page(held.copy(folder = folder, sheet = sheet))
        val back = compose.onAllNodes(hasContentDescription(words(R.string.back)) and hasClickAction()).onFirst()
        back.performClick()
        show(held.copy(folder = folder))
        back.performClick()
        show(held)
        back.performClick()
        assertAsked("close sheet", "close folder", "back")
    }
}
