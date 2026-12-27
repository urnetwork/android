package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.folders.FoldersActions
import com.bringyour.network.ui.account.folders.FoldersBranch
import com.bringyour.network.ui.account.folders.FoldersBreach
import com.bringyour.network.ui.account.folders.FoldersBrowse
import com.bringyour.network.ui.account.folders.FoldersChange
import com.bringyour.network.ui.account.folders.FoldersFolder
import com.bringyour.network.ui.account.folders.FoldersFrame
import com.bringyour.network.ui.account.folders.FoldersNotice
import com.bringyour.network.ui.account.folders.FoldersPerson
import com.bringyour.network.ui.account.folders.FoldersQuestion
import com.bringyour.network.ui.account.folders.FoldersRule
import com.bringyour.network.ui.account.folders.FoldersSheet
import com.bringyour.network.ui.account.folders.FoldersUi
import com.bringyour.network.ui.account.folders.FoldersWho
import com.bringyour.network.ui.account.folders.foldersAsk
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val AT = 1_735_819_200_000L
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/** Who can change files in which folders of a repository, drawn from invented people: the rules, one folder, a rule's page and the questions. */
class FoldersScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content), AT)
    private val reads = listOf(Sdk.SidecarFoldersNoteReadsAll)

    private val noor = FoldersWho("1", Sdk.SidecarFoldersWhoPerson, "noor@example.org", own = true)
    private val support = FoldersWho("2", Sdk.SidecarFoldersWhoRole, "Support", peopleCount = 4)
    private val admins = FoldersWho("3", Sdk.SidecarFoldersWhoRole, roleId = Sdk.SidecarTeamRoleAdmin, peopleCount = 2, canChangeRules = true)
    private val build = FoldersWho("4", Sdk.SidecarFoldersWhoTag, "tag:build", deviceCount = 3)
    private val servers = FoldersWho("5", Sdk.SidecarFoldersWhoServers)
    private val kim = FoldersWho("6", Sdk.SidecarFoldersWhoPerson, "kim@example.org", gone = true)

    private val rules = listOf(
        FoldersRule("1", noor, everywhere = true, canChange = true),
        FoldersRule("2", support, folders = listOf("docs", "site/help/articles and pictures"), canChange = true),
        FoldersRule("3", admins, everywhere = true, canChange = true),
        FoldersRule("4", build, folders = listOf("build/output"), canChange = true),
        FoldersRule("6", kim, folders = listOf("music"), canChange = true),
    )
    private val people = listOf(
        FoldersPerson("1", "noor@example.org", own = true, whyId = Sdk.SidecarFoldersWhyRule),
        FoldersPerson("2", "lee@example.org", writesId = Sdk.SidecarFoldersWritesSome, folders = listOf("docs", "site/help/articles and pictures"), whyId = Sdk.SidecarFoldersWhyRole, deviceDiffers = true),
        FoldersPerson("3", "sam@example.com", writesId = Sdk.SidecarFoldersWritesNone, whyId = Sdk.SidecarFoldersWhyReads),
    )
    private val changes = listOf(FoldersChange("1", "noor@example.org", "noor-desk", AT, now = true), FoldersChange("2", "kim@example.org", atMillis = AT - 86_400_000L))
    private val held = FoldersUi(
        "r", "website", content, Sdk.SidecarFoldersHeld, canChange = true, canStart = true, noteIds = reads, offersRepository = true, own = people[0], rules = rules,
        othersWrite = false, canSetOthers = true, canLift = true, people = people, changes = changes,
    )
    private val trouble = held.copy(
        offersRepository = false, rules = rules.take(1), roleChangeId = Sdk.SidecarFoldersRolesAsk,
        branches = listOf(
            FoldersBranch("1", "main", Sdk.SidecarFoldersBranchStopped, "lee@example.org", "lee-laptop", "site/index.html", canReset = true),
            FoldersBranch("2", "draft", Sdk.SidecarFoldersBranchNext),
        ),
        breaches = listOf(
            FoldersBreach("1", "docs/plan.md", Sdk.SidecarFoldersBreachChanged, "lee@example.org", "lee-laptop", AT),
            FoldersBreach("2", "docs/old notes.md", Sdk.SidecarFoldersBreachRemoved, deviceName = "studio", atMillis = AT),
        ),
        breachCount = 12, canPutBack = true,
    )
    private val top = FoldersBrowse(readId = Sdk.SidecarReadContent, names = listOf("build", "docs", "music", "site"), more = true)
    private val folder = FoldersFolder(
        "site/help/articles and pictures", writers = people.take(1), partly = people.subList(1, 2), rules = listOf(FoldersRule("5", servers, everywhere = true)),
        browse = FoldersBrowse("site/help/articles and pictures", Sdk.SidecarReadContent, listOf("drafts", "pictures")),
    )
    private val choosing = FoldersSheet(1, isNew = true, choices = listOf(support, admins, build, servers, noor), browse = top, noteIds = reads)
    private val chosen = choosing.copy(
        who = support, folders = listOf("docs", "site/help/articles and pictures"), canSave = true,
        noteIds = reads + Sdk.SidecarFoldersNoteRoleFollows + Sdk.SidecarFoldersNoteOthersNone,
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun free() = draw("folders-free-compact") {
        Folders(held.copy(stateId = Sdk.SidecarFoldersFree, rules = emptyList(), othersWrite = true, canSetOthers = false, canLift = false, changes = emptyList()))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rules() = draw("folders-rules-compact") { Folders(held) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun rulesLight() = draw("folders-rules-light-expanded", light = true) { Folders(held) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun rulesRightToLeft() = draw("folders-rules-rtl") { Folders(held) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun rulesLargeFont() = draw("folders-rules-large-font-compact") { Folders(held.copy(offersRepository = false, own = null)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun troubles() = draw("folders-troubles-compact") { Folders(trouble) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun troublesLight() = draw("folders-troubles-light-expanded", light = true) { Folders(trouble) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun reader() = draw("folders-reader-light-compact", light = true) {
        Folders(
            held.copy(
                canChange = false, canStart = false, canSetOthers = false, canLift = false, offersRepository = false, own = people[2].copy(own = true),
                rules = rules.map { it.copy(canChange = false) },
            ),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun waiting() = draw("folders-waiting-compact") { Folders(held.copy(stateId = Sdk.SidecarFoldersWaiting)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun update() = draw("folders-update-light-compact", light = true) { Folders(held.copy(stateId = Sdk.SidecarFoldersUpdate, canChange = false)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun unsure() = draw("folders-unsure-compact") { Folders(held.copy(notice = FoldersNotice(Sdk.SidecarFoldersActSave, Sdk.SidecarFoldersErrorUnsure))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun oneFolder() = draw("folders-folder-compact") { Folders(held.copy(folder = folder)) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun oneFolderRightToLeft() = draw("folders-folder-rtl") { Folders(held.copy(folder = folder)) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun oneFolderLight() = draw("folders-folder-light-expanded", light = true) {
        Folders(held.copy(folder = FoldersFolder("", everybody = true, browse = top)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun choosesWho() = draw("folders-rule-who-compact") { Folders(held.copy(sheet = choosing)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun oneRule() = draw("folders-rule-compact") { Folders(held.copy(sheet = chosen)) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun oneRuleLight() = draw("folders-rule-light-expanded", light = true) { Folders(held.copy(sheet = chosen)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun oneRuleLargeFont() = draw("folders-rule-large-font-compact") { Folders(held.copy(sheet = chosen.copy(pathErrorId = Sdk.SidecarFoldersPathTwice))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun oneRuleFailed() = draw("folders-rule-failed-light-compact", light = true) {
        Folders(held.copy(sheet = chosen.copy(isNew = false, stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarFoldersErrorMoved)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun removing() = draw("folders-ask-remove-compact") { Ask(FoldersQuestion(1, Sdk.SidecarFoldersActRemove, support)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun resettingLargeFont() = draw("folders-ask-reset-large-font-compact") { Ask(FoldersQuestion(1, Sdk.SidecarFoldersActReset, branchName = "main")) }

    @Composable
    private fun Folders(ui: FoldersUi) = FoldersFrame(ui, SidecarHostState.Online, object : FoldersActions {}, onNewRepository = {}, onBack = {})

    // a dialog's own window is in no picture, so its inside is drawn
    @Composable
    private fun Ask(question: FoldersQuestion) = DialogOver(page = { Folders(held) }) {
        foldersAsk(question, held.othersWrite)?.let { KitConfirmContent(it.title, it.text, KitAction(it.yes, danger = it.danger) {}, onDismiss = {}) }
    }

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
