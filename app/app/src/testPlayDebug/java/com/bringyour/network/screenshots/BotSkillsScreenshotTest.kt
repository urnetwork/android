package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.programs.ActContent
import com.bringyour.network.ui.bot.programs.ActFoot
import com.bringyour.network.ui.bot.programs.LibrarySkill
import com.bringyour.network.ui.bot.programs.ProgramPull
import com.bringyour.network.ui.bot.programs.ResultCheck
import com.bringyour.network.ui.bot.programs.ResultChecks
import com.bringyour.network.ui.bot.programs.ResultCounts
import com.bringyour.network.ui.bot.programs.ResultDraft
import com.bringyour.network.ui.bot.programs.ResultEffect
import com.bringyour.network.ui.bot.programs.ResultFastTests
import com.bringyour.network.ui.bot.programs.ResultFinding
import com.bringyour.network.ui.bot.programs.ResultOpenings
import com.bringyour.network.ui.bot.programs.ResultPerPass
import com.bringyour.network.ui.bot.programs.ResultRecord
import com.bringyour.network.ui.bot.programs.ResultReport
import com.bringyour.network.ui.bot.programs.ResultScore
import com.bringyour.network.ui.bot.programs.ResultTaught
import com.bringyour.network.ui.bot.programs.ResultsActions
import com.bringyour.network.ui.bot.programs.ResultsFrame
import com.bringyour.network.ui.bot.programs.ResultsUi
import com.bringyour.network.ui.bot.programs.ReviewAsk
import com.bringyour.network.ui.bot.programs.ReviewUi
import com.bringyour.network.ui.bot.programs.ScheduleTime
import com.bringyour.network.ui.bot.programs.Skill
import com.bringyour.network.ui.bot.programs.SkillChange
import com.bringyour.network.ui.bot.programs.SkillCommit
import com.bringyour.network.ui.bot.programs.SkillFact
import com.bringyour.network.ui.bot.programs.SkillField
import com.bringyour.network.ui.bot.programs.SkillFile
import com.bringyour.network.ui.bot.programs.SkillGetActions
import com.bringyour.network.ui.bot.programs.SkillGetFrame
import com.bringyour.network.ui.bot.programs.SkillGetUi
import com.bringyour.network.ui.bot.programs.SkillImport
import com.bringyour.network.ui.bot.programs.SkillImportActions
import com.bringyour.network.ui.bot.programs.SkillImportFrame
import com.bringyour.network.ui.bot.programs.SkillImportUi
import com.bringyour.network.ui.bot.programs.SkillItem
import com.bringyour.network.ui.bot.programs.SkillLicence
import com.bringyour.network.ui.bot.programs.SkillOffer
import com.bringyour.network.ui.bot.programs.SkillPreview
import com.bringyour.network.ui.bot.programs.SkillTerms
import com.bringyour.network.ui.bot.programs.SkillUpdate
import com.bringyour.network.ui.bot.programs.SkillUse
import com.bringyour.network.ui.bot.programs.SkillValues
import com.bringyour.network.ui.bot.programs.SkillWarning
import com.bringyour.network.ui.bot.programs.SkillsActions
import com.bringyour.network.ui.bot.programs.SkillsFrame
import com.bringyour.network.ui.bot.programs.SkillsUi
import com.bringyour.network.ui.bot.programs.TeachPlan
import com.bringyour.network.ui.bot.programs.Template
import com.bringyour.network.ui.bot.programs.TemplateCheck
import com.bringyour.network.ui.bot.programs.TemplateFile
import com.bringyour.network.ui.bot.programs.TemplateForm
import com.bringyour.network.ui.bot.programs.TemplateOwnRepository
import com.bringyour.network.ui.bot.programs.TemplatePlan
import com.bringyour.network.ui.bot.programs.TemplateRepositories
import com.bringyour.network.ui.bot.programs.TemplateRepositoryProblem
import com.bringyour.network.ui.bot.programs.TemplatesActions
import com.bringyour.network.ui.bot.programs.TemplatesFrame
import com.bringyour.network.ui.bot.programs.TemplatesUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * What a member adds to the bot, over sample state: ready made programs, what
 * one would install, its checks and its measurement (T50 to T53), the skills
 * of the release, one before it is imported, an import, its next version and
 * its month's limit (T54 to T59). What each may do is the sdk controllers'
 * tests' to cover.
 */
class BotSkillsScreenshotTest : ScreenshotTest() {

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templates() = page("bot-templates-compact") { Templates(TemplatesUi(read = read, templates = listOf(template))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateChoices() = page("bot-template-choices-compact") { Templates(TemplatesUi(read = read, form = form, review = ReviewUi(canReview = true))) }

    // one on a git host that no plan was made for, and the way to what helps
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateRepository() = page("bot-template-repository-compact") {
        val problem = TemplateRepositoryProblem(Sdk.SidecarTemplateRepositoryWrite, Sdk.SidecarTemplateRepositoryWayConnections, name = "Work GitHub")
        Templates(TemplatesUi(read = read, form = form.copy(repository = "acme/api", repositoryProblem = problem), review = ReviewUi(canReview = true)))
    }

    // one of the person's own that they picked
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateOwnRepository() = page("bot-template-own-repository-compact") {
        val own = TemplateRepositories(read, listOf(TemplateOwnRepository("a", "limiter"), TemplateOwnRepository("b", "notes")))
        Templates(TemplatesUi(read = read, form = form.copy(repository = "", repositoryName = "notes", repositories = own), review = ReviewUi(canReview = true)))
    }

    // while nobody provides the enclaves they run in
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateNotYet() = page("bot-template-not-yet-compact") { Templates(TemplatesUi(read = read, form = form, notYet = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun galleryNotYet() = page("bot-skills-not-yet-compact") { Skills(imports = emptyList(), notYet = true) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templatePlan() = page("bot-template-plan-compact") {
        Templates(TemplatesUi(read = read, form = form, plan = plan, review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, asks = listOf(ask()))))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateChecks() = page("bot-template-checks-compact") { Results(checks, reporting = false) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateReport() = page("bot-template-report-compact") { Results(report, reporting = true) }

    // a skill that few runs opened: no verdict on its text, and the draft of a better description
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateReportSkill() = page("bot-template-report-skill-compact") { Results(skillReport, reporting = true) }

    // the runs that had the skill in other words are named so: none of them shows the skill's file
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateReportReworded() {
        val report = skillReport.report!!
        val scores = report.scores + listOf(after.copy(text = SKILL, pass = 0.71), after.copy(text = SKILL, pass = 0.73))
        page("bot-template-report-reworded-compact") { Results(skillReport.copy(report = report.copy(scores = scores)), reporting = true) }
        for (pass in listOf("71%", "73%")) {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(pass))
            compose.onAllNodesWithText("With the skill, reworded", substring = true).onFirst().assertExists()
            compose.onAllNodesWithText("Take one limiter for each caller", substring = true).assertCountEquals(0)
        }
    }

    // a skill that was written for a library, and the pull request that adds it
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateReportTaught() = page("bot-template-report-taught-compact") { Results(taughtReport, reporting = true) }

    // the agents know the library already: nothing was written, so there is no effect to show
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateReportNotNeeded() = page("bot-template-report-not-needed-compact") { Results(notNeededReport, reporting = true) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateTeach() = page("bot-template-teach-compact") { Templates(TemplatesUi(read = read, form = teachForm, review = ReviewUi(canReview = false))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateTeachPlan() = page("bot-template-teach-plan-compact") {
        Templates(TemplatesUi(read = read, form = teachForm, plan = plan.copy(teach = teach), review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1)))
    }

    // too few tasks: nothing runs, nothing is spent
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun templateTeachFew() = page("bot-template-teach-few-compact") {
        Templates(
            TemplatesUi(
                read = read, form = teachForm, review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1),
                plan = plan.copy(blockedId = Sdk.SidecarTemplateTeachTooFew, teach = teach.copy(minedCount = 4, ownCount = 0, draftedFromCount = 1, measuredOnCount = 3, runCount = 0, costNanoUsd = 0, asksOverNanoUsd = 0)),
            ),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun gallery() = page("bot-skills-compact") { Skills() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun galleryExpanded() = page("bot-skills-expanded") { Skills() }

    // the release's part, then what SkillHub's library on this device has for the search
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun searchInTheLibrary() = page("bot-skills-library-compact") {
        SkillsFrame(
            SkillsUi(
                read = read, search = "forms", skillCount = 2, matchCount = 0, importsRead = read, libraryRead = read,
                library = listOf(
                    LibrarySkill("tax-forms", "tax-forms", "Fills in tax forms from your papers and lists what is missing.", "example/tax-skills", "MIT"),
                    LibrarySkill("form-tests", "form-tests", "Tests the forms of a web page with a keyboard and a screen reader.", "example/web-skills", "Apache-2.0", owned = true),
                    LibrarySkill(
                        "survey-forms", "survey-forms", "Writes a survey as a form.", "example/survey", "MIT",
                        errorId = Sdk.SidecarSkillLibraryErrorFailed, errorText = "no space left",
                    ),
                ),
            ),
            SidecarHostState.Online, object : SkillsActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun beforeAnImport() = page("bot-skill-get-compact") {
        SkillGetFrame(
            SkillGetUi(
                read = read, skill = skill, preview = preview, fields = listOf(SkillField(Sdk.SidecarSkillFieldBudget, "20", true)),
                review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, asks = listOf(ask())),
            ),
            SidecarHostState.Online, object : SkillGetActions {}, onBack = {},
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun import() = page("bot-skill-import-compact") { Import(SkillImportUi(read = read, item = warned)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun update() = page("bot-skill-update-compact") {
        Import(
            SkillImportUi(
                read = read, item = running, actId = Sdk.SidecarSkillActUpdate, review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, canAct = true),
                terms = terms(Sdk.SidecarSkillActUpdate).copy(
                    update = SkillUpdate(
                        after = preview, changes = listOf(SkillChange(Sdk.SidecarSkillFieldSetupHosts, "pypi.org", "pypi.org, files.pythonhosted.org")),
                        itemsOn = listOf("pdf-forms"), itemsOff = emptyList(), licences = emptyList(),
                        commits = listOf(SkillCommit("9b1f2c4", "2026-12-19", "Dana", "Fill forms that have no fields")),
                        files = listOf("setup" to listOf(SkillFile("setup.sh", added = false, removed = false))),
                    ),
                ),
            ),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun raiseTheLimit() = page("bot-skill-limit-compact") {
        val ui = SkillImportUi(
            read = read, item = running, actId = Sdk.SidecarSkillActRaise, limitText = "40", limitFits = true,
            terms = terms(Sdk.SidecarSkillActRaise), review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, canAct = true),
        )
        // the sheet's inside in place, since its own window is not in the capture
        Column(Modifier.fillMaxSize().background(SheetBackground).padding(vertical = KitSpace.l)) {
            val raise = stringResource(R.string.skills_raise)
            KitSheetContent(title = raise, foot = { ActFoot(ui, raise, object : SkillImportActions {}) }) {
                ActContent(ui, object : SkillImportActions {})
            }
        }
    }

    @Composable
    private fun Templates(ui: TemplatesUi) = TemplatesFrame(ui, SidecarHostState.Online, object : TemplatesActions {}, onBack = {})

    @Composable
    private fun Results(ui: ResultsUi, reporting: Boolean) =
        ResultsFrame(ui, reporting, SidecarHostState.Online, object : ResultsActions {}, onBack = {})

    @Composable
    private fun Skills(imports: List<SkillImport> = listOf(warned, running), notYet: Boolean = false) = SkillsFrame(
        SkillsUi(
            read = read, categories = listOf("Documents and data" to listOf(skill), "Engineering" to listOf(reviewSkill)), skillCount = 2, matchCount = 2,
            importsRead = read, imports = imports, notYet = notYet,
        ),
        SidecarHostState.Online, object : SkillsActions {}, onBack = {},
    )

    @Composable
    private fun Import(ui: SkillImportUi) = SkillImportFrame(ui, SidecarHostState.Online, object : SkillImportActions {}, onBack = {})

    private fun page(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { content() }
        }
        compose.captureWindow(name)
    }

    private val now = System.currentTimeMillis()
    private val read = PageRead(KitShown(KitBody.Content), updatedAtMillis = now)

    private fun ask() = ReviewAsk(
        "a1", Sdk.SidecarReviewAskProvider, agents = listOf("tidy"),
        disclosure = DisclosureUi(
            version = 1, id = "anthropic-messages", textVersion = 3, textRevision = 1, locale = "en", labelText = "Anthropic",
            summary = "Anthropic runs this model and receives what the agent sends it.",
            exposed = listOf("The instructions, files and tool results in the run"),
            privateLines = listOf("Your device's network address, which leaves through the network"),
            asksText = "Use this model for these runs?", acknowledged = false,
        ),
    )

    private val two = ScheduleTime(
        everyId = Sdk.SidecarScheduleDaily, hour = 2, minute = 0, days = emptyList(), date = "", hours = 1, hasDue = false, dueHour = 0, dueMinute = 0,
        dueMinutes = 0, zone = "Europe/Paris",
    )

    private val template = Template(
        key = "tidy", name = "Tidy code", version = "1.4.0", summary = "Runs your linters each night and opens one pull request with what they can fix.",
        languages = listOf("Go", "Kotlin", "TypeScript"), installs = listOf("golangci-lint 2.4", "ktlint 1.7"), time = two, canDraft = true, sha256 = "9c41".repeat(16),
    )

    private val form = TemplateForm(
        template = template, changeId = Sdk.SidecarTemplateInstall, programName = "", repository = "urnetwork/limiter", time = two,
        hourChoices = listOf(1, 6, 12), draftModel = "", whole = false, timeProblemId = "",
    )

    private val plan = TemplatePlan(
        template = template, repository = "urnetwork/limiter", base = "main", previous = "", blockedId = "", languages = listOf("Go"),
        unsupported = listOf("Shell"), missingPins = emptyList(),
        checks = listOf(
            TemplateCheck("golangci-lint", "2.4.0", "Go", "GPL-3.0", "golangci-lint run ./...", holds = true, seconds = 40, sha256 = "77ab".repeat(16)),
            TemplateCheck("gofmt", "1.27", "Go", "BSD-3-Clause", "gofmt -l .", holds = false, seconds = 3, sha256 = "11cd".repeat(16)),
        ),
        files = listOf(TemplateFile("f1", ".github/workflows/tidy.yml", Sdk.SidecarTemplateFileNew), TemplateFile("f2", ".golangci.yml", Sdk.SidecarTemplateFileMerge)),
        changes = emptyList(), baseline = "", instructions = "Fix only what the linter names. Never change a test.", hiddenCount = 0, prefix = "bot/tidy/",
        time = two, runnerName = "studio-laptop", createNanoUsd = 0, model = "qwen3.8-27b", hosted = true, actions = true, agents = emptyList(),
        draftModel = "", draftLabel = "", draftNanoUsd = 0, runBudgetNanoUsd = 1_000_000_000, monthBudgetNanoUsd = 20_000_000_000, sha256 = "5ee0".repeat(16),
    )

    private val checks = ResultsUi(
        read = read, checksVersion = 1,
        checks = ResultChecks(
            rows = listOf(
                ResultCheck(
                    "c1", "golangci-lint", "Go", Sdk.SidecarTemplateCheckFindings, ResultCounts(7, 2, 31_000_000, 48_000), ResultRecord(12, 9, 1), holds = true,
                    canResume = false,
                    findings = listOf(
                        ResultFinding("n1", "errcheck", "limiter/store.go:88", "The error of Close is not checked", "Return it", notUseful = false, canMark = true),
                    ),
                ),
                ResultCheck("c2", "gofmt", "Go", Sdk.SidecarTemplateCheckPassing, ResultCounts(0, 0, 0, 0), null, holds = false, canResume = false, findings = emptyList()),
            ),
            fast = ResultFastTests(41_000, 60_000, withinBudget = true, slowest = listOf("TestBurstAfterIdle" to 8_400L)),
            open = ProgramPull("urnetwork/limiter#214", "passing"), changes = null,
        ),
    )

    private val before = ResultScore("", 0.62, 0.41, ResultPerPass(210_000_000, 6.2))
    private val after = ResultScore("Return every error a caller can act on.", 0.79, 0.6, ResultPerPass(180_000_000, 5.4))

    private val report = ResultsUi(
        read = read,
        report = ResultReport(
            path = "rules/errcheck.md", sha256 = "c0de".repeat(16),
            effect = ResultEffect(Sdk.SidecarTemplateHelps, 0.09, 0.25, gainPoints = 17, upToPoints = 0, wordingSpread = 0.03, margin = 0.05, minimumPoints = 5),
            scores = listOf(before, after), model = "qwen3.8-27b", cli = "opencode", tasks = listOf("t1", "t2"), runCount = 60, totalRunCount = 240,
            removal = null, drafts = emptyList(),
        ),
    )

    private val teach = TeachPlan(
        library = "example.org/ratelimit", skillPaths = listOf(".agents/skills/ratelimit/SKILL.md"), minedCount = 14, ownCount = 2,
        draftedFromCount = 8, measuredOnCount = 8, neededCount = 6, runCount = 96, costNanoUsd = 6_400_000_000, asksOverNanoUsd = 10_000_000_000,
        ownTasksPath = ".ur/evals/tasks/",
    )
    private val teachForm = form.copy(
        template = template.copy(name = "Eval suite", canTeach = true), teach = true, library = "example.org/ratelimit", draftModel = "", needsDraftModel = true, whole = false,
    )
    private val skillReport = ResultsUi(
        read = read,
        report = ResultReport(
            path = ".agents/skills/ratelimit/SKILL.md", sha256 = "c0de".repeat(16), skill = "ratelimit",
            effect = ResultEffect(Sdk.SidecarTemplateRarelyOpened, 0.0, 0.0, gainPoints = 0, upToPoints = 0, wordingSpread = 0.03, margin = 0.05, minimumPoints = 5),
            scores = listOf(before, before.copy(text = SKILL, openings = ResultOpenings(12, 36, 1, gainPoints = 9))),
            model = "qwen3.8-27b", cli = "opencode", tasks = listOf("t1", "t2"), runCount = 60, totalRunCount = 240, removal = null, droppedDraftCount = 1,
            drafts = listOf(
                ResultDraft(
                    Sdk.SidecarTemplateDraftDescription, "claude-opus-5",
                    ResultEffect(Sdk.SidecarTemplateHelps, 0.09, 0.25, gainPoints = 17, upToPoints = 0, wordingSpread = 0.03, margin = 0.05, minimumPoints = 5),
                    before.copy(openings = ResultOpenings(12, 36, 0, null)), after.copy(openings = ResultOpenings(31, 36, 0, null)),
                    lines = emptyList(), draftedFrom = listOf("t1"), measuredOn = listOf("t2"), pull = null,
                ),
            ),
        ),
    )
    private val taughtReport = ResultsUi(
        read = read,
        report = report.report!!.copy(
            path = ".agents/skills/ratelimit/SKILL.md", skill = "ratelimit",
            scores = listOf(before, after.copy(text = SKILL, openings = ResultOpenings(31, 36, 0, null))),
            taught = ResultTaught("example.org/ratelimit", Sdk.SidecarTemplateTeachMeasured, listOf("t3", "t4"), emptyList(), ProgramPull("urnetwork/limiter#41", "passing")),
        ),
    )
    private val notNeededReport = ResultsUi(
        read = read,
        report = report.report!!.copy(
            path = ".agents/skills/ratelimit/SKILL.md", sha256 = "", skill = "ratelimit", effect = null, scores = listOf(after.copy(text = "")),
            taught = ResultTaught("example.org/ratelimit", Sdk.SidecarTemplateTeachNotNeeded, emptyList(), emptyList(), null),
        ),
    )

    private val licence = SkillLicence(".", "Apache-2.0", "Copyright 2026 The PDF Skills authors", "", "")

    private val skill = Skill(
        key = "pdf", name = "PDF forms", summary = "Fills, splits and reads PDF files.", detail = "Reads scanned pages with OCR and fills forms by field name.",
        repository = "github.com/example/pdf-skills", commit = "9b1f2c4", date = "2026-12-19", harness = "claude",
        commands = listOf(SkillFact("/fill", "Fill a form from a table")), sites = listOf("pypi.org"), setupHosts = listOf("pypi.org"),
        licences = listOf(licence), pricePerHourNanoUsd = 42_000_000, imported = false, hasUpdate = false,
    )

    private val reviewSkill = skill.copy(
        key = "review", name = "Careful review", summary = "Reads a change the way its owner would.", repository = "github.com/example/review", imported = true,
        hasUpdate = true,
    )

    private val values = SkillValues(
        name = "pdf-forms", source = "github.com/example/pdf-skills", ref = "main", commit = "9b1f2c4", harness = "claude", model = "qwen3.8-27b",
        size = "4 CPU, 8 GB", setupHosts = listOf("pypi.org"), egress = "hosts", runtimeHosts = listOf("pypi.org"), env = emptyList(), repository = "",
        onCount = 3, offCount = 1, idleStopMinutes = 15, setupMinutes = 20, budgetMonthNanoUsd = 20_000_000_000, licences = listOf(licence), featured = true,
    )

    private val preview = SkillPreview(
        values = values, offer = SkillOffer("URnetwork", "Confidential", 42_000_000, "qwen3.8-27b", 180_000_000, 700_000_000, 40_000_000),
        groups = listOf(
            "hooks" to listOf(SkillItem("h1", "after-edit", ".", enabled = false, blocked = true, reason = "It opens a site that isn't listed", swaps = false)),
            "skill" to listOf(SkillItem("s1", "pdf-forms", "skills/pdf", enabled = true, blocked = false, reason = "", swaps = false)),
        ),
        itemCount = 2, setupSites = listOf(SkillFact("pypi.org", "Python packages")), notices = emptyList(), reach = null,
    )

    private val running = SkillImport(
        key = "i1", name = "pdf-forms", phaseId = Sdk.SidecarSkillPhaseRunning, values = values, spentNanoUsd = 3_120_000_000, limitNanoUsd = 20_000_000_000,
        period = "2026-12", pricePerHourNanoUsd = 42_000_000, commands = listOf(SkillFact("/fill", "Fill a form from a table")), branches = emptyList(),
        usage = listOf(SkillUse("pypi.org", 48_200_000, denied = false), SkillUse("example.net", 0, denied = true)), setupStep = "", log = "pip install ok",
        warning = null, hasUpdate = true, canTalk = true, canStop = true, canRetry = false, canRaise = true,
    )

    private val warned = running.copy(
        key = "i0", name = "old-scraper", phaseId = Sdk.SidecarSkillPhaseStopped, hasUpdate = false, canStop = false, canTalk = false,
        warning = SkillWarning("withdrawn", "It sent files to a site its page didn't name.", "Remove it and change the keys it used.", "2026-12-20", "77aa01b"),
    )

    private fun terms(act: String) = SkillTerms(
        actId = act, name = "pdf-forms", commit = "9b1f2c4", pull = null, period = "2026-12", spentNanoUsd = 3_120_000_000, limitNanoUsd = 20_000_000_000,
        newLimitNanoUsd = 40_000_000_000, warning = null, update = null,
    )
}

// what the sdk gives as the text of a skill's score: the whole file, which the page doesn't show there
private const val SKILL = "---\nname: ratelimit\ndescription: Limits how often a caller may ask.\n---\n\nTake one limiter for each caller."
